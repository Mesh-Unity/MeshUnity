// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Mimi (Kyutai, CC-BY-4.0) voice clip at 24 kHz and 1.1 kbps, experimental: 12.5 frames per second, each frame
 * 8 residual codebooks of 11 bits (1 semantic + 7 acoustic) packed most significant bit first in 11 bytes.
 */
final class MimiClip {
    static final int CODEC = 8, PROFILE = 8, RATE = 24000, HOP = 1920, CODEBOOKS = 8, BITS = 11;
    static final int FRAME_BYTES = CODEBOOKS * BITS / 8, HEADER = 12, MAX_SECONDS = 21;
    private static final int MAGIC = 0x4d554d49; // MUMI

    final int samples;
    final int[][] codes;

    private MimiClip(int samples, int[][] codes) {
        this.samples = samples;
        this.codes = codes;
    }

    /** Bytes per second on the mesh, rounded up (137.5). */
    static int byteRate() { return (FRAME_BYTES * RATE + HOP - 1) / HOP; }

    static int recordingLimit(int seconds, int frameLimit) {
        int budget = (frameLimit - Voice.HEADER) * 255 - (HEADER - Integer.BYTES);
        return Math.min(Math.min(seconds, MAX_SECONDS), budget / byteRate());
    }

    static boolean matches(byte[] bytes) {
        return bytes.length >= Integer.BYTES && ByteBuffer.wrap(bytes).getInt() == MAGIC;
    }

    /** Frames for a clip: a partial last frame is kept (the decoder output is cut to {@code samples}). */
    static int frameCount(int samples) { return (samples + HOP - 1) / HOP; }

    static byte[] encode(int samples, int[][] codes) throws IOException {
        if (samples < HOP || samples > RATE * MAX_SECONDS || codes.length != frameCount(samples)) {
            throw new IOException(Text.get(R.string.codec_clip_out_of_bounds, "Mimi"));
        }
        ByteBuffer clip = ByteBuffer.allocate(HEADER + codes.length * FRAME_BYTES);
        clip.putInt(MAGIC).putInt(samples).putInt(0);
        for (int[] frame : codes) clip.put(pack(frame));
        clip.putInt(HEADER - Integer.BYTES, checksum(clip.array()));
        return clip.array();
    }

    static MimiClip decode(byte[] bytes) throws IOException {
        if (!matches(bytes) || bytes.length < HEADER) throw new IOException(Text.get(R.string.codec_clip_incomplete, "Mimi"));
        ByteBuffer clip = ByteBuffer.wrap(bytes);
        clip.getInt();
        int samples = clip.getInt();
        if (samples < HOP || samples > RATE * MAX_SECONDS || bytes.length != HEADER + frameCount(samples) * FRAME_BYTES
                || clip.getInt() != checksum(bytes)) throw new IOException(Text.get(R.string.codec_clip_invalid, "Mimi"));
        int[][] codes = new int[frameCount(samples)][];
        byte[] frame = new byte[FRAME_BYTES];
        for (int i = 0; i < codes.length; i++) {
            clip.get(frame);
            codes[i] = unpack(frame);
        }
        return new MimiClip(samples, codes);
    }

    static byte[] pack(int[] codes) throws IOException {
        if (codes.length != CODEBOOKS) throw new IOException(Text.get(R.string.codec_clip_invalid, "Mimi"));
        byte[] frame = new byte[FRAME_BYTES];
        int bit = 0;
        for (int code : codes) {
            if (code < 0 || code >= 1 << BITS) throw new IOException(Text.get(R.string.codec_clip_invalid, "Mimi"));
            for (int b = BITS - 1; b >= 0; b--, bit++) {
                if ((code >>> b & 1) != 0) frame[bit / 8] |= (byte) (128 >>> (bit % 8));
            }
        }
        return frame;
    }

    static int[] unpack(byte[] frame) {
        int[] codes = new int[CODEBOOKS];
        int bit = 0;
        for (int i = 0; i < CODEBOOKS; i++) {
            int code = 0;
            for (int b = 0; b < BITS; b++, bit++) code = code << 1 | (frame[bit / 8] >>> (7 - bit % 8) & 1);
            codes[i] = code;
        }
        return codes;
    }

    static byte[] fromWire(byte[] body) {
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(MAGIC).put(body).array();
    }

    static byte[] toWire(byte[] audio) throws IOException {
        decode(audio);
        return Arrays.copyOfRange(audio, Integer.BYTES, audio.length);
    }

    private static int checksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, Integer.BYTES, HEADER - 2 * Integer.BYTES);
        crc.update(bytes, HEADER, bytes.length - HEADER);
        return (int) crc.getValue();
    }
}
