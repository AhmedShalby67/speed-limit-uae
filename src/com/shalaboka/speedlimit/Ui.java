package com.shalaboka.speedlimit;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** The look of the settings screen: dark cards, large touch targets for a car. */
final class Ui {
    static final int CARD = Color.rgb(25, 30, 38), RAISED = Color.rgb(38, 45, 57), ACCENT = Color.rgb(76, 141, 255);
    static final int TEXT = Color.rgb(240, 243, 247), MUTED = Color.rgb(160, 170, 184);
    static final int GOOD = Color.rgb(74, 201, 126), WARN = Color.rgb(255, 176, 66);

    private final Context context;

    Ui(Context context) {
        this.context = context;
    }

    int dp(float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    GradientDrawable shape(int color, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    private Drawable pressable(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), content, null);
    }

    LinearLayout column() {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout card(LinearLayout parent, String title) {
        LinearLayout card = column();
        card.setBackground(shape(CARD, 18));
        card.setPadding(dp(18), dp(14), dp(18), dp(16));
        if (title != null) {
            TextView heading = text(title, 17, TEXT);
            heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            card.addView(heading);
        }
        LinearLayout.LayoutParams params = below(0);
        params.bottomMargin = dp(12); // below, so a hidden card leaves no gap at the top
        parent.addView(card, params);
        return card;
    }

    TextView text(String value, float sp, int color) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(sp);
        text.setTextColor(color);
        text.setLineSpacing(0, 1.15f);
        return text;
    }

    TextView button(String label, boolean primary, View.OnClickListener onClick) {
        TextView button = text(label, 15, Color.WHITE);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(18), dp(8), dp(18), dp(8));
        button.setBackground(pressable(shape(primary ? Color.rgb(41, 98, 214) : RAISED, 14)));
        button.setOnClickListener(onClick);
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        return button;
    }

    /** One of a few choices; {@link #select} marks the chosen one. */
    void select(View choice, boolean chosen) {
        GradientDrawable shape = shape(chosen ? Color.rgb(31, 52, 92) : RAISED, 14);
        shape.setStroke(dp(2), chosen ? ACCENT : Color.TRANSPARENT);
        choice.setBackground(pressable(shape));
        choice.setSelected(chosen);
    }

    Switch toggle(LinearLayout card, String title, String detail, boolean on, CompoundButton.OnCheckedChangeListener change) {
        LinearLayout row = row();
        LinearLayout words = column();
        words.addView(text(title, 16, TEXT));
        if (detail != null) words.addView(text(detail, 13, MUTED));
        row.addView(words, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        Switch toggle = new Switch(context);
        toggle.setChecked(on);
        toggle.setContentDescription(title);
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{ACCENT, Color.rgb(170, 178, 190)}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{ACCENT, Color.rgb(110, 120, 135)}));
        toggle.setOnCheckedChangeListener(change);
        row.addView(toggle);
        row.setMinimumHeight(dp(52));
        row.setOnClickListener(tapped -> toggle.toggle());
        card.addView(row, below(6));
        return toggle;
    }

    void slider(LinearLayout card, String name, int min, int max, int now, IntConsumer change) {
        LinearLayout row = row();
        row.addView(text(name, 16, TEXT), new LinearLayout.LayoutParams(dp(76), LayoutParams.WRAP_CONTENT));
        TextView value = text(now + "%", 15, MUTED);
        value.setGravity(Gravity.END);
        SeekBar bar = new SeekBar(context);
        bar.setSaveEnabled(false); // the preference is the only source, also after a reset
        bar.setMax(max - min);
        bar.setProgress(now - min);
        bar.setContentDescription(name);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar changed, int progress, boolean fromUser) {
                if (!fromUser) return;
                value.setText((progress + min) + "%");
                change.accept(progress + min);
            }
            @Override public void onStartTrackingTouch(SeekBar started) {}
            @Override public void onStopTrackingTouch(SeekBar stopped) {}
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, dp(48), 1));
        row.addView(value, new LinearLayout.LayoutParams(dp(48), LayoutParams.WRAP_CONTENT));
        card.addView(row, below(4));
    }

    LinearLayout.LayoutParams below(int marginDp) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginDp);
        return params;
    }

    /** Equal shares of a row, with a gap between them. */
    void share(LinearLayout row, View... views) {
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
            if (i > 0) params.setMarginStart(dp(8));
            row.addView(views[i], params);
        }
    }
}
