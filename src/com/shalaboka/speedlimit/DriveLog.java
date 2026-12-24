package com.shalaboka.speedlimit;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Where the car was and what the sign showed, to find roads whose limit is wrong. Off until the driver
 * turns it on, kept only on the head unit, and it leaves only when the driver shares it.
 * Read it with tools/read_log.py.
 */
final class DriveLog {
    static final String KEY_ON = "driveLog";

    private static final String NAME = "drive-log.csv", OLDER = "drive-log-older.csv";
    private static final String COLUMNS = "time,lat,lon,heading,kmh,limit,event\n";
    private static final long MAX_BYTES = 2_000_000; // about 45 hours of driving, and as much again in the older file
    private static final long EVERY_MS = 5_000;
    /** One thread, so writing, sharing and deleting never meet. */
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();

    private final Context context;
    private Location last;
    private long lastLine = -EVERY_MS;
    private int lastLimit = -1;

    DriveLog(Context context) {
        this.context = context.getApplicationContext();
    }

    private boolean isOn() {
        return context.getSharedPreferences(SpeedService.PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false);
    }

    /** A moving car: one line every 5 seconds, and at once when the limit changes. */
    void drive(Location fix, int limit) {
        last = fix;
        long now = SystemClock.elapsedRealtime();
        boolean changed = limit != lastLimit;
        if (!isOn() || !changed && now - lastLine < EVERY_MS) return;
        lastLine = now;
        lastLimit = limit;
        write(fix, limit, changed ? "limit" : "");
    }

    /** A tap on the sign, which the driver can use to mark a wrong limit. */
    void tap(int limit) {
        if (isOn() && last != null) write(last, limit, "tap");
    }

    private void write(Location fix, int limit, String event) {
        String line = String.format(Locale.US, "%s,%.6f,%.6f,%.0f,%.0f,%d,%s\n",
                new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()), fix.getLatitude(),
                fix.getLongitude(), fix.getBearing(), fix.getSpeed() * 3.6f, limit, event);
        WRITER.execute(() -> {
            File file = file(context, NAME);
            if (file.length() > MAX_BYTES && !file.renameTo(file(context, OLDER))) {
                Log.w("SpeedLimit", "Could not start a new drive log");
            }
            try (OutputStream out = new FileOutputStream(file, true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } catch (IOException full) {
                Log.w("SpeedLimit", "Could not write the drive log", full);
            }
        });
    }

    static boolean isEmpty(Context context) {
        return file(context, NAME).length() == 0 && file(context, OLDER).length() == 0;
    }

    static void delete(Context context) {
        WRITER.execute(() -> {
            for (String name : new String[]{NAME, OLDER}) {
                if (file(context, name).exists() && !file(context, name).delete()) {
                    Log.w("SpeedLimit", "Could not delete " + name);
                }
            }
        });
    }

    /** Copies the log to Download/SpeedLimit and returns the copy, for sharing. Not on the main thread. */
    static Uri export(Context context) throws IOException {
        try {
            return WRITER.submit(() -> copyOut(context)).get();
        } catch (ExecutionException failed) {
            throw new IOException("could not export the drive log", failed.getCause());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException("stopped", stopped);
        }
    }

    private static Uri copyOut(Context context) throws IOException {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("needs Android 10");
        String name = "speed-limit-log-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".csv";
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SpeedLimit");
        ContentResolver resolver = context.getContentResolver();
        Uri copy = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (copy == null) throw new IOException("no Download folder");
        try (OutputStream out = resolver.openOutputStream(copy)) {
            if (out == null) throw new IOException("could not open " + name);
            out.write(("# limits " + RoadFile.version(context) + "\n" + COLUMNS).getBytes(StandardCharsets.UTF_8));
            for (String part : new String[]{OLDER, NAME}) {
                if (!file(context, part).exists()) continue;
                try (InputStream in = new FileInputStream(file(context, part))) {
                    Updater.copy(in, out, 2 * MAX_BYTES);
                }
            }
        } catch (IOException | RuntimeException failed) {
            resolver.delete(copy, null, null);
            throw failed;
        }
        return copy;
    }

    private static File file(Context context, String name) {
        return new File(context.getFilesDir(), name);
    }
}
