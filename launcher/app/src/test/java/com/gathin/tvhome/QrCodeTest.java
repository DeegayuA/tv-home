package com.gathin.tvhome;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

/** The expected codes were read back by a program that knows nothing of this class (Vision and CoreImage of macOS). */
public class QrCodeTest {
    private static String address(int length) {
        char[] more = new char[106];
        Arrays.fill(more, 'x');
        return ("http://192.0.2.10:8080/4821/" + new String(more)).substring(0, length);
    }

    @Test public void anAddress() {
        String[] rows = {
                "#######.#..#.###.###..#######",
                "#.....#.##.###..#.#.#.#.....#",
                "#.###.#..#.##...#.##..#.###.#",
                "#.###.#.##..#.##.##.#.#.###.#",
                "#.###.#..####.#.#####.#.###.#",
                "#.....#..###.#.##.##..#.....#",
                "#######.#.#.#.#.#.#.#.#######",
                "........#####..###..#........",
                "#.##.###..#..#.#.#..#.#..#.##",
                "###.#.....######.#.#.##.#...#",
                ".#...##..#...#..##..####..##.",
                ".#####.###..#...#..#.....#..#",
                "....####....#.##.##.##.#.##..",
                "#.##.......#..#.########...##",
                ".##.#.#..#..##.###.#..#.#####",
                ".##....#...##.#.#.#..###...#.",
                "..##.###.#.##.###..#...##..#.",
                ".##....####...#.#.#.......##.",
                "#.##..####.#.####.#...#..##..",
                "...#.#..#.#.###..####.##..#..",
                ".#...##.#..#.##.##..#######..",
                "........#####..######...#####",
                "#######.###...##..###.#.##.#.",
                "#.....#.###.####..###...##..#",
                "#.###.#..##.#...#.#.#######.#",
                "#.###.#.#.#.##......#...#.##.",
                "#.###.#.#..#..#..###.#......#",
                "#.....#...#...##.#####.##..#.",
                "#######.#..####..##.##.###.#."};
        boolean[][] code = QrCode.of(address(28));
        assertEquals(rows.length, code.length);
        for (int r = 0; r < rows.length; r++) {
            StringBuilder row = new StringBuilder();
            for (boolean dark : code[r]) row.append(dark ? '#' : '.');
            assertEquals("row " + r, rows[r], row.toString());
        }
    }

    /** The longest address of versions 1 to 6; the later ones are split into blocks. One more character is a size up. */
    @Test public void everyVersion() {
        int[][] fullest = {{14, 21, -332093241}, {26, 25, 1482105079}, {42, 29, 1247086207}, {62, 33, -2048300999},
                {84, 37, 1684556903}, {106, 41, 560457775}};
        for (int[] f : fullest) {
            boolean[][] code = QrCode.of(address(f[0]));
            assertEquals(f[1], code.length);
            assertEquals(f[0] + " characters", f[2], Arrays.deepHashCode(code));
            if (f[0] < 106) assertEquals(f[1] + 4, QrCode.of(address(f[0] + 1)).length);
        }
    }

    @Test(expected = IllegalArgumentException.class) public void tooLong() {
        QrCode.of(address(107));
    }
}
