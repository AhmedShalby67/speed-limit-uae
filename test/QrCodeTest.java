package com.shalaboka.speedlimit;

/** Prints a code as black and white squares (PBM); test/qr.sh reads it back with a real QR reader. */
public final class QrCodeTest {
    public static void main(String[] args) {
        boolean[][] code = QrCode.of(args[0]);
        int border = 4, scale = 8, size = (QrCode.SIZE + 2 * border) * scale;
        StringBuilder out = new StringBuilder("P1\n" + size + " " + size + "\n");
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int row = y / scale - border, column = x / scale - border;
                boolean inside = row >= 0 && column >= 0 && row < QrCode.SIZE && column < QrCode.SIZE;
                out.append(inside && code[row][column] ? "1 " : "0 ");
            }
            out.append('\n');
        }
        System.out.print(out);
    }
}
