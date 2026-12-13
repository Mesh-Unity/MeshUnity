// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class Reliable {
    static final int DIRECT = 1, RECEIPT = 2, GROUP = 3, HISTORY = 4, GROUP_VOICE_FEEDBACK = 5;
    static final int DIRECT_MAX = 95, GROUP_MAX = 40, CLOSED_GROUP_MAX = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    final int type;
    final byte[] id, content;

    Reliable(int type, byte[] id, byte[] content) {
        this.type = type;
        this.id = id;
        this.content = content;
    }

    static byte[] id() {
        byte[] id = new byte[8];
        RANDOM.nextBytes(id);
        return id;
    }

    static Reliable text(String value) {
        byte[] bytes = Wire.utf(value);
        if (bytes.length == 0 || bytes.length > DIRECT_MAX) throw new IllegalArgumentException(Text.get(R.string.sess_private_receipt_limit, DIRECT_MAX));
        return new Reliable(DIRECT, id(), bytes);
    }

    static Reliable group(String code, String secret, String sender, String value) {
        byte[] bytes = Wire.utf(value);
        int max = secret.isEmpty() ? GROUP_MAX : CLOSED_GROUP_MAX;
        if (bytes.length == 0 || bytes.length > max) throw new IllegalArgumentException(Text.get(R.string.sess_group_receipt_limit, max));
        byte[] author = Wire.fromHex(sender);
        if (author.length != 4 && author.length != 6) throw new IllegalArgumentException(Text.get(R.string.sess_bad_radio_identity));
        byte[] padded = new byte[6];
        System.arraycopy(author, 0, padded, 0, author.length);
        byte[] header = Wire.join(groupCode(code), padded);
        byte[] id = id();
        byte[] content = Wire.join(header, bytes);
        if (!secret.isEmpty()) {
            try { return new Reliable(GROUP, id, Wire.join(header, seal(Cipher.ENCRYPT_MODE, secret, id, header, bytes))); }
            catch (GeneralSecurityException e) { throw new IllegalStateException(Text.get(R.string.sess_group_cipher_unavailable), e); }
        }
        return new Reliable(GROUP, id, Wire.join(content, groupChecksum(id, content)));
    }

    static Reliable history(String code, java.util.List<String> known) {
        java.io.ByteArrayOutputStream content = new java.io.ByteArrayOutputStream();
        byte[] group = groupCode(code);
        content.write(group, 0, group.length);
        for (int i = 0; i < Math.min(8, known.size()); i++) {
            byte[] previous = Wire.fromHex(known.get(i));
            if (previous.length == 8) content.write(previous, 0, previous.length);
        }
        return new Reliable(HISTORY, id(), content.toByteArray());
    }

    boolean historyKnows(String key) {
        for (int at = 4; at + 8 <= content.length; at += 8) if (key.equals(Wire.hex(content, at, 8))) return true;
        return false;
    }
    static Reliable receipt(byte[] id) { return new Reliable(RECEIPT, id, new byte[0]); }

    static Reliable groupVoiceFeedback(byte[] frame) { return new Reliable(GROUP_VOICE_FEEDBACK, id(), frame); }

    byte[] encode() { return Wire.join(Wire.join(new byte[]{'M', 'U', 1, (byte) type}, id), content); }
    String key() { return Wire.hex(id, 0, id.length); }

    static Reliable parse(byte[] bytes) throws IOException {
        if (bytes.length < 12 || bytes[0] != 'M' || bytes[1] != 'U' || bytes[2] != 1) throw new IOException("Mensagem Mesh Unity inválida"); // chave interna
        int type = Wire.u(bytes[3]), size = bytes.length - 12;
        if (GroupPacket.validSize(type, size) || Gateway.validSize(type, size) || (type == DIRECT && size >= 1 && size <= DIRECT_MAX) || (type == RECEIPT && size == 0)
                || (type == GROUP_VOICE_FEEDBACK && size >= 19 && size <= 50)
                || (type == GROUP && size >= 19 && size <= 18 + GROUP_MAX) || (type == HISTORY && size >= 4 && size <= 68 && (size - 4) % 8 == 0)) {
            return new Reliable(type, Arrays.copyOfRange(bytes, 4, 12), Arrays.copyOfRange(bytes, 12, bytes.length));
        }
        throw new IOException("Tipo ou tamanho Mesh Unity inválido"); // chave interna
    }

    static byte[] groupCode(String code) { return Arrays.copyOf(hash(Wire.utf(code.trim().toLowerCase(Locale.ROOT))), 4); }

    String groupKey() { return Wire.hex(content, 0, 4); }


    String author(Wire.Network network) {
        return Wire.hex(content, 4, network == Wire.Network.MESHTASTIC ? 4 : 6);
    }

    String groupText(String secret) throws IOException {
        int size = content.length - 8;
        if (secret.isEmpty()) {
            if (!MessageDigest.isEqual(Arrays.copyOfRange(content, size, content.length),
                    groupChecksum(id, Arrays.copyOf(content, size)))) throw new IOException("Grupo aberto inválido"); // chave interna
            return Wire.str(Arrays.copyOfRange(content, 10, size));
        }
        if (content.length < 27) throw new IOException("Grupo fechado inválido"); // chave interna
        try {
            return Wire.str(seal(Cipher.DECRYPT_MODE, secret, id, Arrays.copyOf(content, 10),
                    Arrays.copyOfRange(content, 10, content.length)));
        } catch (GeneralSecurityException e) { throw new IOException("Autenticação de grupo falhou", e); } // chave interna
    }

    String displayText() { return Wire.str(content); }

    private static byte[] groupChecksum(byte[] id, byte[] content) {
        return Arrays.copyOf(hash(Wire.join(id, content)), 8);
    }

    private static byte[] seal(int mode, String secret, byte[] id, byte[] header, byte[] data) throws GeneralSecurityException {
        byte[] group = Arrays.copyOf(header, 4);
        byte[] keyMaterial = Wire.join(Wire.utf("org.meshunity.group.aesgcm.v1:"), Wire.join(group, Wire.utf(secret)));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(hash(keyMaterial), "AES"), new GCMParameterSpec(128, Wire.join(group, id)));
        cipher.updateAAD(header);
        return cipher.doFinal(data);
    }

    private static byte[] hash(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (GeneralSecurityException impossible) { throw new AssertionError(impossible); }
    }
}
