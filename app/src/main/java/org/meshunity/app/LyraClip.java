// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Lyra v2 voice clip at 16 kHz and 3.2 kbps: 50 frames per second, 64 bits per frame
 * (16 residual quantizers of 4 bits, the first one in the most significant bits, as in Lyra's own bitstream).
 */
final class LyraClip {
    static final int CODEC = 5, PROFILE = 1, RATE = 16000, HOP = 320, BITS = 64, FRAME_BYTES = BITS / 8;
    static final int HEADER = 12, MAX_SECONDS = 21;
    private static final int MAGIC = 0x4d554c59; // MULY

    final int samples;
    final byte[][] frames;

    private LyraClip(int samples, byte[][] frames) {
        this.samples = samples;
        this.frames = frames;
    }

    static int byteRate() { return FRAME_BYTES * (RATE / HOP); }

    static int recordingLimit(int seconds, int frameLimit) {
        int budget = (frameLimit - Voice.HEADER) * 255 - (HEADER - Integer.BYTES);
        return Math.min(Math.min(seconds, MAX_SECONDS), budget / byteRate());
    }

    static boolean matches(byte[] bytes) {
        return bytes.length >= Integer.BYTES && ByteBuffer.wrap(bytes).getInt() == MAGIC;
    }

    static int frameCount(int samples) { return samples / HOP; }

    static byte[] encode(int samples, byte[][] frames) throws IOException {
        if (samples < HOP || samples > RATE * MAX_SECONDS || frames.length != frameCount(samples)) {
            throw new IOException(Text.get(R.string.codec_clip_out_of_bounds, "Lyra"));
        }
        ByteBuffer clip = ByteBuffer.allocate(HEADER + frames.length * FRAME_BYTES);
        clip.putInt(MAGIC).putInt(samples).putInt(0);
        for (byte[] frame : frames) {
            if (frame.length != FRAME_BYTES) throw new IOException(Text.get(R.string.codec_lyra_bad_frame));
            clip.put(frame);
        }
        clip.putInt(HEADER - Integer.BYTES, checksum(clip.array()));
        return clip.array();
    }

    static LyraClip decode(byte[] bytes) throws IOException {
        if (!matches(bytes) || bytes.length < HEADER) throw new IOException(Text.get(R.string.codec_clip_incomplete, "Lyra"));
        ByteBuffer clip = ByteBuffer.wrap(bytes);
        clip.getInt();
        int samples = clip.getInt();
        if (samples < HOP || samples > RATE * MAX_SECONDS || bytes.length != HEADER + frameCount(samples) * FRAME_BYTES
                || clip.getInt() != checksum(bytes)) throw new IOException(Text.get(R.string.codec_clip_invalid, "Lyra"));
        byte[][] frames = new byte[frameCount(samples)][FRAME_BYTES];
        for (byte[] frame : frames) clip.get(frame);
        return new LyraClip(samples, frames);
    }

    /** Packs quantizer indices (4 bits each, first index in the most significant bits). */
    static byte[] pack(int[] indices) {
        byte[] frame = new byte[FRAME_BYTES];
        for (int i = 0; i < indices.length && i < BITS / 4; i++) {
            frame[i / 2] |= (byte) ((indices[i] & 15) << (i % 2 == 0 ? 4 : 0));
        }
        return frame;
    }

    static int[] unpack(byte[] frame) {
        int[] indices = new int[BITS / 4];
        for (int i = 0; i < indices.length; i++) indices[i] = (frame[i / 2] >>> (i % 2 == 0 ? 4 : 0)) & 15;
        return indices;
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
