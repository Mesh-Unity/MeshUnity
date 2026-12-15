// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The app's dialogs, all in one look: a rounded panel with a thin light-blue border, the title with a ✕ to close,
 * every option of a list in its own rounded box (a chosen one outlined in the accent with a ✓) and the buttons at
 * the bottom as boxes too, the main one filled.
 *
 * Android also gives a long message the dialog's height first and squeezes the buttons into a small scrolling
 * strip: with a large system font on a small phone, stacked buttons were cut or hidden. Here, when the buttons do not
 * fit whole, the message (which scrolls on its own) gives up the height they need.
 */
final class FitDialog extends AlertDialog.Builder {
    private static final int PLAIN = 1, SINGLE = 2, MULTI = 3;
    private final Context context;
    private CharSequence title;
    private View titleView, custom;
    private CharSequence[] items;
    private int mode, checked = -1;
    private boolean[] checks;
    private DialogInterface.OnClickListener onItem;
    private DialogInterface.OnMultiChoiceClickListener onCheck;
    private boolean cancelable = true;
    private int[] icons, tints;

    FitDialog(Context context) {
        super(context);
        this.context = context;
    }

    /** Colours of the screen behind: panel, raised, text, dim, accent, text on accent, and 1 for the light theme. */
    interface Palette { int[] dialogColors(); }

    @Override public FitDialog setTitle(CharSequence text) { title = text; return this; }
    @Override public FitDialog setTitle(int text) { title = context.getText(text); return this; }
    @Override public FitDialog setCustomTitle(View view) { titleView = view; return this; }
    @Override public FitDialog setView(View view) { custom = view; return this; }
    @Override public FitDialog setCancelable(boolean value) { cancelable = value; super.setCancelable(value); return this; }

    @Override public FitDialog setItems(CharSequence[] list, DialogInterface.OnClickListener listener) {
        items = list; mode = PLAIN; onItem = listener; return this;
    }

    @Override public FitDialog setItems(int list, DialogInterface.OnClickListener listener) {
        return setItems(context.getResources().getTextArray(list), listener);
    }

    @Override public FitDialog setSingleChoiceItems(CharSequence[] list, int chosen, DialogInterface.OnClickListener listener) {
        items = list; mode = SINGLE; checked = chosen; onItem = listener; return this;
    }

    @Override public FitDialog setSingleChoiceItems(int list, int chosen, DialogInterface.OnClickListener listener) {
        return setSingleChoiceItems(context.getResources().getTextArray(list), chosen, listener);
    }

    @Override public FitDialog setMultiChoiceItems(CharSequence[] list, boolean[] chosen, DialogInterface.OnMultiChoiceClickListener listener) {
        items = list; mode = MULTI; checks = chosen != null ? chosen : new boolean[list.length]; onCheck = listener; return this;
    }

    @Override public FitDialog setMultiChoiceItems(int list, boolean[] chosen, DialogInterface.OnMultiChoiceClickListener listener) {
        return setMultiChoiceItems(context.getResources().getTextArray(list), chosen, listener);
    }

    /** An icon before each option of the list, with its colour (0 keeps the dim text colour). */
    FitDialog setItemIcons(int[] drawables, int[] colors) { icons = drawables; tints = colors; return this; }

