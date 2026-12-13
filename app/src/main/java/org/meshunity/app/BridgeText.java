// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text of the Meshtastic ⇄ MeshCore bridge: "↪ Ana (Meshtastic): text". Other apps show the line as it is; Mesh
 * Unity shows Ana as the author. Also how two bridges recognise the same content, so nothing goes back and forth.
 */
final class BridgeText {
    private static final Pattern CARRIED = Pattern.compile("^↪ (.{1,48}?) \\((Meshtastic|MeshCore)\\): (.*)$", Pattern.DOTALL);
    private static final Pattern PART = Pattern.compile(" \\((\\d+)/(\\d+)\\)$");

    private BridgeText() { }

    static String compose(String author, Wire.Network origin, String text) {
        return "↪ " + author + " (" + origin.title + "): " + text.trim();
    }

    /** {author, network title, text} of a carried message, or null. */
    static String[] parse(String text) {
        if (text == null) return null;
        Matcher m = CARRIED.matcher(text.trim());
        return m.matches() ? new String[]{m.group(1), m.group(2), m.group(3)} : null;
    }

    /** Part number of a split text ("… (2/3)" is 2), 0 when the text is whole. */
    static int part(String text) {
        Matcher m = PART.matcher(text.trim());
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /**
     * What identifies the content on both networks. A location is its place (4 decimals, about 11 m): each bridge
     * renames it ("Ana · Casa"), so the name cannot tell that it is the same location coming back.
     */
    static String fingerprint(String text) {
        double[] spot = RadioPackets.location(text);
        if (spot != null) return String.format(Locale.ROOT, "geo:%d,%d", Math.round(spot[0] * 1e4), Math.round(spot[1] * 1e4));
        String plain = plain(text);
        return plain.length() > 40 ? plain.substring(0, 40) : plain;
    }

    /** True when {@code piece}, received from a bridge, is (a part of) the own message {@code own}. */
    static boolean sameContent(String own, String piece) {
        if (RadioPackets.location(own) != null || RadioPackets.location(piece) != null) {
            return RadioPackets.location(own) != null && RadioPackets.location(piece) != null && fingerprint(own).equals(fingerprint(piece));
        }
        String whole = plain(own), part = plain(piece);
        if (part.isEmpty()) return false;
        int number = part(piece.trim());
        if (number == 0) return whole.equals(part);
        return number == 1 ? whole.startsWith(part) : whole.contains(part);
    }

    private static String plain(String text) {
        return PART.matcher(text.trim()).replaceAll("").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }
}
