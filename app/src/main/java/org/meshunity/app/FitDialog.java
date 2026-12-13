// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;

/**
 * The app's dialogs. Android gives a long message the dialog's height first and squeezes the buttons into a small
 * scrolling strip: with a large system font on a small phone, stacked buttons ("Agora não", "Não perguntar de novo")
 * were cut or hidden. Here, when the buttons do not fit whole, the message (which scrolls on its own) gives up the
 * height they need.
 */
final class FitDialog extends AlertDialog.Builder {
    FitDialog(Context context) { super(context); }

    @Override public AlertDialog create() {
        AlertDialog dialog = super.create();
        View decor = dialog.getWindow().getDecorView();
        decor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fit(decor));
        return dialog;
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
