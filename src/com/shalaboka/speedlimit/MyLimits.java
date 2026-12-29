package com.shalaboka.speedlimit;

import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** The limits the driver corrected. They stay on this head unit and are put back over every new map. */
final class MyLimits {
    private static final String KEY = "myLimits";

    private MyLimits() {}

    static void add(SharedPreferences prefs, RoadLimits.Fix fix) {
        try {
            JSONArray all = saved(prefs).put(new JSONArray().put(fix.lat).put(fix.lon).put(fix.heading).put(fix.was).put(fix.limit));
            prefs.edit().putString(KEY, all.toString()).commit(); // at once: the head unit loses power with the car
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static int count(SharedPreferences prefs) {
        return saved(prefs).length();
    }

    static void clear(SharedPreferences prefs) {
        prefs.edit().remove(KEY).apply();
    }

    /** Oldest first, so the driver's last word on a street wins. */
    static void putOver(RoadLimits roads, SharedPreferences prefs) {
        for (RoadLimits.Fix fix : read(prefs)) {
            if (!roads.correct(fix)) Log.i("SpeedLimit", "The map has a newer limit than a correction");
        }
    }

    private static List<RoadLimits.Fix> read(SharedPreferences prefs) {
        List<RoadLimits.Fix> fixes = new ArrayList<>();
        JSONArray all = saved(prefs);
        for (int i = 0; i < all.length(); i++) {
            try {
                JSONArray one = all.getJSONArray(i);
                fixes.add(new RoadLimits.Fix(one.getDouble(0), one.getDouble(1), (float) one.getDouble(2), one.getInt(3), one.getInt(4)));
            } catch (JSONException damaged) {
                Log.w("SpeedLimit", "Skipping a damaged correction", damaged);
            }
        }
        return fixes;
    }

    private static JSONArray saved(SharedPreferences prefs) {
        try {
            return new JSONArray(prefs.getString(KEY, "[]"));
        } catch (JSONException damaged) {
            Log.w("SpeedLimit", "The corrections are damaged", damaged);
            return new JSONArray();
        }
    }
}
