// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/**
 * New versions published as GitHub Releases of the project (tag {@code build-N}, N = versionCode).
 *
 * Only the public release list is read: no data about the phone or the person is sent, apart from what any HTTPS
 * request carries. The APK is downloaded into the app's cache and checked before Android's installer sees it: its
 * SHA-256 must match the {@code .apk.sha256} file published with it, and it must be this app (same package, same
 * signing key, newer build). Android's own installer then asks the person to confirm, and also refuses another key.
 */
final class Updater {
    static final String LATEST_URL = "https://api.github.com/repos/Mesh-Unity/MeshUnity/releases/latest"; // chave interna

    /** A published release that carries an APK. */
    static final class Release {
        final int build;
        final String notes;
        final String apkUrl;
        final long apkSize;
        final String page;
        /** The published {@code <apk>.sha256} file: one line with the APK's SHA-256 in hex. */
        final String hashUrl;

        Release(int build, String notes, String apkUrl, long apkSize, String page, String hashUrl) {
            this.build = build;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
            this.page = page;
            this.hashUrl = hashUrl;
        }
    }

    /** The downloaded APK does not match the SHA-256 published with it; the file was deleted. */
    static final class HashMismatch extends IOException {
        HashMismatch() { super("SHA-256 differs from the published one"); }
    }

    interface Progress {
        /** Called on the download thread; return false to stop the download. */
        boolean onProgress(long done, long total);
    }

    private Updater() {}

