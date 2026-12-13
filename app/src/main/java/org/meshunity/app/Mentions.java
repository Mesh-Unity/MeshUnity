// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Mentions in group texts, readable by any app: "@todos" for everyone and "@[Nome]" for one person (the format the
 * MeshCore app highlights; the brackets keep names with spaces whole). Meshtastic radios beep for "@todos" too: the
 * text carries the ASCII bell (0x07), which the External Notification module turns into buzzer and LED.
 */
final class Mentions {
    static final String EVERYONE = "@todos";
    static final char BELL = '\u0007';
    /** "@todos", "@all", "@[Nome com espaço]" or "@Palavra". */
    static final Pattern TOKEN = Pattern.compile("@(todos|all|\\[[^\\]\\n]{1,40}\\]|[\\p{L}\\p{N}_.-]{2,32})", Pattern.CASE_INSENSITIVE);

    private Mentions() { }

    static String of(String name) {
        name = name == null ? "" : name.trim().replace("]", "").replace("\n", " ");
        return "@[" + name + "]";
    }

    static boolean everyone(String text) {
        return text != null && Pattern.compile("(^|\\s)@(todos|all)\\b", Pattern.CASE_INSENSITIVE).matcher(text).find();
    }

    /** True when the text calls everyone or one of the given names (the own radio's long and short names). */
    static boolean mentions(String text, String... names) {
        if (text == null || text.indexOf('@') < 0) return false;
        if (everyone(text)) return true;
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            String token = m.group(1);
            if (token.startsWith("[")) token = token.substring(1, token.length() - 1);
            for (String name : names) {
                if (name != null && !name.trim().isEmpty() && token.trim().equalsIgnoreCase(name.trim())) return true;
            }
        }
        return false;
    }

    /** Received text without the bell, which only the radio's buzzer uses. */
    static String clean(String text) { return text == null ? "" : text.replace(String.valueOf(BELL), ""); }

    /** Text to send: "@todos" on a Meshtastic channel gets the bell so the radios beep. */
    static String outgoing(Wire.Network net, String text, boolean ring) {
        if (!ring || net != Wire.Network.MESHTASTIC || !everyone(text) || text.indexOf(BELL) >= 0) return text;
        return text + BELL;
    }

    static String lower(String text) { return text.toLowerCase(Locale.ROOT); }
}
