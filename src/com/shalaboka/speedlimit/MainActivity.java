package com.shalaboka.speedlimit;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** Settings: a picture of CarPlay to place the sign on, how it looks, and updates. */
public final class MainActivity extends Activity {
    private static final long REFRESH_MS = 1_000;
    private static final int WIDE_DP = 700;
    private static final String OFFLINE = "Could not update. Check that the screen has internet.";
    /** In the order of SignView's shape constants. */
    private static final String[] SHAPES = {"Below", "Beside", "One circle"};

    private Ui ui;
    private Updater updater;
    private PreviewView preview;
    private boolean previewSplit;
    private TextView status;
    private LinearLayout setup;
    private View locationRow;
    private View serviceRow;
    private View fullTab;
    private View splitTab;
    private TextView splitState;
    private Switch showSpeed;
    private final LinearLayout[] shapes = new LinearLayout[SHAPES.length];
    private TextView roadsText;
    private TextView roadsButton;
    private TextView appText;
    private TextView appButton;
    private TextView logButton;
    private Updater.AppUpdate found;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            show();
            status.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Ui(this);
        updater = new Updater(this);
        build();
        if (updater.appDue()) checkApp(false);
    }

    @Override
    public void onConfigurationChanged(Configuration changed) {
        super.onConfigurationChanged(changed);
        build();
        show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (SpeedService.get() != null) SpeedService.get().startGps();
        status.removeCallbacks(tick);
        tick.run();
    }

    @Override
    protected void onPause() {
        status.removeCallbacks(tick);
        super.onPause();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(SpeedService.PREFS, MODE_PRIVATE);
    }

    // ---- layout

    private void build() {
        if (status != null) status.removeCallbacks(tick);
        LinearLayout left = ui.column(), right = ui.column();
        buildPlacement(left);
        buildSetup(right);
        buildLook(right);
        buildUpdates(right);
        buildLog(right);
        buildAbout(right);

        int gap = ui.dp(16);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        if (getResources().getConfiguration().screenWidthDp >= WIDE_DP) {
            LinearLayout page = new LinearLayout(this);
            ScrollView leftScroll = new ScrollView(this);
            left.setPadding(gap, gap, gap / 2, gap);
            right.setPadding(gap / 2, gap, gap, gap);
            leftScroll.addView(left);
            scroll.addView(right);
            page.addView(leftScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            page.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            setContentView(page);
        } else {
            LinearLayout page = ui.column();
            page.setPadding(gap, gap, gap, gap);
            page.addView(left);
            page.addView(right, ui.below(0));
            scroll.addView(page);
            setContentView(scroll);
        }
        if (SpeedService.get() != null || status.getParent() != null) status.post(tick);
    }

    private void buildPlacement(LinearLayout column) {
        LinearLayout top = ui.row();
        TextView title = ui.text("Speed Limit", 24, Ui.TEXT);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        status = ui.text("", 14, Ui.TEXT);
        status.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
        status.setBackground(ui.shape(Ui.RAISED, 20));
        top.addView(status);
        LinearLayout.LayoutParams above = ui.below(0);
        above.bottomMargin = ui.dp(12);
        column.addView(top, above);

        LinearLayout card = ui.card(column, "Where the sign goes");
        LinearLayout tabs = ui.row();
        fullTab = ui.button("Full map", false, v -> showLayout(false));
        splitTab = ui.button("Split screen", false, v -> showLayout(true));
        ui.share(tabs, fullTab, splitTab);
        card.addView(tabs, ui.below(10));
        preview = new PreviewView(this, prefs(), this::changed);
        preview.setBackground(ui.shape(Ui.RAISED, 14));
        card.addView(preview, ui.below(10));
        card.addView(ui.text("Drag the sign on the picture. Each layout keeps its own place.", 13, Ui.MUTED), ui.below(8));
        card.addView(ui.button("Place it on the real screen (20 s)", false, v -> placeOnScreen()), ui.below(10));
        ui.toggle(card, "Follow the map in split screen", "Moves and shrinks the sign with the small map",
                prefs().getBoolean(Placement.KEY_FOLLOW_SPLIT, true), (box, on) -> {
                    prefs().edit().putBoolean(Placement.KEY_FOLLOW_SPLIT, on).apply();
                    changed();
                });
        splitState = ui.text("", 13, Ui.MUTED);
        card.addView(splitState, ui.below(2));
        showLayout(previewSplit);
    }

    private void buildSetup(LinearLayout column) {
        setup = ui.card(column, "Finish the setup");
        locationRow = step("Location", "Choose \"Allow all the time\"", v -> askLocation());
        serviceRow = step("Speed Limit over CarPlay", "Turn it on in Accessibility", v -> openAccessibility());
    }

    private View step(String title, String detail, View.OnClickListener onClick) {
        LinearLayout row = ui.row(), words = ui.column();
        words.addView(ui.text(title, 16, Ui.TEXT));
        words.addView(ui.text(detail, 13, Ui.MUTED));
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(ui.button("Allow", true, onClick));
        setup.addView(row, ui.below(10));
        return row;
    }

    private void buildLook(LinearLayout column) {
        LinearLayout card = ui.card(column, "Look");
        showSpeed = ui.toggle(card, "Show my speed", "Covers the speed of Google Maps",
                Placement.showsSpeed(prefs()), (box, on) -> {
                    prefs().edit().putBoolean(Placement.KEY_SHOW_SPEED, on).apply();
                    changed();
                });
        LinearLayout row = ui.row();
        for (int i = 0; i < SHAPES.length; i++) shapes[i] = shape(i);
        ui.share(row, shapes);
        card.addView(row, ui.below(8));
        ui.slider(card, "Size", Placement.MIN_SIZE, Placement.MAX_SIZE,
                prefs().getInt(Placement.KEY_SIZE, Placement.DEFAULT_SIZE), value -> save(Placement.KEY_SIZE, value));
        ui.slider(card, "Opacity", Placement.MIN_OPACITY, 100,
                prefs().getInt(Placement.KEY_OPACITY, Placement.DEFAULT_OPACITY), value -> save(Placement.KEY_OPACITY, value));
        card.addView(ui.button("Reset place and look", false, v -> reset()), ui.below(8));
    }

    /** A button that shows the shape itself. */
    private LinearLayout shape(int style) {
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(ui.dp(6), ui.dp(10), ui.dp(6), ui.dp(8));
        SignView sample = new SignView(this);
        sample.setStyle(style);
        sample.set(76, 80);
        int size = ui.dp(style == SignView.DIAL ? 46 : 32);
        tile.addView(sample, new LinearLayout.LayoutParams(SignView.width(style, size), SignView.height(style, size)));
        TextView name = ui.text(SHAPES[style], 13, Ui.TEXT);
        name.setGravity(Gravity.CENTER);
        tile.addView(name, ui.below(6));
        tile.setOnClickListener(v -> {
            prefs().edit().putInt(Placement.KEY_STYLE, style).putBoolean(Placement.KEY_SHOW_SPEED, true).apply();
            showSpeed.setChecked(true);
            changed();
        });
        return tile;
    }

    private void buildUpdates(LinearLayout column) {
        LinearLayout card = ui.card(column, "Updates");
        roadsText = ui.text("", 14, Ui.MUTED);
        roadsButton = ui.button("Update", false, v -> updateRoads());
        card.addView(updateRow("Speed limits", roadsText, roadsButton), ui.below(8));
        appText = ui.text("", 14, Ui.MUTED);
        appButton = ui.button("Check", false, v -> { if (found == null) checkApp(true); else installApp(); });
        card.addView(updateRow("App", appText, appButton), ui.below(10));
        ui.toggle(card, "Update automatically", "Speed limits every 2 weeks, when the screen has internet",
                prefs().getBoolean(Updater.KEY_AUTO, true),
                (box, on) -> prefs().edit().putBoolean(Updater.KEY_AUTO, on).apply());
        roadsText.setText("Map of " + RoadFile.date(this));
        showApp();
    }

    private View updateRow(String title, TextView detail, TextView button) {
        LinearLayout row = ui.row(), words = ui.column();
        words.addView(ui.text(title, 16, Ui.TEXT));
        words.addView(detail);
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(button);
        return row;
    }

    private void buildLog(LinearLayout column) {
        LinearLayout card = ui.card(column, "Drive log");
        ui.toggle(card, "Record my drives", "To find roads with a wrong limit. Stays on this screen until you share it.",
                prefs().getBoolean(DriveLog.KEY_ON, false),
                (box, on) -> prefs().edit().putBoolean(DriveLog.KEY_ON, on).apply());
        card.addView(ui.text("Wrong limit? Tap the sign twice there: it hides, comes back, and the place is marked.",
                13, Ui.MUTED), ui.below(4));
        LinearLayout row = ui.row();
        logButton = ui.button("Save and share", false, v -> shareLog());
        ui.share(row, logButton, ui.button("Delete the log", false, v -> {
            DriveLog.delete(this);
            toast("Drive log deleted");
        }));
        card.addView(row, ui.below(10));
    }

    private void buildAbout(LinearLayout column) {
        column.addView(ui.text("Tap the sign over CarPlay to hide it and tap the dot to bring it back. Press and hold "
                + "it to add or remove your speed.\n\nLimits come from a map and can be missing or out of date. The road "
                + "sign always wins.\n\nMap data © OpenStreetMap contributors (ODbL), openstreetmap.org/copyright",
                13, Ui.MUTED), ui.below(4));
    }

    // ---- state

    private void show() {
        SpeedService service = SpeedService.get();
        boolean located = granted(Manifest.permission.ACCESS_FINE_LOCATION) && (Build.VERSION.SDK_INT < 29
                || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION));
        locationRow.setVisibility(located ? View.GONE : View.VISIBLE);
        serviceRow.setVisibility(service != null ? View.GONE : View.VISIBLE);
        setup.setVisibility(located && service != null ? View.GONE : View.VISIBLE);

        String now;
        boolean good = false;
        if (!located || service == null) now = "Setup needed";
        else if (!service.roadsReady()) now = "Loading limits…";
        else if (service.fixAge() < 0) now = "Waiting for GPS";
        else if (service.fixAge() > 10) now = "GPS lost";
        else {
            good = true;
            now = service.currentLimit() == RoadLimits.UNKNOWN ? "Ready" : "This road: " + service.currentLimit();
        }
        status.setText(now);
        status.setTextColor(good ? Ui.GOOD : Ui.WARN);

        Boolean split = service == null ? null : service.splitNow();
        splitState.setText(split == null ? "Not detected yet. Needs the patched DiPlay, with CarPlay open."
                : "Working. CarPlay is now on " + (split ? "the split screen." : "the full map."));
        splitState.setTextColor(split == null ? Ui.MUTED : Ui.GOOD);
        // A long press on the sign changes this too.
        boolean speed = Placement.showsSpeed(prefs());
        if (showSpeed.isChecked() != speed) showSpeed.setChecked(speed);
        for (int i = 0; i < shapes.length; i++) {
            ui.select(shapes[i], speed && i == Placement.speedStyle(prefs()));
            shapes[i].setAlpha(speed ? 1 : 0.5f);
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
        prefs().edit().remove("x").remove("y").remove("xSplit").remove("ySplit").remove(Placement.KEY_STYLE)
                .remove(Placement.KEY_SHOW_SPEED).remove(Placement.KEY_SIZE).remove(Placement.KEY_OPACITY)
                .remove(Placement.KEY_FOLLOW_SPLIT).remove(Placement.KEY_MINIMIZED).apply();
        build();
        changed();
    }

    private void placeOnScreen() {
        if (SpeedService.get() == null) toast("Finish the setup first");
        else {
            SpeedService.get().preview();
            toast("Open CarPlay and drag the sign");
        }
    }

    // ---- permissions

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void askLocation() {
        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 1);
    }

    private void openAccessibility() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (ActivityNotFoundException missing) {
            toast("Open Settings → Accessibility → Speed Limit over CarPlay");
        }
    }

    // ---- updates

    private interface Work<T> { T run() throws IOException; }

    private interface Done<T> { void with(T result); }

    /** {@code failure} is shown when it goes wrong; null keeps quiet. */
    private <T> void inBackground(TextView button, String busy, String failure, Work<T> work, Done<T> done) {
        CharSequence label = button.getText();
        button.setText(busy);
        button.setEnabled(false);
        new Thread(() -> {
            try {
                T result = work.run();
                runOnUiThread(() -> { restore(button, label); done.with(result); });
            } catch (IOException | RuntimeException error) {
                Log.w("SpeedLimit", "Failed: " + busy, error);
                runOnUiThread(() -> {
                    restore(button, label);
                    if (failure != null) toast(failure);
                });
            }
        }, "update").start();
    }

    private static void restore(TextView button, CharSequence label) {
        button.setText(label);
        button.setEnabled(true);
    }

    private void shareLog() {
        if (DriveLog.isEmpty(this)) {
            toast("Nothing recorded yet");
            return;
        }
        inBackground(logButton, "Saving…", "Could not save the log", () -> DriveLog.export(this), file -> {
            toast("Saved in Download/SpeedLimit");
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/csv")
                    .putExtra(Intent.EXTRA_STREAM, file).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share the drive log"));
        });
    }

    private void updateRoads() {
        inBackground(roadsButton, "Updating…", OFFLINE, updater::updateRoads, newer -> {
            roadsText.setText("Map of " + RoadFile.date(this) + (newer ? ", just updated" : ", already the newest"));
            if (newer && SpeedService.get() != null) SpeedService.get().loadRoads();
        });
    }

    private void checkApp(boolean loud) {
        inBackground(appButton, "Checking…", loud ? OFFLINE : null, updater::findApp, update -> {
            found = update;
            showApp();
            if (update == null && loud) appText.setText(versionName() + ", already the newest");
        });
    }

    private void showApp() {
        appText.setText(found == null ? "Version " + versionName()
                : "Version " + found.name + " is ready" + (found.notes.isEmpty() ? "" : "\n" + found.notes));
        appButton.setText(found == null ? "Check" : "Install");
    }

    private void installApp() {
        if (!getPackageManager().canRequestPackageInstalls()) {
            toast("Allow Speed Limit to install apps, then come back");
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException missing) {
                toast("Allow it in Settings → Apps → Special access → Install unknown apps");
            }
            return;
        }
        Updater.AppUpdate update = found;
        inBackground(appButton, "Downloading…", OFFLINE, () -> { updater.installApp(update); return true; }, ok -> { });
    }

    /** Android answers an install here: first to ask the driver, then with the result. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!Updater.ACTION_INSTALL_STATUS.equals(intent.getAction())) return;
        int code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) startActivity(ask);
        } else if (code != PackageInstaller.STATUS_SUCCESS && code != PackageInstaller.STATUS_FAILURE_ABORTED) {
            toast("Not installed: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
