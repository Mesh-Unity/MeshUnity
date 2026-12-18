// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

/**
 * Voice codecs. The first ones are offered by the recorder; Voicetastic (AMR-NB) and AudioDec clips are only
 * received: Voicetastic plays as it is, AudioDec (removed in 0.4.0-etapa7.60) shows as an old format.
 */
enum VoiceCodec {
    CODEC2("Codec2", R.string.codec_detail_codec2, 10, Codec2Clip.RATE, true),
    CODEC2_700("Codec2 700", R.string.codec_detail_codec2_700, 10, Codec2Clip.RATE, true),
    LYRA("Lyra v2", R.string.codec_detail_lyra, 10, LyraClip.RATE, true),
    MIMI("Mimi", R.string.codec_detail_mimi, 10, MimiClip.RATE, true),
    VOICETASTIC("Voicetastic", R.string.codec_detail_voicetastic, 10, 8000, false),
    AUDIODEC("AudioDec", R.string.codec_detail_audiodec, 10, AudioDecClip.RATE, false);

    final String title;
    /** Short description (rate, model), read in the screens' language by {@link #detail()}. */
    private final int detailId;
    final int maxSeconds, rate;
    final boolean sendable;

    VoiceCodec(String title, int detailId, int maxSeconds, int rate, boolean sendable) {
        this.title = title;
        this.detailId = detailId;
        this.maxSeconds = maxSeconds;
        this.rate = rate;
        this.sendable = sendable;
    }

    String detail() { return Text.get(detailId); }

    static final VoiceCodec[] SENDABLE = {CODEC2, CODEC2_700, LYRA, MIMI};

    /** A saved preference; a codec that no longer sends (Voicetastic, AudioDec) falls back to Codec2. */
    static VoiceCodec of(String name) {
        for (VoiceCodec codec : values()) if (codec.sendable && codec.name().equals(name)) return codec;
        return CODEC2;
    }

    /** Bytes per second on the mesh, used to estimate packets before sending. */
    int byteRate() {
        switch (this) {
            case LYRA: return LyraClip.byteRate();
            case MIMI: return MimiClip.byteRate();
            case CODEC2: return Codec2Clip.byteRate(Codec2Clip.MODE_1300);
            case CODEC2_700: return Codec2Clip.byteRate(Codec2Clip.MODE_700C);
            case AUDIODEC: return AudioDecClip.byteRate(8);
            default: return Voice.amrByteRate(Voice.BITRATES[0]);
        }
    }

    /** Longest clip that fits in one Voicetastic-framed transfer (255 fragments) on this link. */
    int linkLimit(int frameLimit) {
        switch (this) {
            case LYRA: return LyraClip.recordingLimit(maxSeconds, frameLimit);
            case MIMI: return MimiClip.recordingLimit(maxSeconds, frameLimit);
            case CODEC2: return Codec2Clip.recordingLimit(maxSeconds, frameLimit, Codec2Clip.MODE_1300);
            case CODEC2_700: return Codec2Clip.recordingLimit(maxSeconds, frameLimit, Codec2Clip.MODE_700C);
            default: return 0;
        }
    }
}