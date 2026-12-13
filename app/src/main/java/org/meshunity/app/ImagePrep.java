// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Turns a photo into an {@link ImageClip} (small WebP plus preview) and back into bitmaps for the bubble. */
final class ImagePrep {
    /** Sizes offered: longest side in pixels and the most bytes of WebP. */
    static final int[][] SIZES = {{120, 1000}, {160, 1800}, {240, 3400}};
    static final String[] SIZE_NAMES = {"Leve", "Normal", "Detalhada"};

    /** Reads a picked picture at most about 1600 px wide, turned upright from its EXIF orientation. */
    static Bitmap load(Context context, Uri uri) throws IOException {
        BitmapFactory.Options size = new BitmapFactory.Options();
        size.inJustDecodeBounds = true;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Imagem indisponível");
            BitmapFactory.decodeStream(in, null, size);
        }
        if (size.outWidth <= 0 || size.outHeight <= 0) throw new IOException("Arquivo de imagem não reconhecido");
        size.inJustDecodeBounds = false;
        size.inSampleSize = 1;
        while (Math.max(size.outWidth, size.outHeight) / size.inSampleSize > 1600) size.inSampleSize *= 2;
        Bitmap bitmap;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            bitmap = BitmapFactory.decodeStream(in, null, size);
        }
        if (bitmap == null) throw new IOException("Arquivo de imagem não reconhecido");
        int degrees = 0;
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int orientation = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                degrees = orientation == 6 ? 90 : orientation == 3 ? 180 : orientation == 8 ? 270 : 0;
            }
        } catch (IOException | RuntimeException noExif) { degrees = 0; }
        if (degrees == 0) return bitmap;
        Matrix turn = new Matrix();
        turn.postRotate(degrees);
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), turn, true);
    }

    /** Name shown in Ajustes for the way pictures are prepared. */
    static final String ALGORITHM = "LoRa 0.4-mod";
    /** Grey pictures carry no colour, so they get this share of the byte budget: about 30% fewer packets. */
    static final int GRAY_PERCENT = 70;
    private static final float[] FACTORS = {1.8f, 1.5f, 1.25f, 1.0f, 0.8f, 0.65f, 0.5f};

    /**
     * LoRa 0.4-mod. The picture is reduced by area averaging and lightly sharpened; then each candidate size (0.8× to
     * 1.8× the nominal side) gets the best WebP quality that fits {@code budget}, is decoded back and compared with the
     * photo. The closest one is sent: the same packets carry more detail, and text stays readable.
     */
    static byte[] encode(Bitmap source, int side, int budget, boolean gray) throws IOException {
        Bitmap src = gray ? grayscale(source) : source;
        if (gray) {
            // Lighter when it fits; a picture too busy for the smaller budget keeps the whole one.
            // A picture that would shrink below 0.8× the nominal side keeps the whole budget instead.
            try {
                byte[] lighter = encode(src, side, budget * GRAY_PERCENT / 100);
                ImageClip clip = ImageClip.decode(lighter);
                if (Math.max(clip.width, clip.height) >= side * 4 / 5) return lighter;
            } catch (IOException tooBusy) { }
            return encode(src, side, budget);
        }
        return encode(src, side, budget);
    }

    private static byte[] encode(Bitmap src, int side, int budget) throws IOException {
        int longest = Math.max(src.getWidth(), src.getHeight());
        float refScale = Math.min(1f, side * 2f / longest);
        int refW = Math.max(8, Math.round(src.getWidth() * refScale)), refH = Math.max(8, Math.round(src.getHeight() * refScale));
        int[] reference = luma(scaled(src, refW, refH));
        byte[] best = null;
        Bitmap bestSmall = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (float factor : FACTORS) {
            int target = Math.min(Math.min(longest, ImageClip.MAX_SIDE), Math.round(side * factor));
            float scale = target / (float) longest;
            int width = Math.max(8, Math.round(src.getWidth() * scale)), height = Math.max(8, Math.round(src.getHeight() * scale));
            Bitmap small = sharpen(scaled(src, width, height));
            byte[] found = null;
            for (int low = 5, high = 90; low <= high;) {
                int quality = (low + high) >>> 1;
                byte[] webp = webp(small, quality);
                if (webp.length <= budget) { found = webp; low = quality + 1; } else high = quality - 1;
            }
            if (found == null) continue;
            Bitmap back = BitmapFactory.decodeByteArray(found, 0, found.length);
            if (back == null) continue;
            double score = psnr(reference, luma(Bitmap.createScaledBitmap(back, refW, refH, true)));
            if (score > bestScore) { bestScore = score; best = found; bestSmall = small; }
        }
        if (best == null) throw new IOException("Não foi possível reduzir a imagem ao tamanho escolhido");
        return clip(bestSmall, best);
    }

    static Bitmap grayscale(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        android.graphics.ColorMatrix matrix = new android.graphics.ColorMatrix();
        matrix.setSaturation(0);
        paint.setColorFilter(new android.graphics.ColorMatrixColorFilter(matrix));
        new Canvas(out).drawBitmap(source, 0, 0, paint);
        return out;
    }

    private static int[] luma(Bitmap bitmap) {
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            pixels[i] = ((c >>> 16 & 255) * 299 + (c >>> 8 & 255) * 587 + (c & 255) * 114) / 1000;
        }
        return pixels;
    }

    private static double psnr(int[] a, int[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) { double d = a[i] - b[i]; sum += d * d; }
        return 10 * Math.log10(255.0 * 255.0 / Math.max(sum / a.length, 1e-6));
    }

    /** Light unsharp mask (3×3 blur, 45%, threshold 2): edges and letters survive the WebP a little better. */
    private static Bitmap sharpen(Bitmap bitmap) {
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] in = new int[w * h], out = new int[w * h];
        bitmap.getPixels(in, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int color = in[y * w + x], result = color & 0xff000000;
                for (int shift = 16; shift >= 0; shift -= 8) {
                    int sum = 0, weight = 0;
                    for (int dy = -1; dy <= 1; dy++) {
                        int yy = Math.min(h - 1, Math.max(0, y + dy));
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = Math.min(w - 1, Math.max(0, x + dx)), k = (dx == 0 ? 2 : 1) * (dy == 0 ? 2 : 1);
                            sum += (in[yy * w + xx] >>> shift & 255) * k;
                            weight += k;
                        }
                    }
                    int value = color >>> shift & 255, blur = sum / weight, detail = value - blur;
                    int sharp = Math.abs(detail) < 2 ? value : value + detail * 45 / 100;
                    result |= Math.max(0, Math.min(255, sharp)) << shift;
                }
                out[y * w + x] = result;
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }
    private static byte[] clip(Bitmap small, byte[] webp) throws IOException {
        int[] grid = ImageClip.previewSize(small.getWidth(), small.getHeight());
        Bitmap tiny = Bitmap.createScaledBitmap(small, grid[0], grid[1], true);
        int[] rgb = new int[grid[0] * grid[1]];
        tiny.getPixels(rgb, 0, grid[0], 0, 0, grid[0], grid[1]);
        return ImageClip.encode(small.getWidth(), small.getHeight(), grid[0], grid[1], ImageClip.packPreview(rgb), webp);
    }

    /** Smooth downscale in halving steps, so small pictures keep their detail. */
    private static Bitmap scaled(Bitmap source, int width, int height) {
        Bitmap current = source;
        while (current.getWidth() / 2 >= width && current.getHeight() / 2 >= height) {
            current = Bitmap.createScaledBitmap(current, current.getWidth() / 2, current.getHeight() / 2, true);
        }
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        canvas.drawColor(0xffffffff);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(current, null, new android.graphics.Rect(0, 0, width, height), paint);
        return out;
    }

    @SuppressWarnings("deprecation")
    private static byte[] webp(Bitmap bitmap, int quality) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= 30 ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        bitmap.compress(format, quality, out);
        return out.toByteArray();
    }

    /** The picture of a clip: the WebP when it is whole, otherwise the blurred preview at the picture's size. */
    static Bitmap bitmap(byte[] bytes) throws IOException {
        ImageClip clip = ImageClip.complete(bytes) ? ImageClip.decode(bytes) : ImageClip.header(bytes);
        if (clip.webp.length >= 12) {
            Bitmap picture = BitmapFactory.decodeByteArray(clip.webp, 0, clip.webp.length);
            if (picture != null) return picture;
        }
        return preview(clip);
    }

    static Bitmap preview(ImageClip clip) {
        int[] rgb = ImageClip.unpackPreview(clip.preview, clip.previewWidth * clip.previewHeight);
        for (int i = 0; i < rgb.length; i++) rgb[i] |= 0xff000000;
        Bitmap tiny = Bitmap.createBitmap(rgb, clip.previewWidth, clip.previewHeight, Bitmap.Config.ARGB_8888);
        // Two bilinear steps blur the cells into soft colour areas.
        Bitmap mid = Bitmap.createScaledBitmap(tiny, clip.previewWidth * 3, clip.previewHeight * 3, true);
        return Bitmap.createScaledBitmap(mid, clip.width, clip.height, true);
    }

    static boolean whole(byte[] bytes) { return ImageClip.complete(bytes); }

    private ImagePrep() { }
}
