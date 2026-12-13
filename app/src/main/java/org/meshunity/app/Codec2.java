// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.util.Arrays;

/** Codec 2 (LGPL-2.1, compiled from source in src/main/jni) through JNI. */
final class Codec2 {
    private static Boolean loaded;

    static synchronized boolean available() {
        if (loaded == null) {
            try {
                System.loadLibrary("meshunity-codec2");
                loaded = frameBytes(Codec2Clip.MODE_1300) == Codec2Clip.frameBytes(Codec2Clip.MODE_1300)
                        && frameBytes(Codec2Clip.MODE_700C) == Codec2Clip.frameBytes(Codec2Clip.MODE_700C)
                        && frameSamples(Codec2Clip.MODE_1300) == Codec2Clip.HOP && frameSamples(Codec2Clip.MODE_700C) == Codec2Clip.HOP;
            } catch (UnsatisfiedLinkError missing) {
                loaded = false;
            }
        }
        return loaded;
    }

    /** 8 kHz speech to a clip; the last partial frame is padded with silence. */
    static byte[] encodeClip(int mode, short[] pcm) throws IOException {
        if (!available()) throw new IOException(Text.get(R.string.conv_codec2_unavailable));
        int frames = Math.max(1, (pcm.length + Codec2Clip.HOP - 1) / Codec2Clip.HOP);
        short[] padded = Arrays.copyOf(pcm, frames * Codec2Clip.HOP);
        byte[] bits = encode(mode, padded);
        if (bits == null) throw new IOException(Text.get(R.string.codec_codec2_encode_failed));
        return Codec2Clip.encode(mode, padded.length, bits);
    }

    static short[] decodeClip(byte[] audio) throws IOException {
        Codec2Clip clip = Codec2Clip.decode(audio);
        if (!available()) throw new IOException(Text.get(R.string.conv_codec2_unavailable));
        short[] pcm = decode(clip.mode, clip.bits);
        if (pcm == null) throw new IOException(Text.get(R.string.codec_codec2_decode_failed));
        return Arrays.copyOf(pcm, clip.samples);
    }

    private static native byte[] encode(int mode, short[] pcm);
    private static native short[] decode(int mode, byte[] bits);
    private static native int frameBytes(int mode);
    private static native int frameSamples(int mode);

    private Codec2() { }
}