package com.shalaboka.speedlimit;

import android.content.Context;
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

    private static final int RED = Color.rgb(211, 47, 47);
    private static final int GREEN = Color.rgb(56, 142, 60);
    private static final int GREY = Color.rgb(140, 140, 140);
    private static final int BLACK = Color.rgb(18, 18, 18);

    private static final int DOT = Color.argb(150, 211, 47, 47);
    private static final int DOT_EDGE = Color.argb(150, 255, 255, 255);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int style;
    private boolean minimized;
    private int limit;
    private int speed;

    SignView(Context context) {
        super(context);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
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

    /** Minimized is a faint dot: out of the way, but still there to tap. */
    void setMinimized(boolean small) {
        if (minimized == small) return;
        minimized = small;
        invalidate();
    }

    /** False when nothing would be drawn, so the window must not catch touches either. */
    boolean hasContent() {
        return minimized || style != LIMIT_ONLY || limit != RoadLimits.UNKNOWN;
    }

    void set(int speedKmh, int limitKmh) {
        if (speed == speedKmh && limit == limitKmh) return;
        speed = speedKmh;
        limit = limitKmh;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight(), size = Math.min(w, h), r = size / 2;
        // The limit sign: below the speed, or left of it, or alone.
        float signX = r, signY = h - r;
        if (minimized) {
            circle(canvas, signX, signY, size * 0.17f, DOT_EDGE);
            circle(canvas, signX, signY, size * 0.13f, DOT);
        } else if (style == DIAL) {
            speed(canvas, r, r, size, true);
        } else {
            sign(canvas, signX, signY, size);
            if (style != LIMIT_ONLY) speed(canvas, w - r, r, size, false);
        }
    }

    private boolean isOver() {
        return limit != RoadLimits.UNKNOWN && speed > limit;
    }

    private void sign(Canvas canvas, float x, float y, float size) {
        if (limit == RoadLimits.UNKNOWN) return;
        boolean alarm = style == LIMIT_ONLY && isOver(); // otherwise the speed itself turns red
        circle(canvas, x, y, size / 2, RED);
        circle(canvas, x, y, size * 0.4f, alarm ? RED : Color.WHITE);
        text(canvas, String.valueOf(limit), x, y, size * (limit >= 100 ? 0.4f : 0.5f), alarm ? Color.WHITE : Color.BLACK);
    }

    /** Opaque, because it sits on top of Google Maps' own speed. */
    private void speed(Canvas canvas, float x, float y, float size, boolean withLimit) {
        boolean known = limit != RoadLimits.UNKNOWN;
        if (withLimit) circle(canvas, x, y, size / 2, isOver() ? RED : known ? GREEN : GREY);
        circle(canvas, x, y, size * (withLimit ? 0.43f : 0.5f), isOver() ? RED : BLACK);
        text(canvas, String.valueOf(speed), x, y - size * 0.07f, size * 0.4f, Color.WHITE);
        text(canvas, withLimit && known ? "/ " + limit : "km/h", x, y + size * 0.24f, size * 0.17f, Color.WHITE);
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
