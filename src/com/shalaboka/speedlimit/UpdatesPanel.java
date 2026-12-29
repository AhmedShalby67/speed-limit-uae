package com.shalaboka.speedlimit;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.time.LocalDate;

/** The Updates tab: newer speed limits, newer versions of the app, and what the limits are worth. */
final class UpdatesPanel {
    private final MainActivity screen;
    private final Ui ui;
    private final Updater updater;
    private final TextView roadsText;
    private final TextView roadsButton;
    private final TextView fixesText;
    private final View fixesRow;
    private final TextView appText;
    private final TextView appButton;
    private final SharedPreferences prefs;
    private Updater.AppUpdate found;

    UpdatesPanel(MainActivity screen, Ui ui, SharedPreferences prefs, LinearLayout panel) {
        this.screen = screen;
        this.ui = ui;
        this.prefs = prefs;
        updater = new Updater(screen);
        LinearLayout card = ui.card(panel);
        roadsText = ui.text("", 14, Ui.MUTED);
        roadsButton = ui.button(screen.getString(R.string.update), false, tapped -> updateRoads());
        row(card, R.string.roads, roadsText, roadsButton);
        fixesText = ui.text("", 14, Ui.MUTED);
        fixesRow = row(card, R.string.fixes, fixesText, ui.button(screen.getString(R.string.delete), false,
                tapped -> screen.confirm(R.string.fixes_delete_title, R.string.delete, () -> {
                    MyLimits.clear(prefs);
                    if (SpeedService.get() != null) SpeedService.get().loadRoads();
                    refresh();
                })));
        appText = ui.text("", 14, Ui.MUTED);
        appButton = ui.button("", false, tapped -> { if (found == null) checkApp(true); else installApp(); });
        row(card, R.string.app, appText, appButton);
        row(card, R.string.phone, ui.text(screen.getString(R.string.phone_detail), 14, Ui.MUTED),
                ui.button(screen.getString(R.string.phone_code), true, tapped -> fromPhone()));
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
        int fixes = MyLimits.count(prefs);
        fixesText.setText(screen.getString(R.string.fixes_detail, String.valueOf(fixes)));
        fixesRow.setVisibility(fixes > 0 ? View.VISIBLE : View.GONE);
        if (roadsButton.isEnabled()) roadsText.setText(screen.getString(R.string.roads_of, screen.mapDate()));
        if (!appButton.isEnabled()) return;
        found = updater.knownApp();
        showApp();
    }

    boolean hasNewApp() {
        return found != null;
    }

    private View row(LinearLayout card, int name, TextView detail, TextView button) {
        LinearLayout row = ui.row();
        ui.words(row, screen.getString(name), detail);
        row.addView(button);
        row.setMinimumHeight(ui.dp(64));
        card.addView(row, ui.below(0));
        return row;
    }

    private void updateRoads() {
        Task.run(screen, roadsButton, R.string.updating, updater::updateRoads, this::showRoads, this::sayWhy);
    }

    private void showRoads(boolean isNewer) {
        screen.readMapDate();
        roadsText.setText(screen.getString(isNewer ? R.string.roads_updated : R.string.roads_newest, screen.mapDate()));
        if (isNewer && SpeedService.get() != null) SpeedService.get().loadRoads();
    }

    /** With a clock before the date of its own map, the head unit trusts no web site. */
    private void sayWhy() {
        boolean isClockWrong = LocalDate.now().toString().compareTo(RoadFile.date(screen)) < 0;
        screen.toast(isClockWrong ? R.string.clock_wrong : R.string.offline);
    }

    private void fromPhone() {
        if (asksToInstall()) return;
        try {
            CodePage.show(screen, ui, new UpdateServer(screen, updater, () -> screen.runOnUiThread(() -> showRoads(true))),
                    R.string.phone_steps);
        } catch (IOException failed) {
            screen.toast(R.string.log_no_network);
        }
    }

    /** {@code isAsked} is false for the daily check, which keeps quiet when there is no internet. */
    void checkApp(boolean isAsked) {
        if (!appButton.isEnabled()) return;
        Task.run(screen, appButton, R.string.checking, updater::findApp, update -> {
            found = update;
            showApp();
            if (update == null && isAsked) appText.setText(screen.getString(R.string.version_newest, versionName()));
        }, () -> { if (isAsked) sayWhy(); });
    }

    private void showApp() {
        appText.setText(found == null ? screen.getString(R.string.version, versionName())
                : screen.getString(R.string.version_ready, found.name) + (found.notes.isEmpty() ? "" : "\n" + found.notes));
        appButton.setText(found == null ? R.string.check : R.string.install);
    }

    private void installApp() {
        if (asksToInstall()) return;
        Updater.AppUpdate update = found;
        Task.run(screen, appButton, R.string.downloading, () -> { updater.installApp(update); return update; },
                handedOver -> {}, this::sayWhy);
    }

    /** True when the driver was sent to allow installs first. */
    private boolean asksToInstall() {
        if (screen.getPackageManager().canRequestPackageInstalls()) return false;
        try {
            screen.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + screen.getPackageName())));
            screen.toast(R.string.allow_installs);
            return true;
        } catch (ActivityNotFoundException missing) {
            screen.toast(R.string.allow_installs_path);
            return false; // the limits need no permission, and Android asks again for the app
        }
    }

    private String versionName() {
        try {
            return screen.getPackageManager().getPackageInfo(screen.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
