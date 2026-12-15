// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Password-sealed files: the backup exported by the user and the copy kept in the phone's shared storage.
 *
 * <p>Layout: a 36-byte header (magic "MUSEAL01", PBKDF2 iteration count, 16-byte salt, 8-byte nonce prefix) and
 * then chunks of at most 64 KiB, each {@code flag (1 = last) | length (4) | AES-256-GCM ciphertext and tag}. The
 * nonce is the prefix and the chunk index; the header, the index and the flag are authenticated with each chunk,
 * so chunks cannot be reordered, dropped or cut short without the read failing. The key comes from the password
 * through PBKDF2-HMAC-SHA256.
 */
final class Seal {
    static final int ITERATIONS = 200_000, MIN_PASSWORD = 8;
    private static final byte[] MAGIC = "MUSEAL01".getBytes(StandardCharsets.US_ASCII);
    private static final int HEADER = 36, CHUNK = 64 * 1024, TAG = 16, SALT = 16, PREFIX = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The password does not open the file (or the file was changed). */
    static final class WrongPassword extends IOException {
        WrongPassword() { super(Text.get(R.string.seal_wrong_password)); }
    }

    /** A key derived from a password, with the salt and iteration count that rebuild it. */
    static final class Key {
        final byte[] salt;
        final int iterations;
        final SecretKey secret;

        Key(byte[] salt, int iterations, SecretKey secret) {
            this.salt = salt.clone();
            this.iterations = iterations;
            this.secret = secret;
        }

        /** Saved form for the app's private preferences. */
        String encode() {
            Base64.Encoder b64 = Base64.getEncoder();
            return iterations + ":" + b64.encodeToString(salt) + ":" + b64.encodeToString(secret.getEncoded());
        }

        static Key decode(String saved) {
            if (saved == null) return null;
            String[] parts = saved.split(":");
            if (parts.length != 3) return null;
            try {
                Base64.Decoder b64 = Base64.getDecoder();
                byte[] raw = b64.decode(parts[2]);
                return raw.length == 32 ? new Key(b64.decode(parts[1]), Integer.parseInt(parts[0]), new SecretKeySpec(raw, "AES")) : null;
            } catch (IllegalArgumentException damaged) {
                return null;
            }
        }
    }

    /** The plain header of a sealed file. */
    static final class Header {
        final byte[] bytes, salt;
        final int iterations;

        private Header(byte[] bytes) {
            this.bytes = bytes;
            this.iterations = ByteBuffer.wrap(bytes, 8, 4).getInt();
            this.salt = Arrays.copyOfRange(bytes, 12, 12 + SALT);
        }

        /** True when {@code key} was derived with this file's salt and iteration count. */
        boolean matches(Key key) { return key != null && key.iterations == iterations && MessageDigest.isEqual(key.salt, salt); }
    }

    private Seal() { }

    /** A new key with a fresh salt. */
    static Key newKey(char[] password) throws IOException {
        byte[] salt = new byte[SALT];
        RANDOM.nextBytes(salt);
        return derive(password, salt, ITERATIONS);
    }

    /** The key a file's header asks for. */
    static Key keyFor(Header header, char[] password) throws IOException { return derive(password, header.salt, header.iterations); }

