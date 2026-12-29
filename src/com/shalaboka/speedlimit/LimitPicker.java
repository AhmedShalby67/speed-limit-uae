package com.shalaboka.speedlimit;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Asks over CarPlay what the limit really is here: one tap on a sign, or it goes away by itself. */
final class LimitPicker {
    private static final int[] LIMITS = {20, 25, 30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130, 140, 160};
    private static final int PER_ROW = 5, SIGN_DP = 84, GAP_DP = 10;
    private static final long OPEN_MS = 10_000;

    private final WindowManager windows;
    private final LinearLayout panel;
    private final Runnable close = this::close;

    /** @param windows the accessibility service's own, or Android refuses the window */
    LimitPicker(Context words, WindowManager windows, int now, IntConsumer onChosen) {
        this.windows = windows;
        Ui ui = new Ui(words);
        panel = ui.column();
        panel.setBackground(ui.shape(Ui.CARD, 24));
        panel.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(20));
        TextView title = ui.title(words.getString(R.string.fix_title), 22);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, ui.below(0));
        LinearLayout row = null;
        for (int i = 0; i < LIMITS.length; i++) {
            if (i % PER_ROW == 0) {
                row = ui.row();
                row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR); // small to large, as numbers go
                panel.addView(row, ui.below(GAP_DP));
            }
            int limit = LIMITS[i];
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(SIGN_DP), ui.dp(SIGN_DP));
            if (i % PER_ROW > 0) size.leftMargin = ui.dp(GAP_DP);
            row.addView(sign(ui, limit, limit == now, () -> {
                close();
                onChosen.accept(limit);
            }), size);
        }
        panel.setOnTouchListener((view, event) -> {
            if (event.getAction() == MotionEvent.ACTION_OUTSIDE) close();
            return true;
        });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.CENTER;
        windows.addView(panel, params);
        panel.postDelayed(close, OPEN_MS);
    }

    void close() {
        panel.removeCallbacks(close);
        if (panel.isAttachedToWindow()) windows.removeView(panel);
    }

    private static TextView sign(Ui ui, int limit, boolean isNow, Runnable onTap) {
        TextView sign = ui.title(String.valueOf(limit), limit >= 100 ? 28 : 34);
        sign.setGravity(Gravity.CENTER);
        sign.setTextColor(Color.BLACK);
        GradientDrawable face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(isNow ? Color.rgb(176, 184, 196) : Color.WHITE);
        face.setStroke(ui.dp(9), Color.rgb(211, 47, 47));
        sign.setBackground(face);
        sign.setOnClickListener(tapped -> onTap.run());
        return sign;
    }
}
