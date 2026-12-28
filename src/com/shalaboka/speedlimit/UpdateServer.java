package com.shalaboka.speedlimit;

import android.content.Context;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Updates a head unit without internet: the phone opens assets/update.html from here, downloads what is new over
 * its own mobile data, and hands it over. The limits are checked like any download, and Android itself refuses an
 * app that another key signed.
 */
final class UpdateServer extends LocalServer {
    private static final int PAGE_BYTES = 64 * 1024;
    private static final int[] TEXTS = {R.string.phone_title, R.string.phone_checking, R.string.phone_downloading,
            R.string.phone_sending, R.string.phone_failed, R.string.phone_retry, R.string.roads, R.string.app,
            R.string.phone_newest, R.string.phone_roads_done, R.string.phone_app_done};

    private final Context context;
    private final Updater updater;
    private final Runnable onRoads;

    /** @param onRoads runs on another thread after new limits are in place */
    UpdateServer(Context context, Updater updater, Runnable onRoads) throws IOException {
        this.context = context;
        this.updater = updater;
        this.onRoads = onRoads;
    }

    @Override
    void answer(String call, InputStream body, OutputStream out) throws IOException {
        if (call.equals("GET ")) {
            reply(out, "200 OK", "text/html", "", page());
            return;
        }
        try {
            if (call.equals("POST /roads")) {
                if (updater.takeRoads(new JSONObject(line(body)), body)) onRoads.run();
            } else if (call.equals("POST /app")) {
                updater.takeApp(new JSONObject(line(body)), body);
            } else {
                reply(out, "404 Not Found", "text/plain", "", new byte[0]);
                return;
            }
            reply(out, "200 OK", "text/plain", "", new byte[0]);
        } catch (IOException | JSONException | RuntimeException refused) {
            Log.w("SpeedLimit", "Could not use what the phone sent", refused);
            reply(out, "422 Unprocessable Entity", "text/plain", "", new byte[0]);
        }
    }

    private byte[] page() throws IOException {
        ByteArrayOutputStream html = new ByteArrayOutputStream();
        try (InputStream in = context.getAssets().open("update.html")) {
            Updater.copy(in, html, PAGE_BYTES);
        }
        try {
            JSONObject texts = new JSONObject();
            for (int text : TEXTS) texts.put(context.getResources().getResourceEntryName(text), context.getString(text));
            JSONObject head = new JSONObject().put("roads", RoadFile.version(context)).put("app", updater.version())
                    .put("language", context.getResources().getConfiguration().getLocales().get(0).getLanguage())
                    .put("texts", texts);
            return new String(html.toByteArray(), StandardCharsets.UTF_8).replace("/*HEAD_UNIT*/{}", head.toString())
                    .getBytes(StandardCharsets.UTF_8);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
