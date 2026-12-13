// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.media.AudioFormat;
import android.media.AudioRecord;

import java.io.IOException;
import java.util.Arrays;

/** Bounded mono PCM capture. Every codec encodes from this PCM, so the clip can be previewed and extended first. */
final class VoiceCapture {
    /** 48 kHz is the native rate of most phone microphones; 16 kHz is the fallback every device supports. */
    private static final int[] RATES = {48000, 44100, 16000};
    private final AudioRecord recorder;
    private final short[] samples;
    private final Thread reader;
    final int rate;
    private volatile boolean stopped;
    private volatile int count;
    private boolean failed, released;

    VoiceCapture(int source, int maxMillis) throws IOException {
        int channels = AudioFormat.CHANNEL_IN_MONO, encoding = AudioFormat.ENCODING_PCM_16BIT;
        int chosen = 0, buffer = 0;
        for (int candidate : RATES) {
            buffer = AudioRecord.getMinBufferSize(candidate, channels, encoding);
            if (buffer > 0) { chosen = candidate; break; }
        }
        if (chosen == 0) throw new IOException(Text.get(R.string.codec_mic_no_pcm));
        rate = chosen;
        samples = new short[(int) ((long) rate * Math.max(1, maxMillis) / 1000)];
        recorder = new AudioRecord(source, rate, channels, encoding, Math.max(buffer * 2, 8192));
        try {
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException(Text.get(R.string.conv_mic_unavailable));
            recorder.startRecording();
            if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException(Text.get(R.string.conv_mic_unavailable));
        } catch (RuntimeException | IOException error) {
            recorder.release();
            throw error;
        }
        reader = new Thread(this::capture, "voice-capture");
        reader.start();
    }

    private void capture() {
        try {
            while (!stopped && count < samples.length) {
                int read = recorder.read(samples, count, Math.min(samples.length - count, rate / 50), AudioRecord.READ_BLOCKING);
                if (read < 0) {
                    failed = !stopped;
                    return;
                }
                count += read;
            }
        } catch (RuntimeException error) {
            failed = !stopped;
        } finally {
            synchronized (this) {
                recorder.release();
                released = true;
            }
        }
    }

    long elapsedMillis() { return count * 1000L / rate; }

    /** True once the time limit is reached; the capture thread has stopped by itself. */
    boolean full() { return count >= samples.length; }

    synchronized void stop() {
        stopped = true;
        if (!released) {
            try { recorder.stop(); } catch (IllegalStateException ignored) { }
        }
    }

    short[] finish() throws IOException {
        stop();
        try {
            reader.join();
            if (failed) throw new IOException(Text.get(R.string.codec_mic_read_failed));
            return Arrays.copyOf(samples, count);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(Text.get(R.string.codec_recording_interrupted), e);
        }
    }
}
