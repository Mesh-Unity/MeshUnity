// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Codec 2 voice clip at 8 kHz, 40 ms frames: mode 1300 (52 bits, 7 bytes a frame, 175 B/s) or 700C (28 bits,
 * 4 bytes a frame, 100 B/s). Made for HF radio voice; runs on the phone with no model to install.
 * Stored as MAGIC, samples, CRC, mode, frames; on the air the magic is left out and the mode goes in the
 * Voicetastic header's bitrate field.
 */
final class Codec2Clip {
    static final int CODEC = 6, RATE = 8000, HOP = 320, HEADER = 13, MAX_SECONDS = 21;
    static final int MODE_1300 = 4, MODE_700C = 8;
    private static final int MAGIC = 0x4d554332; // MUC2

    final int mode, samples;
    final byte[] bits;

    private Codec2Clip(int mode, int samples, byte[] bits) {
        this.mode = mode;
        this.samples = samples;
        this.bits = bits;
    }

    static boolean known(int mode) { return mode == MODE_1300 || mode == MODE_700C; }

    static int frameBytes(int mode) { return mode == MODE_700C ? 4 : 7; }

    static int byteRate(int mode) { return frameBytes(mode) * (RATE / HOP); }

    static int recordingLimit(int seconds, int frameLimit, int mode) {
        int budget = (frameLimit - Voice.HEADER) * 255 - (HEADER - Integer.BYTES);
        return Math.min(Math.min(seconds, MAX_SECONDS), budget / byteRate(mode));
    }

    static boolean matches(byte[] bytes) {
        return bytes.length >= Integer.BYTES && ByteBuffer.wrap(bytes).getInt() == MAGIC;
    }

    static int frames(int samples) { return samples / HOP; }

    static byte[] encode(int mode, int samples, byte[] bits) throws IOException {
        if (!known(mode) || samples < HOP || samples > RATE * MAX_SECONDS || samples % HOP != 0
                || bits.length != frames(samples) * frameBytes(mode)) throw new IOException(Text.get(R.string.codec_clip_out_of_bounds, "Codec2"));
        ByteBuffer clip = ByteBuffer.allocate(HEADER + bits.length);
        clip.putInt(MAGIC).putInt(samples).putInt(0).put((byte) mode).put(bits);
        clip.putInt(8, checksum(clip.array()));
        return clip.array();
    }

    static Codec2Clip decode(byte[] bytes) throws IOException {
        if (!matches(bytes) || bytes.length < HEADER) throw new IOException(Text.get(R.string.codec_clip_incomplete, "Codec2"));
        ByteBuffer clip = ByteBuffer.wrap(bytes);
        clip.getInt();
        int samples = clip.getInt(), crc = clip.getInt(), mode = clip.get() & 255;
        if (!known(mode) || samples < HOP || samples > RATE * MAX_SECONDS || samples % HOP != 0
                || bytes.length != HEADER + frames(samples) * frameBytes(mode) || crc != checksum(bytes)) {
            throw new IOException(Text.get(R.string.codec_clip_invalid, "Codec2"));
        }
        return new Codec2Clip(mode, samples, Arrays.copyOfRange(bytes, HEADER, bytes.length));
    }

    static int profileOf(byte[] audio) { return audio.length > 12 ? audio[12] & 255 : MODE_1300; }

    static byte[] fromWire(byte[] body) {
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(MAGIC).put(body).array();
    }

    static byte[] toWire(byte[] audio) throws IOException {
        decode(audio);
        return Arrays.copyOfRange(audio, Integer.BYTES, audio.length);
    }

    private static int checksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, Integer.BYTES, Integer.BYTES);
        crc.update(bytes, 12, bytes.length - 12);
        return (int) crc.getValue();
    }
}