// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.Activity;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;
import java.util.Locale;

/**
 * Language of the app's screens: automatic (the phone's) or one picked in Ajustes › Aplicativo. English is the default
 * resource language (values/), Portuguese and Spanish have their own folders (docs/plano-traducao.md).
 *
 * Android 13 and newer keep the choice themselves (per-app language, also in the system settings); older versions keep it
 * in the app's preferences. Each context that shows text (the screen, the service, the application) is wrapped by
 * {@link #wrap} so all of them follow the same choice.
 */
final class Lang {
    /** Languages offered, in the picker's order; "" is automatic. Keep in step with res/xml/locales_config.xml. */
    static final String[] CODES = {"", "pt", "en", "es"};

    /**
     * Every screen reads its texts from the resources (stage 1 of docs/plano-traducao.md is done), so "automatic"
     * follows the phone's language; a language without a translation shows English. Kept as a switch for a future
     * language that is still being moved.
     */
    static final boolean READY = true;

    private static final String PREF = "language";

    private Lang() { }

    /** The language picked by the person: "pt", "en", "es", or "" for automatic. */
    static String picked(Context context) {
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = context.getSystemService(LocaleManager.class);
            LocaleList locales = manager == null ? LocaleList.getEmptyLocaleList() : manager.getApplicationLocales();
            return locales.isEmpty() ? "" : locales.get(0).getLanguage();
        }
        return context.getSharedPreferences("mesh-unity", Context.MODE_PRIVATE).getString(PREF, "");
    }

    /** The language the screens use now, or null to follow the phone. */
    static Locale effective(Context context) {
        String code = picked(context);
        if (code.isEmpty() && !READY) code = "pt";
        if (code.isEmpty()) return null;
        return code.equals("pt") ? new Locale("pt", "BR") : new Locale(code);
    }

    /** A context whose resources are in the chosen language; the context itself when the phone's language applies. */
    static Context wrap(Context base) {
        Locale locale = effective(base);
        if (locale == null) return base;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocales(new LocaleList(locale));
        return base.createConfigurationContext(config);
    }

    /** Applies a new choice; the screen is drawn again in it. */
    static void pick(Activity activity, String code) {
        Text.reset();
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleManager manager = activity.getSystemService(LocaleManager.class);
            if (manager != null) {
                // Android stores the choice and recreates the screen by itself.
                manager.setApplicationLocales(code.isEmpty() ? LocaleList.getEmptyLocaleList()
                        : LocaleList.forLanguageTags(code.equals("pt") ? "pt-BR" : code));
                return;
            }
        }
        activity.getSharedPreferences("mesh-unity", Context.MODE_PRIVATE).edit().putString(PREF, code).apply();
        activity.recreate();
    }

    /**
     * The name of a language in that language ("Português", "English", "Español"). A language without a translation
     * shows English, the default resources, so its name is English too.
     */
    static String name(Context context, String code) {
        switch (code) {
            case "pt": return context.getString(R.string.language_pt);
            case "es": return context.getString(R.string.language_es);
            default: return context.getString(R.string.language_en);
        }
    }
}
