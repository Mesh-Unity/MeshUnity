// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.graphics.Bitmap;

import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.Tensor;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Real-ESRGAN General x4v3 (SRVGGNetCompact, BSD-3-Clause) in LiteRT, imported by the user as a .tflite or as the
 * Qualcomm AI Hub .zip. It turns 128x128 tiles into 512x512 ones; a picture is cut in overlapping tiles and each
 * output pixel comes from the tile whose centre is nearest, so the seams do not show. Float and 8-bit models work.
 */
final class UpscaleModel {
    static final int TILE = 128, SCALE = 4, OUT = TILE * SCALE;
    private static final int OVERLAP = 16;
    private static final long MAX_GRAPH = 16L * 1024 * 1024;
    private final File file;

    UpscaleModel(File file) { this.file = file; }

    boolean installed() { return file.isFile(); }

    void remove() { file.delete(); }

    /** Copies the model (a .tflite, or the first .tflite inside a .zip) and checks it on a test tile. */
    void install(InputStream source) throws IOException {
        File candidate = File.createTempFile("upscale-", ".tflite", file.getParentFile());
        try {
            byte[] head = new byte[4];
            java.io.BufferedInputStream in = new java.io.BufferedInputStream(source);
            in.mark(8);
            int read = in.read(head);
            in.reset();
            boolean zip = read == 4 && head[0] == 'P' && head[1] == 'K';
            if (zip) {
                ZipInputStream entries = new ZipInputStream(in);
                ZipEntry entry;
                while ((entry = entries.getNextEntry()) != null && !entry.getName().endsWith(".tflite")) { }
                if (entry == null) throw new IOException(Text.get(R.string.codec_upscale_no_tflite));
                copy(entries, candidate);
            } else copy(in, candidate);
            UpscaleModel pending = new UpscaleModel(candidate);
            Bitmap test = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888);
            test.eraseColor(0xff3366cc);
            Bitmap result = pending.upscale(test);
            if (result.getWidth() != 160 || result.getHeight() != 120) throw new IOException(Text.get(R.string.codec_upscale_incompatible));
            Files.move(candidate.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            candidate.delete();
        }
    }

    private static void copy(InputStream in, File target) throws IOException {
        try (OutputStream out = Files.newOutputStream(target.toPath())) {
            byte[] buffer = new byte[32 * 1024];
            long limit = MAX_GRAPH;
            for (int count; (count = in.read(buffer)) != -1;) {
                if ((limit -= count) < 0) throw new IOException(Text.get(R.string.codec_upscale_too_big));
                out.write(buffer, 0, count);
            }
        }
    }

