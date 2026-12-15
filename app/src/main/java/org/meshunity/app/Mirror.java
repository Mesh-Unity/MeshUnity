// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.os.Environment;
import android.util.JsonReader;
import android.util.JsonToken;
import android.util.JsonWriter;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.TreeMap;

/**
 * Live copy of the app data in the phone's shared storage (Armazenamento interno/MeshUnity), kept outside the app
 * so it survives uninstalling. Holds the database, every preference (paired radios included) and the installed
 * voice codec packages. A fresh install that finds the copy restores it: the files are staged, the process
 * restarts, and {@link MeshApp} moves them in place before anything opens the database.
 *
 * <p>From format 2 the database and the preferences are sealed with a password the user chose ({@link Seal}); the
 * derived key stays in the app's private preferences, so the password is asked only to restore. Without a key the
 * copy is not written. Format 1 copies (plain, up to Build 111) can still be restored.
 */
final class Mirror {
    static final int FORMAT = 2;
    static final String DECIDED = "mirror-decided", KEY = "mirror-key", DECLINED = "mirror-declined";
    private static final String SEALED = ".enc";
    private static final String DATABASE = "mesh-unity.db", PREFS = "mesh-unity";
    private static final String[] CODECS = {"lyra.zip"};

    /** What a copy found in the shared storage says about itself. */
    static final class Info {
        final long time;
        final int schema, versionCode;
        final String versionName;
        final boolean sealed;

        Info(long time, int schema, int versionCode, String versionName, boolean sealed) {
            this.sealed = sealed;
            this.time = time;
            this.schema = schema;
            this.versionCode = versionCode;
            this.versionName = versionName;
        }
    }

    private Mirror() { }

    static File root() { return new File(Environment.getExternalStorageDirectory(), "MeshUnity"); }

    private static File data() { return new File(root(), "dados"); }

    private static File codecs() { return new File(root(), "codecs"); }

    /** Android 11+: "Acesso a todos os arquivos"; Android 8 to 10: the storage permission. */
    static boolean canAccess(Context context) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** The key that seals the copy, or null while the user has not chosen a password. */
    static Seal.Key key(SharedPreferences prefs) { return Seal.Key.decode(prefs.getString(KEY, null)); }

    /** True when the copy is kept: decided after install, sealed with a password and the storage reachable. */
    static boolean active(Context context, SharedPreferences prefs) {
        return prefs.getBoolean(DECIDED, false) && prefs.contains(KEY) && canAccess(context);
    }

    /** True when the shared storage still holds an unsealed copy (made by Build 111 or older). */
    static boolean plainLeft(Context context) {
        return canAccess(context) && (new File(data(), DATABASE).isFile() || new File(data(), "preferencias.json").isFile());
    }

    /** The copy in the shared storage, or null when there is none or it cannot be read. */
    static Info found(Context context) {
        if (!canAccess(context)) return null;
        File info = new File(data(), "info.json");
        if (!info.isFile()) return null;
        long time = 0;
        int schema = -1, versionCode = 0, format = -1;
        String versionName = "";
        try (JsonReader json = new JsonReader(new InputStreamReader(new FileInputStream(info), StandardCharsets.UTF_8))) {
            json.beginObject();
            while (json.hasNext()) {
                switch (json.nextName()) {
                    case "format": format = json.nextInt(); break;
                    case "time": time = json.nextLong(); break;
                    case "schema": schema = json.nextInt(); break;
                    case "versionCode": versionCode = json.nextInt(); break;
                    case "versionName": versionName = json.nextString(); break;
                    default: json.skipValue();
                }
            }
            json.endObject();
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
        boolean sealed = format == 2 && new File(data(), DATABASE + SEALED).isFile() && new File(data(), "preferencias.json" + SEALED).isFile();
        boolean plain = format == 1 && new File(data(), DATABASE).isFile();
        return (sealed || plain) && schema > 0 ? new Info(time, schema, versionCode, versionName, sealed) : null;
    }

    /** True while this install holds nothing worth keeping: no messages, contacts, nodes or groups. */
    static boolean pristine(Store store) {
        SQLiteDatabase db = store.getReadableDatabase();
        for (String table : new String[]{"chat", "contact", "node", "managed_group"}) {
            try (Cursor c = db.rawQuery("SELECT 1 FROM " + table + " LIMIT 1", null)) {
                if (c.moveToFirst()) return false;
            } catch (RuntimeException missing) { /* table absent in this schema */ }
        }
        return true;
    }

    /**
     * Writes the sealed copy. The database is read while a write transaction holds every other writer back, so the
     * main file and its write-ahead log are consistent with each other. Each file goes to a temporary name first;
     * once the sealed files are in place, an unsealed copy left by an older version is deleted.
     */
    static synchronized void save(Context context, Store store, SharedPreferences prefs) throws IOException {
        if (!canAccess(context)) throw new IOException(Text.get(R.string.link_mirror_no_access));
        Seal.Key key = key(prefs);
        if (key == null) throw new IOException(Text.get(R.string.app_copy_needs_password));
        File folder = data();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(Text.get(R.string.link_mirror_create_failed, folder));
        File source = context.getDatabasePath(DATABASE);
        File wal = new File(source.getPath() + "-wal");
        SQLiteDatabase db = store.getWritableDatabase();
        try (Cursor c = db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null)) { c.moveToFirst(); }
        catch (RuntimeException notWal) { /* rollback journal: the main file is complete */ }
        File copy = new File(folder, DATABASE + SEALED + ".tmp"), walCopy = new File(folder, DATABASE + "-wal" + SEALED + ".tmp");
        db.beginTransaction();
        try {
            sealFile(source, copy, key);
            if (wal.isFile() && wal.length() > 0) sealFile(wal, walCopy, key);
            else walCopy.delete();
        } finally {
            db.endTransaction();
        }
        File prefsCopy = new File(folder, "preferencias.json" + SEALED + ".tmp");
        try (JsonWriter json = new JsonWriter(new OutputStreamWriter(Seal.output(Files.newOutputStream(prefsCopy.toPath()), key), StandardCharsets.UTF_8))) {
            json.setIndent(" ");
            writePreferences(prefs, json);
        }
        File infoCopy = new File(folder, "info.json.tmp");
        try (JsonWriter json = new JsonWriter(new OutputStreamWriter(Files.newOutputStream(infoCopy.toPath()), StandardCharsets.UTF_8))) {
            json.beginObject().name("format").value(FORMAT).name("app").value("Mesh Unity")
                    .name("time").value(System.currentTimeMillis()).name("schema").value(db.getVersion())
                    .name("versionCode").value(BuildInfo.code(context)).name("versionName").value(BuildInfo.name(context))
                    .name("sealed").value(true).endObject();
        }
        move(copy, new File(folder, DATABASE + SEALED));
        File walTarget = new File(folder, DATABASE + "-wal" + SEALED);
        if (walCopy.isFile()) move(walCopy, walTarget);
        else walTarget.delete();
        move(prefsCopy, new File(folder, "preferencias.json" + SEALED));
        move(infoCopy, new File(folder, "info.json"));
        for (String plain : new String[]{DATABASE, DATABASE + "-wal", "preferencias.json"}) new File(folder, plain).delete();
        saveCodecs(context);
    }

