// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.LocaleList;
import java.util.Locale;

/**
 * Texts for classes that have no Context at hand, and for the classes that also run in the host tests
 * (tools/test-protocol.ps1). Those tests compile tests/host/org/meshunity/app/Text.java instead of this file, which
 * answers with the Portuguese text from res/values-pt, so the same calls work there without Android.
 *
 * The language is the one of the screens (see {@link Lang}); {@link #reset} is called when it may have changed.
 */
final class Text {
    private static Context app;
    private static volatile Context local;

    private Text() { }

    /** Called once by {@link MeshApp}. */
    static void init(Context context) {
        app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        local = null;
    }

    /** The language was picked again, or the phone's changed: the next text is read in the new one. */
    static void reset() { local = null; }

    static String get(int id) { return context().getString(id); }

    static String get(int id, Object... args) { return context().getString(id, args); }

    static String plural(int id, int count, Object... args) { return context().getResources().getQuantityString(id, count, args); }

    private static Context context() {
        Context current = local;
        if (current != null) return current;
        if (app == null) throw new IllegalStateException("Text.init was not called");
        Locale chosen = Lang.effective(app);
        LocaleList locales = chosen == null ? Resources.getSystem().getConfiguration().getLocales() : new LocaleList(chosen);
        Configuration config = new Configuration(app.getResources().getConfiguration());
        config.setLocales(locales);
        current = app.createConfigurationContext(config);
        local = current;
        return current;
    }
}
