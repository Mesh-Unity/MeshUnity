// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/** 16-bit mono PCM helpers shared by the voice codecs. Pure Java so the JVM tests cover them. */
final class Pcm {
    private Pcm() { }

    /** Windowed-sinc resampler with an anti-aliasing cutoff at the lower Nyquist frequency. */
    static short[] resample(short[] input, int from, int to) {
        if (from == to || input.length == 0) return input.clone();
        int length = (int) ((long) input.length * to / from);
        short[] output = new short[length];
        double ratio = (double) from / to;
        double cutoff = Math.min(1.0, (double) to / from) * 0.92;
        int half = (int) Math.ceil(8 / cutoff);
        for (int n = 0; n < length; n++) {
            double center = n * ratio;
            int first = (int) Math.floor(center) - half + 1;
            double sum = 0, weight = 0;
            for (int k = first; k < first + 2 * half; k++) {
                double x = center - k;
                double w = cutoff * sinc(cutoff * x) * blackman(x / half);
                weight += w;
                if (k >= 0 && k < input.length) sum += input[k] * w;
            }
            output[n] = clip(weight == 0 ? 0 : sum / weight);
        }
        return output;
    }

    private static double sinc(double x) { return x == 0 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x); }

    private static double blackman(double x) {
        if (Math.abs(x) >= 1) return 0;
        double t = (x + 1) / 2;
        return 0.42 - 0.5 * Math.cos(2 * Math.PI * t) + 0.08 * Math.cos(4 * Math.PI * t);
    }

    static short clip(double value) { return (short) Math.max(-32768, Math.min(32767, Math.round(value))); }

    /**
     * Removes leading and trailing silence and shortens long pauses to {@code keepPauseMs}. Fewer bytes mean
     * fewer LoRa packets: the clip arrives sooner and the radio spends less time transmitting.
     */
    static short[] compactSilence(short[] pcm, int rate, int keepPauseMs) {
        int window = rate / 50; // 20 ms
        int windows = pcm.length / window;
        if (windows < 3) return pcm.clone();
        double[] level = new double[windows];
        double loudest = 0;
        for (int w = 0; w < windows; w++) {
            double sum = 0;
            for (int i = w * window; i < (w + 1) * window; i++) sum += (double) pcm[i] * pcm[i];
            level[w] = Math.sqrt(sum / window);
            loudest = Math.max(loudest, level[w]);
        }
        double[] sorted = level.clone();
        Arrays.sort(sorted);
        double floor = sorted[windows / 10];
        // Speech is well above the noise floor; never treat quiet speech as silence.
        double threshold = Math.max(floor * 3, Math.max(180, loudest * 0.06));
        boolean[] voiced = new boolean[windows];
        for (int w = 0; w < windows; w++) voiced[w] = level[w] >= threshold;
        // Hangover: keep 100 ms around speech so word edges are not clipped.
        boolean[] keep = new boolean[windows];
        for (int w = 0; w < windows; w++) if (voiced[w]) for (int d = -5; d <= 5; d++) {
            int at = w + d;
            if (at >= 0 && at < windows) keep[at] = true;
        }
        int maxPause = Math.max(1, keepPauseMs / 20);
        short[] out = new short[pcm.length];
        int count = 0, pause = 0, speechEnd = 0;
        boolean started = false;
        for (int w = 0; w < windows; w++) {
            if (keep[w]) { started = true; pause = 0; }
            else if (!started || ++pause > maxPause) continue;
            System.arraycopy(pcm, w * window, out, count, window);
            count += window;
            if (keep[w]) speechEnd = count;
        }
        // No speech found: send the clip as recorded rather than nothing.
        return speechEnd == 0 ? pcm.clone() : Arrays.copyOf(out, speechEnd);
    }

    /** Raises quiet recordings so the peak sits near -3 dBFS; limits gain to avoid amplifying noise. */
    static short[] normalize(short[] pcm) {
        int peak = 1;
        for (short s : pcm) peak = Math.max(peak, Math.abs((int) s));
        double gain = Math.min(6.0, 23000.0 / peak);
        if (gain <= 1.05) return pcm.clone();
        short[] out = new short[pcm.length];
        for (int i = 0; i < pcm.length; i++) out[i] = clip(pcm[i] * gain);
        return out;
    }

    static byte[] littleEndian(short[] pcm) {
        ByteBuffer bytes = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        bytes.asShortBuffer().put(pcm);
        return bytes.array();
    }

    static byte[] wav(short[] pcm, int rate) {
        int size = pcm.length * Short.BYTES;
        ByteBuffer wav = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN);
        wav.put(Wire.utf("RIFF")).putInt(36 + size).put(Wire.utf("WAVEfmt ")).putInt(16)
                .putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * Short.BYTES)
                .putShort((short) Short.BYTES).putShort((short) 16).put(Wire.utf("data")).putInt(size);
        wav.asShortBuffer().put(pcm);
        return wav.array();
    }

    static String clock(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        return String.format(java.util.Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
