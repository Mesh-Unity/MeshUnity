// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Closed-group control and message packets, protocol v2. Every body is encrypted with AES-CTR under a key derived
 * from the member's credential (or the invite token) and then authenticated with HMAC-SHA256, so the content stays
 * private even if a radio DM falls back to a shared channel key. CTR adds no bytes to the LoRa payload.
 */
final class GroupPacket {
    static final int JOIN = 6, GRANT = 7, SUBMIT = 8, POST = 9, ACK = 10, REVOKE = 11, DENY = 12, ROSTER = 13, MANAGE = 14;
    /** Group metadata: member tags and pinned messages, from the owner to members or from an admin to the owner. */
    static final int META = 15;
    static final int META_TAG = 1, META_PIN = 2, META_UNPIN = 3;
    /**
     * Reaction to a group message: 8-byte message id, the node that reacts, the emoji in UTF-8 (empty takes the
     * reaction back). A member sends it to the owner's radio, which passes it on to the other members.
     */
    static final int REACT = 16;
    static final int TAG_LIMIT = 24, PIN_EXCERPT = 36, REACT_EMOJI = 16;
    static final int TEXT_LIMIT = 52, NAME_LIMIT = 40;
    /** Roster entries per packet: 6 × (6-byte MeshCore ID + role) keeps the DM inside the MeshCore text budget. */
    static final int ROSTER_PAGE = 6, MANAGE_BODY = 17;
    private static final int TAG = 16;

    static boolean validSize(int type, int size) {
        switch (type) {
            case JOIN: return size == 24;
            case GRANT: return size > 40 && size <= 40 + NAME_LIMIT;
            case SUBMIT: return size > 24 && size <= 24 + TEXT_LIMIT;
            case POST: return size > 30 && size <= 30 + TEXT_LIMIT;
            case ACK:
            case REVOKE:
            case DENY: return size == 24;
            case ROSTER: return size >= 27 && size <= 27 + ROSTER_PAGE * 7;
            case MANAGE: return size == 24 + MANAGE_BODY;
            case META: return size >= 26 && size <= 24 + 1 + 8 + 6 + PIN_EXCERPT;
            case REACT: return size >= 24 + 8 + 4 && size <= 24 + 8 + 6 + REACT_EMOJI;
            default: return false;
        }
    }

    static Reliable join(GroupInvite invite) {
        return new Reliable(JOIN, Reliable.id(), Wire.join(Wire.fromHex(invite.group), invite.token));
    }

    static Reliable signed(int type, byte[] id, String group, byte[] body, byte[] credential) {
        byte[] content = Wire.join(Wire.fromHex(group), crypt(type, id, body, credential));
        return new Reliable(type, id, Wire.join(content, tag(type, id, content, credential)));
    }

    static String group(Reliable packet) { return Wire.hex(packet.content, 0, 8); }

    static byte[] body(Reliable packet, byte[] credential) throws IOException {
        int end = packet.content.length - TAG;
        byte[] content = Arrays.copyOf(packet.content, end);
        if (credential == null || !MessageDigest.isEqual(tag(packet.type, packet.id, content, credential),
                Arrays.copyOfRange(packet.content, end, packet.content.length))) {
            throw new IOException("Autenticação do grupo inválida");
        }
        return crypt(packet.type, packet.id, Arrays.copyOfRange(content, 8, end), credential);
    }

    static byte[] author(String id) { return Arrays.copyOf(Wire.fromHex(id), 6); }

    static String author(Wire.Network network, byte[] body) { return author(network, body, 0); }

    static String author(Wire.Network network, byte[] body, int offset) {
        return Wire.hex(body, offset, idLength(network));
    }

    static int idLength(Wire.Network network) { return network == Wire.Network.MESHTASTIC ? 4 : 6; }

