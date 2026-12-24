package com.shalaboka.speedlimit;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

/** Arabic unless the driver picks English; head units are often stuck on one system language. */
final class Language {
    private static final String KEY = "language", ARABIC = "ar", ENGLISH = "en";

    private Language() {}

    static Context wrap(Context base) {
        Configuration only = new Configuration();
        only.fontScale = 0; // undefined: keep the head unit's own
        only.setLocale(new Locale(now(base), "AE"));
        return base.createConfigurationContext(only);
    }

    static void switchOver(Context context) {
        String other = now(context).equals(ARABIC) ? ENGLISH : ARABIC;
        context.getSharedPreferences(SpeedService.PREFS, Context.MODE_PRIVATE).edit().putString(KEY, other).commit();
    }

    private static String now(Context context) {
        return context.getSharedPreferences(SpeedService.PREFS, Context.MODE_PRIVATE).getString(KEY, ARABIC);
    }
}