    /** The latest release, or null when it has no APK with its SHA-256 file or its tag is not {@code build-N}. Network: call off the main thread. */
    static Release latest() throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(LATEST_URL).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(20_000);
        connection.setRequestProperty("User-Agent", "MeshUnity-Android");
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("GitHub " + connection.getResponseCode());
            String body;
            try (InputStream in = connection.getInputStream()) { body = new String(readAll(in), StandardCharsets.UTF_8); }
            return parse(body);
        } finally {
            connection.disconnect();
        }
    }

    static Release parse(String body) throws IOException {
        try {
            JSONObject json = new JSONObject(body);
            String tag = json.optString("tag_name", "");
            if (!tag.matches("build-\\d{1,6}")) return null;
            int build = Integer.parseInt(tag.substring(6));
            JSONArray assets = json.optJSONArray("assets");
            if (assets == null) return null;
            String prefix = "https://github.com/Mesh-Unity/MeshUnity/releases/download/"; // chave interna
            JSONObject apk = null;
            for (int i = 0; i < assets.length() && apk == null; i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (asset.optString("name", "").endsWith(".apk") && asset.optString("browser_download_url", "").startsWith(prefix)) apk = asset;
            }
            if (apk == null) return null;
            String hashName = apk.optString("name") + ".sha256";
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String url = asset.optString("browser_download_url", "");
                if (hashName.equals(asset.optString("name", "")) && url.startsWith(prefix))
                    return new Release(build, json.optString("body", ""), apk.optString("browser_download_url"),
                            apk.optLong("size", -1), json.optString("html_url", ""), url);
            }
            return null; // no published SHA-256: the APK is not offered
        } catch (JSONException | NumberFormatException invalid) {
            throw new IOException("Unexpected GitHub answer", invalid);
        }
    }

    /**
     * The part of the release notes for the app's language: the notes carry an "### English" and a "### Português"
     * section. Markdown marks and the install line are dropped, and long notes are cut.
     */
    static String notes(String body, String language) {
        if (body == null) return "";
        String text = body.replace("\r\n", "\n");
        int english = text.indexOf("### English");
        int portuguese = text.indexOf("### Português"); // chave interna
        if ("pt".equals(language) && portuguese >= 0) text = text.substring(portuguese + "### Português".length()); // chave interna
        else if (english >= 0) text = text.substring(english + "### English".length(), portuguese > english ? portuguese : text.length());
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\n")) {
            String clean = line.replace("**", "").replace("`", "").trim();
            if (clean.isEmpty() || clean.startsWith("Install:") || clean.startsWith("Instalar:") || clean.startsWith("---")) continue;
            if (clean.startsWith("- ")) clean = "• " + clean.substring(2);
            if (out.length() > 0) out.append('\n');
            out.append(clean);
        }
        if (out.length() > 900) {
            int cut = out.lastIndexOf("\n", 900);
            out.setLength(cut > 300 ? cut : 900);
            out.append("\n…");
        }
        return out.toString();
    }

    static File apkFile(Context context, int build) {
        return new File(new File(context.getCacheDir(), "updates"), "Mesh-Unity-Build-" + build + ".apk");
    }

    /** Downloads the APK; returns the file, or null when the download was stopped by {@code progress}. */
    static File download(Context context, Release release, Progress progress) throws IOException {
        File dir = new File(context.getCacheDir(), "updates");
        File[] old = dir.listFiles();
        if (old != null) for (File file : old) file.delete();
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("No cache folder"); // chave interna
        File target = apkFile(context, release.build);
        File part = new File(dir, target.getName() + ".part");
        String expected = publishedHash(release.hashUrl);
        MessageDigest sha;
        try { sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException missing) { throw new IOException(missing); }
        HttpsURLConnection connection = (HttpsURLConnection) new URL(release.apkUrl).openConnection();
        connection.setConnectTimeout(20_000);
        connection.setReadTimeout(60_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "MeshUnity-Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("GitHub " + connection.getResponseCode());
            long total = connection.getContentLengthLong() > 0 ? connection.getContentLengthLong() : release.apkSize;
            long done = 0;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream in = connection.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                for (int read; (read = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, read);
                    sha.update(buffer, 0, read);
                    done += read;
                    if (!progress.onProgress(done, total)) {
                        part.delete();
                        return null;
                    }
                }
            }
        } finally {
            connection.disconnect();
        }
        if (!MessageDigest.isEqual(hex(sha.digest()).getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII))) {
            part.delete();
            throw new HashMismatch();
        }
        if (!part.renameTo(target)) throw new IOException("Could not keep the download");
        return target;
    }

    /** The SHA-256 published with the APK: the first word of the {@code .sha256} file, as lowercase hex. */
    static String publishedHash(String url) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(15_000);
        connection.setReadTimeout(20_000);
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("User-Agent", "MeshUnity-Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("GitHub " + connection.getResponseCode());
            String body;
            try (InputStream in = connection.getInputStream()) { body = new String(readAll(in), StandardCharsets.US_ASCII); }
            return hashOf(body);
        } finally {
            connection.disconnect();
        }
    }

    static String hashOf(String body) throws IOException {
        String word = body.trim().split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (!word.matches("[0-9a-f]{64}")) throw new IOException("Bad SHA-256 file");
        return word;
    }

    static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return out.toString();
    }

    /**
     * False when the APK is signed with a key other than the installed app's: Android would refuse it, so the person is
     * told before the install starts. Unknown (Android could not read the file's signature) counts as the same key and is
     * left to Android's own check.
     */
    @SuppressWarnings("deprecation")
    static boolean sameSigner(Context context, File apk) {
        android.content.pm.PackageManager pm = context.getPackageManager();
        PackageInfo archive = pm.getPackageArchiveInfo(apk.getPath(), android.content.pm.PackageManager.GET_SIGNATURES);
        if (archive == null || archive.signatures == null || archive.signatures.length == 0) return true;
        try {
            PackageInfo installed = pm.getPackageInfo(context.getPackageName(), android.content.pm.PackageManager.GET_SIGNATURES);
            return signerSet(installed.signatures).equals(signerSet(archive.signatures));
        } catch (android.content.pm.PackageManager.NameNotFoundException unknown) {
            return true;
        }
    }

    private static java.util.Set<String> signerSet(android.content.pm.Signature[] signatures) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        if (signatures != null) for (android.content.pm.Signature s : signatures) out.add(Arrays.toString(s.toByteArray()));
        return out;
    }

    /** True when the file is an APK of this app with a higher build than the one installed. */
    static boolean newer(Context context, File apk) {
        PackageInfo archive = context.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        if (archive == null || !context.getPackageName().equals(archive.packageName)) return false;
        try {
            long installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).getLongVersionCode();
            return archive.getLongVersionCode() > installed;
        } catch (android.content.pm.PackageManager.NameNotFoundException unknown) {
            return false;
        }
    }

    /** Hands the APK to Android's installer; the answer comes to {@link Result}. */
    static void install(Context context, File apk) throws IOException {
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buffer = new byte[64 * 1024];
                for (int read; (read = in.read(buffer)) > 0; ) out.write(buffer, 0, read);
                session.fsync(out);
            }
            Intent answer = new Intent(context, Result.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            session.commit(PendingIntent.getBroadcast(context, id, answer, flags).getIntentSender());
        } catch (IOException | RuntimeException failed) {
            installer.abandonSession(id);
            throw failed instanceof IOException ? (IOException) failed : new IOException(failed);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        for (int read; (read = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, read);
            if (out.size() > 2_000_000) throw new IOException("Answer too large");
        }
        return out.toByteArray();
    }

    /** Android's answer to the install session: opens its confirmation screen, or says why it failed. */
    public static final class Result extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(confirm);
                }
                return;
            }
            if (status == PackageInstaller.STATUS_SUCCESS) return;
            Context local = Lang.wrap(context);
            int message = status == PackageInstaller.STATUS_FAILURE_ABORTED ? R.string.update_install_aborted
                    : status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                    ? R.string.update_install_conflict : R.string.update_install_failed;
            Toast.makeText(context, local.getString(message), Toast.LENGTH_LONG).show();
        }
    }
}
