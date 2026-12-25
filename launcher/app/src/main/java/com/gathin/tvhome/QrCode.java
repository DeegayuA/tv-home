package com.gathin.tvhome;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Turns an address into a QR code, so that nobody has to type it into the phone. Plain bytes, error correction M,
 * versions 1 to 6: room for 106 characters. Larger codes need parts that an address at home never does.
 */
final class QrCode {
    /** For each version: all bytes in the code, the blocks they are split into, and the correction bytes of a block. */
    private static final int[] BYTES = {26, 44, 70, 100, 134, 172}, BLOCKS = {1, 1, 1, 2, 2, 4},
            CORRECTION = {10, 16, 26, 18, 24, 16};

    private QrCode() {}

    /** The rows from the top, true is dark. Draw it dark on light with a light edge of 4 modules, or phones miss it. */
    static boolean[][] of(String ascii) {
        byte[] text = ascii.getBytes(StandardCharsets.US_ASCII);
        int version = 0;   // the tables above start with version 1
        while (text.length + 2 > BYTES[version] - BLOCKS[version] * CORRECTION[version]) {
            if (++version == BYTES.length) throw new IllegalArgumentException("Too long for a QR code: " + ascii);
        }
        byte[] bytes = bytes(text, BYTES[version], BLOCKS[version], CORRECTION[version]);
        boolean[][] best = null;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] code = draw(bytes, 21 + 4 * version, mask);
            if (best == null || penalty(code) < penalty(best)) best = code;
        }
        return best;
    }

    /** The text with its length in front, then the correction bytes. */
    private static byte[] bytes(byte[] text, int all, int blocks, int correction) {
        byte[] data = new byte[all - blocks * correction];
        // "Plain bytes" (4) and the length take a byte and a half, so the text sits half a byte further on.
        data[0] = (byte) (4 << 4 | text.length >> 4);
        data[1] = (byte) (text.length << 4);
        for (int i = 0; i < text.length; i++) {
            data[i + 1] = (byte) (data[i + 1] | text[i] >> 4);
            data[i + 2] = (byte) (text[i] << 4);
        }
        for (int i = text.length + 2; i < data.length; i++) data[i] = (byte) ((i - text.length) % 2 == 0 ? 0xEC : 0x11);

        byte[] out = new byte[all];   // one byte of each block in turn, so that a scratch does not hit a single block
        int length = data.length / blocks;
        for (int b = 0; b < blocks; b++) {
            byte[] block = Arrays.copyOfRange(data, b * length, (b + 1) * length);
            int[] rest = rest(block, correction);
            for (int i = 0; i < length; i++) out[i * blocks + b] = block[i];
            for (int i = 0; i < correction; i++) out[data.length + i * blocks + b] = (byte) rest[i];
        }
        return out;
    }

    /** The correction bytes (Reed-Solomon): what is left of the block after a division by (x - 1)(x - 2)(x - 4)... */
    private static int[] rest(byte[] block, int count) {
        int[] divisor = new int[count + 1], rest = new int[count + 1];   // the last one stays 0
        divisor[count - 1] = 1;
        for (int i = 0, root = 1; i < count; i++, root = times(root, 2)) {
            for (int j = 0; j < count; j++) divisor[j] = times(divisor[j], root) ^ divisor[j + 1];
        }
        for (byte b : block) {
            int factor = b & 0xFF ^ rest[0];
            for (int j = 0; j < count; j++) rest[j] = rest[j + 1] ^ times(divisor[j], factor);
        }
        return rest;
    }

    /** Multiplies in the field of 256 numbers that QR codes reckon in. */
    private static int times(int a, int b) {
        int product = 0;
        for (int bit = 128; bit > 0; bit >>= 1) {
            product = product << 1 ^ (product >> 7) * 0x11D;
            if ((b & bit) != 0) product ^= a;
        }
        return product;
    }

    private static boolean[][] draw(byte[] bytes, int size, int mask) {
        boolean[][] dark = new boolean[size][size], taken = new boolean[size][size];
        for (int r = 0; r < size; r++) {
            for (int c = 0; c < size; c++) {
                // Rings around the three large squares, and around the small one that version 1 does not have.
                int corner = Math.min(ring(r - 3, c - 3), Math.min(ring(r - 3, c - size + 4), ring(r - size + 4, c - 3)));
                int small = size > 21 ? ring(r - size + 7, c - size + 7) : size;
                boolean format = r == 8 && (c < 9 || c > size - 9) || c == 8 && (r < 9 || r > size - 9);
                taken[r][c] = corner < 5 || small < 3 || r == 6 || c == 6 || format;
                dark[r][c] = corner < 5 ? corner != 2 && corner != 4
                        : small < 3 ? small != 1 : (r == 6 || c == 6) && (r + c) % 2 == 0;
            }
        }
        int bit = 0;
        for (int right = size - 1; right > 0; right -= 2) {   // two columns at a time, up and down in turn
            if (right == 6) right--;   // the dotted line has this column for itself
            for (int i = 0; i < size; i++) {
                int r = (right + 1 & 2) == 0 ? size - 1 - i : i;
                for (int c = right; c > right - 2; c--) {
                    if (taken[r][c]) continue;
                    boolean one = bit < 8 * bytes.length && (bytes[bit / 8] >> 7 - bit % 8 & 1) == 1;
                    dark[r][c] = one ^ flips(mask, r, c);
                    bit++;
                }
            }
        }
        int check = mask;   // error correction M is 0 in front of the mask's number
        for (int i = 0; i < 10; i++) check = check << 1 ^ (check >> 9) * 0x537;
        int format = (mask << 10 | check) ^ 0x5412;
        for (int i = 0; i < 15; i++) {   // written twice
            boolean one = (format >> i & 1) == 1;
            dark[i < 6 ? i : i < 8 ? i + 1 : 8][i < 8 ? 8 : i == 8 ? 7 : 14 - i] = one;
            dark[i < 8 ? 8 : size - 15 + i][i < 8 ? size - 1 - i : 8] = one;
        }
        dark[size - 8][8] = true;
        return dark;
    }

    private static int ring(int r, int c) {
        return Math.max(Math.abs(r), Math.abs(c));
    }

    private static boolean flips(int mask, int r, int c) {
        switch (mask) {
            case 0: return (r + c) % 2 == 0;
            case 1: return r % 2 == 0;
            case 2: return c % 3 == 0;
            case 3: return (r + c) % 3 == 0;
            case 4: return (r / 2 + c / 3) % 2 == 0;
            case 5: return r * c % 6 == 0;
            case 6: return (r * c % 2 + r * c % 3) % 2 == 0;
            default: return ((r + c) % 2 + r * c % 3) % 2 == 0;
        }
    }

    /** How hard the code is to read, by the rules of the standard: long runs, plain areas, false corners, too dark. */
    private static int penalty(boolean[][] code) {
        int size = code.length, penalty = 0, dark = 0;
        for (int i = 0; i < size; i++) {
            for (int turn = 0; turn < 2; turn++) {   // along the row, then down the column
                int run = 0, last = 0;               // the last 11 modules as bits
                for (int j = 0; j < size; j++) {
                    int now = (turn == 0 ? code[i][j] : code[j][i]) ? 1 : 0;
                    run = j > 0 && now == (last & 1) ? run + 1 : 1;
                    if (run >= 5) penalty += run == 5 ? 3 : 1;
                    last = (last << 1 | now) & 0x7FF;
                    if (j >= 10 && (last == 0b00001011101 || last == 0b10111010000)) penalty += 40;
                    if (turn == 0) dark += now;
                    if (turn == 0 && i > 0 && j > 0 && code[i][j] == code[i - 1][j] && code[i][j] == code[i][j - 1]
                            && code[i][j] == code[i - 1][j - 1]) penalty += 3;
                }
            }
        }
        return penalty + Math.abs(dark * 20 - size * size * 10) / (size * size) * 10;
    }
}
