package com.shalaboka.speedlimit;

import android.content.Context;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;

/** The speed limits on this head unit: a downloaded update if it is newer, else the ones inside the app. */
final class RoadFile {
    private static final String BIN = "roads.bin", INFO = "roads.json";
    private static final long MAX_BYTES = 200L * 1024 * 1024;

    private RoadFile() {}

    /** Grows with every build, also when only the corrections changed. */
    static String version(Context context) {
        return info(context, usesDownload(context), "version");
    }

    /** Map date of the limits in use, as 2026-12-24. */
    static String date(Context context) {
        return info(context, usesDownload(context), "date");
    }

    private static boolean usesDownload(Context context) {
        return info(context, true, "version").compareTo(info(context, false, "version")) > 0;
    }

    static synchronized RoadLimits load(Context context) throws IOException {
        File file = new File(context.getFilesDir(), BIN);
        if (usesDownload(context)) {
            try {
                RoadLimits limits = open(file);
                dropBuiltIn(context, null);
                return limits;
            } catch (IOException | RuntimeException damaged) {
                Log.w("SpeedLimit", "Downloaded speed limits are damaged; using the built-in ones", damaged);
                // Forgotten, so its date is not shown and the next check downloads it again.
                if (!new File(context.getFilesDir(), INFO).delete()) Log.w("SpeedLimit", "Could not forget the download");
            }
        }
        File builtIn = new File(context.getCacheDir(), "built-in-" + info(context, false, "version") + ".bin");
        if (!builtIn.exists()) {
            File part = new File(context.getCacheDir(), "built-in.part");
            try (InputStream in = context.getAssets().open(BIN); FileOutputStream out = new FileOutputStream(part)) {
                Updater.copy(in, out, MAX_BYTES);
                out.getFD().sync();
            }
            if (!part.renameTo(builtIn)) throw new IOException("could not store the speed limits");
        }
        dropBuiltIn(context, builtIn);
        return open(builtIn);
    }

    /** Each version of the app unpacks its own 15 MB; the ones it no longer needs go. */
    private static void dropBuiltIn(Context context, File keep) {
        File[] old = context.getCacheDir().listFiles((dir, name) -> name.startsWith("built-in-"));
        if (old == null) return;
        for (File file : old) {
            if (!file.equals(keep) && !file.delete()) Log.w("SpeedLimit", "Could not delete " + file);
        }
    }

    /** Checks a new file before it replaces the old one, so a bad download changes nothing. */
    static void install(Context context, InputStream in, JSONObject info) throws IOException {
        File part = new File(context.getFilesDir(), BIN + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            Updater.copy(in, out, MAX_BYTES);
            out.getFD().sync(); // the head unit loses power with the car
        }
        open(part);
        File infoFile = new File(context.getFilesDir(), INFO);
        // Without its info file the download is ignored, so a power cut between the steps is harmless.
        if (infoFile.exists() && !infoFile.delete()) throw new IOException("could not replace " + INFO);
        if (!part.renameTo(new File(context.getFilesDir(), BIN))) throw new IOException("could not replace " + BIN);
        try (FileOutputStream out = new FileOutputStream(infoFile)) {
            out.write(info.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    /** Memory-mapped: 15 MB that Android can drop and re-read instead of keeping in the app's memory. */
    private static RoadLimits open(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            FileChannel channel = in.getChannel();
            ByteBuffer map = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size());
            return new RoadLimits(map);
        }
    }

    private static String info(Context context, boolean downloaded, String key) {
        try (InputStream in = downloaded ? new FileInputStream(new File(context.getFilesDir(), INFO))
                : context.getAssets().open(INFO)) {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            Updater.copy(in, text, MAX_BYTES);
            return new JSONObject(new String(text.toByteArray(), StandardCharsets.UTF_8)).getString(key);
        } catch (IOException | JSONException none) {
            return "";
        }
    }
}
