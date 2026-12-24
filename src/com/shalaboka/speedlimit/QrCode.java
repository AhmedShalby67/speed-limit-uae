package com.shalaboka.speedlimit;

import java.nio.charset.StandardCharsets;

/** A QR code for one short address: always version 3, error correction L, mask 0, up to 53 bytes. */
final class QrCode {
    static final int SIZE = 29;
    private static final int DATA = 55, CHECK = 15, MAX_BYTES = 53;
    private static final int FORMAT_L_MASK_0 = 0b111011111000100;

    private final boolean[][] dark = new boolean[SIZE][SIZE];
    private final boolean[][] fixed = new boolean[SIZE][SIZE];

    /** Dark squares as [row][column], without the white border it needs around it. */
    static boolean[][] of(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("too long for this QR code");
        QrCode code = new QrCode();
        code.patterns();
        code.fill(withCheck(data(bytes)));
        return code.dark;
    }

    /** Byte mode, the length, the bytes, then the standard padding. */
    private static int[] data(byte[] bytes) {
        int[] out = new int[DATA + CHECK];
        out[0] = 0x40 | bytes.length >> 4;
        out[1] = (bytes.length & 15) << 4;
        for (int i = 0; i < bytes.length; i++) {
            out[i + 1] |= (bytes[i] & 255) >> 4;
            out[i + 2] = (bytes[i] & 15) << 4;
        }
        for (int i = bytes.length + 2, pad = 0xEC; i < DATA; i++, pad ^= 0xEC ^ 0x11) out[i] = pad;
        return out;
    }

    /** Reed-Solomon: the remainder of the data divided by the generator polynomial. */
    private static int[] withCheck(int[] words) {
        int[] generator = {1};
        for (int i = 0, root = 1; i < CHECK; i++, root = times(root, 2)) {
            int[] next = new int[generator.length + 1];
            for (int j = 0; j < generator.length; j++) {
                next[j] ^= generator[j];
                next[j + 1] ^= times(generator[j], root);
            }
            generator = next;
        }
        int[] rest = words.clone();
        for (int i = 0; i < DATA; i++) {
            int factor = rest[i];
            for (int j = 0; j < generator.length; j++) rest[i + j] ^= times(generator[j], factor);
        }
        System.arraycopy(rest, DATA, words, DATA, CHECK);
        return words;
    }

    private static int times(int a, int b) {
        int product = 0;
        for (; b > 0; b >>= 1, a = a << 1 ^ (a >> 7) * 0x11D) if ((b & 1) == 1) product ^= a;
        return product;
    }

    private void patterns() {
        for (int i = 0; i < SIZE; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        for (int[] at : new int[][]{{3, 3}, {3, SIZE - 4}, {SIZE - 4, 3}}) square(at[0], at[1], 4);
        square(SIZE - 7, SIZE - 7, 2);
        for (int i = 0; i < 15; i++) {
            boolean bit = (FORMAT_L_MASK_0 >> i & 1) == 1;
            if (i < 8) set(8, SIZE - 1 - i, bit); else set(SIZE - 15 + i, 8, bit);
            if (i < 6) set(i, 8, bit); else if (i < 8) set(i + 1, 8, bit);
            else if (i == 8) set(8, 7, bit); else set(8, 14 - i, bit);
        }
        set(SIZE - 8, 8, true);
    }

    /** Rings around a centre: dark in the middle, then alternating; a corner square has a double-width middle. */
    private void square(int row, int column, int reach) {
        for (int y = -reach; y <= reach; y++) {
            for (int x = -reach; x <= reach; x++) {
                int ring = Math.max(Math.abs(x), Math.abs(y));
                if (row + y < 0 || row + y >= SIZE || column + x < 0 || column + x >= SIZE) continue;
                set(row + y, column + x, reach == 4 ? ring != 2 && ring != 4 : ring != 1);
            }
        }
    }

    private void set(int row, int column, boolean value) {
        dark[row][column] = value;
        fixed[row][column] = true;
    }

    /** Two columns at a time from the right, up and down, around the fixed patterns; mask 0 flips every other square. */
    private void fill(int[] words) {
        int bit = 0;
        for (int right = SIZE - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            boolean up = (right + 1 & 2) == 0;
            for (int step = 0; step < SIZE; step++) {
                int row = up ? SIZE - 1 - step : step;
                for (int column = right; column > right - 2; column--) {
                    if (fixed[row][column]) continue;
                    boolean value = bit < words.length * 8 && (words[bit >> 3] >> 7 - (bit & 7) & 1) == 1;
                    dark[row][column] = value ^ (row + column) % 2 == 0;
                    bit++;
                }
            }
        }
    }
}
