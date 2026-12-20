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

    /** Ed25519 public key (y, little-endian) to the Montgomery u coordinate: u = (1 + y) / (1 - y). */
    static BigInteger montgomery(byte[] edPublic) {
        byte[] y = edPublic.clone();
        y[31] &= 0x7f;
        BigInteger value = littleEndian(y).mod(P);
        BigInteger denominator = BigInteger.ONE.subtract(value).mod(P);
        if (denominator.signum() == 0) throw new IllegalArgumentException("Chave pública inválida");
        return BigInteger.ONE.add(value).multiply(denominator.modInverse(P)).mod(P);
    }

    /**
     * Public key of a radio's private key. Meshtastic keeps an X25519 key: its public key is X25519 with u = 9.
     * MeshCore keeps an Ed25519 key (the 32-byte clamped scalar first): the same ladder gives u of scalar x B, and
     * y = (u - 1) / (u + 1) is the Ed25519 public key but for the sign bit of x, left 0 (see {@link #samePublic}).
     */
    static byte[] publicOf(byte[] scalar, boolean edwards) {
        byte[] nine = new byte[32];
        nine[0] = 9;
        byte[] u = x25519(Arrays.copyOf(scalar, 32), nine);
        if (!edwards) return u;
        BigInteger value = littleEndian(u).mod(P);
        BigInteger y = value.subtract(BigInteger.ONE).mod(P).multiply(value.add(BigInteger.ONE).modInverse(P)).mod(P);
        return toLittleEndian(y);
    }

    /** Same public key, the sign bit of the last byte aside (unknown for a key from {@link #publicOf} on Edwards). */
    static boolean samePublic(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != 32 || b.length != 32) return false;
        for (int i = 0; i < 31; i++) if (a[i] != b[i]) return false;
        return (a[31] & 0x7f) == (b[31] & 0x7f);
    }

    /** X25519 with the peer's u coordinate (public, from {@link #montgomery}); see {@link #x25519(byte[], byte[])}. */
    static byte[] x25519(byte[] scalar, BigInteger u) { return x25519(scalar, toLittleEndian(u)); }

    /**
     * X25519 (RFC 7748) in constant time: the Montgomery ladder runs on 16 limbs of 16 bits, with masked swaps and
     * no branch or table lookup that depends on the private scalar (after TweetNaCl's crypto_scalarmult). The result
     * is bit for bit the one of the straightforward formula, so the shared key MeshCore and other Mesh Unity versions
     * derive stays the same; only the time no longer follows the key's bits.
     */
    static byte[] x25519(byte[] scalar, byte[] u) {
        byte[] z = Arrays.copyOf(scalar, 32);
        z[31] = (byte) ((z[31] & 127) | 64);
        z[0] &= (byte) 248;
        long[] x = new long[16], a = new long[16], b = new long[16], c = new long[16], d = new long[16], e = new long[16], f = new long[16];
        unpack(x, u);
        System.arraycopy(x, 0, b, 0, 16);
        a[0] = 1;
        d[0] = 1;
        for (int i = 254; i >= 0; i--) {
            int r = ((z[i >>> 3] & 0xff) >>> (i & 7)) & 1;
            swap(a, b, r);
            swap(c, d, r);
            add(e, a, c);
            sub(a, a, c);
            add(c, b, d);
            sub(b, b, d);
            mul(d, e, e);
            mul(f, a, a);
            mul(a, c, a);
            mul(c, b, e);
            add(e, a, c);
            sub(a, a, c);
            mul(b, a, a);
            sub(c, d, f);
            mul(a, c, A24_LIMBS);
            add(a, a, d);
            mul(c, c, a);
            mul(a, d, f);
            mul(d, b, x);
            mul(b, e, e);
            swap(a, b, r);
            swap(c, d, r);
        }
        invert(c, c);
        mul(a, a, c);
        byte[] out = new byte[32];
        pack(out, a);
        Arrays.fill(z, (byte) 0);
        for (long[] limbs : new long[][]{a, b, c, d, e, f, x}) Arrays.fill(limbs, 0);
        return out;
    }

    private static final long[] A24_LIMBS = {0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};

    private static void carry(long[] o) {
        for (int i = 0; i < 16; i++) {
            o[i] += 1L << 16;
            long c = o[i] >> 16;
            if (i < 15) o[i + 1] += c - 1;
            else o[0] += 38 * (c - 1);
            o[i] -= c << 16;
        }
    }

    /** Swaps p and q when bit is 1, with the same operations either way. */
    private static void swap(long[] p, long[] q, int bit) {
        long mask = ~((long) bit - 1);
        for (int i = 0; i < 16; i++) {
            long t = mask & (p[i] ^ q[i]);
            p[i] ^= t;
            q[i] ^= t;
        }
    }

    private static void pack(byte[] o, long[] n) {
        long[] m = new long[16], t = n.clone();
        carry(t);
        carry(t);
        carry(t);
        for (int j = 0; j < 2; j++) {
            m[0] = t[0] - 0xffed;
            for (int i = 1; i < 15; i++) {
                m[i] = t[i] - 0xffff - ((m[i - 1] >> 16) & 1);
                m[i - 1] &= 0xffff;
            }
            m[15] = t[15] - 0x7fff - ((m[14] >> 16) & 1);
            int borrow = (int) ((m[15] >> 16) & 1);
            m[14] &= 0xffff;
            swap(t, m, 1 - borrow);
        }
        for (int i = 0; i < 16; i++) {
            o[2 * i] = (byte) t[i];
            o[2 * i + 1] = (byte) (t[i] >> 8);
        }
    }

    private static void unpack(long[] o, byte[] n) {
        for (int i = 0; i < 16; i++) o[i] = (n[2 * i] & 0xff) + ((long) (n[2 * i + 1] & 0xff) << 8);
        o[15] &= 0x7fff;
    }

    private static void add(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] + b[i]; }

    private static void sub(long[] o, long[] a, long[] b) { for (int i = 0; i < 16; i++) o[i] = a[i] - b[i]; }

    private static void mul(long[] o, long[] a, long[] b) {
        long[] t = new long[31];
        for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) t[i + j] += a[i] * b[j];
        for (int i = 0; i < 15; i++) t[i] += 38 * t[i + 16];
        System.arraycopy(t, 0, o, 0, 16);
        carry(o);
        carry(o);
    }

    /** o = i^(p-2): a fixed chain of squarings and products. */
    private static void invert(long[] o, long[] i) {
        long[] c = i.clone();
        for (int a = 253; a >= 0; a--) {
            mul(c, c, c);
            if (a != 2 && a != 4) mul(c, c, i);
        }
        System.arraycopy(c, 0, o, 0, 16);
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
