package com.shalaboka.speedlimit;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Draws the speed limit and the current speed in one of four shapes. Red means over the limit. */
final class SignView extends View {
    static final int STACKED = 0;
    static final int SIDE_BY_SIDE = 1;
    static final int DIAL = 2;
    static final int LIMIT_ONLY = 3;

    /** The red ring's width as a share of the sign's window; the rest is the thin edge and its shadow. */
    static final float RED_ACROSS = 0.9f;

    private static final int RED = Color.rgb(211, 47, 47);
    private static final int BLACK = Color.rgb(18, 18, 18);
    private static final int NIGHT_FACE = Color.rgb(27, 29, 34), NIGHT_EDGE = Color.rgb(90, 93, 100);
    private static final int GREY = Color.rgb(140, 146, 156), TRACK = Color.rgb(58, 63, 72);
    private static final int SHADOW = Color.argb(120, 0, 0, 0);
    private static final int DOT = Color.argb(150, 211, 47, 47);
    private static final int DOT_EDGE = Color.argb(150, 255, 255, 255);

    private static final float DIAL_START = 140, DIAL_SWEEP = 260;
    private static final long PULSE_MS = 700;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ValueAnimator pulse = ValueAnimator.ofFloat(1, 0.84f, 1, 0.92f, 1);
    private int style;
    private int margin = Placement.DEFAULT_MARGIN;
    private boolean minimized;
    private boolean darkAtNight;
    private boolean night;
    private boolean showsEmpty;
    private boolean over;
    private int limit;
    private int speed;

    SignView(Context context) {
        super(context);
        paint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD)); // narrow, so 140 can be tall
        paint.setTextAlign(Paint.Align.CENTER);
        pulse.setDuration(PULSE_MS);
        pulse.addUpdateListener(step -> invalidate());
    }

    /** Window size for a shape whose sign is {@code size} pixels across. */
    static int width(int style, int size) {
        return style == SIDE_BY_SIDE ? size + step(size) : size;
    }

    static int height(int style, int size) {
        return style == STACKED ? size + step(size) : size;
    }

    /** Distance between the speed's place and the limit sign's place below it. */
    static int step(int size) {
        return size * 102 / 100;
    }

    void setStyle(int newStyle) {
        style = newStyle;
        invalidate();
    }

    /** Shape, red margin and night colours from the settings. */
    void setLook(SharedPreferences prefs) {
        margin = Placement.margin(prefs);
        darkAtNight = Placement.isDarkAtNight(prefs);
        over = Alarm.isOver(over, speed, limit, margin);
        setStyle(Placement.style(prefs));
    }

    void setNight(boolean sunIsDown) {
        if (night == sunIsDown) return;
        night = sunIsDown;
        invalidate();
    }

    /** Draws a grey sign with a dash on a road without a known limit, instead of nothing. */
    void setShowsEmpty(boolean shows) {
        showsEmpty = shows;
    }

    /** Minimized is a faint dot: out of the way, but still there to tap. */
    void setMinimized(boolean small) {
        if (minimized == small) return;
        minimized = small;
        invalidate();
    }

    /** False when nothing would be drawn, so the window must not catch touches either. */
    boolean hasContent() {
        return minimized || showsEmpty || style != LIMIT_ONLY || limit != RoadLimits.UNKNOWN;
    }

    void set(int speedKmh, int limitKmh) {
        if (speed == speedKmh && limit == limitKmh) return;
        boolean isNewLimit = limit != limitKmh, wasOver = over && !isNewLimit;
        speed = speedKmh;
        limit = limitKmh;
        over = Alarm.isOver(wasOver, speed, limit, margin);
        boolean isNews = isNewLimit && limit != RoadLimits.UNKNOWN || over && !wasOver;
        if (isNews && !minimized && isShown()) pulse.start();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        pulse.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), size = Math.min(w, h), r = size / 2;
        // The limit sign: below the speed, or left of it, or alone.
        float signX = r, signY = h - r;
        if (minimized) {
            circle(canvas, signX, signY, size * 0.17f, DOT_EDGE);
            circle(canvas, signX, signY, size * 0.13f, DOT);
            return;
        }
        if (style != DIAL && style != LIMIT_ONLY) speed(canvas, w - r, r, size);
        float scale = pulse.isRunning() ? (float) pulse.getAnimatedValue() : 1;
        canvas.save();
        canvas.scale(scale, scale, signX, signY);
        if (style == DIAL) dial(canvas, r, r, size);
        else if (limit != RoadLimits.UNKNOWN || showsEmpty) sign(canvas, signX, signY, size, style == LIMIT_ONLY && over);
        canvas.restore();
    }

    /** A road sign. {@code alarm} fills it with red; in the other shapes the speed itself turns red. */
    private void sign(Canvas canvas, float x, float y, float size, boolean alarm) {
        boolean known = limit != RoadLimits.UNKNOWN, dark = night && darkAtNight;
        paint.setShadowLayer(size * 0.025f, 0, size * 0.008f, SHADOW);
        circle(canvas, x, y, size * 0.475f, dark ? NIGHT_EDGE : Color.WHITE);
        paint.clearShadowLayer();
        circle(canvas, x, y, size * RED_ACROSS / 2, known ? RED : GREY);
        circle(canvas, x, y, size * 0.365f, alarm ? RED : dark ? NIGHT_FACE : Color.WHITE);
        text(canvas, known ? String.valueOf(limit) : "–", x, y, size * (limit >= 100 ? 0.42f : 0.52f),
                alarm || dark ? Color.WHITE : known ? BLACK : GREY);
    }

    /** Opaque, because it sits on top of Google Maps' own speed. */
    private void speed(Canvas canvas, float x, float y, float size) {
        circle(canvas, x, y, size / 2, over ? RED : BLACK);
        text(canvas, String.valueOf(speed), x, y - size * 0.07f, size * 0.46f, Color.WHITE);
        text(canvas, "km/h", x, y + size * 0.26f, size * 0.18f, Color.WHITE);
    }

    /** The speed in a ring that fills up towards the limit, with the limit's own small sign. */
    private void dial(Canvas canvas, float x, float y, float size) {
        boolean known = limit != RoadLimits.UNKNOWN;
        circle(canvas, x, y, size / 2, over ? RED : BLACK);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(size * 0.065f);
        float r = size * 0.44f;
        arc(canvas, x, y, r, DIAL_SWEEP, over ? Color.argb(90, 255, 255, 255) : TRACK);
        if (known && speed > 0) arc(canvas, x, y, r, DIAL_SWEEP * Math.min(1, speed / (float) limit), over ? Color.WHITE : Ui.GOOD);
        paint.setStyle(Paint.Style.FILL);
        text(canvas, String.valueOf(speed), x, y - size * 0.08f, size * 0.42f, Color.WHITE);
        if (known) sign(canvas, x, y + size * 0.29f, size * 0.41f, false);
        else text(canvas, "km/h", x, y + size * 0.26f, size * 0.18f, Color.WHITE);
    }

    private void arc(Canvas canvas, float x, float y, float r, float sweep, int color) {
        paint.setColor(color);
        canvas.drawArc(x - r, y - r, x + r, y + r, DIAL_START, sweep, false, paint);
    }

    private void circle(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void text(Canvas canvas, String value, float x, float middle, float size, int color) {
        paint.setColor(color);
        paint.setTextSize(size);
        canvas.drawText(value, x, middle - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
