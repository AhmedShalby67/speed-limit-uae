package com.shalaboka.speedlimit;

import android.app.Activity;
import android.util.Log;
import android.widget.TextView;

import java.io.IOException;

/** Slow work behind a button, which says it is busy and cannot be pressed twice. */
final class Task {
    interface Work<T> { T run() throws IOException; }

    interface Done<T> { void with(T result); }

    private Task() {}

    /** Skips {@code done} and {@code failed} when the screen was closed in the meantime. */
    static <T> void run(Activity screen, TextView button, int busy, Work<T> work, Done<T> done, Runnable failed) {
        CharSequence label = button.getText();
        button.setText(busy);
        button.setEnabled(false);
        new Thread(() -> {
            Runnable end;
            try {
                T result = work.run();
                end = () -> done.with(result);
            } catch (IOException | RuntimeException error) {
                Log.w("SpeedLimit", "Work behind a button failed", error);
                end = failed;
            }
            Runnable last = end;
            screen.runOnUiThread(() -> {
                button.setText(label);
                button.setEnabled(true);
                if (!screen.isDestroyed()) last.run();
            });
        }, "button").start();
    }
}
