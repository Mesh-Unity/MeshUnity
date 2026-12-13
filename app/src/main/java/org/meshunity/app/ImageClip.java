// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Small picture sent over LoRa with the voice fragmentation (codec byte 7). Stored as MAGIC, width, height, CRC,
 * preview size and a tiny colour preview (12 bits a pixel, at most 6x6) followed by a WebP image. On the air the
 * magic is left out, so the preview travels in the first fragment: the receiver shows it blurred until the rest
 * arrives. Only Mesh Unity reads it.
 */
final class ImageClip {
    static final int CODEC = 7, WEBP = 1, FIXED = 13, MAX_SIDE = 640, MAX_BYTES = 6000;
    private static final int MAGIC = 0x4d554931; // MUI1

    final int width, height, previewWidth, previewHeight;
    final byte[] preview, webp;

    private ImageClip(int width, int height, int previewWidth, int previewHeight, byte[] preview, byte[] webp) {
        this.width = width;
        this.height = height;
        this.previewWidth = previewWidth;
        this.previewHeight = previewHeight;
        this.preview = preview;
        this.webp = webp;
    }

    static boolean matches(byte[] bytes) {
        return bytes != null && bytes.length >= Integer.BYTES && ByteBuffer.wrap(bytes).getInt() == MAGIC;
    }

    static int previewBytes(int previewWidth, int previewHeight) { return (previewWidth * previewHeight * 12 + 7) / 8; }

    /** Preview grid for a picture: about 30 cells, the longer side on the longer axis. */
    static int[] previewSize(int width, int height) {
        if (width >= height) return new int[]{6, Math.max(2, Math.min(6, Math.round(6f * height / width)))};
        return new int[]{Math.max(2, Math.min(6, Math.round(6f * width / height))), 6};
    }

    /** Packs 0xRRGGBB colours to 4 bits a channel. */
    static byte[] packPreview(int[] rgb) {
        byte[] packed = new byte[(rgb.length * 12 + 7) / 8];
        int bit = 0;
        for (int color : rgb) {
            int value = ((color >>> 20) & 15) << 8 | ((color >>> 12) & 15) << 4 | ((color >>> 4) & 15);
            for (int i = 11; i >= 0; i--, bit++) if ((value >>> i & 1) != 0) packed[bit / 8] |= (byte) (128 >>> (bit % 8));
        }
        return packed;
    }

    static int[] unpackPreview(byte[] packed, int count) {
        int[] rgb = new int[count];
        int bit = 0;
        for (int p = 0; p < count; p++) {
            int value = 0;
            for (int i = 0; i < 12; i++, bit++) value = value << 1 | ((packed[bit / 8] >>> (7 - bit % 8)) & 1);
            int r = value >>> 8 & 15, g = value >>> 4 & 15, b = value & 15;
            rgb[p] = (r * 17) << 16 | (g * 17) << 8 | b * 17;
        }
        return rgb;
    }

    static byte[] encode(int width, int height, int previewWidth, int previewHeight, byte[] preview, byte[] webp) throws IOException {
        if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE || previewWidth < 1 || previewHeight < 1
                || previewWidth > 6 || previewHeight > 6 || preview.length != previewBytes(previewWidth, previewHeight)
                || webp.length < 12 || webp.length > MAX_BYTES) throw new IOException(Text.get(R.string.codec_image_out_of_bounds));
        ByteBuffer clip = ByteBuffer.allocate(FIXED + preview.length + webp.length);
        clip.putInt(MAGIC).putShort((short) width).putShort((short) height).putInt(0)
                .put((byte) (previewWidth << 4 | previewHeight)).put(preview).put(webp);
        clip.putInt(8, checksum(clip.array()));
        return clip.array();
    }

    /** The whole picture, checked; a partial one (only its preview so far) is refused. */
    static ImageClip decode(byte[] bytes) throws IOException {
        ImageClip clip = header(bytes);
        if (clip.webp.length < 12 || ByteBuffer.wrap(bytes, 8, 4).getInt() != checksum(bytes)) {
            throw new IOException(Text.get(R.string.codec_image_incomplete));
        }
        return clip;
    }

    /** Size and preview, from a whole clip or from one that only has its first fragment. */
    static ImageClip header(byte[] bytes) throws IOException {
        if (!matches(bytes) || bytes.length < FIXED) throw new IOException(Text.get(R.string.codec_image_invalid));
        ByteBuffer clip = ByteBuffer.wrap(bytes);
        clip.getInt();
        int width = clip.getShort() & 0xffff, height = clip.getShort() & 0xffff;
        clip.getInt();
        int grid = clip.get() & 255, pw = grid >>> 4, ph = grid & 15;
        int previewLength = previewBytes(pw, ph);
        if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE || pw < 1 || ph < 1 || pw > 6 || ph > 6
                || bytes.length < FIXED + previewLength || bytes.length > FIXED + previewLength + MAX_BYTES) {
            throw new IOException(Text.get(R.string.codec_image_invalid));
        }
        return new ImageClip(width, height, pw, ph, Arrays.copyOfRange(bytes, FIXED, FIXED + previewLength),
                Arrays.copyOfRange(bytes, FIXED + previewLength, bytes.length));
    }

    /** True when the clip carries the whole picture (and not only the preview of the first fragment). */
    static boolean complete(byte[] bytes) {
        try { decode(bytes); return true; } catch (IOException partial) { return false; }
    }

    static byte[] fromWire(byte[] body) {
        return ByteBuffer.allocate(Integer.BYTES + body.length).putInt(MAGIC).put(body).array();
    }

    static byte[] toWire(byte[] clip) throws IOException {
        decode(clip);
        return Arrays.copyOfRange(clip, Integer.BYTES, clip.length);
    }

    /** The preview alone, from the first fragment of a picture still arriving; null when it is not there yet. */
    static byte[] partial(byte[] firstShard) {
        if (firstShard == null) return null;
        byte[] clip = fromWire(firstShard);
        try {
            ImageClip head = header(Arrays.copyOf(clip, Math.max(clip.length, FIXED + 54)));
            return clip.length < FIXED + head.preview.length ? null : Arrays.copyOf(clip, FIXED + head.preview.length);
        } catch (IOException incomplete) { return null; }
    }

    private static int checksum(byte[] bytes) {
        CRC32 crc = new CRC32();
        crc.update(bytes, Integer.BYTES, Integer.BYTES);
        crc.update(bytes, 12, bytes.length - 12);
        return (int) crc.getValue();
    }
}