    @Override public AlertDialog create() {
        int[] c = context instanceof Palette ? ((Palette) context).dialogColors()
                : new int[]{0xff151f2e, 0xff1d2c40, 0xffedf4fb, 0xffa6b8cf, 0xff7ee7e1, 0xff092527, 0};
        int panel = c[0], raised = c[1], text = c[2], dim = c[3], accent = c[4], onAccent = c[5];
        boolean light = c[6] == 1;
        AlertDialog[] made = new AlertDialog[1];

        if (title != null || titleView != null) {
            LinearLayout head = new LinearLayout(context);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setPadding(titleView != null ? 0 : dp(22), titleView != null ? 0 : dp(16), dp(10), dp(4));
            View main = titleView;
            if (main == null) {
                TextView label = new TextView(context);
                label.setText(title);
                label.setTextColor(text);
                label.setTextSize(19);
                label.setTypeface(Typeface.DEFAULT_BOLD);
                main = label;
            }
            head.addView(main, new LinearLayout.LayoutParams(0, -2, 1));
            if (cancelable) {
                TextView close = new TextView(context);
                close.setText("✕");
                close.setTextSize(18);
                close.setTextColor(dim);
                close.setGravity(Gravity.CENTER);
                close.setContentDescription(context.getString(R.string.action_close));
                close.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(accent, .2f)), null, oval()));
                close.setOnClickListener(v -> { if (made[0] != null) made[0].cancel(); });
                head.addView(close, new LinearLayout.LayoutParams(dp(44), dp(44)));
            }
            super.setCustomTitle(head);
        }

        View body = custom;
        if (items != null) {
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setPadding(dp(20), dp(4), dp(20), dp(8));
            if (custom != null) list.addView(custom);
            View[] rows = new View[items.length];
            for (int i = 0; i < items.length; i++) {
                int index = i;
                LinearLayout row = new LinearLayout(context);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(48));
                row.setPadding(dp(14), dp(6), dp(12), dp(6));
                if (icons != null && i < icons.length && icons[i] != 0) {
                    android.widget.ImageView icon = new android.widget.ImageView(context);
                    icon.setImageResource(icons[i]);
                    icon.setImageTintList(ColorStateList.valueOf(tints != null && i < tints.length && tints[i] != 0 ? tints[i] : dim));
                    LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(22), dp(22));
                    at.rightMargin = dp(12);
                    row.addView(icon, at);
                }
                TextView label = new TextView(context);
                label.setText(items[i]);
                label.setTextColor(text);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1, TypedValue.COMPLEX_UNIT_SP);
                row.addView(label, new LinearLayout.LayoutParams(0, dp(30), 1));
                label.setGravity(Gravity.CENTER_VERTICAL);
                if (mode != PLAIN) {
                    TextView mark = new TextView(context);
                    mark.setTextSize(17);
                    mark.setTextColor(accent);
                    mark.setTypeface(Typeface.DEFAULT_BOLD);
                    mark.setGravity(Gravity.CENTER);
                    row.addView(mark, new LinearLayout.LayoutParams(dp(28), -2));
                }
                row.setOnClickListener(v -> {
                    if (mode == PLAIN) {
                        if (made[0] != null) made[0].dismiss();
                        if (onItem != null) onItem.onClick(made[0], index);
                    } else if (mode == SINGLE) {
                        checked = index;
                        for (int k = 0; k < rows.length; k++) mark(rows[k], k == checked, light, raised, accent);
                        if (onItem != null) onItem.onClick(made[0], index);
                    } else {
                        checks[index] = !checks[index];
                        mark(rows[index], checks[index], light, raised, accent);
                        if (onCheck != null) onCheck.onClick(made[0], index, checks[index]);
                    }
                });
                rows[i] = row;
                mark(row, mode == SINGLE ? i == checked : mode == MULTI && checks[i], light, raised, accent);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.topMargin = dp(8);
                list.addView(row, lp);
            }
            ScrollView scroll = new ScrollView(context);
            scroll.addView(list);
            body = scroll;
        }
        if (body != null) super.setView(body);

        AlertDialog dialog = super.create();
        made[0] = dialog;
        // A button inside can find its dialog by walking up to this tag (see MainActivity.dialogOf).
        if (body != null && body.getTag() == null) body.setTag(dialog);
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(dp(20));
        face.setColor(panel);
        face.setStroke(Math.max(1, dp(1)), light ? 0x8000b8d4 : 0x9900e5ff);
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(face, dp(16), dp(24), dp(16), dp(24)));
        View decor = dialog.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                styleButtons(dialog, light, raised, text, accent, onAccent);
                return true;
            }
        });
        decor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fit(decor));
        return dialog;
    }

    /** A box of a list: outlined in the accent with a ✓ when chosen, a quiet box otherwise. */
    private void mark(View row, boolean on, boolean light, int raised, int accent) {
        GradientDrawable face = shape(on ? withAlpha(accent, light ? .12f : .18f) : (light ? raised : 0x00000000),
                on ? accent : withAlpha(accent, light ? .28f : .30f));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(accent, .2f)), face, shape(0xffffffff, 0xffffffff)));
        ViewGroup group = (ViewGroup) row;
        if (mode != PLAIN) ((TextView) group.getChildAt(group.getChildCount() - 1)).setText(on ? "✓" : "");
    }

    /** The bottom buttons as boxes like the app's own: the positive one filled in the accent, the others outlined. */
    private void styleButtons(AlertDialog dialog, boolean light, int raised, int text, int accent, int onAccent) {
        int[] which = {AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE};
        for (int id : which) {
            Button button = dialog.getButton(id);
            if (button == null || button.getVisibility() != View.VISIBLE) continue;
            boolean main = id == AlertDialog.BUTTON_POSITIVE;
            button.setAllCaps(false);
            button.setTextSize(14);
            button.setTextColor(main ? onAccent : text);
            button.setStateListAnimator(null);
            button.setElevation(0);
            button.setPadding(dp(16), 0, dp(16), 0);
            button.setMinHeight(dp(44));
            button.setMinimumHeight(dp(44));
            Drawable face = main ? shape(accent, accent) : shape(light ? raised : 0x00000000, withAlpha(accent, light ? .28f : .30f));
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(withAlpha(main ? onAccent : accent, .25f)), face, shape(0xffffffff, 0xffffffff)));
            ViewGroup.LayoutParams params = button.getLayoutParams();
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
                margins.leftMargin = dp(4);
                margins.rightMargin = id == last(dialog) ? dp(8) : 0;
                margins.topMargin = dp(4);
                button.setLayoutParams(margins);
            }
        }
    }

    /** The rightmost visible button, which keeps a margin from the border like the boxes above it. */
    private static int last(AlertDialog dialog) {
        for (int id : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button button = dialog.getButton(id);
            if (button != null && button.getVisibility() == View.VISIBLE) return id;
        }
        return 0;
    }

    private GradientDrawable shape(int fill, int stroke) {
        GradientDrawable face = new GradientDrawable();
        face.setCornerRadius(dp(11));
        face.setColor(fill);
        face.setStroke(Math.max(1, dp(1)), stroke);
        return face;
    }

    private static GradientDrawable oval() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xffffffff);
        return mask;
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0x00ffffff) | (Math.round(alpha * 255) << 24);
    }

    private int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static void fit(View decor) {
        Resources system = Resources.getSystem();
        View panel = decor.findViewById(system.getIdentifier("buttonPanel", "id", "android"));
        if (!(panel instanceof ViewGroup) || ((ViewGroup) panel).getChildCount() == 0) return;
        int need = ((ViewGroup) panel).getChildAt(0).getHeight(), have = panel.getHeight();
        if (need <= have || have == 0) return;
        View content = null;
        for (String name : new String[]{"contentPanel", "customPanel"}) {
            View candidate = decor.findViewById(system.getIdentifier(name, "id", "android"));
            if (candidate != null && candidate.getVisibility() == View.VISIBLE && candidate.getHeight() > 0
                    && (content == null || candidate.getHeight() > content.getHeight())) content = candidate;
        }
        if (content == null) return;
        // The panel wraps its content: a fixed height on what is inside (the scrolling message, or the custom
        // view) is what the dialog's own layout respects.
        View target = content instanceof ViewGroup && ((ViewGroup) content).getChildCount() == 1 ? ((ViewGroup) content).getChildAt(0) : content;
        int floor = (int) (72 * decor.getResources().getDisplayMetrics().density);
        int height = Math.max(floor, target.getHeight() - (need - have));
        if (height >= target.getHeight()) return;
        ViewGroup.LayoutParams lp = target.getLayoutParams();
        lp.height = height;
        target.post(() -> target.setLayoutParams(lp));
    }

}
