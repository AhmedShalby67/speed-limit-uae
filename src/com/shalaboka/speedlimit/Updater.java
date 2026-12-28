package com.shalaboka.speedlimit;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/** Gets new speed limits and new versions of the app from the project's GitHub releases. Never on the main thread. */
final class Updater {
    static final String KEY_AUTO = "autoUpdate";

    private static final String TAG = "SpeedLimit";
    private static final String RELEASES = "https://github.com/AhmedShalby67/speed-limit-uae/releases/";
    private static final String KEY_ROADS_CHECKED = "roadsChecked", KEY_APP_CHECKED = "appChecked", KEY_APP_LATEST = "appLatest";
    private static final long CHECK_EVERY_MS = TimeUnit.DAYS.toMillis(1);
    private static final int TIMEOUT_MS = 20_000;
    private static final int MAX_JSON = 64 * 1024;
    private static final long MAX_FILE = 100L * 1024 * 1024;

    /** A newer version waiting on GitHub. */
    static final class AppUpdate {
        final int code;
        final String name, notes, file, sha256;

        AppUpdate(JSONObject json) throws JSONException {
            code = json.getInt("versionCode");
            name = json.getString("versionName");
            notes = json.optString("notes");
            file = json.getString("file");
            sha256 = json.getString("sha256");
        }
    }

    private final Context context;
    private final SharedPreferences prefs;

    Updater(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences(SpeedService.PREFS, Context.MODE_PRIVATE);
    }

    boolean roadsDue() {
        return due(KEY_ROADS_CHECKED);
    }

    boolean appDue() {
        return due(KEY_APP_CHECKED);
    }

    private boolean due(String key) {
        long since = System.currentTimeMillis() - prefs.getLong(key, 0);
        // A head unit without a battery clock can jump back in time: a negative age counts as due.
        return prefs.getBoolean(KEY_AUTO, true) && (since < 0 || since >= CHECK_EVERY_MS);
    }

    /** Downloads newer speed limits. Returns false when the installed ones are already the newest. */
    boolean updateRoads() throws IOException {
        return takeRoads(json(RELEASES + "download/roads/roads.json"), null);
    }

    /** Puts newer speed limits in place, from {@code data} or else from GitHub. Returns false when they are not newer. */
    boolean takeRoads(JSONObject latest, InputStream data) throws IOException {
        synchronized (Updater.class) { // the service and the settings screen each have their own Updater
            return takeRoadsAlone(latest, data);
        }
    }

    private boolean takeRoadsAlone(JSONObject latest, InputStream data) throws IOException {
        try {
            boolean newer = latest.getString("version").compareTo(RoadFile.version(context)) > 0;
            if (newer) {
                File packed = new File(context.getCacheDir(), "roads.bin.gz");
                fetch(data, RELEASES + "download/roads/roads.bin.gz", packed, latest.getString("sha256"));
                try (InputStream in = new GZIPInputStream(new FileInputStream(packed))) {
                    RoadFile.install(context, in, latest);
                } finally {
                    delete(packed);
                }
            }
            prefs.edit().putLong(KEY_ROADS_CHECKED, System.currentTimeMillis()).apply();
            return newer;
        } catch (JSONException broken) {
            throw new IOException("bad roads.json", broken);
        }
    }

    /** The newer version on GitHub, or null. */
    AppUpdate findApp() throws IOException {
        try {
            JSONObject latest = json(RELEASES + "latest/download/app.json");
            AppUpdate update = new AppUpdate(latest);
            prefs.edit().putLong(KEY_APP_CHECKED, System.currentTimeMillis())
                    .putString(KEY_APP_LATEST, latest.toString()).apply();
            return update.code > version() ? update : null;
        } catch (JSONException broken) {
            throw new IOException("bad app.json", broken);
        }
    }

    /** What the last check found, whoever made it: a newer version, or null. */
    AppUpdate knownApp() {
        String latest = prefs.getString(KEY_APP_LATEST, null);
        if (latest == null) return null;
        try {
            AppUpdate update = new AppUpdate(new JSONObject(latest));
            return update.code > version() ? update : null;
        } catch (JSONException broken) {
            Log.w(TAG, "Ignoring the saved version", broken);
            return null;
        }
    }

    /** Downloads the version and hands it to Android, which asks the driver and refuses another signer. */
    void installApp(AppUpdate update) throws IOException {
        synchronized (Updater.class) {
            installAppAlone(update, null);
        }
    }

    /** The same for a version that a phone sent. */
    void takeApp(JSONObject latest, InputStream data) throws IOException, JSONException {
        synchronized (Updater.class) {
            installAppAlone(new AppUpdate(latest), data);
        }
    }

    private void installAppAlone(AppUpdate update, InputStream data) throws IOException {
        File apk = new File(context.getCacheDir(), "update.apk");
        fetch(data, RELEASES + "download/v" + update.name + "/" + update.file, apk, update.sha256);
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk); OutputStream out = session.openWrite("apk", 0, apk.length())) {
                copy(in, out, MAX_FILE);
                session.fsync(out);
            }
            Intent status = new Intent(context, InstallReceiver.class);
            session.commit(PendingIntent.getBroadcast(context, id, status, PendingIntent.FLAG_UPDATE_CURRENT)
                    .getIntentSender());
        } catch (IOException | RuntimeException failed) {
            installer.abandonSession(id); // or its copy of the app stays on the head unit
            throw failed;
        } finally {
            delete(apk);
        }
    }

    int version() {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionCode;
        } catch (android.content.pm.PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static JSONObject json(String url) throws IOException {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        HttpURLConnection connection = open(url);
        try (InputStream in = connection.getInputStream()) {
            copy(in, text, MAX_JSON);
        } finally {
            connection.disconnect();
        }
        try {
            return new JSONObject(new String(text.toByteArray(), StandardCharsets.UTF_8));
        } catch (JSONException broken) {
            throw new IOException("not JSON: " + url, broken);
        }
    }

    private static void fetch(InputStream data, String url, File target, String sha256) throws IOException {
        if (data != null) {
            store(data, target, sha256);
            return;
        }
        HttpURLConnection connection = open(url);
        try {
            store(connection.getInputStream(), target, sha256);
        } finally {
            connection.disconnect();
        }
    }

    private static void store(InputStream data, File target, String sha256) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(data, digest);
                 OutputStream out = new FileOutputStream(target)) {
                copy(in, out, MAX_FILE);
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : digest.digest()) hex.append(String.format("%02x", b));
            if (!hex.toString().equalsIgnoreCase(sha256)) {
                delete(target);
                throw new IOException("checksum does not match: " + target.getName());
            }
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        connection.setUseCaches(false);
        int code = connection.getResponseCode();
        if (code != 200) {
            connection.disconnect();
            throw new IOException("HTTP " + code + ": " + url);
        }
        return connection;
    }

    static void copy(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) > 0; ) {
            if ((total += n) > max) throw new IOException("file too large");
            out.write(buffer, 0, n);
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) Log.w(TAG, "Could not delete " + file);
    }
}
