// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.AbsSeekBar;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

/**
 * Settings page that goes back when dragged from left to right: the page follows the finger and leaves when
 * released past a third of the width (or flung). A drag that starts on a horizontal control (seek bar,
 * horizontal list, timeline) is left to that control.
 */
final class SwipeBackLayout extends LinearLayout {
    private final Runnable back;
    private final int slop;
    private float downX, downY, lastX;
    private long lastTime;
    private float speed;
    private boolean dragging, blocked;

    SwipeBackLayout(Context context, Runnable back) {
        super(context);
        setOrientation(VERTICAL);
        this.back = back;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = event.getX();
                downY = event.getY();
                lastTime = event.getEventTime();
                speed = 0;
                dragging = false;
                blocked = horizontalControl(this, (int) event.getRawX(), (int) event.getRawY());
                return false;
            case MotionEvent.ACTION_MOVE:
                if (blocked || dragging) return dragging;
                float dx = event.getX() - downX, dy = event.getY() - downY;
                if (dx > slop * 2 && dx > Math.abs(dy) * 2) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        // A touch no child took (empty area): kept so the drag can still start here.
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            onInterceptTouchEvent(event);
            return !blocked;
        }
        if (!dragging && event.getActionMasked() == MotionEvent.ACTION_MOVE && !blocked) {
            float dx = event.getX() - downX, dy = event.getY() - downY;
            if (dx > slop * 2 && dx > Math.abs(dy) * 2) {
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        }
        if (!dragging) return !blocked;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                long dt = Math.max(1, event.getEventTime() - lastTime);
                speed = (event.getX() - lastX) / dt;
                lastX = event.getX();
                lastTime = event.getEventTime();
                setTranslationX(Math.max(0, event.getX() - downX));
                return true;
            }
            case MotionEvent.ACTION_UP: {
                dragging = false;
                float moved = getTranslationX();
                if (moved > getWidth() / 3f || speed > 1.2f && moved > slop * 3) {
                    animate().translationX(getWidth()).setDuration(160).withEndAction(back).start();
                } else animate().translationX(0).setDuration(160).start();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                animate().translationX(0).setDuration(160).start();
                return true;
            default:
                return true;
        }
    }

    /** True when the point is over a control that moves sideways itself. */
    static boolean horizontalControl(View view, int x, int y) {
        if (view.getVisibility() != VISIBLE) return false;
        Rect bounds = new Rect();
        if (!view.getGlobalVisibleRect(bounds) || !bounds.contains(x, y)) return false;
        if (view instanceof AbsSeekBar || view instanceof HorizontalScrollView || "horizontal".equals(view.getTag())) return true;
        if (view.canScrollHorizontally(-1) || view.canScrollHorizontally(1)) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) if (horizontalControl(group.getChildAt(i), x, y)) return true;
        }
        return false;
    }
}
