// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;

final class VoiceAudio {
    /** Silence handling chosen in Ajustes: keep everything, cut only the ends, or also shorten long pauses. */
    static final int SILENCE_KEEP = 0, SILENCE_EDGES = 1, SILENCE_PAUSES = 2;

    /**
     * Encodes a recorded clip for the mesh. By default leading and trailing silence is removed and long pauses are
     * shortened to 0.3 s: the clip needs fewer LoRa packets, so it arrives sooner and the radio transmits less.
     */
    static byte[] encode(VoiceCodec codec, short[] pcm, int rate, LyraModel lyra, MimiModel mimi, int silence) throws IOException {
        short[] audio = Pcm.resample(pcm, rate, codec.rate);
        if (silence == SILENCE_EDGES) audio = Pcm.compactSilence(audio, codec.rate, Integer.MAX_VALUE / 2);
        else if (silence != SILENCE_KEEP) audio = Pcm.compactSilence(audio, codec.rate, 300);
        short[] speech = Pcm.normalize(audio);
        switch (codec) {
            case LYRA: return lyra.encode(speech);
            case MIMI: return mimi.encode(speech);
            case CODEC2: return Codec2.encodeClip(Codec2Clip.MODE_1300, speech);
            case CODEC2_700: return Codec2.encodeClip(Codec2Clip.MODE_700C, speech);
            default: throw new IOException(Text.get(R.string.codec_no_longer_sends, codec.title));
        }
    }

    private VoiceAudio() { }
}