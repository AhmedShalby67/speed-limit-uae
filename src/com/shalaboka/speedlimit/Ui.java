package com.shalaboka.speedlimit;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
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
    private static final int STRONG = Color.rgb(41, 98, 214), CHOSEN = Color.rgb(31, 52, 92), OFF = Color.rgb(72, 82, 98);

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

    LinearLayout card(LinearLayout parent) {
        LinearLayout card = column();
        card.setBackground(shape(CARD, 20));
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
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
        text.setLineSpacing(0, 1.1f);
        // By the language of the app, so a Latin word also starts on the right in Arabic.
        boolean isRtl = context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        text.setTextDirection(isRtl ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        return text;
    }

    TextView title(String value, float sp) {
        TextView title = text(value, sp, TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return title;
    }

    /** A name with a detail under it, taking the free width of a row. */
    LinearLayout words(LinearLayout row, String name, TextView detail) {
        LinearLayout words = column();
        words.addView(text(name, 17, TEXT));
        words.addView(detail);
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1);
        rest.setMarginEnd(dp(12));
        row.addView(words, rest);
        return words;
    }

    TextView button(String label, boolean primary, View.OnClickListener onClick) {
        TextView button = title(label, 15);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setMinWidth(dp(92));
        button.setPadding(dp(16), dp(6), dp(16), dp(6));
        button.setBackground(pressable(shape(primary ? STRONG : RAISED, 14)));
        button.setOnClickListener(onClick);
        isButton(button);
        return button;
    }

    /** Says "button" to a screen reader. */
    private static void isButton(View view) {
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    /** One of a few choices; {@link #select} marks the chosen one. */
    <T extends View> T choice(T view, Runnable onChosen) {
        view.setOnClickListener(tapped -> onChosen.run());
        isButton(view);
        select(view, false);
        return view;
    }

    /** Does nothing when it already looks right, so it can run every second without cutting a touch effect. */
    void select(View choice, boolean chosen) {
        if (Boolean.valueOf(chosen).equals(choice.getTag())) return;
        choice.setTag(chosen);
        GradientDrawable shape = shape(chosen ? CHOSEN : RAISED, 14);
        shape.setStroke(dp(2), chosen ? ACCENT : Color.TRANSPARENT);
        choice.setBackground(pressable(shape));
        choice.setSelected(chosen);
    }

    /** Marks the open tab. */
    void selectTab(TextView tab, boolean open) {
        tab.setBackground(pressable(shape(open ? STRONG : CARD, 12)));
        tab.setTextColor(open ? Color.WHITE : MUTED);
        tab.setSelected(open);
    }

    Switch toggle(LinearLayout card, String name, String detail, boolean on, CompoundButton.OnCheckedChangeListener change) {
        LinearLayout row = row();
        words(row, name, text(detail, 14, MUTED));
        Switch toggle = new Switch(context);
        GradientDrawable thumb = shape(Color.WHITE, 13);
        thumb.setSize(dp(26), dp(26));
        toggle.setThumbDrawable(new InsetDrawable(thumb, dp(3)));
        GradientDrawable track = shape(OFF, 16);
        track.setColor(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACCENT, OFF}));
        track.setSize(dp(56), dp(32));
        toggle.setTrackDrawable(track);
        toggle.setSwitchMinWidth(dp(56));
        toggle.setBackground(null);
        toggle.setChecked(on);
        toggle.setContentDescription(name);
        toggle.setOnCheckedChangeListener(change);
        row.addView(toggle);
        row.setMinimumHeight(dp(60));
        row.setOnClickListener(tapped -> toggle.toggle());
        card.addView(row, below(0));
        return toggle;
    }

    void slider(LinearLayout card, String name, int min, int max, int now, IntConsumer change) {
        LinearLayout row = row();
        row.addView(text(name, 17, TEXT), new LinearLayout.LayoutParams(dp(84), LayoutParams.WRAP_CONTENT));
        TextView value = text(now + "%", 16, MUTED);
        value.setGravity(Gravity.END);
        SeekBar bar = new SeekBar(context);
        bar.setSaveEnabled(false); // the preference is the only source, also after a reset
        bar.setProgressDrawable(thickLine());
        GradientDrawable thumb = shape(Color.WHITE, 14);
        thumb.setSize(dp(28), dp(28));
        bar.setThumb(thumb);
        bar.setThumbOffset(dp(14));
        bar.setPadding(dp(16), 0, dp(16), 0);
        bar.setSplitTrack(false);
        bar.setBackground(null);
        bar.setMax(max - min);
        bar.setProgress(now - min);
        bar.setContentDescription(name);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar changed, int progress, boolean fromUser) {
                if (!fromUser) return;
                value.setText((progress + min) + "%");
                change.accept(progress + min);
            }
            @Override public void onStartTrackingTouch(SeekBar started) {}
            @Override public void onStopTrackingTouch(SeekBar stopped) {}
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, dp(52), 1));
        row.addView(value, new LinearLayout.LayoutParams(dp(52), LayoutParams.WRAP_CONTENT));
        card.addView(row, below(0));
    }

    private Drawable thickLine() {
        LayerDrawable line = new LayerDrawable(new Drawable[]{shape(RAISED, 4),
                new ClipDrawable(shape(ACCENT, 4), Gravity.LEFT, ClipDrawable.HORIZONTAL)});
        line.setId(0, android.R.id.background);
        line.setId(1, android.R.id.progress);
        for (int layer = 0; layer < 2; layer++) {
            line.setLayerHeight(layer, dp(8));
            line.setLayerGravity(layer, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL);
        }
        return line;
    }

    LinearLayout.LayoutParams below(int marginDp) {
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginDp);
        return params;
    }

    LinearLayout.LayoutParams wrapped(int marginDp) {
        LinearLayout.LayoutParams params = below(marginDp);
        params.width = LayoutParams.WRAP_CONTENT;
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
