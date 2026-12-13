// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Message reactions on both networks.
 *
 * <p>Meshtastic has a native reaction (the "tapback" of the official apps): a text packet (port 1) whose Data has
 * {@code emoji = 1} and {@code reply_id} = the packet id of the message, with the emoji as payload. Mesh Unity sends
 * and reads it, so reactions show in the official apps too.
 *
 * <p>MeshCore has none, and Meshtastic has no way to take a reaction back, so Mesh Unity has its own protocol, a
 * one-line text that other apps still read as a reaction:
 * <pre>  👍 ↩ "excerpt of the message" #a1b2</pre>
 * The emoji (⊘ removes the sender's reaction), the start of the message for people, and a tag: the first two bytes
 * of SHA-256 over the message text, in hex. The receiving app looks for the newest message of that conversation with
 * the same tag. The text form is used on MeshCore, to remove a reaction, and on Meshtastic when the message has no
 * known packet id.
 */
final class Reactions {
    /** Emoji of the text form that removes the sender's reaction. */
    static final String REMOVED = "⊘";
    private static final Pattern LINE = Pattern.compile("^(\\S{1,16}) ↩ \"(.{0,60})\" #([0-9a-f]{4})$");
    private static final int EXCERPT_CHARS = 24;

    static final class Parsed {
        final String emoji, tag;
        Parsed(String emoji, String tag) { this.emoji = emoji; this.tag = tag; }
        boolean removes() { return REMOVED.equals(emoji); }
    }

    /** Tag of a message: first two bytes of SHA-256 over its trimmed text, in hex. */
    static String tag(String body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Wire.utf(body.trim()));
            return Wire.hex(digest, 0, 2);
        } catch (GeneralSecurityException impossible) { throw new AssertionError(impossible); }
    }

    /** The text form for {@code emoji} (or REMOVED) on {@code body}, within {@code maxBytes} of UTF-8. */
    static String line(String emoji, String body, int maxBytes) {
        String tail = "\" #" + tag(body);
        String head = emoji + " ↩ \"";
        String excerpt = RadioPackets.readable(body).replace('\n', ' ').replace('"', '\'').trim();
        boolean cut = false;
        if (excerpt.codePointCount(0, excerpt.length()) > EXCERPT_CHARS) {
            excerpt = excerpt.substring(0, excerpt.offsetByCodePoints(0, EXCERPT_CHARS)).trim();
            cut = true;
        }
        int room = maxBytes - Wire.utf(head + tail).length - (cut ? 3 : 0);
        if (Wire.utf(excerpt).length > room) {
            excerpt = RadioPackets.clip(excerpt, Math.max(0, room - 3)).trim();
            cut = true;
        }
        return head + excerpt + (cut ? "…" : "") + tail;
    }

    /** The reaction in a received text, or null when the text is an ordinary message. */
    static Parsed parse(String text) {
        if (text == null) return null;
        Matcher match = LINE.matcher(text.trim());
        if (!match.matches()) return null;
        return new Parsed(match.group(1), match.group(3));
    }

    /** Id of the newest message of the conversation that the reaction points at, or null. */
    static String find(List<Store.Chat> conversation, Parsed reaction) {
        Store.Chat best = null;
        for (Store.Chat chat : conversation) {
            if (chat.body == null || parse(chat.body) != null || !reaction.tag.equals(tag(chat.body))) continue;
            if (best == null || chat.time > best.time) best = chat;
        }
        return best == null ? null : best.id;
    }
}
