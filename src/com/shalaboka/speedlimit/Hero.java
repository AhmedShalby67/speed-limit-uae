package com.shalaboka.speedlimit;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The live side of the settings screen: the limit of this road, large, and whether everything works. */
final class Hero extends LinearLayout {
    private static final int TOP = Color.rgb(36, 51, 80);
    private static final long GPS_LOST_S = 10;

    private final Ui ui;
    private final SharedPreferences prefs;
    private final SignView sign;
    private final TextView caption;
    private final TextView speed;
    private final TextView gps;
    private final TextView carPlay;
    private final TextView map;

    Hero(Context context, Ui ui, SharedPreferences prefs, int signDp, Runnable onLanguage) {
        super(context);
        this.ui = ui;
        this.prefs = prefs;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{TOP, Ui.CARD, Ui.CARD});
        back.setCornerRadius(ui.dp(24));
        setBackground(back);
        setPadding(ui.dp(18), ui.dp(14), ui.dp(18), ui.dp(18));

        LinearLayout top = ui.row();
        top.addView(ui.title(context.getString(R.string.app_name), 21), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        top.addView(ui.button(context.getString(R.string.other_language), false, tapped -> onLanguage.run()));
        addView(top, ui.below(0));

        addView(new View(context), new LayoutParams(0, 0, 1));
        sign = new SignView(context);
        sign.setShowsEmpty(true);
        addView(sign, new LayoutParams(ui.dp(signDp), ui.dp(signDp)));
        caption = ui.text("", 16, Ui.MUTED);
        addView(caption, ui.wrapped(8));
        speed = ui.title("", 24);
        addView(speed, ui.wrapped(0));
        addView(new View(context), new LayoutParams(0, 0, 1));

        gps = chip(R.string.gps);
        carPlay = chip(R.string.carplay);
        map = chip(R.string.limits_map);
    }

    private TextView chip(int name) {
        LinearLayout row = ui.row();
        row.setBackground(ui.shape(Color.argb(14, 255, 255, 255), 12));
        row.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        row.addView(ui.text(getContext().getString(name), 15, Ui.TEXT), new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        TextView value = ui.title("", 15);
        row.addView(value);
        addView(row, ui.below(8));
        return value;
    }

    void show(SpeedService service, boolean isSetUp, String mapDate) {
        long age = service == null ? -1 : service.fixAge();
        boolean isLive = isSetUp && age >= 0 && age <= GPS_LOST_S;
        int limit = isLive ? service.currentLimit() : RoadLimits.UNKNOWN;
        sign.setLook(prefs);
        sign.setStyle(SignView.LIMIT_ONLY);
        sign.set(isLive ? service.currentSpeed() : 0, limit);
        caption.setText(limit != RoadLimits.UNKNOWN ? R.string.limit_now
                : isLive && service.currentSpeed() < SpeedService.MOVING_KMH ? R.string.limit_parked : R.string.limit_unknown);
        caption.setVisibility(isLive ? VISIBLE : INVISIBLE);
        speed.setText(getContext().getString(R.string.your_speed, isLive ? String.valueOf(service.currentSpeed()) : "–"));

        state(gps, !isSetUp ? R.string.setup_needed : age < 0 ? R.string.gps_waiting : isLive ? R.string.gps_on : R.string.gps_lost, isLive);
        Boolean split = service == null ? null : service.splitNow();
        state(carPlay, split == null ? R.string.carplay_unseen : split ? R.string.carplay_split : R.string.carplay_full, split != null);
        boolean isLoading = service != null && !service.roadsReady();
        map.setText(!isLoading ? mapDate : getContext().getString(service.roadsFailed() ? R.string.loading_failed : R.string.loading));
        map.setTextColor(isLoading ? Ui.WARN : Ui.GOOD);
    }

    private void state(TextView chip, int text, boolean good) {
        chip.setText(text);
        chip.setTextColor(good ? Ui.GOOD : Ui.WARN);
    }
}