    /** The picture at 4x its size. */
    Bitmap upscale(Bitmap source) throws IOException {
        if (!installed()) throw new IOException(Text.get(R.string.codec_upscale_import));
        int width = source.getWidth(), height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] xs = starts(width), ys = starts(height);
        int[] result = new int[width * SCALE * height * SCALE];
        ByteBuffer graph = ByteBuffer.allocateDirect((int) file.length()).order(ByteOrder.nativeOrder());
        try (InputStream in = Files.newInputStream(file.toPath())) {
            byte[] buffer = new byte[32 * 1024];
            for (int count; (count = in.read(buffer)) != -1;) graph.put(buffer, 0, count);
        }
        graph.rewind();
        try (Interpreter model = new Interpreter(graph, new Interpreter.Options().setNumThreads(4))) {
            Tensor input = model.getInputTensor(0), output = model.getOutputTensor(0);
            int[] inShape = input.shape(), outShape = output.shape();
            if (inShape.length != 4 || inShape[1] != TILE || inShape[2] != TILE || inShape[3] != 3
                    || outShape.length != 4 || outShape[1] != OUT || outShape[2] != OUT || outShape[3] != 3) {
                throw new IOException(Text.get(R.string.codec_upscale_incompatible));
            }
            boolean bytesIn = input.dataType() == DataType.UINT8, bytesOut = output.dataType() == DataType.UINT8;
            float outScale = bytesOut ? output.quantizationParams().getScale() : 1f;
            int outZero = bytesOut ? output.quantizationParams().getZeroPoint() : 0;
            ByteBuffer tileIn = ByteBuffer.allocateDirect(TILE * TILE * 3 * (bytesIn ? 1 : 4)).order(ByteOrder.nativeOrder());
            ByteBuffer tileOut = ByteBuffer.allocateDirect(OUT * OUT * 3 * (bytesOut ? 1 : 4)).order(ByteOrder.nativeOrder());
            for (int ty = 0; ty < ys.length; ty++) {
                for (int tx = 0; tx < xs.length; tx++) {
                    tileIn.clear();
                    for (int y = 0; y < TILE; y++) {
                        int sy = Math.min(height - 1, ys[ty] + y);
                        for (int x = 0; x < TILE; x++) {
                            int color = pixels[sy * width + Math.min(width - 1, xs[tx] + x)];
                            for (int shift = 16; shift >= 0; shift -= 8) {
                                int channel = color >>> shift & 255;
                                if (bytesIn) tileIn.put((byte) channel); else tileIn.putFloat(channel / 255f);
                            }
                        }
                    }
                    tileIn.rewind();
                    tileOut.clear();
                    model.run(tileIn, tileOut);
                    tileOut.rewind();
                    // The part of the output this tile owns: up to halfway into the overlap with its neighbours.
                    int x0 = own(xs, tx, true), x1 = own(xs, tx, false), y0 = own(ys, ty, true), y1 = own(ys, ty, false);
                    x1 = Math.min(x1, width);
                    y1 = Math.min(y1, height);
                    for (int y = y0 * SCALE; y < y1 * SCALE; y++) {
                        int ly = y - ys[ty] * SCALE;
                        for (int x = x0 * SCALE; x < x1 * SCALE; x++) {
                            int lx = x - xs[tx] * SCALE, at = (ly * OUT + lx) * 3;
                            int r, g, b;
                            if (bytesOut) {
                                r = level((((tileOut.get(at) & 255) - outZero) * outScale));
                                g = level((((tileOut.get(at + 1) & 255) - outZero) * outScale));
                                b = level((((tileOut.get(at + 2) & 255) - outZero) * outScale));
                            } else {
                                r = level(tileOut.getFloat(at * 4));
                                g = level(tileOut.getFloat(at * 4 + 4));
                                b = level(tileOut.getFloat(at * 4 + 8));
                            }
                            result[y * width * SCALE + x] = 0xff000000 | r << 16 | g << 8 | b;
                        }
                    }
                }
            }
        } catch (RuntimeException | LinkageError error) {
            throw new IOException(Text.get(R.string.codec_upscale_failed), error);
        }
        return Bitmap.createBitmap(result, width * SCALE, height * SCALE, Bitmap.Config.ARGB_8888);
    }

    /**
     * "IA fiel": the AI picture blended with a classic enlargement of the original. Where the two disagree a lot
     * (strokes the AI invented) the classic one weighs more: edges stay sharp, letters are invented less.
     */
    static Bitmap faithful(Bitmap ai, Bitmap original) {
        int w = ai.getWidth(), h = ai.getHeight();
        Bitmap classic = Bitmap.createScaledBitmap(original, w, h, true);
        int[] a = new int[w * h], c = new int[w * h];
        ai.getPixels(a, 0, w, 0, 0, w, h);
        classic.getPixels(c, 0, w, 0, 0, w, h);
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = c[i];
            int dr = (x >>> 16 & 255) - (y >>> 16 & 255), dg = (x >>> 8 & 255) - (y >>> 8 & 255), db = (x & 255) - (y & 255);
            float diff = (Math.abs(dr) + Math.abs(dg) + Math.abs(db)) / (3f * 255f);
            float weight = Math.max(0.35f, Math.min(0.75f, 0.75f - diff * 2.2f));
            int r = Math.round((y >>> 16 & 255) + dr * weight), g = Math.round((y >>> 8 & 255) + dg * weight), b = Math.round((y & 255) + db * weight);
            a[i] = 0xff000000 | r << 16 | g << 8 | b;
        }
        return Bitmap.createBitmap(a, w, h, Bitmap.Config.ARGB_8888);
    }

    private static int level(float value) {
        if (!Float.isFinite(value)) return 0;
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }

    /** Tile origins along one side: 0, then every TILE - OVERLAP, the last one flush with the edge. */
    static int[] starts(int length) {
        if (length <= TILE) return new int[]{0};
        int step = TILE - OVERLAP, count = (length - OVERLAP + step - 1) / step;
        int[] starts = new int[count];
        for (int i = 0; i < count; i++) starts[i] = Math.min(i * step, length - TILE);
        return starts;
    }

    /** First (or end) source pixel a tile writes: halfway into the overlap with its neighbour. */
    static int own(int[] starts, int index, boolean first) {
        if (first) return index == 0 ? 0 : (starts[index] + starts[index - 1] + TILE) / 2;
        return index == starts.length - 1 ? starts[index] + TILE : (starts[index + 1] + starts[index] + TILE) / 2;
    }
}
