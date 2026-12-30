package com.shalaboka.speedlimit;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;

/** A QR code that takes a phone to a {@link LocalServer}, which runs until the page is closed. */
final class CodePage {
    private static final int QR_BORDER = 4;

    private CodePage() {}

    static void show(MainActivity screen, Ui ui, LocalServer server, int steps) throws IOException {
        String address = server.address();
        if (address == null) {
            server.close();
            screen.toast((screen.getString(R.string.log_no_network) + "\n" + LocalAddress.seen()).trim());
            return;
        }
        server.start();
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
        help.addView(ui.text(screen.getString(steps), 17, Ui.TEXT), ui.below(0));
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
}