    static Key derive(char[] password, byte[] salt, int iterations) throws IOException {
        if (iterations < 10_000 || iterations > 10_000_000) throw new IOException(Text.get(R.string.seal_damaged));
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            try { return new Key(salt, iterations, new SecretKeySpec(raw, "AES")); }
            finally { Arrays.fill(raw, (byte) 0); }
        } catch (GeneralSecurityException unavailable) {
            throw new IOException(unavailable.getMessage(), unavailable);
        } finally {
            spec.clearPassword();
        }
    }

    /** True when the stream starts with a sealed header. Needs mark support; the position is left unchanged. */
    static boolean sealed(InputStream in) throws IOException {
        in.mark(MAGIC.length);
        byte[] start = new byte[MAGIC.length];
        int read = 0;
        try {
            while (read < start.length) {
                int n = in.read(start, read, start.length - read);
                if (n < 0) return false;
                read += n;
            }
            return Arrays.equals(start, MAGIC);
        } finally {
            in.reset();
        }
    }

    /** Reads the header at the start of a sealed stream. */
    static Header header(InputStream in) throws IOException {
        byte[] bytes = new byte[HEADER];
        try { new DataInputStream(in).readFully(bytes); }
        catch (EOFException tooShort) { throw new IOException(Text.get(R.string.seal_damaged)); }
        if (!Arrays.equals(Arrays.copyOf(bytes, MAGIC.length), MAGIC)) throw new IOException(Text.get(R.string.seal_damaged));
        return new Header(bytes);
    }

    /** Writes a sealed stream into {@code out}; closing the returned stream writes the last chunk and closes {@code out}. */
    static OutputStream output(OutputStream out, Key key) throws IOException {
        byte[] header = new byte[HEADER];
        System.arraycopy(MAGIC, 0, header, 0, MAGIC.length);
        ByteBuffer.wrap(header, 8, 4).putInt(key.iterations);
        System.arraycopy(key.salt, 0, header, 12, SALT);
        byte[] prefix = new byte[PREFIX];
        RANDOM.nextBytes(prefix);
        System.arraycopy(prefix, 0, header, 12 + SALT, PREFIX);
        out.write(header);
        return new Writer(out, key, header);
    }

    /**
     * Reads a sealed stream whose header was already read. The first chunk is opened at once, so a wrong password
     * fails here with {@link WrongPassword}.
     */
    static InputStream input(InputStream in, Header header, Key key) throws IOException {
        if (!header.matches(key)) throw new WrongPassword();
        return new Reader(in, header, key);
    }

    private static Cipher cipher(int mode, Key key, byte[] header, int index, boolean last) throws IOException {
        byte[] nonce = new byte[12];
        System.arraycopy(header, 12 + SALT, nonce, 0, PREFIX);
        ByteBuffer.wrap(nonce, PREFIX, 4).putInt(index);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key.secret, new GCMParameterSpec(TAG * 8, nonce));
            cipher.updateAAD(header);
            cipher.updateAAD(ByteBuffer.allocate(5).putInt(index).put((byte) (last ? 1 : 0)).array());
            return cipher;
        } catch (GeneralSecurityException unavailable) {
            throw new IOException(unavailable.getMessage(), unavailable);
        }
    }

    private static final class Writer extends FilterOutputStream {
        private final Key key;
        private final byte[] header, buffer = new byte[CHUNK];
        private int filled, index;
        private boolean closed;

        Writer(OutputStream out, Key key, byte[] header) {
            super(out);
            this.key = key;
            this.header = header;
        }

        @Override public void write(int b) throws IOException { write(new byte[]{(byte) b}, 0, 1); }

        @Override public void write(byte[] data, int offset, int length) throws IOException {
            if (closed) throw new IOException("closed");
            while (length > 0) {
                // A full buffer is sent only once more data arrives, so the last chunk is always known on close.
                if (filled == CHUNK) emit(false);
                int n = Math.min(length, CHUNK - filled);
                System.arraycopy(data, offset, buffer, filled, n);
                filled += n;
                offset += n;
                length -= n;
            }
        }

        private void emit(boolean last) throws IOException {
            if (index == Integer.MAX_VALUE) throw new IOException("too large");
            byte[] sealed;
            try { sealed = cipher(Cipher.ENCRYPT_MODE, key, header, index, last).doFinal(buffer, 0, filled); }
            catch (GeneralSecurityException failed) { throw new IOException(failed.getMessage(), failed); }
            out.write(last ? 1 : 0);
            out.write(ByteBuffer.allocate(4).putInt(sealed.length).array());
            out.write(sealed);
            index++;
            filled = 0;
        }

        @Override public void flush() throws IOException { out.flush(); }

        @Override public void close() throws IOException {
            if (closed) return;
            closed = true;
            try {
                emit(true);
                out.flush();
            } finally {
                Arrays.fill(buffer, (byte) 0);
                out.close();
            }
        }
    }

    private static final class Reader extends InputStream {
        private final DataInputStream in;
        private final Key key;
        private final byte[] header;
        private byte[] plain = new byte[0];
        private int position, index;
        private boolean ended;

        Reader(InputStream in, Header header, Key key) throws IOException {
            this.in = new DataInputStream(in);
            this.key = key;
            this.header = header.bytes;
            next();
        }

        private void next() throws IOException {
            int flag, length;
            try {
                flag = in.readUnsignedByte();
                length = in.readInt();
            } catch (EOFException cut) {
                throw new IOException(Text.get(R.string.seal_damaged));
            }
            if (flag > 1 || length < TAG || length > CHUNK + TAG) throw new IOException(Text.get(R.string.seal_damaged));
            byte[] sealed = new byte[length];
            try { in.readFully(sealed); }
            catch (EOFException cut) { throw new IOException(Text.get(R.string.seal_damaged)); }
            try {
                plain = cipher(Cipher.DECRYPT_MODE, key, header, index, flag == 1).doFinal(sealed);
            } catch (AEADBadTagException rejected) {
                if (index == 0) throw new WrongPassword();
                throw new IOException(Text.get(R.string.seal_damaged));
            } catch (GeneralSecurityException failed) {
                throw new IOException(failed.getMessage(), failed);
            }
            position = 0;
            index++;
            if (flag == 1) {
                ended = true;
                if (in.read() >= 0) throw new IOException(Text.get(R.string.seal_damaged));
            }
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override public int read(byte[] target, int offset, int length) throws IOException {
            if (length == 0) return 0;
            while (position == plain.length) {
                if (ended) return -1;
                next();
            }
            int n = Math.min(length, plain.length - position);
            System.arraycopy(plain, position, target, offset, n);
            position += n;
            return n;
        }

        @Override public void close() throws IOException { in.close(); }
    }

    /** Seals bytes in memory (tests and small files). */
    static byte[] seal(byte[] data, Key key) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (OutputStream sealed = output(out, key)) { sealed.write(data); }
        return out.toByteArray();
    }
}
