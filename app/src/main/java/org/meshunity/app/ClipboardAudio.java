// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

public final class ClipboardAudio extends ContentProvider {
    static Uri save(Context context, byte[] audio, boolean wav) throws IOException {
        File dir = new File(context.getCacheDir(), "shared-clips");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException(Text.get(R.string.misc_temp_storage_unavailable));
        File[] old = dir.listFiles();
        if (old != null) for (File file : old) if (file.lastModified() + 86_400_000L < System.currentTimeMillis()) file.delete();
        String name = UUID.randomUUID() + (wav ? ".wav" : ".amr");
        Files.write(new File(dir, name).toPath(), audio);
        return Uri.parse("content://" + context.getPackageName() + ".audio/" + name);
    }

    @Override public boolean onCreate() { return true; }

    private File file(Uri uri) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (uri.getPathSegments().size() != 1 || name == null || !name.matches("[0-9a-f-]{36}\\.(amr|wav)")) {
            throw new FileNotFoundException();
        }
        return new File(new File(getContext().getCacheDir(), "shared-clips"), name);
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Somente leitura");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        return name != null && name.endsWith(".wav") ? "audio/wav" : "audio/amr";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        try {
            File result = file(uri);
            String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
            MatrixCursor cursor = new MatrixCursor(columns);
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String column : columns) {
                row.add(OpenableColumns.DISPLAY_NAME.equals(column) ? (result.getName().endsWith(".wav") ? "Mesh-Unity.wav" : "Mesh-Unity.amr")
                        : OpenableColumns.SIZE.equals(column) ? result.length() : null);
            }
            return cursor;
        } catch (FileNotFoundException e) { return null; }
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String selection, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { throw new UnsupportedOperationException(); }
}
