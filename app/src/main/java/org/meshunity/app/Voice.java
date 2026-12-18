// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Voicetastic v3 framing, AMR-NB handling and Reed–Solomon erasure recovery. */
final class Voice {
    static final int HEADER = 16, DATA = 0, PARITY = 1, NACK = 2;
    static final int MT_FRAME = 231, MT_DIRECT_FRAME = 208, MC_GROUP_FRAME = 156, MC_DIRECT_FRAME = 96;
    static final byte[] AMR = Wire.utf("#!AMR\n");
    static final int[] BITRATES = {4750, 5150, 5900, 6700, 7400, 7950, 10200, 12200};
    private static final int[] AMR_BYTES = {13, 14, 16, 18, 20, 21, 27, 32, 6, 0, 0, 0, 0, 0, 0, 1};

    static final class Frame {
        final int type, id, codec, bitrate, sequence, index, total, parity;
        final boolean end;
        final byte[] body;

        Frame(int type, int id, int codec, int bitrate, int sequence, int index, int total,
              int parity, boolean end, byte[] body) {
            this.type = type;
            this.id = id;
            this.codec = codec;
            this.bitrate = bitrate;
            this.sequence = sequence;
            this.index = index;
            this.total = total;
            this.parity = parity;
            this.end = end;
            this.body = body;
        }

        byte[] encode() {
            byte[] bytes = new byte[HEADER + body.length];
            bytes[0] = 3;
            bytes[1] = (byte) (type << 6 | (end ? 16 : 0));
            bytes[2] = (byte) (id >>> 24);
            bytes[3] = (byte) (id >>> 16);
            bytes[4] = (byte) (id >>> 8);
            bytes[5] = (byte) id;
            bytes[6] = (byte) codec;
            bytes[7] = (byte) bitrate;
            bytes[8] = (byte) sequence;
            bytes[9] = (byte) index;
            bytes[10] = (byte) total;
            bytes[11] = (byte) parity;
            System.arraycopy(tag(bytes), 0, bytes, 12, 4);
            System.arraycopy(body, 0, bytes, HEADER, body.length);
            return bytes;
        }
    }

    static Frame parse(byte[] bytes) throws IOException {
        if (bytes.length <= HEADER || bytes.length > MT_FRAME || bytes[0] != 3) throw new IOException(Text.get(R.string.codec_voice_bad_frame));
        int flags = Wire.u(bytes[1]);
        int type = flags >>> 6;
        int codec = Wire.u(bytes[6]);
        int bitrate = Wire.u(bytes[7]);
        int index = Wire.u(bytes[9]);
        int total = Wire.u(bytes[10]);
        int parity = Wire.u(bytes[11]);
        if ((flags & 0x2f) != 0 || type > NACK || codec > MimiClip.CODEC || total == 0 || parity > 128
                || (type == DATA && index >= total) || (type == PARITY && index >= parity)
                || (type == NACK && index != 0) || !MessageDigest.isEqual(tag(bytes), Arrays.copyOfRange(bytes, 12, 16))) {
            throw new IOException(Text.get(R.string.codec_voice_bad_header));
        }
        byte[] body = Arrays.copyOfRange(bytes, HEADER, bytes.length);
        if (type == NACK && (body.length != 2 + (total + 7) / 8 || body[0] != 1 || (body[1] & 254) != 0)) {
            throw new IOException(Text.get(R.string.codec_voice_bad_bitmap));
        }
        int id = Integer.reverseBytes(Wire.i32(bytes, 2));
        return new Frame(type, id, codec, bitrate, Wire.u(bytes[8]), index, total, parity, (flags & 16) != 0, body);
    }

    static int recordingLimit(int seconds, int bitrate, int frameLimit) {
        int available = (frameLimit - HEADER) * 255;
        return Math.max(1, Math.min(seconds, available / amrByteRate(bitrate)));
    }

    /** Length of an AMR-NB file in milliseconds: one 20 ms frame per table-of-contents byte. */
    static long amrMillis(byte[] amr) {
        int pos = AMR.length, frames = 0;
        while (pos < amr.length) {
            int length = AMR_BYTES[(amr[pos] >>> 3) & 15];
            if (length == 0) break;
            pos += length;
            frames++;
        }
        return frames * 20L;
    }