    private static void sealFile(File from, File to, Seal.Key key) throws IOException {
        try (InputStream in = new FileInputStream(from); OutputStream out = Seal.output(Files.newOutputStream(to.toPath()), key)) {
            byte[] buffer = new byte[64 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        }
    }

    /** Opens a sealed file of the copy, deriving the key from the password unless {@code known} already fits. */
    private static Seal.Key openFile(File from, File to, Seal.Key known, char[] password) throws IOException {
        try (InputStream raw = new java.io.BufferedInputStream(new FileInputStream(from))) {
            Seal.Header header = Seal.header(raw);
            Seal.Key key = header.matches(known) ? known : Seal.keyFor(header, password);
            try (InputStream in = Seal.input(raw, header, key)) {
                Files.copy(in, to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return key;
        }
    }

    /** Copies installed codec packages that the shared copy does not have yet (or has in another version). */
    private static void saveCodecs(Context context) throws IOException {
        File folder = codecs();
        for (String name : CODECS) {
            File installed = new File(context.getFilesDir(), name), copy = new File(folder, name);
            if (!installed.isFile()) continue;
            if (copy.isFile() && copy.length() == installed.length() && copy.lastModified() >= installed.lastModified()) continue;
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(Text.get(R.string.link_mirror_create_failed, folder));
            File temp = new File(folder, name + ".tmp");
            Files.copy(installed.toPath(), temp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            move(temp, copy);
        }
    }

    private static void writePreferences(SharedPreferences prefs, JsonWriter json) throws IOException {
        json.beginObject();
        for (Map.Entry<String, ?> entry : new TreeMap<>(prefs.getAll()).entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("mirror-")) continue;
            Object value = entry.getValue();
            if (value instanceof Boolean) json.name("b:" + key).value((Boolean) value);
            else if (value instanceof Integer) json.name("i:" + key).value((Integer) value);
            else if (value instanceof Long) json.name("l:" + key).value((Long) value);
            else if (value instanceof Float) json.name("f:" + key).value((Float) value);
            else if (value instanceof String) json.name("s:" + key).value((String) value);
        }
        json.endObject();
    }

    // ---- Restoring ----

    private static File staging(Context context) { return new File(context.getFilesDir(), "restore"); }

    /**
     * Stages the shared copy for {@link #applyStaged}, which runs at the next process start. A sealed copy is
     * opened with {@code password} (a wrong one throws {@link Seal.WrongPassword} and stages nothing).
     */
    static void stage(Context context, Info info, char[] password) throws IOException {
        File from = data(), to = staging(context);
        deleteTree(to);
        if (!to.mkdirs()) throw new IOException(Text.get(R.string.link_mirror_restore_failed));
        if (info.sealed) {
            try {
                Seal.Key key = openFile(new File(from, "preferencias.json" + SEALED), new File(to, "preferencias.json"), null, password);
                openFile(new File(from, DATABASE + SEALED), new File(to, DATABASE), key, password);
                File wal = new File(from, DATABASE + "-wal" + SEALED);
                if (wal.isFile()) openFile(wal, new File(to, DATABASE + "-wal"), key, password);
                Files.write(new File(to, "key").toPath(), key.encode().getBytes(StandardCharsets.US_ASCII));
            } catch (IOException | RuntimeException failed) {
                deleteTree(to);
                throw failed;
            }
            if (!new File(to, "ready").createNewFile()) throw new IOException(Text.get(R.string.link_mirror_restore_failed));
            return;
        }
        Files.copy(new File(from, DATABASE).toPath(), new File(to, DATABASE).toPath());
        File wal = new File(from, DATABASE + "-wal");
        if (wal.isFile()) Files.copy(wal.toPath(), new File(to, DATABASE + "-wal").toPath());
        File prefs = new File(from, "preferencias.json");
        if (prefs.isFile()) Files.copy(prefs.toPath(), new File(to, "preferencias.json").toPath());
        if (!new File(to, "ready").createNewFile()) throw new IOException(Text.get(R.string.link_mirror_restore_failed));
    }

    /**
     * Process start: puts a staged copy in place of the current data before the database is opened. Returns
     * true when data was restored.
     */
    static boolean applyStaged(Context context) {
        File staged = staging(context);
        if (!new File(staged, "ready").isFile()) return false;
        try {
            File target = context.getDatabasePath(DATABASE);
            File parent = target.getParentFile();
            if (parent != null && !parent.isDirectory()) parent.mkdirs();
            for (String suffix : new String[]{"", "-wal", "-shm", "-journal"}) new File(target.getPath() + suffix).delete();
            Files.move(new File(staged, DATABASE).toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            File wal = new File(staged, DATABASE + "-wal");
            if (wal.isFile()) Files.move(wal.toPath(), new File(target.getPath() + "-wal").toPath(), StandardCopyOption.REPLACE_EXISTING);
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            SharedPreferences.Editor edit = prefs.edit().clear();
            File saved = new File(staged, "preferencias.json");
            if (saved.isFile()) try (InputStream in = new FileInputStream(saved)) { readPreferences(in, edit); }
            File key = new File(staged, "key");
            if (key.isFile()) edit.putString(KEY, new String(Files.readAllBytes(key.toPath()), StandardCharsets.US_ASCII));
            edit.putBoolean(DECIDED, true).putLong("mirror-restored", System.currentTimeMillis()).commit();
            return true;
        } catch (IOException | RuntimeException failed) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mirror-error", String.valueOf(failed.getMessage())).commit();
            return false;
        } finally {
            deleteTree(staged);
        }
    }

    private static void readPreferences(InputStream in, SharedPreferences.Editor edit) throws IOException {
        try (JsonReader json = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            json.beginObject();
            while (json.hasNext()) {
                String name = json.nextName();
                if (name.length() < 3 || name.charAt(1) != ':' || json.peek() == JsonToken.NULL) { json.skipValue(); continue; }
                String key = name.substring(2);
                switch (name.charAt(0)) {
                    case 'b': edit.putBoolean(key, json.nextBoolean()); break;
                    case 'i': edit.putInt(key, json.nextInt()); break;
                    case 'l': edit.putLong(key, json.nextLong()); break;
                    case 'f': edit.putFloat(key, (float) json.nextDouble()); break;
                    case 's': edit.putString(key, json.nextString()); break;
                    default: json.skipValue();
                }
            }
            json.endObject();
        }
    }

    /** Package of a codec in the shared copy that this install does not have, or null. */
    static File missingCodec(Context context, String name) {
        if (!canAccess(context)) return null;
        File copy = new File(codecs(), name);
        return copy.isFile() && !new File(context.getFilesDir(), name).isFile() ? copy : null;
    }

    /**
     * Installs the codec packages kept in the shared copy that this install lacks. Installing runs the package's
     * own test (encode and decode a sample); a package this version cannot load is removed from the copy.
     */
    static void restoreCodecs(Context context) {
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(DECIDED, false)) return;
        for (String name : CODECS) {
            File copy = missingCodec(context, name);
            if (copy == null) continue;
            File target = new File(context.getFilesDir(), name);
            try (InputStream in = new FileInputStream(copy)) {
                new LyraModel(target).install(in);
            } catch (IOException | RuntimeException | LinkageError incompatible) {
                copy.delete();
            }
        }
    }

    private static void move(File from, File to) throws IOException {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }

    /** Version of the running app, written into the copy so a later install can tell where it came from. */
    static final class BuildInfo {
        private BuildInfo() { }

        static int code(Context context) {
            try { return (int) context.getPackageManager().getPackageInfo(context.getPackageName(), 0).getLongVersionCode(); }
            catch (PackageManager.NameNotFoundException | RuntimeException unknown) { return 0; }
        }

        static String name(Context context) {
            try { return String.valueOf(context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName); }
            catch (PackageManager.NameNotFoundException | RuntimeException unknown) { return ""; }
        }
    }
}
