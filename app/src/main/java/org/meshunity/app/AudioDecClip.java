// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Mesh Unity's 24 kHz LibriTTS voice clip. Profile 1 carries 4 quantizer stages (3.2 kbps, package v1);
 * profile 2 carries all 8 stages (6.4 kbps, package v2). Each stage index has 10 bits.
 */
final class AudioDecClip {
    static final int CODEC = 4, RATE = 24000, HOP = 300;
    static final int PROFILE_4 = 1, PROFILE_8 = 2;
    static final int MODEL_ID = 8, HEADER = 20, MAX_SECONDS = 21;
    private static final int MAGIC_4 = 0x4d554144; // MUAD
    private static final int MAGIC_8 = 0x4d554138; // MUA8

    final byte[] model;
    final int samples, stages;
    final long[][] codes;

    private AudioDecClip(byte[] model, int samples, int stages, long[][] codes) {
        this.model = model;
        this.samples = samples;
        this.stages = stages;
        this.codes = codes;
    }

    static int stages(int profile) { return profile == PROFILE_8 ? 8 : 4; }
    static int profile(int stages) { return stages == 8 ? PROFILE_8 : PROFILE_4; }
    static int frameBytes(int stages) { return stages * 10 / 8; }

    /** Bytes per second sent over the mesh. */
    static int byteRate(int stages) { return frameBytes(stages) * (RATE / HOP); }

    static int recordingLimit(int seconds, int frameLimit, int stages) {
        int budget = (frameLimit - Voice.HEADER) * 255 - (HEADER - Integer.BYTES);
        return Math.min(Math.min(seconds, MAX_SECONDS), budget / byteRate(stages));
    }

    static boolean matches(byte[] bytes) {
        if (bytes.length < Integer.BYTES) return false;
        int magic = ByteBuffer.wrap(bytes).getInt();
        return magic == MAGIC_4 || magic == MAGIC_8;
    }

    static int frames(int samples) { return (samples + HOP - 1) / HOP; }

    static byte[] encode(byte[] model, int samples, long[][] codes) throws IOException {
        int stages = codes.length == 0 ? 0 : codes[0].length;
        if (model.length != MODEL_ID || samples < HOP || samples > RATE * MAX_SECONDS || codes.length != frames(samples)
                || (stages != 4 && stages != 8)) {
            throw new IOException(Text.get(R.string.codec_clip_out_of_bounds, "AudioDec"));
        }
        int frameBytes = frameBytes(stages);
        ByteBuffer clip = ByteBuffer.allocate(HEADER + codes.length * frameBytes);
        clip.putInt(stages == 8 ? MAGIC_8 : MAGIC_4).put(model).putInt(samples).putInt(0);
        byte[] packed = new byte[frameBytes];
        for (long[] frame : codes) {
            if (frame.length != stages) throw new IOException(Text.get(R.string.codec_audiodec_bad_profile));
            Arrays.fill(packed, (byte) 0);
            for (int stage = 0; stage < stages; stage++) {
                long code = frame[stage];
                if (code < 0 || code >= 1024) throw new IOException(Text.get(R.string.codec_audiodec_bad_index));
                for (int bit = 0; bit < 10; bit++) {
                    if ((code & (512 >> bit)) != 0) {
                        int at = stage * 10 + bit;
                        packed[at / 8] |= (byte) (128 >>> (at % 8));
                    }
                }
            }
            clip.put(packed);
        }
        clip.putInt(HEADER - Integer.BYTES, checksum(clip.array()));
        return clip.array();
    }

    static AudioDecClip decode(byte[] bytes) throws IOException {
        if (!matches(bytes) || bytes.length < HEADER) throw new IOException(Text.get(R.string.codec_clip_incomplete, "AudioDec"));
        ByteBuffer clip = ByteBuffer.wrap(bytes);
        int stages = clip.getInt() == MAGIC_8 ? 8 : 4;
        int frameBytes = frameBytes(stages);
        byte[] model = new byte[MODEL_ID];
        clip.get(model);
        int samples = clip.getInt();
        if (samples < HOP || samples > RATE * MAX_SECONDS || bytes.length != HEADER + frames(samples) * frameBytes
                || clip.getInt() != checksum(bytes)) throw new IOException(Text.get(R.string.codec_clip_invalid, "AudioDec"));
        long[][] codes = new long[frames(samples)][stages];
        byte[] packed = new byte[frameBytes];
        for (long[] frame : codes) {
            clip.get(packed);
            for (int stage = 0; stage < stages; stage++) {
                long code = 0;
                for (int bit = 0; bit < 10; bit++) {
                    int at = stage * 10 + bit;
                    code = (code << 1) | ((packed[at / 8] >>> (7 - at % 8)) & 1);
                }
                frame[stage] = code;
            }
        }
        return new AudioDecClip(model, samples, stages, codes);
    }

    static byte[] fromWire(byte[] body, int profile) {
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(profile == PROFILE_8 ? MAGIC_8 : MAGIC_4).put(body).array();
    }

    static byte[] toWire(byte[] audio) throws IOException {
        decode(audio);
        return Arrays.copyOfRange(audio, Integer.BYTES, audio.length);
    }

    static int profileOf(byte[] audio) throws IOException { return profile(decode(audio).stages); }

    private static int checksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, Integer.BYTES, HEADER - 2 * Integer.BYTES);
        crc.update(bytes, HEADER, bytes.length - HEADER);
        return (int) crc.getValue();
    }
}
