// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import java.util.WeakHashMap;

/**
 * A row of the app. When every visible child is a button and the buttons do not fit side by side on a single line
 * each (a weighted button: within its equal share; the others: all together), the row stacks them one under the
 * other, each the full width, instead of breaking a label in two or pushing it over the button's border. Rows with
 * other content (text with an icon, fields) behave as a plain horizontal LinearLayout.
 */
final class FitRow extends LinearLayout {
    private boolean stacked;
    /** Width and weight each button had in the row, restored when there is room again (rotation, wider pane). */
    private final WeakHashMap<View, float[]> sideBySide = new WeakHashMap<>();

    FitRow(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int mode = MeasureSpec.getMode(widthSpec);
        int available = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int visible = 0;
        boolean buttons = true;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            visible++;
            if (!(child instanceof Button)) buttons = false;
        }
        if (buttons && visible > 1 && mode != MeasureSpec.UNSPECIFIED && available > 0) {
            if (!stacked) {
                for (int i = 0; i < getChildCount(); i++) {
                    LayoutParams lp = (LayoutParams) getChildAt(i).getLayoutParams();
                    sideBySide.put(getChildAt(i), new float[]{lp.width, lp.weight});
                }
            }
            int share = available / visible, total = 0;
            boolean stack = false;
            int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                LayoutParams lp = (LayoutParams) child.getLayoutParams();
                float[] original = sideBySide.get(child);
                child.measure(free, free);
                int need = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
                total += need;
                if (original != null && original[1] > 0 && need > share) stack = true;
            }
            if (total > available) stack = true;
            if (stack != stacked) {
                stacked = stack;
                setOrientation(stack ? VERTICAL : HORIZONTAL);
                for (int i = 0; i < getChildCount(); i++) {
                    View child = getChildAt(i);
                    LayoutParams lp = (LayoutParams) child.getLayoutParams();
                    float[] original = sideBySide.get(child);
                    if (stack) {
                        lp.width = LayoutParams.MATCH_PARENT;
                        lp.weight = 0;
                    } else if (original != null) {
                        lp.width = (int) original[0];
                        lp.weight = original[1];
                    }
                }
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
