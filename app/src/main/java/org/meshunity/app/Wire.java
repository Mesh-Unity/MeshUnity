// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

final class Wire {
    enum Network {
        MESHTASTIC("Meshtastic", 0x94, 0xc3, 0x94, 0xc3, 512),
        MESHCORE("MeshCore", 0x3c, -1, 0x3e, -1, 176);

        final String title;
        final int outStart, outSecond, inStart, inSecond, maxHost;

        Network(String title, int outStart, int outSecond, int inStart, int inSecond, int maxHost) {
            this.title = title;
            this.outStart = outStart;
            this.outSecond = outSecond;
            this.inStart = inStart;
            this.inSecond = inSecond;
            this.maxHost = maxHost;
        }

        byte[] frame(byte[] packet) throws IOException {
            if (packet.length == 0 || packet.length > maxHost) throw new IOException("Quadro excede o limite");
            int n = packet.length;
            byte[] head = outSecond == -1
                    ? new byte[]{(byte) outStart, (byte) n, (byte) (n >>> 8)}
                    : new byte[]{(byte) outStart, (byte) outSecond, (byte) (n >>> 8), (byte) n};
            return join(head, packet);
        }
    }

    static final class Stream {
        private final Network network;
        private final Consumer<byte[]> read;
        private final byte[] data;
        private int state, length, offset;

        Stream(Network network, Consumer<byte[]> read) {
            this.network = network;
            this.read = read;
            data = new byte[network.maxHost];
        }

        void accept(byte[] bytes, int count) {
            for (int i = 0; i < count; i++) {
                int value = u(bytes[i]);
                switch (state) {
                    case 0:
                        if (value == network.inStart) state = network.inSecond == -1 ? 2 : 1;
                        break;
                    case 1:
                        if (value == network.inSecond) state = 2;
                        else if (value != network.inStart) state = 0;
                        break;
                    case 2:
                        length = value;
                        state = 3;
                        break;
                    case 3:
                        length = network.inSecond == -1 ? length | value << 8 : length << 8 | value;
                        offset = 0;
                        state = length > 0 && length <= data.length ? 4 : 0;
                        break;
                    default:
                        data[offset++] = bytes[i];
                        if (offset == length) {
                            state = 0;
                            read.accept(Arrays.copyOf(data, length));
                        }
                }
            }
        }
    }

    static final class Proto {
        private final Map<Integer, Object> fields = new HashMap<>();
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        static Proto parse(byte[] bytes) throws IOException {
            Proto message = new Proto();
            int[] position = {0};
            while (position[0] < bytes.length) {
                long tag = readVar(bytes, position);
                long number = tag >>> 3;
                if (number == 0 || number > 536870911) throw new IOException("Campo protobuf inválido");
                int field = (int) number;
                int start = position[0];
                switch ((int) tag & 7) {
                    case 0:
                        message.fields.put(field, readVar(bytes, position));
                        break;
                    case 1:
                        advance(bytes, position, 8);
                        break;
                    case 2:
                        long length = readVar(bytes, position);
                        if (length < 0 || length > bytes.length - position[0]) throw new IOException("Tamanho inválido");
                        start = position[0];
                        advance(bytes, position, (int) length);
                        message.fields.put(field, Arrays.copyOfRange(bytes, start, position[0]));
                        break;
                    case 5:
                        advance(bytes, position, 4);
                        message.fields.put(field, Integer.toUnsignedLong(i32(bytes, start)));
                        break;
                    default:
                        throw new IOException("Tipo protobuf desconhecido");
                }
            }
            return message;
        }

        int number(int field) {
            Object value = fields.get(field);
            return value instanceof Long ? ((Long) value).intValue() : 0;
        }

        boolean has(int field) { return fields.containsKey(field); }

        byte[] bytes(int field) {
            Object value = fields.get(field);
            return value instanceof byte[] ? (byte[]) value : new byte[0];
        }

        Proto sub(int field) throws IOException { return parse(bytes(field)); }

        Proto value(int field, int value) {
            var((long) field << 3);
            var(Integer.toUnsignedLong(value));
            return this;
        }

        Proto fixed(int field, int value) {
            var((long) field << 3 | 5);
            byte[] bytes = le(value);
            out.write(bytes, 0, bytes.length);
            return this;
        }

