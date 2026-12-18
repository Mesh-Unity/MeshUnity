// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

/**
 * Voice waveform as in messaging apps: rounded bars, the played part in the accent colour and a dot at the
 * position. Dragging or tapping seeks. Recorded drafts draw their real loudness; received clips, which are
 * compressed, draw a stable pattern taken from their bytes so the same message always looks the same.
 */
final class VoiceWave extends View {
    private static final int BARS = 36;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private float[] levels = new float[BARS];
    private float progress;
    private final int played, rest;
    private Consumer<Float> seek;
    private Object source;

    VoiceWave(Context context, int played, int rest) {
        super(context);
        this.played = played;
        this.rest = rest;
        setTag("horizontal");
        java.util.Arrays.fill(levels, 0.3f);
    }

    void onSeek(Consumer<Float> seek) { this.seek = seek; }

    void setProgress(float value) {
        float next = Math.max(0, Math.min(1, value));
        if (next == progress) return;
        progress = next;
        invalidate();
    }

    /** Loudness per bar from recorded PCM. */
    void setPcm(short[] pcm) {
        if (pcm == source) return;
        source = pcm;
        float[] next = new float[BARS];
        if (pcm != null && pcm.length > 0) {
            int step = Math.max(1, pcm.length / BARS);
            float peak = 1;
            for (int i = 0; i < BARS; i++) {
                long sum = 0;
                int from = i * step, to = Math.min(pcm.length, from + step);
                for (int j = from; j < to; j++) sum += Math.abs(pcm[j]);
                next[i] = to > from ? sum / (float) (to - from) : 0;
                peak = Math.max(peak, next[i]);
            }
            for (int i = 0; i < BARS; i++) next[i] = 0.12f + 0.88f * (float) Math.sqrt(next[i] / peak);
        }
        levels = next;
        invalidate();
    }

    /** A stable pattern from a compressed clip (its bytes carry no plain loudness). */
    void setBytes(byte[] audio) {
        float[] next = new float[BARS];
        if (audio != null && audio.length > 0) {
            int step = Math.max(1, audio.length / BARS);
            float low = Float.MAX_VALUE, high = 0;
            for (int i = 0; i < BARS; i++) {
                int from = Math.min(audio.length - 1, i * step), to = Math.min(audio.length, from + step);
                int mixed = 0;
                for (int j = from; j < to; j++) mixed = mixed * 31 + audio[j];
                next[i] = (mixed & 0xFFFF) / 65535f;
                if (i > 0) next[i] = (next[i] + next[i - 1]) / 2;
                low = Math.min(low, next[i]);
                high = Math.max(high, next[i]);
            }
            float span = Math.max(0.01f, high - low);
            for (int i = 0; i < BARS; i++) next[i] = 0.18f + 0.82f * (next[i] - low) / span;
        }
        levels = next;
        invalidate();
    }

    /** Length of an encoded voice clip in milliseconds, from its header (AMR: from its frames). */
    static long millis(byte[] audio) {
        if (audio == null) return 0;
        if (AudioDecClip.matches(audio) && audio.length >= AudioDecClip.HEADER) {
            return ByteBuffer.wrap(audio, 12, 4).getInt() * 1000L / AudioDecClip.RATE;
        }
        if (Codec2Clip.matches(audio) && audio.length >= Codec2Clip.HEADER) {
            return ByteBuffer.wrap(audio, 4, 4).getInt() * 1000L / Codec2Clip.RATE;
        }
        if (MimiClip.matches(audio) && audio.length >= MimiClip.HEADER) {
            return ByteBuffer.wrap(audio, 4, 4).getInt() * 1000L / MimiClip.RATE;
        }
        if (LyraClip.matches(audio) && audio.length >= LyraClip.HEADER) {
            return ByteBuffer.wrap(audio, 4, 4).getInt() * 1000L / LyraClip.RATE;
        }
        return Voice.amrMillis(audio);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        float density = getResources().getDisplayMetrics().density;
        int width = resolveSize((int) (BARS * 5 * density), widthSpec);
        int height = resolveSize((int) (34 * density), heightSpec);
        setMeasuredDimension(width, height);
    }

    @Override protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float radius = 3 * density;
        float left = radius, right = getWidth() - radius;
        float slot = (right - left) / BARS, width = Math.max(1.5f * density, slot * 0.55f);
        float middle = getHeight() / 2f, room = getHeight() / 2f - radius - density;
        float done = left + (right - left) * progress;
        for (int i = 0; i < BARS; i++) {
            float x = left + slot * i + (slot - width) / 2;
            float half = Math.max(width / 2, room * levels[i]);
            paint.setColor(x + width / 2 <= done ? played : rest);
            bar.set(x, middle - half, x + width, middle + half);
            canvas.drawRoundRect(bar, width / 2, width / 2, paint);
        }
        paint.setColor(played);
        canvas.drawCircle(Math.max(left, Math.min(right, done)), middle, radius, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (seek == null) return false;
        float value = (event.getX() - getPaddingLeft()) / Math.max(1, getWidth());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                setProgress(value);
                return true;
            case MotionEvent.ACTION_MOVE:
                setProgress(value);
                return true;
            case MotionEvent.ACTION_UP:
                setProgress(value);
                seek.accept(progress);
                return true;
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return false;
        }
    }
}
