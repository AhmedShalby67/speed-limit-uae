package com.shalaboka.speedlimit;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;

/** The Log tab: what the sign did lately and why, recording drives, and getting the log to a phone or a laptop. */
final class LogPanel {
    private static final int LINES = 12;
    private static final int QR_BORDER = 4;

    private final MainActivity screen;
    private final Ui ui;
    private final TextView recent;
    private final TextView sendButton;
    private final TextView saveButton;

    LogPanel(MainActivity screen, Ui ui, SharedPreferences prefs, LinearLayout panel) {
        this.screen = screen;
        this.ui = ui;
        LinearLayout send = ui.card(panel);
        send.addView(ui.text(screen.getString(R.string.log_send_detail), 15, Ui.TEXT), ui.below(0));
        LinearLayout row = ui.row();
        sendButton = ui.button(screen.getString(R.string.log_send), true, tapped -> send());
        saveButton = ui.button(screen.getString(R.string.log_share), false, tapped -> save());
        ui.share(row, sendButton, saveButton, ui.button(screen.getString(R.string.log_delete), false,
                tapped -> screen.confirm(R.string.log_delete_title, R.string.delete, () -> {
                    DriveLog.delete(screen);
                    screen.toast(R.string.log_deleted);
                    refresh();
                })));
        send.addView(row, ui.below(12));

        LinearLayout record = ui.card(panel);
        ui.toggle(record, screen.getString(R.string.log_on), screen.getString(R.string.log_on_detail),
                prefs.getBoolean(DriveLog.KEY_ON, false), (box, on) -> prefs.edit().putBoolean(DriveLog.KEY_ON, on).apply());
        record.addView(ui.text(screen.getString(R.string.log_help), 14, Ui.MUTED), ui.below(8));

        LinearLayout events = ui.card(panel);
        events.addView(ui.title(screen.getString(R.string.log_recent), 16), ui.below(0));
        recent = ui.text("", 15, Ui.MUTED);
        recent.setLineSpacing(0, 1.3f);
        events.addView(recent, ui.below(6));
    }

    /** Newest first. */
    void refresh() {
        DriveLog.recent(screen, LINES, events -> screen.runOnUiThread(() -> show(events)));
    }

    private void show(List<String[]> events) {
        if (screen.isDestroyed()) return;
        StringBuilder text = new StringBuilder();
        String before = "";
        for (String[] event : events) {
            String words = words(event[1]);
            if (words.equals(before)) continue; // the same screen change, told twice
            before = words;
            text.insert(0, event[0].substring(5, 16) + "   " + words + (text.length() > 0 ? "\n" : ""));
        }
        recent.setText(text.length() > 0 ? text : screen.getString(R.string.log_empty));
    }

    private String words(String event) {
        String[] parts = event.split(" ", 3);
        if (parts[0].equals("start")) return screen.getString(R.string.event_start);
        if (parts[0].equals("show")) return screen.getString(R.string.event_show);
        if (parts[0].equals("split")) return screen.getString(R.string.carplay_split);
        if (parts[0].equals("full")) return screen.getString(R.string.carplay_full);
        if (!parts[0].equals("hide") || parts.length < 2) return event;
        return screen.getString(R.string.event_hide, screen.getString(reason(parts[1])));
    }

    private static int reason(String name) {
        switch (name) {
            case "no-map": return R.string.why_no_map;
            case "no-gps": return R.string.why_no_gps;
            case "parked": return R.string.why_parked;
            case "not-moved-yet": return R.string.why_not_moved;
            default: return R.string.why_other_screen;
        }
    }

    private void send() {
        String address;
        LogServer server;
        try {
            server = new LogServer(screen, () -> screen.runOnUiThread(() -> screen.toast(R.string.log_sent)));
            address = server.address();
        } catch (IOException failed) {
            screen.toast(R.string.log_failed);
            return;
        }
        if (address == null) {
            server.close();
            screen.toast(R.string.log_no_network);
            return;
        }
        LinearLayout page = ui.row();
        page.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), 0);
        ImageView code = new ImageView(screen);
        BitmapDrawable squares = new BitmapDrawable(screen.getResources(), picture(QrCode.of(address)));
        squares.setFilterBitmap(false);
        code.setImageDrawable(squares);
        code.setContentDescription(address);
        page.addView(code, new LinearLayout.LayoutParams(ui.dp(230), ui.dp(230)));
        LinearLayout help = ui.column();
        help.setGravity(Gravity.CENTER_VERTICAL);
        help.addView(ui.text(screen.getString(R.string.log_send_steps), 17, Ui.TEXT), ui.below(0));
        TextView link = ui.title(address, 16);
        link.setTextDirection(TextView.TEXT_DIRECTION_LTR);
        help.addView(link, ui.below(12));
        LinearLayout.LayoutParams rest = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        rest.setMarginStart(ui.dp(20));
        page.addView(help, rest);
        screen.showPage(page, server::close);
    }

    private static Bitmap picture(boolean[][] dark) {
        int size = dark.length + 2 * QR_BORDER;
        Bitmap picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        picture.eraseColor(Color.WHITE);
        for (int y = 0; y < dark.length; y++) {
            for (int x = 0; x < dark.length; x++) if (dark[y][x]) picture.setPixel(x + QR_BORDER, y + QR_BORDER, Color.BLACK);
        }
        return picture;
    }

    private void save() {
        Task.run(screen, saveButton, R.string.log_saving, () -> DriveLog.export(screen), file -> {
            screen.toast(R.string.log_saved);
            screen.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/csv")
                            .putExtra(Intent.EXTRA_STREAM, file).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    screen.getString(R.string.log_share_title)));
        }, () -> screen.toast(R.string.log_failed));
    }
}
