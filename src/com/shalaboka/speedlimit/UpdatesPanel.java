package com.shalaboka.speedlimit;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The Updates tab: newer speed limits, newer versions of the app, and what the limits are worth. */
final class UpdatesPanel {
    private final MainActivity screen;
    private final Ui ui;
    private final Updater updater;
    private final TextView roadsText;
    private final TextView roadsButton;
    private final TextView appText;
    private final TextView appButton;
    private Updater.AppUpdate found;

    UpdatesPanel(MainActivity screen, Ui ui, SharedPreferences prefs, LinearLayout panel) {
        this.screen = screen;
        this.ui = ui;
        updater = new Updater(screen);
        LinearLayout card = ui.card(panel);
        roadsText = ui.text("", 14, Ui.MUTED);
        roadsButton = ui.button(screen.getString(R.string.update), false, tapped -> updateRoads());
        row(card, R.string.roads, roadsText, roadsButton);
        appText = ui.text("", 14, Ui.MUTED);
        appButton = ui.button("", false, tapped -> { if (found == null) checkApp(true); else installApp(); });
        row(card, R.string.app, appText, appButton);
        ui.toggle(card, screen.getString(R.string.auto_update), screen.getString(R.string.auto_update_detail),
                prefs.getBoolean(Updater.KEY_AUTO, true),
                (box, on) -> prefs.edit().putBoolean(Updater.KEY_AUTO, on).apply());
        LinearLayout about = ui.card(panel);
        about.addView(ui.text(screen.getString(R.string.about), 15, Ui.TEXT), ui.below(0));
        about.addView(ui.text(screen.getString(R.string.map_credit), 13, Ui.MUTED), ui.below(8));
        refresh();
        if (updater.appDue()) checkApp(false);
    }

    /** The service also updates and checks, while this screen is away. */
    void refresh() {
        if (roadsButton.isEnabled()) roadsText.setText(screen.getString(R.string.roads_of, screen.mapDate()));
        if (!appButton.isEnabled()) return;
        found = updater.knownApp();
        showApp();
    }

    boolean hasNewApp() {
        return found != null;
    }

    private void row(LinearLayout card, int name, TextView detail, TextView button) {
        LinearLayout row = ui.row();
        ui.words(row, screen.getString(name), detail);
        row.addView(button);
        row.setMinimumHeight(ui.dp(64));
        card.addView(row, ui.below(0));
    }

    private void updateRoads() {
        Task.run(screen, roadsButton, R.string.updating, updater::updateRoads, isNewer -> {
            screen.readMapDate();
            roadsText.setText(screen.getString(isNewer ? R.string.roads_updated : R.string.roads_newest, screen.mapDate()));
            if (isNewer && SpeedService.get() != null) SpeedService.get().loadRoads();
        }, () -> screen.toast(R.string.offline));
    }

    /** {@code isAsked} is false for the daily check, which keeps quiet when there is no internet. */
    void checkApp(boolean isAsked) {
        if (!appButton.isEnabled()) return;
        Task.run(screen, appButton, R.string.checking, updater::findApp, update -> {
            found = update;
            showApp();
            if (update == null && isAsked) appText.setText(screen.getString(R.string.version_newest, versionName()));
        }, () -> { if (isAsked) screen.toast(R.string.offline); });
    }

    private void showApp() {
        appText.setText(found == null ? screen.getString(R.string.version, versionName())
                : screen.getString(R.string.version_ready, found.name) + (found.notes.isEmpty() ? "" : "\n" + found.notes));
        appButton.setText(found == null ? R.string.check : R.string.install);
    }

    private void installApp() {
        if (!screen.getPackageManager().canRequestPackageInstalls()) {
            screen.toast(R.string.allow_installs);
            try {
                screen.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + screen.getPackageName())));
            } catch (ActivityNotFoundException missing) {
                screen.toast(R.string.allow_installs_path);
            }
            return;
        }
        Updater.AppUpdate update = found;
        Task.run(screen, appButton, R.string.downloading, () -> { updater.installApp(update); return update; },
                handedOver -> {}, () -> screen.toast(R.string.offline));
    }

    private String versionName() {
        try {
            return screen.getPackageManager().getPackageInfo(screen.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
