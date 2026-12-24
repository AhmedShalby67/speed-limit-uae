package com.shalaboka.speedlimit;

import android.content.SharedPreferences;
import android.graphics.Point;
import android.graphics.Rect;

/**
 * Settings of the sign and where they put it, for the real screen and for the picture in the settings.
 * CarPlay has two layouts: one app on the whole screen, or a smaller map beside the music (split).
 * Each keeps its own spot, stored as a share of the free space so it survives a change of size.
 */
final class Placement {
    static final String KEY_STYLE = "style", KEY_SHOW_SPEED = "showSpeed", KEY_SIZE = "size", KEY_OPACITY = "opacity";
    static final String KEY_FOLLOW_SPLIT = "followSplit", KEY_MINIMIZED = "minimized";
    static final String KEY_ALERT = "alert", KEY_MARGIN = "margin", KEY_NIGHT = "darkAtNight";
    /** Percent of the screen's shorter side, and percent. */
    static final int DEFAULT_SIZE = 12, MIN_SIZE = 8, MAX_SIZE = 35;
    static final int DEFAULT_OPACITY = 100, MIN_OPACITY = 30;
    /** Km/h over the limit before the sign turns red. */
    static final int DEFAULT_MARGIN = 5;

    private static final int DEFAULT_STYLE = SignView.LIMIT_ONLY;
    private static final int SPLIT_PERCENT = 85;
    // Right below Google Maps' own speed, measured on this head unit at 1280x720: its centre is at
    // (1233, 47) on the whole screen and (824, 55) on the small map.
    private static final float[] DEFAULT_X = {0.997f, 0.6529f}, DEFAULT_Y = {0.145f, 0.1437f};
    private static final String[] KEY_X = {"x", "xSplit"}, KEY_Y = {"y", "ySplit"};

    private final SharedPreferences prefs;
    private final int layout;
    private final int width;
    private final int height;

    Placement(SharedPreferences prefs, boolean split, int screenWidth, int screenHeight) {
        this.prefs = prefs;
        layout = split ? 1 : 0;
        width = screenWidth;
        height = screenHeight;
    }

    /** Before 1.4 there was no switch; a saved shape other than "limit only" meant yes. */
    static boolean showsSpeed(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_SHOW_SPEED, prefs.getInt(KEY_STYLE, DEFAULT_STYLE) != SignView.LIMIT_ONLY);
    }

    /** The shape used while the speed is shown. */
    static int speedStyle(SharedPreferences prefs) {
        return prefs.getInt(KEY_STYLE, DEFAULT_STYLE) % SignView.LIMIT_ONLY;
    }

    static int style(SharedPreferences prefs) {
        return showsSpeed(prefs) ? speedStyle(prefs) : SignView.LIMIT_ONLY;
    }

    /** Km/h over the limit before the sign turns red, or {@link Alarm#OFF}. */
    static int margin(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_ALERT, true) ? prefs.getInt(KEY_MARGIN, DEFAULT_MARGIN) : Alarm.OFF;
    }

    /** Back to the shipped place and look; updates, the drive log and the language stay as they are. */
    static void reset(SharedPreferences prefs) {
        SharedPreferences.Editor edit = prefs.edit();
        for (String key : new String[]{KEY_X[0], KEY_X[1], KEY_Y[0], KEY_Y[1], KEY_STYLE, KEY_SHOW_SPEED, KEY_SIZE,
                KEY_OPACITY, KEY_FOLLOW_SPLIT, KEY_MINIMIZED, KEY_ALERT, KEY_MARGIN, KEY_NIGHT}) edit.remove(key);
        edit.apply();
    }

    static boolean isDarkAtNight(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_NIGHT, true);
    }

    int size() {
        int size = Math.min(width, height) * prefs.getInt(KEY_SIZE, DEFAULT_SIZE) / 100;
        return layout == 1 ? size * SPLIT_PERCENT / 100 : size;
    }

    /** The window of the sign, kept on the screen. */
    Rect window() {
        int size = size(), style = style(prefs);
        int w = SignView.width(style, size), h = SignView.height(style, size);
        int x = Math.round((width - size) * prefs.getFloat(KEY_X[layout], DEFAULT_X[layout])) + size - w;
        int y = Math.round((height - size) * prefs.getFloat(KEY_Y[layout], DEFAULT_Y[layout])) - rise(style, size);
        Point corner = keepOnScreen(x, y);
        return new Rect(corner.x, corner.y, corner.x + w, corner.y + h);
    }

    Point keepOnScreen(int left, int top) {
        int size = size(), style = style(prefs);
        return new Point(Math.max(0, Math.min(width - SignView.width(style, size), left)),
                Math.max(0, Math.min(height - SignView.height(style, size), top)));
    }

    /** Remembers a window that was dragged to this corner. */
    void save(int left, int top) {
        int size = size(), style = style(prefs);
        int x = left + SignView.width(style, size) - size, y = top + rise(style, size);
        prefs.edit().putFloat(KEY_X[layout], x / (float) (width - size))
                .putFloat(KEY_Y[layout], y / (float) (height - size)).apply();
    }

    /** The saved spot is the limit sign's. The speed goes one place above it, where Google shows its own. */
    private static int rise(int style, int size) {
        return style == SignView.LIMIT_ONLY ? 0 : SignView.step(size);
    }
}