    static int amrByteRate(int bitrate) {
        int mode = 0;
        for (int i = 0; i < BITRATES.length; i++) if (BITRATES[i] == bitrate) mode = i;
        return AMR_BYTES[mode] * 50;
    }

    /** Fragments needed for {@code bytes} of encoded audio on a link, before group parity. */
    static int fragments(int bytes, int frameLimit) {
        return (bytes + frameLimit - HEADER - 1) / (frameLimit - HEADER);
    }

    static Frame receipt(Frame reference) {
        byte[] bitmap = new byte[2 + (reference.total + 7) / 8];
        bitmap[0] = 1;
        return new Frame(NACK, reference.id, reference.codec, reference.bitrate, reference.sequence,
                0, reference.total, reference.parity, false, bitmap);
    }

    static List<Frame> split(byte[] file, int frameLimit, int id, int sequence, boolean group) throws IOException {
        if (AudioDecClip.matches(file)) {
            return splitBody(AudioDecClip.toWire(file), frameLimit, id, sequence, group,
                    AudioDecClip.CODEC, AudioDecClip.profileOf(file));
        }
        if (ImageClip.matches(file)) {
            return splitBody(ImageClip.toWire(file), frameLimit, id, sequence, group, ImageClip.CODEC, ImageClip.WEBP);
        }
        if (Codec2Clip.matches(file)) {
            return splitBody(Codec2Clip.toWire(file), frameLimit, id, sequence, group, Codec2Clip.CODEC, Codec2Clip.profileOf(file));
        }
        if (LyraClip.matches(file)) {
            return splitBody(LyraClip.toWire(file), frameLimit, id, sequence, group, LyraClip.CODEC, LyraClip.PROFILE);
        }
        if (MimiClip.matches(file)) {
            return splitBody(MimiClip.toWire(file), frameLimit, id, sequence, group, MimiClip.CODEC, MimiClip.PROFILE);
        }
        if (file.length <= AMR.length || !Arrays.equals(Arrays.copyOf(file, AMR.length), AMR)) {
            throw new IOException(Text.get(R.string.codec_amr_empty));
        }
        int firstMode = -1;
        for (int at = AMR.length; at < file.length;) {
            int mode = (file[at] >>> 3) & 15;
            int length = AMR_BYTES[mode];
            if (length == 0 || at + length > file.length) throw new IOException(Text.get(R.string.codec_amr_truncated));
            if (firstMode == -1 && mode < 8) firstMode = mode;
            at += length;
        }
        return splitBody(Arrays.copyOfRange(file, AMR.length, file.length), frameLimit, id, sequence, group,
                0, Math.max(0, firstMode));
    }

    private static List<Frame> splitBody(byte[] body, int frameLimit, int id, int sequence, boolean group,
                                         int codec, int mode) throws IOException {
        int budget = frameLimit - HEADER;
        if (budget < 16 || frameLimit > MT_FRAME) throw new IOException(Text.get(R.string.codec_bad_fragment_limit));
        int count = (body.length + budget - 1) / budget;
        if (count > 255) throw new IOException(Text.get(R.string.codec_too_long_for_link));
        int parity = group && count > 1 ? Math.min(256 - count, count >= 10 ? 2 : 1) : 0;
        List<Frame> frames = new ArrayList<>(count + parity);
        byte[][] shards = new byte[count][];
        for (int i = 0; i < count; i++) {
            int start = i * budget;
            shards[i] = Arrays.copyOfRange(body, start, Math.min(body.length, start + budget));
            frames.add(new Frame(DATA, id, codec, mode, sequence & 255, i, count, parity, i == count - 1 && parity == 0, shards[i]));
        }
        for (int i = 0; i < parity; i++) {
            frames.add(new Frame(PARITY, id, codec, mode, sequence & 255, i, count, parity, i == parity - 1,
                    ReedSolomon.parity(shards, i, budget)));
        }
        return frames;
    }

