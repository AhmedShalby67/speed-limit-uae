package com.shalaboka.speedlimit;

import android.content.Context;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Hands the log to a phone or a laptop, and nothing else. */
final class LogServer extends LocalServer {
    private final Context context;
    private final Runnable onSent;

    /** @param onSent runs on another thread after each full download */
    LogServer(Context context, Runnable onSent) throws IOException {
        this.context = context;
        this.onSent = onSent;
    }

    @Override
    void answer(String call, InputStream body, OutputStream out) throws IOException {
        if (!call.equals("GET ")) {
            reply(out, "404 Not Found", "text/plain", "", new byte[0]);
            return;
        }
        reply(out, "200 OK", "text/csv", "Content-Disposition: attachment; filename=\"" + DriveLog.fileName() + "\"\r\n",
                DriveLog.read(context));
        onSent.run();
    }
}
