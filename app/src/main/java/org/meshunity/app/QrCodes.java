// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.IOException;
import java.util.Collections;

final class QrCodes {
    static Bitmap render(String value) throws IOException { return render(value, null); }

    /** The QR code of {@code value}; {@code level} null keeps ZXing's default error correction. */
    static Bitmap render(String value, com.google.zxing.qrcode.decoder.ErrorCorrectionLevel level) throws IOException {
        try {
            java.util.Map<com.google.zxing.EncodeHintType, Object> hints = new java.util.HashMap<>();
            if (level != null) hints.put(com.google.zxing.EncodeHintType.ERROR_CORRECTION, level);
            BitMatrix bits = new QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 600, 600, hints);
            int size = bits.getWidth();
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) pixels[y * size + x] = bits.get(x, y) ? Color.BLACK : Color.WHITE;
            }
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(pixels, 0, size, 0, 0, size, size);
            return bitmap;
        } catch (WriterException e) { throw new IOException(Text.get(R.string.link_qr_render_failed), e); }
    }

    static String read(Bitmap bitmap) throws IOException {
        if (bitmap == null) throw new IOException(Text.get(R.string.media_image_unavailable));
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        if (w <= 0 || h <= 0 || (long) w * h > 5_000_000) throw new IOException(Text.get(R.string.link_qr_too_big));
        int[] pixels = new int[w * h];
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h);
        BinaryBitmap input = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w, h, pixels)));
        try {
            return new QRCodeReader().decode(input, Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE)).getText();
        } catch (ReaderException e) { throw new IOException(Text.get(R.string.link_qr_not_found), e); }
    }
}
