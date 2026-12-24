package com.shalaboka.speedlimit;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** A small drawing of CarPlay with the real sign on it, at its real place and size. The sign can be dragged. */
final class PreviewView extends ViewGroup {
    // CarPlay as it looks on this 1280x720 head unit.
    private static final int W = 1280, H = 720;
    private static final RectF SMALL_MAP = new RectF(84, 9, 873, 712);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final SharedPreferences prefs;
    private final SignView sign;
    private final Runnable onMoved;
    private boolean split;
    private float grabX;
    private float grabY;

    PreviewView(Context context, SharedPreferences prefs, Runnable onMoved) {
        super(context);
        this.prefs = prefs;
        this.onMoved = onMoved;
        setWillNotDraw(false);
        setClipToOutline(true);
        paint.setTextAlign(Paint.Align.CENTER);
        sign = new SignView(context);
        sign.set(92, 80);
        sign.setOnTouchListener(this::drag);
        addView(sign);
        refresh();
    }

    void setSplit(boolean showSplit) {
        split = showSplit;
        refresh();
    }

    void refresh() {
        sign.setLook(prefs);
        sign.setAlpha(prefs.getInt(Placement.KEY_OPACITY, Placement.DEFAULT_OPACITY) / 100f);
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // Half the screen at most, so the button below it shows without scrolling.
        int most = getResources().getDisplayMetrics().heightPixels / 2 * W / H;
        int width = Math.min(MeasureSpec.getSize(widthSpec), most);
        setMeasuredDimension(width, width * H / W);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        Rect at = new Placement(prefs, split, W, H).window();
        float scale = getWidth() / (float) W;
        int left = Math.round(at.left * scale), top = Math.round(at.top * scale);
        int width = Math.round(at.width() * scale), height = Math.round(at.height() * scale);
        sign.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
        sign.layout(left, top, left + width, top + height);
    }

    private boolean drag(View view, MotionEvent event) {
        float scale = getWidth() / (float) W;
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            grabX = event.getRawX() - view.getLeft();
            grabY = event.getRawY() - view.getTop();
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            Placement placement = new Placement(prefs, split, W, H);
            Point corner = placement.keepOnScreen(Math.round((event.getRawX() - grabX) / scale),
                    Math.round((event.getRawY() - grabY) / scale));
            placement.save(corner.x, corner.y);
            requestLayout();
        } else if (event.getAction() == MotionEvent.ACTION_UP) {
            onMoved.run();
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float scale = getWidth() / (float) W;
        canvas.save();
        canvas.scale(scale, scale);
        canvas.drawColor(split ? Color.rgb(24, 27, 66) : Color.rgb(226, 214, 196));
        if (split) {
            box(canvas, SMALL_MAP, 22, Color.rgb(226, 214, 196));
            canvas.save();
            path.rewind();
            path.addRoundRect(SMALL_MAP, 22, 22, Path.Direction.CW);
            canvas.clipPath(path);
            map(canvas, 480, 0.62f);
            canvas.restore();
            box(canvas, new RectF(886, 9, 1271, 356), 22, Color.rgb(38, 42, 92));
            box(canvas, new RectF(886, 366, 1271, 712), 22, Color.rgb(38, 42, 92));
            box(canvas, new RectF(970, 392, 1186, 512), 12, Color.rgb(92, 98, 160));
            box(canvas, new RectF(915, 552, 1242, 566), 7, Color.rgb(150, 155, 205));
            box(canvas, new RectF(955, 584, 1202, 596), 6, Color.rgb(92, 98, 160));
            box(canvas, new RectF(1056, 642, 1068, 684), 3, Color.WHITE);
            box(canvas, new RectF(1080, 642, 1092, 684), 3, Color.WHITE);
        } else {
            map(canvas, 860, 1f);
            box(canvas, new RectF(86, 8, 438, 153), 22, Color.rgb(0, 96, 94));
            box(canvas, new RectF(86, 625, 438, 712), 22, Color.argb(200, 90, 86, 80));
            for (int y = 472; y <= 684; y += 71) disc(canvas, 1244, y, 29, Color.rgb(22, 22, 22));
        }
        box(canvas, new RectF(6, 8, 79, 712), 20, split ? Color.rgb(13, 14, 36) : Color.rgb(104, 100, 94));
        int[] apps = {Color.WHITE, Color.rgb(228, 60, 52), Color.rgb(60, 205, 80), Color.rgb(142, 146, 152)};
        for (int i = 0; i < apps.length; i++) box(canvas, new RectF(19, 247 + i * 60, 66, 294 + i * 60), 11, apps[i]);
        googleSpeed(canvas, Placement.GOOGLE_X[split ? 1 : 0], Placement.GOOGLE_Y[split ? 1 : 0]);
        canvas.restore();
    }

    private void map(Canvas canvas, float road, float zoom) {
        for (int[] line : new int[][]{{-40, 540, 1320, 430}, {-40, 200, 1320, 60}, {300, -20, 380, 740}, {1020, -20, 1080, 740}}) {
            line(canvas, Color.rgb(250, 246, 238), 16 * zoom, line);
        }
        line(canvas, Color.rgb(120, 112, 104), 50 * zoom, new int[]{(int) road, 740, (int) road - 60, -20});
        line(canvas, Color.rgb(66, 40, 235), 18 * zoom, new int[]{(int) road, 740, (int) road - 60, -20});
    }

    private void googleSpeed(Canvas canvas, float x, float y) {
        disc(canvas, x, y, Placement.GOOGLE_ACROSS / 2f, Color.rgb(22, 22, 22));
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(28);
        canvas.drawText("92", x, y + 3, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(14);
        canvas.drawText("km/h", x, y + 21, paint);
    }

    private void box(Canvas canvas, RectF at, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawRoundRect(at, radius, radius, paint);
    }

    private void disc(Canvas canvas, float x, float y, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void line(Canvas canvas, int color, float width, int[] at) {
        paint.setColor(color);
        paint.setStrokeWidth(width);
        canvas.drawLine(at[0], at[1], at[2], at[3], paint);
    }
}