    /** Roster page: version, page, pages, then (node ID, role) pairs. */
    static byte[] rosterPage(Wire.Network network, int version, int page, int pages, java.util.List<String> ids, java.util.List<Integer> roles) {
        int length = idLength(network);
        byte[] body = new byte[3 + ids.size() * (length + 1)];
        body[0] = (byte) version; body[1] = (byte) page; body[2] = (byte) pages;
        for (int i = 0; i < ids.size(); i++) {
            System.arraycopy(Wire.fromHex(ids.get(i)), 0, body, 3 + i * (length + 1), length);
            body[3 + i * (length + 1) + length] = (byte) (int) roles.get(i);
        }
        return body;
    }

    /** Request from a member to the group owner's radio: action plus a 16-byte argument (node ID or invite token). */
    static byte[] manage(int action, byte[] argument) {
        byte[] body = new byte[MANAGE_BODY];
        body[0] = (byte) action;
        System.arraycopy(argument, 0, body, 1, Math.min(16, argument.length));
        return body;
    }

    /** Tag of a member: kind, node ID, tag text (empty removes it). */
    static byte[] metaTag(Wire.Network network, String member, String tag) {
        return Wire.join(Wire.join(new byte[]{META_TAG}, Arrays.copyOf(Wire.fromHex(member), idLength(network))), clipUtf(tag, TAG_LIMIT));
    }

    /** Pinned message: kind, 8-byte message id, author, excerpt (so members who missed the message still read it). */
    static byte[] metaPin(Wire.Network network, byte[] message, String author, String excerpt) {
        return Wire.join(Wire.join(new byte[]{META_PIN}, Arrays.copyOf(message, 8)),
                Wire.join(Arrays.copyOf(Wire.fromHex(author), idLength(network)), clipUtf(excerpt, PIN_EXCERPT)));
    }

    static byte[] metaUnpin(byte[] message) { return Wire.join(new byte[]{META_UNPIN}, Arrays.copyOf(message, 8)); }

    /** Reaction body: 8-byte message id, the node that reacts, the emoji (empty takes it back). */
    static byte[] reaction(Wire.Network network, byte[] message, String author, String emoji) {
        return Wire.join(Wire.join(Arrays.copyOf(message, 8), Arrays.copyOf(Wire.fromHex(author), idLength(network))),
                clipUtf(emoji, REACT_EMOJI));
    }

    /** The emoji of a reaction body ("" takes it back), or null when the body is not a valid reaction. */
    static String reactionEmoji(Wire.Network network, byte[] body) {
        int start = 8 + idLength(network);
        if (body.length < start || body.length > start + REACT_EMOJI) return null;
        String emoji = Wire.str(Arrays.copyOfRange(body, start, body.length)).trim();
        return emoji.codePointCount(0, emoji.length()) <= 8 ? emoji : null;
    }

    /** UTF-8 of a text cut to whole characters within the limit. */
    static byte[] clipUtf(String text, int limit) {
        text = text == null ? "" : text.trim();
        while (Wire.utf(text).length > limit) text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        return Wire.utf(text);
    }

    static String digest(byte[] token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token);
            return Wire.hex(digest, 0, digest.length);
        } catch (GeneralSecurityException impossible) { throw new AssertionError(impossible); }
    }

    private static byte[] crypt(int type, byte[] id, byte[] data, byte[] credential) {
        if (data.length == 0) return data;
        try {
            Mac derive = Mac.getInstance("HmacSHA256");
            derive.init(new SecretKeySpec(credential, "HmacSHA256"));
            byte[] key = Arrays.copyOf(derive.doFinal(Wire.utf("MeshUnity group v2 key")), 16);
            byte[] iv = new byte[16];
            System.arraycopy(id, 0, iv, 0, Math.min(8, id.length));
            iv[8] = (byte) type;
            Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException impossible) { throw new AssertionError(impossible); }
    }

    private static byte[] tag(int type, byte[] id, byte[] content, byte[] credential) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(credential, "HmacSHA256"));
            mac.update(Wire.utf("MeshUnity group v2"));
            mac.update((byte) type);
            mac.update(id);
            return Arrays.copyOf(mac.doFinal(content), TAG);
        } catch (GeneralSecurityException impossible) { throw new AssertionError(impossible); }
    }
}
