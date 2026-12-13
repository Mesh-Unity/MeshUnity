// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * MeshCore private messages between two Mesh Unity apps whose radios do not have each other as contacts.
 *
 * A MeshCore radio only decrypts a direct message from a contact it keeps. Two Mesh Unity apps can still talk: the
 * text travels as a binary datagram on the "#meshunity" hashtag channel (its key comes from its name, so every app
 * joins it without arranging anything), encrypted by the app for the recipient alone.
 *
 * The key is the same X25519 secret MeshCore derives for a direct message: the sender's private scalar (the first 32
 * bytes of the radio's 64-byte private key) with the recipient's Ed25519 public key mapped to Montgomery form, and
 * the other way round on the recipient. AES-128-CTR encrypts, a truncated HMAC-SHA256 authenticates.
 *
 * Frame (at most {@link Voice#MC_GROUP_FRAME} bytes):
 * kind (1) | recipient key prefix (4) | sender public key (32) | message id (8) | ciphertext | MAC (8).
 */
final class OpenDirect {
    static final String CHANNEL = "#meshunity";
    static final int MESSAGE = 1, RECEIPT = 2, ACCEPT = 3;
    private static final int HEADER = 1 + 4 + 32 + 8, MAC = 8;
    /** Bytes for the name (1 + up to 12) and the text in one frame. */
    static final int NAME_BYTES = 12, TEXT_BYTES = Voice.MC_GROUP_FRAME - HEADER - MAC - 1 - NAME_BYTES;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Hashtag channel key: the first 16 bytes of SHA-256 of its name, as MeshCore apps derive it. */
    static byte[] channelSecret() {
        return Arrays.copyOf(sha256(CHANNEL.getBytes(StandardCharsets.UTF_8)), 16);
    }

    static final class Envelope {
        final int kind;
        final byte[] sender, id, body;
        Envelope(int kind, byte[] sender, byte[] id, byte[] body) { this.kind = kind; this.sender = sender; this.id = id; this.body = body; }
        String senderId() { return Wire.hex(sender, 0, 6); }
        String idHex() { return Wire.hex(id, 0, 8); }
        /** MESSAGE: the sender's name and the text. */
        String name() { int n = body.length == 0 ? 0 : Math.min(body[0] & 0xff, body.length - 1); return Wire.str(Arrays.copyOfRange(body, 1, 1 + n)).trim(); }
        String text() { int n = body.length == 0 ? 0 : Math.min(body[0] & 0xff, body.length - 1); return Wire.str(Arrays.copyOfRange(body, 1 + n, body.length)); }
    }

    static byte[] newId() { byte[] id = new byte[8]; RANDOM.nextBytes(id); return id; }

    /** MESSAGE body: name length, name (cut to {@link #NAME_BYTES}), text. */
    static byte[] messageBody(String name, String text) {
        byte[] n = clip(Wire.utf(name == null ? "" : name.trim()), NAME_BYTES);
        byte[] t = Wire.utf(text);
        if (t.length > TEXT_BYTES) throw new IllegalArgumentException("Limite de " + TEXT_BYTES + " bytes pelo canal Mesh Unity");
        return Wire.join(Wire.join(new byte[]{(byte) n.length}, n), t);
    }

    static byte[] seal(int kind, byte[] ownPublic, byte[] ownPrivate, byte[] peerPublic, byte[] id, byte[] body) throws GeneralSecurityException {
        byte[][] keys = keys(ownPrivate, peerPublic);
        byte[] header = new byte[HEADER];
        header[0] = (byte) kind;
        System.arraycopy(peerPublic, 0, header, 1, 4);
        System.arraycopy(ownPublic, 0, header, 5, 32);
        System.arraycopy(id, 0, header, 37, 8);
        byte[] cipher = ctr(keys[0], id, kind, body);
        byte[] mac = Arrays.copyOf(hmac(keys[1], Wire.join(header, cipher)), MAC);
        byte[] frame = Wire.join(Wire.join(header, cipher), mac);
        if (frame.length > Voice.MC_GROUP_FRAME) throw new GeneralSecurityException("Envelope grande demais");
        return frame;
    }

    /** The envelope when it is for this radio and authentic; null otherwise. */
    static Envelope open(byte[] frame, byte[] ownPublic, byte[] ownPrivate) {
        try {
            if (frame.length < HEADER + MAC || ownPublic.length != 32 || ownPrivate == null || ownPrivate.length < 32) return null;
            for (int i = 0; i < 4; i++) if (frame[1 + i] != ownPublic[i]) return null;
            int kind = frame[0] & 0xff;
            byte[] sender = Arrays.copyOfRange(frame, 5, 37), id = Arrays.copyOfRange(frame, 37, 45);
            if (Arrays.equals(sender, ownPublic)) return null;
            byte[][] keys = keys(ownPrivate, sender);
            byte[] signed = Arrays.copyOf(frame, frame.length - MAC);
            byte[] expected = Arrays.copyOf(hmac(keys[1], signed), MAC);
            if (!MessageDigest.isEqual(expected, Arrays.copyOfRange(frame, frame.length - MAC, frame.length))) return null;
            byte[] body = ctr(keys[0], id, kind, Arrays.copyOfRange(frame, HEADER, frame.length - MAC));
            return new Envelope(kind, sender, id, body);
        } catch (GeneralSecurityException | RuntimeException e) {
            return null;
        }
    }

    private static byte[][] keys(byte[] ownPrivate, byte[] peerPublic) throws GeneralSecurityException {
        if (ownPrivate == null || ownPrivate.length < 32 || peerPublic == null || peerPublic.length != 32) throw new GeneralSecurityException("Chave inválida");
        byte[] shared = x25519(Arrays.copyOf(ownPrivate, 32), montgomery(peerPublic));
        if (Arrays.equals(shared, new byte[32])) throw new GeneralSecurityException("Chave inválida");
        byte[] k = sha256(Wire.join(shared, "MU-open-direct".getBytes(StandardCharsets.US_ASCII)));
        Arrays.fill(shared, (byte) 0);
        return new byte[][]{Arrays.copyOf(k, 16), Arrays.copyOfRange(k, 16, 32)};
    }

    private static byte[] ctr(byte[] key, byte[] id, int kind, byte[] data) throws GeneralSecurityException {
        byte[] iv = new byte[16];
        System.arraycopy(id, 0, iv, 0, 8);
        iv[8] = (byte) kind;
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(data);
    }

    private static byte[] hmac(byte[] key, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(data);
    }

    private static byte[] sha256(byte[] data) {
        try { return MessageDigest.getInstance("SHA-256").digest(data); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    private static byte[] clip(byte[] text, int max) {
        if (text.length <= max) return text;
        int end = max;
        while (end > 0 && (text[end] & 0xc0) == 0x80) end--;
        return Arrays.copyOf(text, end);
    }

    // ---- Curve25519 (RFC 7748), enough for one key agreement per message --------------------------------------

    private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger A24 = BigInteger.valueOf(121665);

    /** Ed25519 public key (y, little-endian) to the Montgomery u coordinate: u = (1 + y) / (1 - y). */
    static BigInteger montgomery(byte[] edPublic) {
        byte[] y = edPublic.clone();
        y[31] &= 0x7f;
        BigInteger value = littleEndian(y).mod(P);
        BigInteger denominator = BigInteger.ONE.subtract(value).mod(P);
        if (denominator.signum() == 0) throw new IllegalArgumentException("Chave pública inválida");
        return BigInteger.ONE.add(value).multiply(denominator.modInverse(P)).mod(P);
    }

    static byte[] x25519(byte[] scalar, BigInteger u) {
        byte[] k = scalar.clone();
        k[0] &= (byte) 248;
        k[31] &= 127;
        k[31] |= 64;
        BigInteger x1 = u, x2 = BigInteger.ONE, z2 = BigInteger.ZERO, x3 = u, z3 = BigInteger.ONE;
        int swap = 0;
        for (int t = 254; t >= 0; t--) {
            int bit = (k[t >>> 3] >>> (t & 7)) & 1;
            swap ^= bit;
            if (swap == 1) { BigInteger a = x2; x2 = x3; x3 = a; a = z2; z2 = z3; z3 = a; }
            swap = bit;
            BigInteger a = x2.add(z2).mod(P), aa = a.multiply(a).mod(P);
            BigInteger b = x2.subtract(z2).mod(P), bb = b.multiply(b).mod(P);
            BigInteger e = aa.subtract(bb).mod(P);
            BigInteger c = x3.add(z3).mod(P), d = x3.subtract(z3).mod(P);
            BigInteger da = d.multiply(a).mod(P), cb = c.multiply(b).mod(P);
            x3 = da.add(cb).pow(2).mod(P);
            z3 = x1.multiply(da.subtract(cb).pow(2)).mod(P);
            x2 = aa.multiply(bb).mod(P);
            z2 = e.multiply(aa.add(A24.multiply(e))).mod(P);
        }
        if (swap == 1) { x2 = x3; z2 = z3; }
        BigInteger result = x2.multiply(z2.modPow(P.subtract(BigInteger.valueOf(2)), P)).mod(P);
        Arrays.fill(k, (byte) 0);
        return toLittleEndian(result);
    }

    private static BigInteger littleEndian(byte[] bytes) {
        byte[] big = new byte[bytes.length + 1];
        for (int i = 0; i < bytes.length; i++) big[bytes.length - i] = bytes[i];
        return new BigInteger(big);
    }

    private static byte[] toLittleEndian(BigInteger value) {
        byte[] big = value.toByteArray(), out = new byte[32];
        for (int i = 0; i < 32 && i < big.length; i++) out[i] = big[big.length - 1 - i];
        return out;
    }
}
