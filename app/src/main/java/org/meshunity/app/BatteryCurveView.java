// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/**
 * Battery charge curve drawn like an audio equalizer: one bar for each 5 % (0 to 100 %), the voltage of that
 * percent as a point on its bar, and the wave joining the points. A tap picks a bar; sliding moves its point in
 * steps of 10 mV; each point stays above the previous one and below the next, so the curve always rises.
 */
final class BatteryCurveView extends View {
    interface Listener { void changed(); }

    private final int[] mv = new int[PowerPolicy.BatteryProfile.POINTS];
    private int lowMv = 2500, highMv = 4400, selected = 10;
    private final int accent, panel, dim, line;
    private Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;
    private float downY;
    private boolean dragging;

    BatteryCurveView(Context context, int accent, int panel, int dim, int line) {
        super(context);
        this.accent = accent; this.panel = panel; this.dim = dim; this.line = line;
        density = context.getResources().getDisplayMetrics().density;
        setContentDescription(context.getString(R.string.energy_curve_cd));
    }

    void setListener(Listener listener) { this.listener = listener; }

    /** Points in millivolts and the voltage span the chart shows (the chemistry's allowed range). */
    void set(int[] values, int lowMv, int highMv) {
        System.arraycopy(values, 0, mv, 0, mv.length);
        this.lowMv = lowMv;
        this.highMv = highMv;
        invalidate();
    }

    int[] points() { return mv.clone(); }
    int selected() { return selected; }

    /** Moves the selected point by {@code steps} of 10 mV. */
    void nudge(int steps) { move(selected, mv[selected] + steps * PowerPolicy.BatteryProfile.STEP_MV); }

    private void move(int index, int value) {
        int step = PowerPolicy.BatteryProfile.STEP_MV;
        int low = index == 0 ? lowMv : mv[index - 1] + step;
        int high = index == mv.length - 1 ? highMv : mv[index + 1] - step;
        value = Math.round(value / (float) step) * step;
        value = Math.max(low, Math.min(high, value));
        if (value == mv[index]) { invalidate(); return; }
        mv[index] = value;
        invalidate();
        if (listener != null) listener.changed();
    }

    private float dp(float value) { return value * density; }
    private float left() { return dp(36); }
    private float right() { return getWidth() - dp(10); }
    private float top() { return dp(10); }
    private float bottom() { return getHeight() - dp(22); }
    private float x(int i) { return left() + i * (right() - left()) / (mv.length - 1); }
    private float y(int value) { return bottom() - (value - lowMv) / (float) (highMv - lowMv) * (bottom() - top()); }
    private int value(float y) { return Math.round(lowMv + (bottom() - y) / (bottom() - top()) * (highMv - lowMv)); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, Math.round(dp(240)));
    }

    @Override protected void onDraw(Canvas canvas) {
        paint.setTextSize(dp(11));
        paint.setStyle(Paint.Style.FILL);
        // Voltage grid: about five lines on round values.
        int span = highMv - lowMv, gridStep = span > 3000 ? 1000 : span > 1200 ? 500 : 200;
        for (int v = (lowMv + gridStep - 1) / gridStep * gridStep; v <= highMv; v += gridStep) {
            float gy = y(v);
            paint.setColor(line);
            paint.setStrokeWidth(dp(1));
            canvas.drawLine(left() - dp(4), gy, right(), gy, paint);
            paint.setColor(dim);
            canvas.drawText(String.format(Locale.getDefault(), "%.1f", v / 1000f), 0, gy + dp(4), paint);
        }
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < mv.length - 1; i += 4) canvas.drawText(i * 5 + "%", x(i), getHeight() - dp(4), paint);
        // 100 % ends at the right edge instead of centred on its bar, so it is not cut.
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("100%", getWidth(), getHeight() - dp(4), paint);
        paint.setTextAlign(Paint.Align.LEFT);
        // Bars.
        for (int i = 0; i < mv.length; i++) {
            paint.setColor(i == selected ? accent : line);
            paint.setStrokeWidth(dp(i == selected ? 2 : 1));
            canvas.drawLine(x(i), top(), x(i), bottom(), paint);
        }
        // Wave and the area under it.
        path.reset();
        for (int i = 0; i < mv.length; i++) { if (i == 0) path.moveTo(x(i), y(mv[i])); else path.lineTo(x(i), y(mv[i])); }
        Path area = new Path(path);
        area.lineTo(x(mv.length - 1), bottom());
        area.lineTo(x(0), bottom());
        area.close();
        paint.setColor((accent & 0x00ffffff) | 0x26000000);
        canvas.drawPath(area, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(accent);
        paint.setStrokeWidth(dp(2.5f));
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(path, paint);
        // Points: the selected one filled and larger.
        for (int i = 0; i < mv.length; i++) {
            boolean on = i == selected;
            float radius = dp(on ? 7 : 4.5f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? accent : panel);
            canvas.drawCircle(x(i), y(mv[i]), radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(accent);
            canvas.drawCircle(x(i), y(mv[i]), radius, paint);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                selected = Math.max(0, Math.min(mv.length - 1, Math.round((event.getX() - left()) / ((right() - left()) / (mv.length - 1)))));
                downY = event.getY();
                dragging = false;
                invalidate();
                if (listener != null) listener.changed();
                return true;
            case MotionEvent.ACTION_MOVE:
                // A tap only picks the bar; the point moves once the finger slides.
                if (!dragging && Math.abs(event.getY() - downY) < dp(6)) return true;
                dragging = true;
                move(selected, value(event.getY()));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                getParent().requestDisallowInterceptTouchEvent(false);
                performClick();
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override public boolean performClick() { return super.performClick(); }
}
