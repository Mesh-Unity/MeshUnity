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
    /**
     * Languages offered, in the picker's order; "" is automatic. The list is res/values/languages.xml, which
     * tools/translate.py rewrites with every language that is translated (docs/plano-traducao.md, stage 2), so a new
     * language appears here, and in res/xml/locales_config.xml, as soon as its translation is merged.
     */
    static String[] codes(Context context) {
        String[] listed = context.getResources().getStringArray(R.array.app_languages);
        String[] codes = new String[listed.length + 1];
        codes[0] = "";
        System.arraycopy(listed, 0, codes, 1, listed.length);
        return codes;
    }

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
        if (code.isEmpty()) return null;
        return locale(code);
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

    /** The locale of a language code: Portuguese is Brazil's; the others are the language alone ("de", "zh"). */
    static Locale locale(String code) {
        return code.equals("pt") ? new Locale("pt", "BR") : Locale.forLanguageTag(code);
    }

    /**
     * The name of a language in that language ("Português", "English", "Deutsch", "日本語"). A language the app has
     * no translation for shows English, the default resources, so its name is English too.
     */
    static String name(Context context, String code) {
        if (!java.util.Arrays.asList(context.getResources().getStringArray(R.array.app_languages)).contains(code)) code = "en";
        Locale locale = locale(code);
        String name = locale.getDisplayLanguage(locale);
        return name.isEmpty() ? code : name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }
}