    static final class Assembly {
        final Frame first;
        final byte[][] shards;
        final byte[][] parityShards = new byte[128][];
        final long created;
        long last;
        int have, parityHave, chunkSize, parityCount;
        int requests, highest = -1;
        long lastRequest;
        /** The sender finished: the frame marked last, or a frame heard again (a probe or a resend) arrived. */
        boolean endSeen, progressSent;

        Assembly(Frame first, long now) {
            this.first = first;
            shards = new byte[first.total][];
            created = last = now;
            parityCount = first.parity;
        }

        boolean accept(Frame frame, long now) {
            if (frame.type == NACK || frame.id != first.id || frame.total != first.total || frame.codec != first.codec
                    || frame.sequence != first.sequence || frame.bitrate != first.bitrate || frame.parity < first.parity) return false;
            boolean finalData = frame.type == DATA && frame.index == shards.length - 1;
            if (!finalData) {
                if (frame.body.length < 16 || (chunkSize != 0 && frame.body.length != chunkSize)) return false;
                if (shards[shards.length - 1] != null && shards[shards.length - 1].length > frame.body.length) return false;
                chunkSize = frame.body.length;
            } else if (chunkSize > 0 && frame.body.length > chunkSize) return false;
            parityCount = Math.max(parityCount, frame.parity);
            boolean again = frame.type == DATA ? shards[frame.index] != null : parityShards[frame.index] != null;
            if (frame.end || again) endSeen = true;
            if (frame.type == DATA) highest = Math.max(highest, frame.index);
            if (frame.type == DATA && shards[frame.index] == null) {
                shards[frame.index] = frame.body;
                have++;
                last = now;
            }
            if (frame.type == PARITY && parityShards[frame.index] == null) {
                parityShards[frame.index] = frame.body;
                parityHave++;
                last = now;
            }
            if (have < shards.length && shards[shards.length - 1] != null && chunkSize > 0
                    && shards.length - have <= Math.min(parityHave, 16)) {
                int recovered = ReedSolomon.recover(shards, parityShards, chunkSize);
                have += recovered;
            }
            return have == shards.length;
        }

        Frame nack() {
            byte[] bitmap = new byte[2 + (shards.length + 7) / 8];
            bitmap[0] = 1;
            for (int i = 0; i < shards.length; i++) {
                if (shards[i] == null) bitmap[2 + i / 8] |= (byte) (128 >>> (i % 8));
            }
            return new Frame(NACK, first.id, first.codec, first.bitrate, first.sequence, 0,
                    first.total, parityCount, false, bitmap);
        }

        /**
         * Midway report: the fragments missing before the highest one heard, so the sender resends them early. Null when
         * nothing is missing yet: an empty bitmap would read as "all received".
         */
        Frame gaps() {
            byte[] bitmap = new byte[2 + (shards.length + 7) / 8];
            bitmap[0] = 1;
            boolean any = false;
            for (int i = 0; i < highest; i++) {
                if (shards[i] == null) { bitmap[2 + i / 8] |= (byte) (128 >>> (i % 8)); any = true; }
            }
            return any ? new Frame(NACK, first.id, first.codec, first.bitrate, first.sequence, 0, first.total, parityCount, false, bitmap) : null;
        }

        byte[] body() {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            for (byte[] shard : shards) {
                if (shard == null) break;
                body.write(shard, 0, shard.length);
            }
            return body.toByteArray();
        }

        byte[] amr() {
            byte[] assembled = body();
            // A peer may cut at byte boundaries. Only return whole, valid AMR frames.
            int lastFrame = 0;
            for (int pos = 0; pos < assembled.length;) {
                int length = AMR_BYTES[(assembled[pos] >>> 3) & 15];
                if (length == 0 || pos + length > assembled.length) break;
                pos += length;
                lastFrame = pos;
            }
            return Wire.join(AMR, Arrays.copyOf(assembled, lastFrame));
        }
    }

    private static byte[] tag(byte[] header) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(header, 0, 12);
            return Arrays.copyOf(digest.digest(), 4);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
