// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/**
 * Channels whose key anyone can know: whoever has a radio of the same network reads them. Only looks at the key
 * the radio already uses; nothing about the channel or the packets changes.
 */
final class PublicChannel {
    /** Meshtastic default key (PSK "AQ=="); the one-byte PSKs 2 to 10 vary its last byte. */
    private static final byte[] MESHTASTIC_DEFAULT = Wire.fromHex("d4f1bb3a20290759f0bcffabcf4e6901");
    /** MeshCore "Public" channel key. */
    private static final byte[] MESHCORE_PUBLIC = Wire.fromHex("8b3387e9c5cdea6ac9e5edbaa115cd72");

    private PublicChannel() { }

    /** Meshtastic PSK of a channel: none (no encryption), a one-byte default key or the default key itself. */
    static boolean meshtastic(byte[] psk) {
        if (psk == null || psk.length <= 1) return true;
        if (psk.length != 16) return false;
        int last = psk[15] & 0xff;
        return Arrays.equals(Arrays.copyOf(psk, 15), Arrays.copyOf(MESHTASTIC_DEFAULT, 15)) && last >= 1 && last <= 10;
    }

    /** MeshCore channel: the Public channel, or a hashtag channel whose key is derived from its name. */
    static boolean meshcore(String name, byte[] secret) {
        if (secret == null || secret.length != 16) return false;
        if (Arrays.equals(secret, MESHCORE_PUBLIC)) return true;
        if (name == null || !name.startsWith("#")) return false;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(name.getBytes(StandardCharsets.UTF_8));
            return Arrays.equals(secret, Arrays.copyOf(hash, 16));
        } catch (NoSuchAlgorithmException unavailable) {
            return false;
        }
    }
}
