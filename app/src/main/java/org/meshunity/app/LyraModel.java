// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Lyra v2 (Google, Apache-2.0) running its three TFLite graphs from a package imported by the user:
 * SoundStream encoder, residual vector quantizer and LyraGAN decoder. Both networks keep state between
 * 20 ms frames, so every clip gets fresh interpreters and is processed in order.
 */
final class LyraModel {
    private static final long MAX_GRAPH = 8L * 1024 * 1024;
    private static final String ENCODER = "soundstream_encoder.tflite", QUANTIZER = "quantizer.tflite",
            DECODER = "lyragan.tflite";
    private static final int QUANTIZERS = LyraClip.BITS / 4, MAX_QUANTIZERS = 46, FEATURES = 64;
    private final File file;

    LyraModel(File file) { this.file = file; }

    boolean installed() { return file.isFile(); }

    void install(InputStream source) throws IOException {
        File candidate = File.createTempFile("lyra-", ".zip", file.getParentFile());
        try {
            try (OutputStream out = Files.newOutputStream(candidate.toPath())) {
                byte[] buffer = new byte[32 * 1024];
                long limit = 3 * MAX_GRAPH + 65536;
                for (int count; (count = source.read(buffer)) != -1;) {
                    if ((limit -= count) < 0) throw new IOException(Text.get(R.string.codec_lyra_too_big));
                    out.write(buffer, 0, count);
                }
            }
            LyraModel pending = new LyraModel(candidate);
            pending.decode(pending.encode(new short[LyraClip.HOP * 10]));
            Files.move(candidate.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            candidate.delete();
        }
    }

    /** Encodes 16 kHz PCM. A partial last frame is dropped. */
    byte[] encode(short[] pcm) throws IOException {
        int frames = LyraClip.frameCount(pcm.length);
        if (frames < 1) throw new IOException(Text.get(R.string.codec_lyra_too_short));
        ensureInstalled();
        try (ZipFile zip = new ZipFile(file);
             Interpreter encoder = interpreter(zip, ENCODER);
             Interpreter quantizer = interpreter(zip, QUANTIZER)) {
            byte[][] packed = new byte[frames][];
            float[][] audio = new float[1][LyraClip.HOP];
            float[][][] features = new float[1][1][FEATURES];
            int[][][] indices = new int[MAX_QUANTIZERS][1][1];
            for (int f = 0; f < frames; f++) {
                for (int i = 0; i < LyraClip.HOP; i++) audio[0][i] = pcm[f * LyraClip.HOP + i] / 32768f;
                Map<String, Object> in = new HashMap<>();
                in.put("input_audio", audio);
                Map<String, Object> out = new HashMap<>();
                out.put("output_0", features);
                encoder.runSignature(in, out, "serving_default");
                Map<String, Object> qIn = new HashMap<>();
                qIn.put("input_frames", features);
                qIn.put("num_quantizers", scalar(QUANTIZERS));
                Map<String, Object> qOut = new HashMap<>();
                qOut.put("output_0", indices);
                quantizer.runSignature(qIn, qOut, "encode");
                int[] frame = new int[QUANTIZERS];
                for (int q = 0; q < QUANTIZERS; q++) frame[q] = indices[q][0][0];
                packed[f] = LyraClip.pack(frame);
            }
            return LyraClip.encode(frames * LyraClip.HOP, packed);
        } catch (RuntimeException | LinkageError error) {
            throw new IOException(Text.get(R.string.codec_lyra_encoder_failed), error);
        }
    }

    short[] decode(byte[] compressed) throws IOException {
        LyraClip clip = LyraClip.decode(compressed);
        ensureInstalled();
        try (ZipFile zip = new ZipFile(file);
             Interpreter quantizer = interpreter(zip, QUANTIZER);
             Interpreter decoder = interpreter(zip, DECODER)) {
            short[] pcm = new short[clip.samples];
            int[][][] indices = new int[MAX_QUANTIZERS][1][1];
            float[][][] features = new float[1][1][FEATURES];
            float[][] audio = new float[1][LyraClip.HOP];
            for (int f = 0; f < clip.frames.length; f++) {
                int[] frame = LyraClip.unpack(clip.frames[f]);
                for (int q = 0; q < MAX_QUANTIZERS; q++) indices[q][0][0] = q < frame.length ? frame[q] : -1;
                Map<String, Object> qIn = new HashMap<>();
                qIn.put("encoding_indices", indices);
                Map<String, Object> qOut = new HashMap<>();
                qOut.put("output_0", features);
                quantizer.runSignature(qIn, qOut, "decode");
                Map<String, Object> in = new HashMap<>();
                in.put("input_audio", features);
                Map<String, Object> out = new HashMap<>();
                out.put("output_0", audio);
                decoder.runSignature(in, out, "serving_default");
                for (int i = 0; i < LyraClip.HOP; i++) {
                    float sample = audio[0][i];
                    if (!Float.isFinite(sample)) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
                    pcm[f * LyraClip.HOP + i] = Pcm.clip(sample * 32767.0);
                }
            }
            return pcm;
        } catch (RuntimeException | LinkageError error) {
            throw new IOException(Text.get(R.string.codec_lyra_decoder_failed), error);
        }
    }

    private static ByteBuffer scalar(int value) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(Integer.BYTES).order(ByteOrder.nativeOrder());
        buffer.putInt(0, value);
        return buffer;
    }

    private static Interpreter interpreter(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null || entry.getSize() <= 0 || entry.getSize() > MAX_GRAPH) {
            throw new IOException(Text.get(R.string.codec_lyra_incompatible));
        }
        ByteBuffer graph = ByteBuffer.allocateDirect((int) entry.getSize()).order(ByteOrder.nativeOrder());
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] buffer = new byte[32 * 1024];
            for (int count; (count = in.read(buffer)) != -1;) {
                if (count > graph.remaining()) throw new IOException(Text.get(R.string.codec_lyra_incompatible));
                graph.put(buffer, 0, count);
            }
        }
        if (graph.hasRemaining()) throw new IOException(Text.get(R.string.codec_lyra_incomplete));
        graph.rewind();
        Interpreter.Options options = new Interpreter.Options().setNumThreads(2);
        return new Interpreter(graph, options);
    }

    private void ensureInstalled() throws IOException {
        if (!installed()) throw new IOException(Text.get(R.string.codec_lyra_import));
    }
}