        Proto blob(int field, byte[] value) {
            var((long) field << 3 | 2);
            var(value.length);
            out.write(value, 0, value.length);
            return this;
        }

        byte[] encode() { return out.toByteArray(); }

        /**
         * Copies an encoded message without the given fields (every occurrence) and appends {@code replacement}.
         * Unknown, repeated and 64-bit fields are kept byte for byte, so a radio config section can be edited
         * one field at a time without resetting the rest when it is sent back whole.
         */
        static byte[] replace(byte[] message, Proto replacement, int... fields) throws IOException {
            ByteArrayOutputStream copy = new ByteArrayOutputStream();
            int[] position = {0};
            while (position[0] < message.length) {
                int start = position[0];
                long tag = readVar(message, position);
                long number = tag >>> 3;
                if (number == 0 || number > 536870911) throw new IOException("Campo protobuf inválido");
                switch ((int) tag & 7) {
                    case 0: readVar(message, position); break;
                    case 1: advance(message, position, 8); break;
                    case 2:
                        long length = readVar(message, position);
                        if (length < 0 || length > message.length - position[0]) throw new IOException("Tamanho inválido");
                        advance(message, position, (int) length);
                        break;
                    case 5: advance(message, position, 4); break;
                    default: throw new IOException("Tipo protobuf desconhecido");
                }
                boolean dropped = false;
                for (int field : fields) dropped |= field == number;
                if (!dropped) copy.write(message, start, position[0] - start);
            }
            byte[] extra = replacement.encode();
            copy.write(extra, 0, extra.length);
            return copy.toByteArray();
        }

        private void var(long value) {
            while ((value & ~127L) != 0) {
                out.write((int) value & 127 | 128);
                value >>>= 7;
            }
            out.write((int) value);
        }

        private static long readVar(byte[] bytes, int[] position) throws IOException {
            long value = 0;
            for (int shift = 0; shift <= 63 && position[0] < bytes.length; shift += 7) {
                int next = u(bytes[position[0]++]);
                if (shift == 63 && next > 1) throw new IOException("Varint inválido");
                value |= (long) (next & 127) << shift;
                if ((next & 128) == 0) return value;
            }
            throw new IOException("Varint incompleto");
        }

        private static void advance(byte[] bytes, int[] position, int size) throws IOException {
            if (size > bytes.length - position[0]) throw new IOException("Campo incompleto");
            position[0] += size;
        }
    }

    static int u(byte value) { return value & 255; }

    static int i32(byte[] data, int p) {
        return u(data[p]) | u(data[p + 1]) << 8 | u(data[p + 2]) << 16 | u(data[p + 3]) << 24;
    }

    static byte[] le(int value) {
        return new byte[]{(byte) value, (byte) (value >>> 8), (byte) (value >>> 16), (byte) (value >>> 24)};
    }

    static byte[] join(byte[] left, byte[] right) {
        byte[] result = Arrays.copyOf(left, left.length + right.length);
        System.arraycopy(right, 0, result, left.length, right.length);
        return result;
    }

    static String str(byte[] value) { return new String(value, StandardCharsets.UTF_8); }
    static byte[] utf(String value) { return value.getBytes(StandardCharsets.UTF_8); }

    static String stringAt(byte[] data, int start, int until) {
        int end = start;
        while (end < Math.min(until, data.length) && data[end] != 0) end++;
        return new String(data, start, end - start, StandardCharsets.UTF_8);
    }

    static String hex(byte[] data, int start, int count) {
        char[] result = new char[count * 2];
        String digits = "0123456789abcdef";
        for (int i = 0; i < count; i++) {
            int b = u(data[start + i]);
            result[2 * i] = digits.charAt(b >>> 4);
            result[2 * i + 1] = digits.charAt(b & 15);
        }
        return new String(result);
    }

    static byte[] fromHex(String value) {
        if ((value.length() & 1) != 0) throw new IllegalArgumentException("Identificador inválido");
        byte[] bytes = new byte[value.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int high = Character.digit(value.charAt(i * 2), 16);
            int low = Character.digit(value.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException("Identificador inválido");
            bytes[i] = (byte) (high * 16 + low);
        }
        return bytes;
    }
}
