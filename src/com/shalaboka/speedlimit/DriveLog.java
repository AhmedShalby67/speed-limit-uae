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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * When the sign came and went, and why. If the driver turns recording on, also where the car was and the limit
 * shown, to find roads whose limit is wrong. Kept only on the head unit; it leaves only when the driver sends it.
 * Read it with tools/read_log.py.
 */
final class DriveLog {
    static final String KEY_ON = "driveLog";

    private static final String NAME = "drive-log.csv", OLDER = "drive-log-older.csv";
    private static final String COLUMNS = "time,lat,lon,heading,kmh,limit,event\n";
    private static final long MAX_BYTES = 2_000_000; // about 45 hours of driving, and as much again in the older file
    private static final long EVERY_MS = 5_000;
    private static final int TAIL_BYTES = 64 * 1024;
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

    /** Something that happened to the sign. Always kept, but with the place only while recording is on. */
    void event(String what) {
        String clean = what.replace(',', ' ').replace('\n', ' ');
        if (isOn() && last != null) write(last, Math.max(0, lastLimit), clean);
        else append(now() + ",,,,,," + clean + "\n");
    }

    private void write(Location fix, int limit, String event) {
        append(String.format(Locale.US, "%s,%.6f,%.6f,%.0f,%.0f,%d,%s\n", now(), fix.getLatitude(),
                fix.getLongitude(), fix.getBearing(), fix.getSpeed() * 3.6f, limit, event));
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
    }

    private void append(String line) {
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

    /** The last things that happened to the sign, oldest first, as {time, event}; {@code done} runs on another thread. */
    static void recent(Context context, int count, Consumer<List<String[]>> done) {
        WRITER.execute(() -> {
            List<String[]> events = new ArrayList<>();
            File file = file(context, NAME);
            try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
                byte[] tail = new byte[(int) Math.min(TAIL_BYTES, in.length())];
                in.seek(in.length() - tail.length);
                in.readFully(tail);
                for (String line : new String(tail, StandardCharsets.UTF_8).split("\n")) {
                    String[] f = line.split(",", 7);
                    if (f.length == 7 && f[0].length() == 19 && f[6].matches("(start|show|hide|split|full)( .*)?")) {
                        events.add(new String[]{f[0], f[6]});
                    }
                }
            } catch (IOException none) {
                Log.i("SpeedLimit", "No log yet");
            }
            done.accept(events.subList(Math.max(0, events.size() - count), events.size()));
        });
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
        return inTurn(() -> copyOut(context));
    }

    /** The whole log. Not on the main thread. */
    static byte[] read(Context context) throws IOException {
        return inTurn(() -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            writeTo(context, out);
            return out.toByteArray();
        });
    }

    static String fileName() {
        return "speed-limit-log-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date()) + ".csv";
    }

    private static <T> T inTurn(Callable<T> work) throws IOException {
        try {
            return WRITER.submit(work).get();
        } catch (ExecutionException failed) {
            throw new IOException("could not export the drive log", failed.getCause());
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new IOException("stopped", stopped);
        }
    }

    private static Uri copyOut(Context context) throws IOException {
        if (Build.VERSION.SDK_INT < 29) throw new IOException("needs Android 10");
        String name = fileName();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SpeedLimit");
        ContentResolver resolver = context.getContentResolver();
        Uri copy = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (copy == null) throw new IOException("no Download folder");
        try (OutputStream out = resolver.openOutputStream(copy)) {
            if (out == null) throw new IOException("could not open " + name);
            writeTo(context, out);
        } catch (IOException | RuntimeException failed) {
            resolver.delete(copy, null, null);
            throw failed;
        }
        return copy;
    }

    private static void writeTo(Context context, OutputStream out) throws IOException {
        out.write(("# limits " + RoadFile.version(context) + "\n" + COLUMNS).getBytes(StandardCharsets.UTF_8));
        for (String part : new String[]{OLDER, NAME}) {
            if (!file(context, part).exists()) continue;
            try (InputStream in = new FileInputStream(file(context, part))) {
                Updater.copy(in, out, 2 * MAX_BYTES);
            }
        }
    }

    private static File file(Context context, String name) {
        return new File(context.getFilesDir(), name);
    }
}
