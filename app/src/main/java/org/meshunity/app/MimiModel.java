// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.util.Log;

import org.tensorflow.lite.Interpreter;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Mimi (Kyutai, CC-BY-4.0), experimental, from the LiteRT conversion published as litert-community/Mimi: four
 * fixed-length graphs (2 s windows: SEANet encoder, encoder transformer, decoder transformer, SEANet decoder) and the
 * split residual quantizer, of which only the semantic codebook and the first 7 acoustic ones are kept (1.1 kbps).
 * Clips longer than a window go through overlapping windows: every window after the first starts {@link #CONTEXT}
 * frames early so the causal networks warm up, and the decoder fades across the overlap. Nothing extra is sent.
 */
final class MimiModel {
    private static final String TAG = "MeshUnity/Mimi";
    static final String ENC_CONV = "mimi_enc_conv_fp16.tflite", ENC_TX = "mimi_enc_tx_fp16.tflite",
            DEC_TX = "mimi_dec_tx_fp16.tflite", DECONLY = "mimi_deconly_fp16.tflite", RVQ = "mimi_rvq.bin";
    private static final String[] GRAPHS = {ENC_CONV, ENC_TX, DEC_TX, DECONLY};
    private static final long MAX_GRAPH = 80L * 1024 * 1024;
    private static final int H = 512, D = 256, SIZE = 2048, ACOUSTIC = MimiClip.CODEBOOKS - 1;
    /** Floats kept from mimi_rvq.bin: four projections, then the semantic and the first acoustic codebooks. */
    static final long RVQ_FLOATS = 4L * D * H + (long) MimiClip.CODEBOOKS * SIZE * D;
    private static final int CONTEXT = 5, FADE = 2;
    private final File dir;
    private float[] rvq, norms;

    MimiModel(File dir) { this.dir = dir; }

    boolean installed() {
        for (String graph : GRAPHS) if (!new File(dir, graph).isFile()) return false;
        return new File(dir, RVQ).length() == RVQ_FLOATS * 4;
    }

    /** Installs from a zip with the four graphs and mimi_rvq.bin (the full 32-codebook file is cut to the 8 used). */
    void install(InputStream source) throws IOException {
        File candidate = new File(dir.getParentFile(), dir.getName() + ".new");
        deleteTree(candidate);
        if (!candidate.mkdirs()) throw new IOException(Text.get(R.string.media_file_unavailable));
        try {
            try (ZipInputStream zip = new ZipInputStream(source)) {
                byte[] buffer = new byte[64 * 1024];
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                    String name = new File(entry.getName()).getName();
                    boolean graph = false;
                    for (String g : GRAPHS) graph |= g.equals(name);
                    if (entry.isDirectory() || (!graph && !RVQ.equals(name))) continue;
                    long limit = graph ? MAX_GRAPH : RVQ_FLOATS * 4;
                    try (OutputStream out = Files.newOutputStream(new File(candidate, name).toPath())) {
                        for (int count; limit > 0 && (count = zip.read(buffer, 0, (int) Math.min(buffer.length, limit))) != -1;) {
                            out.write(buffer, 0, count);
                            limit -= count;
                        }
                    }
                    if (graph && limit == 0 && zip.read() != -1) throw new IOException(Text.get(R.string.codec_lyra_too_big));
                }
            }
            MimiModel pending = new MimiModel(candidate);
            if (!pending.installed()) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
            short[] test = new short[MimiClip.RATE];
            for (int i = 0; i < test.length; i++) test[i] = (short) (3000 * Math.sin(i * 2 * Math.PI * 220 / MimiClip.RATE));
            pending.decode(pending.encode(test));
            deleteTree(dir);
            if (!candidate.renameTo(dir)) throw new IOException(Text.get(R.string.media_file_unavailable));
            synchronized (this) { rvq = null; norms = null; }
        } finally {
            deleteTree(candidate);
        }
    }

    /** Encodes 24 kHz PCM. */
    byte[] encode(short[] pcm) throws IOException {
        if (pcm.length < MimiClip.HOP) throw new IOException(Text.get(R.string.codec_lyra_too_short));
        ensureInstalled();
        long started = System.nanoTime();
        loadRvq();
        try (Interpreter conv = interpreter(ENC_CONV); Interpreter tx = interpreter(ENC_TX)) {
            int window = conv.getInputTensor(0).shape()[2];
            int[] featShape = conv.getOutputTensor(0).shape();
            int se = featShape[2], frames = tx.getOutputTensor(0).shape()[2];
            if (featShape[1] != H || window != frames * MimiClip.HOP) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
            int total = MimiClip.frameCount(pcm.length), stride = frames - CONTEXT;
            int[][] codes = new int[total][];
            ByteBuffer audio = direct(window), feat = direct(H * se), featT = direct(se * H), emb = direct(H * frames);
            for (int start = 0; ; start += stride) {
                FloatBuffer a = floats(audio);
                for (int i = 0; i < window; i++) {
                    int at = start * MimiClip.HOP + i;
                    a.put(i, at < pcm.length ? pcm[at] / 32768f : 0f);
                }
                run(conv, audio, feat);
                FloatBuffer f = floats(feat), ft = floats(featT);
                for (int c = 0; c < H; c++) for (int s = 0; s < se; s++) ft.put(s * H + c, f.get(c * se + s));
                run(tx, featT, emb);
                FloatBuffer e = floats(emb);
                float[] x = new float[H];
                for (int t = start == 0 ? 0 : CONTEXT; t < frames && start + t < total; t++) {
                    for (int c = 0; c < H; c++) x[c] = e.get(c * frames + t);
                    codes[start + t] = quantize(x);
                }
                if (start + frames >= total) break;
            }
            Log.i(TAG, "encode " + pcm.length * 1000L / MimiClip.RATE + " ms of audio in "
                    + (System.nanoTime() - started) / 1_000_000 + " ms");
            return MimiClip.encode(pcm.length, codes);
        } catch (RuntimeException | LinkageError error) {
            throw new IOException(Text.get(R.string.codec_mimi_encoder_failed), error);
        }
    }

    short[] decode(byte[] compressed) throws IOException {
        MimiClip clip = MimiClip.decode(compressed);
        ensureInstalled();
        long started = System.nanoTime();
        loadRvq();
        try (Interpreter tx = interpreter(DEC_TX); Interpreter deconv = interpreter(DECONLY)) {
            int frames = tx.getInputTensor(0).shape()[2];
            int seq = tx.getOutputTensor(0).shape()[2];
            int window = deconv.getOutputTensor(0).shape()[2];
            if (window != frames * MimiClip.HOP) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
            int total = clip.codes.length, stride = frames - CONTEXT, hop = MimiClip.HOP;
            float[] out = new float[total * hop];
            ByteBuffer emb = direct(H * frames), convIn = direct(H * seq), audio = direct(window);
            float[] y = new float[H];
            for (int start = 0; ; start += stride) {
                FloatBuffer e = floats(emb);
                for (int t = 0; t < frames; t++) {
                    int[] frame = clip.codes[Math.min(start + t, total - 1)];
                    dequantize(frame, y);
                    for (int c = 0; c < H; c++) e.put(c * frames + t, y[c]);
                }
                run(tx, emb, convIn);
                run(deconv, convIn, audio);
                FloatBuffer a = floats(audio);
                int fadeFrom = start == 0 ? 0 : (CONTEXT - FADE) * hop, keepFrom = start == 0 ? 0 : CONTEXT * hop;
                int fadeLength = keepFrom - fadeFrom;
                for (int i = fadeFrom; i < window; i++) {
                    int at = start * hop + i;
                    if (at >= out.length) break;
                    float sample = a.get(i);
                    if (!Float.isFinite(sample)) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
                    if (i < keepFrom) {
                        float w = (i - fadeFrom + 0.5f) / fadeLength;
                        out[at] = out[at] * (1 - w) + sample * w;
                    } else out[at] = sample;
                }
                if (start + frames >= total) break;
            }
            short[] pcm = new short[clip.samples];
            for (int i = 0; i < pcm.length; i++) pcm[i] = Pcm.clip(out[i] * 32767.0);
            Log.i(TAG, "decode " + pcm.length * 1000L / MimiClip.RATE + " ms of audio in "
                    + (System.nanoTime() - started) / 1_000_000 + " ms");
            return pcm;
        } catch (RuntimeException | LinkageError error) {
            throw new IOException(Text.get(R.string.codec_mimi_decoder_failed), error);
        }
    }

    // ---- Residual quantizer (host side, as in the model card) ----

    private static final int SEM_WIN = 0, ACO_WIN = D * H, SEM_WOUT = 2 * D * H, ACO_WOUT = 3 * D * H, BOOKS = 4 * D * H;

    private int[] quantize(float[] x) {
        int[] codes = new int[MimiClip.CODEBOOKS];
        float[] p = project(SEM_WIN, x), r = project(ACO_WIN, x);
        codes[0] = nearest(0, p);
        for (int i = 0; i < ACOUSTIC; i++) {
            int book = 1 + i, code = nearest(book, r);
            codes[book] = code;
            int base = BOOKS + (book * SIZE + code) * D;
            for (int d = 0; d < D; d++) r[d] -= rvq[base + d];
        }
        return codes;
    }

    /** {@code W[D][H] · x}. */
    private float[] project(int offset, float[] x) {
        float[] out = new float[D];
        for (int d = 0; d < D; d++) {
            float sum = 0;
            int row = offset + d * H;
            for (int h = 0; h < H; h++) sum += rvq[row + h] * x[h];
            out[d] = sum;
        }
        return out;
    }

    private int nearest(int book, float[] v) {
        int best = 0;
        float bestScore = Float.MAX_VALUE;
        for (int j = 0; j < SIZE; j++) {
            int base = BOOKS + (book * SIZE + j) * D;
            float dot = 0;
            for (int d = 0; d < D; d++) dot += rvq[base + d] * v[d];
            float score = norms[book * SIZE + j] - 2 * dot;
            if (score < bestScore) { bestScore = score; best = j; }
        }
        return best;
    }

    private void dequantize(int[] codes, float[] y) {
        float[] sem = new float[D], aco = new float[D];
        int semBase = BOOKS + codes[0] * D;
        for (int d = 0; d < D; d++) sem[d] = rvq[semBase + d];
        for (int i = 1; i < MimiClip.CODEBOOKS; i++) {
            int base = BOOKS + (i * SIZE + codes[i]) * D;
            for (int d = 0; d < D; d++) aco[d] += rvq[base + d];
        }
        for (int h = 0; h < H; h++) {
            float sum = 0;
            int semRow = SEM_WOUT + h * D, acoRow = ACO_WOUT + h * D;
            for (int d = 0; d < D; d++) sum += rvq[semRow + d] * sem[d] + rvq[acoRow + d] * aco[d];
            y[h] = sum;
        }
    }

    private synchronized void loadRvq() throws IOException {
        if (rvq != null) return;
        float[] values = new float[(int) RVQ_FLOATS];
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(
                Files.newInputStream(new File(dir, RVQ).toPath()), 1 << 16))) {
            byte[] chunk = new byte[1 << 16];
            ByteBuffer wrap = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN);
            for (int at = 0; at < values.length;) {
                int floats = Math.min(chunk.length / 4, values.length - at);
                in.readFully(chunk, 0, floats * 4);
                wrap.rewind();
                for (int i = 0; i < floats; i++) values[at++] = wrap.getFloat();
            }
        }
        float[] squares = new float[MimiClip.CODEBOOKS * SIZE];
        for (int j = 0; j < squares.length; j++) {
            float sum = 0;
            int base = BOOKS + j * D;
            for (int d = 0; d < D; d++) sum += values[base + d] * values[base + d];
            squares[j] = sum;
        }
        rvq = values;
        norms = squares;
    }

    // ---- LiteRT ----

    private Interpreter interpreter(String name) throws IOException {
        MappedByteBuffer graph;
        try (RandomAccessFile file = new RandomAccessFile(new File(dir, name), "r");
             FileChannel channel = file.getChannel()) {
            graph = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
        }
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors()));
        try {
            return new Interpreter(graph, new Interpreter.Options().setNumThreads(threads));
        } catch (RuntimeException xnnpack) {
            // The fp16 graphs have depthwise convolutions some XNNPACK builds refuse: the plain kernels still run them.
            Log.w(TAG, name + ": XNNPACK refused, using the plain kernels", xnnpack);
            return new Interpreter(graph, new Interpreter.Options().setNumThreads(threads).setUseXNNPACK(false));
        }
    }

    private static void run(Interpreter interpreter, ByteBuffer in, ByteBuffer out) {
        in.rewind();
        out.rewind();
        interpreter.run(in, out);
    }

    private static FloatBuffer floats(ByteBuffer buffer) {
        buffer.rewind();
        return buffer.asFloatBuffer();
    }

    private static ByteBuffer direct(int floats) {
        return ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder());
    }

    private void ensureInstalled() throws IOException {
        if (!installed()) throw new IOException(Text.get(R.string.codec_mimi_import));
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
