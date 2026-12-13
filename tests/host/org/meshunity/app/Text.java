// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.Locale;

/** Host stub of Text: the Portuguese texts of res/values-pt, generated into PtStrings by tests/gen/StringsGen.java. */
final class Text {
    private static final Locale PT_BR = new Locale("pt", "BR");

    private Text() { }

    static String get(int id) { return PtStrings.STRING[id]; }

    static String get(int id, Object... args) { return String.format(PT_BR, PtStrings.STRING[id], args); }

    /** Portuguese plural rule as Android applies it: 0 and 1 take "one". */
    static String plural(int id, int count, Object... args) {
        String[] forms = PtStrings.PLURALS[id];
        return String.format(PT_BR, count == 0 || count == 1 ? forms[0] : forms[1], args);
    }
}
