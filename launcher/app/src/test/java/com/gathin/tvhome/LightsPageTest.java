package com.gathin.tvhome;

import static com.gathin.tvhome.LightsActivity.Look.CALM;
import static com.gathin.tvhome.LightsActivity.Look.OFF;
import static com.gathin.tvhome.LightsActivity.Look.PICTURE;
import static com.gathin.tvhome.LightsActivity.Look.SOUND;
import static com.gathin.tvhome.LightsActivity.Look.WHITE;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LightsPageTest {
    private static final LightsActivity.Look[] LOOKS = {SOUND, CALM, WHITE, OFF};

    @Test
    public void looksGoRoundAndBeginWithTheFirst() {
        assertEquals(SOUND, LightsActivity.next(LOOKS, null, 0));
        assertEquals(CALM, LightsActivity.next(LOOKS, null, 1));
        assertEquals(WHITE, LightsActivity.next(LOOKS, "calm", 1));
        assertEquals(SOUND, LightsActivity.next(LOOKS, "off", 1));
        assertEquals(OFF, LightsActivity.next(LOOKS, "sound", -1));
        assertEquals("a look this row does not have", SOUND, LightsActivity.next(LOOKS, PICTURE.key, 0));
    }

    /** Lights reads these words. */
    @Test
    public void looksAreSavedInSmallLetters() {
        StringBuilder all = new StringBuilder();
        for (LightsActivity.Look look : LightsActivity.Look.values()) all.append(look.key).append(' ');
        assertEquals("picture beat sound effect calm white off ", all.toString());
    }

    /** Info held in a game: all its colours, then calm and white, and from the beginning. */
    @Test
    public void infoGoesThroughTheLightsForGames() {
        int all = Lights.GAMES_COLOURS.length, mode = Lights.gameMode("sound", all - 2);
        assertEquals(all - 1, mode = Lights.nextGame(mode, false, false));
        assertEquals(Lights.gameMode("calm", 0), mode = Lights.nextGame(mode, false, false));
        assertEquals(Lights.gameMode("white", 0), mode = Lights.nextGame(mode, false, false));
        assertEquals("nobody has set up an effect", 0, Lights.nextGame(mode, false, false));
        assertEquals(Lights.gameMode("effect", 0), mode = Lights.nextGame(mode, true, false));
        assertEquals(0, Lights.nextGame(mode, true, false));
        assertEquals("an effect without settings of its own", 0, Lights.nextGame(mode, false, false));
        assertEquals("off comes before the first", 0, Lights.nextGame(Lights.gameMode("off", 3), false, false));
        mode = Lights.gameMode("picture", 0);
        assertEquals("with a camera the picture is the last one", mode, Lights.nextGame(Lights.gameMode("white", 0), false, true));
        assertEquals("also after an effect", mode, Lights.nextGame(Lights.gameMode("effect", 0), true, true));
        assertEquals(0, Lights.nextGame(mode, true, true));
    }

    @Test
    public void brightnessStopsAtBothEndsAndGoesRoundWithOk() {
        int[] steps = {1, 5, 10, 15};
        for (int i = 0; i < 3; i++) {
            assertEquals(steps[i + 1], LightsActivity.percent(steps[i], 1, false));
            assertEquals(steps[i], LightsActivity.percent(steps[i + 1], -1, false));
        }
        assertEquals(45, LightsActivity.percent(42, 1, false));   // the TV had 42
        assertEquals(40, LightsActivity.percent(42, -1, false));
        assertEquals(1, LightsActivity.percent(1, -1, false));
        assertEquals(100, LightsActivity.percent(100, 1, false));
        assertEquals(1, LightsActivity.percent(100, 1, true));
    }

    @Test
    public void darkColoursAreShownFull() {
        assertArrayEquals(new int[]{0xFF7F00, 0x003F7F, 0}, LightsActivity.full(new int[]{0x804000, 0x002040, 0}));
        assertArrayEquals(new int[3], LightsActivity.full(new int[3]));
    }

    /** The formula against a strip of many single lamps around a TV of 98 x 53 cells. */
    @Test
    public void wallIsLitLikeByManySmallLamps() {
        int width = 187, height = 180;
        float left = 34, top = 55, right = 132, bottom = 108, gap = 4.67f;
        int[] wall = LightsActivity.wall(width, height, left, top, right, bottom, gap);
        for (int i = 97; i < wall.length; i += 211) {
            double x = i % width + 0.5, y = i / width + 0.5, near = gap * gap;
            double[] light = new double[3];
            for (double at = 0.05; at < right - left; at += 0.1) {   // the top and the bottom
                double along = 2 * at / (right - left);
                for (float edge : new float[]{top, bottom}) {
                    double one = Math.pow(near + (x - left - at) * (x - left - at) + (y - edge) * (y - edge), -1.5);
                    light[0] += one * Math.max(0, 1 - along);
                    light[1] += one * (1 - Math.abs(1 - along));
                    light[2] += one * Math.max(0, along - 1);
                }
            }
            for (double at = 0.05; at < bottom - top; at += 0.1) {   // both sides
                double down = (y - top - at) * (y - top - at);
                light[0] += Math.pow(near + (x - left) * (x - left) + down, -1.5);
                light[2] += Math.pow(near + (x - right) * (x - right) + down, -1.5);
            }
            int[] cell = {wall[i] >> 16 & 255, wall[i] >> 8 & 255, wall[i] & 255};
            double all = light[0] + light[1] + light[2], sum = cell[0] + cell[1] + cell[2];
            for (int k = 0; k < 3; k++) assertEquals("cell " + i, light[k] / all * sum, cell[k], 1.6);
        }
    }

    @Test
    public void lightGetsWeakerAwayFromTheTvAndEndsBeforeTheChoices() {
        int[] wall = LightsActivity.wall(187, 180, 34, 55, 132, 108, 4.67f);
        int last = 256 * 3;
        for (int x = 34; x >= 0; x -= 2) {
            int cell = wall[80 * 187 + x], sum = (cell >> 16 & 255) + (cell >> 8 & 255) + (cell & 255);
            assertTrue("x " + x, sum < last);
            last = sum;
        }
        for (int y = 0; y < 180; y++) {
            int cell = wall[y * 187 + 186];
            assertTrue("y " + y, (cell >> 16 & 255) + (cell >> 8 & 255) + (cell & 255) <= 4);
        }
    }
}
