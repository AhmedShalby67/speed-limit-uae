package com.shalaboka.speedlimit;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.InsetDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup.LayoutParams;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Settings: the live limit on one side; how the sign looks, where it goes, updates and the drive log on the other. */
public final class MainActivity extends Activity {
    /** Opens the updates, from the notification about a new version. */
    static final String ACTION_SHOW_UPDATE = "com.shalaboka.speedlimit.SHOW_UPDATE";

    private static final long REFRESH_MS = 1_000;
    private static final int WIDE_DP = 700;
    private static final int LOOK = 0, PLACE = 1, UPDATES = 2, LOG = 3;
    private static final int[] TAB_NAMES = {R.string.tab_look, R.string.tab_place, R.string.tab_updates, R.string.tab_log};
    private static final int[] SHAPES = {SignView.LIMIT_ONLY, SignView.STACKED, SignView.SIDE_BY_SIDE, SignView.DIAL};
    private static final int[] SHAPE_NAMES = {R.string.shape_limit, R.string.shape_below, R.string.shape_beside, R.string.shape_dial};
    private static final int[] MARGINS = {0, 5, 10, 20};
    private static final String STATE_TAB = "tab", STATE_SPLIT = "split";

    private Ui ui;
    private View page;
    private Hero hero;
    private UpdatesPanel updates;
    private PreviewView preview;
    private LinearLayout setup;
    private View locationRow;
    private View serviceRow;
    private TextView fullTab;
    private TextView splitTab;
    private TextView splitState;
    private TextView logButton;
    private final TextView[] tabs = new TextView[TAB_NAMES.length];
    private final View[] panels = new View[TAB_NAMES.length];
    private final View[] shapes = new View[SHAPES.length];
    private final View[] margins = new View[MARGINS.length];
    private String mapDate = "";
    private int openTab = LOOK;
    private boolean previewSplit;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            show();
            page.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Language.wrap(base));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        if (saved != null) {
            openTab = saved.getInt(STATE_TAB);
            previewSplit = saved.getBoolean(STATE_SPLIT);
        }
        build();
        if (saved == null) handle(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(STATE_TAB, openTab);
        state.putBoolean(STATE_SPLIT, previewSplit);
    }

    @Override
    public void onConfigurationChanged(Configuration changed) {
        super.onConfigurationChanged(changed);
        page.removeCallbacks(tick);
        build();
        page.post(tick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SpeedService.get() != null) SpeedService.get().startGps();
        readMapDate();
        updates.refresh();
        page.removeCallbacks(tick);
        tick.run();
    }

    @Override
    protected void onPause() {
        page.removeCallbacks(tick);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handle(intent);
    }

    private void handle(Intent intent) {
        if (!ACTION_SHOW_UPDATE.equals(intent.getAction())) return;
        open(UPDATES);
        updates.checkApp(true);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(SpeedService.PREFS, MODE_PRIVATE);
    }

    // ---- layout

    private void build() {
        readMapDate();
        Configuration now = getResources().getConfiguration();
        int signDp = Math.max(110, Math.min(230, now.screenHeightDp * 3 / 10));
        hero = new Hero(this, ui, prefs(), signDp, () -> {
            Language.switchOver(this);
            if (SpeedService.get() != null) SpeedService.get().showNotification();
            recreate();
        });

        LinearLayout side = ui.column();
        buildSetup(side);
        side.addView(buildTabs(), ui.below(0));
        LinearLayout[] columns = new LinearLayout[TAB_NAMES.length];
        for (int i = 0; i < columns.length; i++) {
            columns[i] = ui.column();
            panels[i] = columns[i];
            side.addView(columns[i], ui.below(12));
        }
        buildLook(columns[LOOK]);
        buildPlace(columns[PLACE]);
        updates = new UpdatesPanel(this, ui, prefs(), columns[UPDATES]);
        buildLog(columns[LOG]);
        open(openTab);

        page = now.screenWidthDp >= Math.max(WIDE_DP, now.screenHeightDp) ? wide(side) : narrow(side);
        page.setLayoutDirection(now.getLayoutDirection()); // the window itself follows the head unit's language
        setContentView(page);
    }

    private View wide(View side) {
        int gap = ui.dp(16);
        LinearLayout row = new LinearLayout(this);
        ScrollView left = new ScrollView(this), right = new ScrollView(this);
        left.setFillViewport(true);
        left.setPadding(gap, gap, gap, gap);
        left.addView(hero);
        right.setPaddingRelative(0, gap, gap, 0);
        right.addView(side);
        row.addView(left, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 3));
        row.addView(right, new LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 6));
        return row;
    }

    private View narrow(View side) {
        int gap = ui.dp(16);
        LinearLayout column = ui.column();
        column.setPadding(gap, gap, gap, gap);
        column.addView(hero, ui.below(0));
        column.addView(side, ui.below(12));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        return scroll;
    }

    private View buildTabs() {
        LinearLayout row = ui.row();
        row.setBackground(ui.shape(Ui.CARD, 16));
        row.setPadding(ui.dp(5), ui.dp(5), ui.dp(5), ui.dp(5));
        for (int i = 0; i < tabs.length; i++) {
            int tab = i;
            tabs[i] = ui.button(getString(TAB_NAMES[i]), false, tapped -> open(tab));
            tabs[i].setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        }
        ui.share(row, tabs);
        return row;
    }

    private void open(int tab) {
        openTab = tab;
        for (int i = 0; i < tabs.length; i++) {
            ui.selectTab(tabs[i], i == tab);
            panels[i].setVisibility(i == tab ? View.VISIBLE : View.GONE);
        }
    }

    private void buildSetup(LinearLayout column) {
        setup = ui.card(column);
        setup.addView(ui.title(getString(R.string.setup_title), 18));
        locationRow = step(R.string.setup_location, R.string.setup_location_detail, tapped -> askLocation());
        serviceRow = step(R.string.setup_service, R.string.setup_service_detail, tapped -> openAccessibility());
    }

    private View step(int name, int detail, View.OnClickListener onClick) {
        LinearLayout row = ui.row();
        ui.words(row, getString(name), ui.text(getString(detail), 14, Ui.MUTED));
        row.addView(ui.button(getString(R.string.allow), true, onClick));
        setup.addView(row, ui.below(10));
        return row;
    }

    private void buildLook(LinearLayout panel) {
        LinearLayout sign = ui.card(panel);
        LinearLayout row = ui.row();
        for (int i = 0; i < SHAPES.length; i++) shapes[i] = shape(SHAPES[i], SHAPE_NAMES[i]);
        ui.share(row, shapes);
        sign.addView(row, ui.below(0));
        sign.addView(note(R.string.shape_note), ui.below(8));
        ui.slider(sign, getString(R.string.size), Placement.MIN_SIZE, Placement.MAX_SIZE,
                prefs().getInt(Placement.KEY_SIZE, Placement.DEFAULT_SIZE), value -> save(Placement.KEY_SIZE, value));
        ui.slider(sign, getString(R.string.opacity), Placement.MIN_OPACITY, 100,
                prefs().getInt(Placement.KEY_OPACITY, Placement.DEFAULT_OPACITY), value -> save(Placement.KEY_OPACITY, value));

        LinearLayout colours = ui.card(panel);
        toggle(colours, R.string.night, R.string.night_detail, Placement.KEY_NIGHT, true);
        toggle(colours, R.string.alert, R.string.alert_detail, Placement.KEY_ALERT, true);
        LinearLayout red = ui.row();
        ui.words(red, getString(R.string.margin), ui.text(getString(R.string.margin_unit), 14, Ui.MUTED));
        for (int i = 0; i < MARGINS.length; i++) {
            int margin = MARGINS[i];
            TextView choice = ui.title(String.valueOf(margin), 16);
            choice.setGravity(Gravity.CENTER);
            margins[i] = ui.choice(choice, () -> save(Placement.KEY_MARGIN, margin));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(ui.dp(58), ui.dp(48));
            size.setMarginStart(ui.dp(6));
            red.addView(margins[i], size);
        }
        colours.addView(red, ui.below(6));

        LinearLayout more = ui.card(panel);
        more.addView(note(R.string.touch_help), ui.below(0));
        more.addView(ui.button(getString(R.string.reset), false,
                tapped -> confirm(R.string.reset_title, R.string.reset, this::reset)), ui.below(10));
    }

    /** A button that shows the shape itself. */
    private View shape(int style, int name) {
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(10));
        SignView sample = new SignView(this);
        sample.setStyle(style);
        sample.set(76, 80);
        int size = ui.dp(style == SignView.LIMIT_ONLY || style == SignView.DIAL ? 60 : 36);
        LinearLayout stage = ui.row(); // equally high, so the names line up
        stage.setGravity(Gravity.CENTER);
        stage.addView(sample, new LinearLayout.LayoutParams(SignView.width(style, size), SignView.height(style, size)));
        tile.addView(stage, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ui.dp(78)));
        TextView label = ui.text(getString(name), 15, Ui.TEXT);
        label.setGravity(Gravity.CENTER);
        tile.addView(label, ui.below(4));
        return ui.choice(tile, () -> {
            boolean showsSpeed = style != SignView.LIMIT_ONLY;
            SharedPreferences.Editor edit = prefs().edit().putBoolean(Placement.KEY_SHOW_SPEED, showsSpeed);
            if (showsSpeed) edit.putInt(Placement.KEY_STYLE, style); // kept, so a long press on the sign returns to it
            edit.apply();
            changed();
        });
    }

    private void buildPlace(LinearLayout panel) {
        LinearLayout card = ui.card(panel);
        LinearLayout row = ui.row();
        fullTab = ui.title(getString(R.string.full_map), 15);
        splitTab = ui.title(getString(R.string.split_screen), 15);
        for (TextView tab : new TextView[]{fullTab, splitTab}) {
            tab.setGravity(Gravity.CENTER);
            tab.setMinHeight(ui.dp(48));
            ui.choice(tab, () -> showLayout(tab == splitTab));
        }
        ui.share(row, fullTab, splitTab);
        card.addView(row, ui.below(0));
        preview = new PreviewView(this, prefs(), this::changed);
        preview.setBackground(ui.shape(Ui.RAISED, 14));
        LinearLayout.LayoutParams middle = ui.below(10);
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        card.addView(preview, middle);
        card.addView(note(R.string.drag_help), ui.below(8));
        card.addView(ui.button(getString(R.string.place_real), false, tapped -> placeOnScreen()), ui.below(10));
        LinearLayout follow = ui.card(panel);
        toggle(follow, R.string.follow, R.string.follow_detail, Placement.KEY_FOLLOW_SPLIT, true);
        splitState = ui.text("", 14, Ui.MUTED);
        follow.addView(splitState, ui.below(2));
        showLayout(previewSplit);
    }

    private void buildLog(LinearLayout panel) {
        LinearLayout card = ui.card(panel);
        toggle(card, R.string.log_on, R.string.log_on_detail, DriveLog.KEY_ON, false);
        card.addView(note(R.string.log_help), ui.below(8));
        LinearLayout row = ui.row();
        logButton = ui.button(getString(R.string.log_share), true, tapped -> shareLog());
        ui.share(row, logButton, ui.button(getString(R.string.log_delete), false,
                tapped -> confirm(R.string.log_delete_title, R.string.delete, () -> {
                    DriveLog.delete(this);
                    toast(R.string.log_deleted);
                })));
        card.addView(row, ui.below(12));
    }

    private void toggle(LinearLayout card, int name, int detail, String key, boolean byDefault) {
        ui.toggle(card, getString(name), getString(detail), prefs().getBoolean(key, byDefault), (box, on) -> {
            prefs().edit().putBoolean(key, on).apply();
            changed();
        });
    }

    private TextView note(int text) {
        return ui.text(getString(text), 14, Ui.MUTED);
    }

    // ---- state

    private void show() {
        SpeedService service = SpeedService.get();
        boolean located = granted(Manifest.permission.ACCESS_FINE_LOCATION) && (Build.VERSION.SDK_INT < 29
                || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION));
        boolean isSetUp = located && service != null;
        locationRow.setVisibility(located ? View.GONE : View.VISIBLE);
        serviceRow.setVisibility(service != null ? View.GONE : View.VISIBLE);
        setup.setVisibility(isSetUp ? View.GONE : View.VISIBLE);
        hero.show(service, isSetUp, mapDate);
        tabs[UPDATES].setText(getString(R.string.tab_updates) + (updates.hasNewApp() ? " •" : ""));

        boolean isSeen = service != null && service.splitNow() != null;
        splitState.setText(isSeen ? R.string.follow_works : R.string.follow_unseen);
        splitState.setTextColor(isSeen ? Ui.GOOD : Ui.MUTED);
        // A long press on the sign changes the shape too.
        int style = Placement.style(prefs()), margin = Placement.margin(prefs());
        for (int i = 0; i < shapes.length; i++) ui.select(shapes[i], SHAPES[i] == style);
        for (int i = 0; i < margins.length; i++) {
            ui.select(margins[i], MARGINS[i] == margin);
            margins[i].setEnabled(margin != Alarm.OFF);
            margins[i].setAlpha(margin == Alarm.OFF ? 0.4f : 1);
        }
    }

    private void showLayout(boolean split) {
        previewSplit = split;
        preview.setSplit(split);
        ui.select(fullTab, !split);
        ui.select(splitTab, split);
    }

    private void save(String key, int value) {
        prefs().edit().putInt(key, value).apply();
        changed();
    }

    private void changed() {
        preview.refresh();
        if (SpeedService.get() != null) SpeedService.get().refresh();
        show();
    }

    private void reset() {
        Placement.reset(prefs());
        page.removeCallbacks(tick);
        build();
        changed();
        page.postDelayed(tick, REFRESH_MS);
    }

    private void placeOnScreen() {
        if (SpeedService.get() == null) toast(R.string.finish_setup_first);
        else {
            SpeedService.get().preview();
            toast(R.string.place_real_toast);
        }
    }

    private void shareLog() {
        if (DriveLog.isEmpty(this)) {
            toast(R.string.log_empty);
            return;
        }
        Task.run(this, logButton, R.string.log_saving, () -> DriveLog.export(this), file -> {
            toast(R.string.log_saved);
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/csv")
                            .putExtra(Intent.EXTRA_STREAM, file).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    getString(R.string.log_share_title)));
        }, () -> toast(R.string.log_failed));
    }

    /** Map date of the limits in use, in words. */
    String mapDate() {
        return mapDate;
    }

    void readMapDate() {
        String date = RoadFile.date(this);
        try {
            mapDate = LocalDate.parse(date).format(DateTimeFormatter.ofPattern("d MMMM yyyy",
                    getResources().getConfiguration().getLocales().get(0)));
        } catch (DateTimeParseException odd) {
            mapDate = date;
        }
    }

    // ---- permissions and messages

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void askLocation() {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 1);
    }

    /** After "don't ask again" Android refuses without asking, so the driver is taken to where it can be allowed. */
    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        for (int i = 0; i < results.length; i++) {
            if (results[i] == PackageManager.PERMISSION_GRANTED || shouldShowRequestPermissionRationale(permissions[i])) continue;
            toast(R.string.setup_location_detail);
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            return;
        }
    }

    private void openAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException missing) {
            toast(R.string.accessibility_path);
        }
    }

    private void confirm(int question, int yes, Runnable action) {
        AlertDialog dialog = new AlertDialog.Builder(this).setMessage(question)
                .setPositiveButton(yes, (asked, which) -> action.run())
                .setNegativeButton(R.string.cancel, null).create();
        dialog.getWindow().getDecorView().setLayoutDirection(page.getLayoutDirection());
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(ui.shape(Ui.RAISED, 20), ui.dp(16)));
        dialog.show();
        for (int button : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
            dialog.getButton(button).setTextSize(17);
            dialog.getButton(button).setMinHeight(ui.dp(56));
        }
    }

    void toast(int message) {
        toast(getString(message));
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
