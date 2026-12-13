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

import javax.net.ssl.HttpsURLConnection;

/**
 * New versions published as GitHub Releases of the project (tag {@code build-N}, N = versionCode).
 *
 * Only the public release list is read: no data about the phone or the person is sent, apart from what any HTTPS
 * request carries. The APK is downloaded into the app's cache, checked (same package, newer build) and handed to
 * Android's own installer, which asks the person to confirm and refuses a file signed with another key.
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

        Release(int build, String notes, String apkUrl, long apkSize, String page) {
            this.build = build;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.apkSize = apkSize;
            this.page = page;
        }
    }

    interface Progress {
        /** Called on the download thread; return false to stop the download. */
        boolean onProgress(long done, long total);
    }

    private Updater() {}

    /** The latest release, or null when it has no APK or its tag is not {@code build-N}. Network: call off the main thread. */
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
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = asset.optString("name", "");
                String url = asset.optString("browser_download_url", "");
                if (name.endsWith(".apk") && url.startsWith("https://github.com/Mesh-Unity/MeshUnity/releases/download/")) // chave interna
                    return new Release(build, json.optString("body", ""), url, asset.optLong("size", -1), json.optString("html_url", ""));
            }
            return null;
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
        if (!part.renameTo(target)) throw new IOException("Could not keep the download");
        return target;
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
