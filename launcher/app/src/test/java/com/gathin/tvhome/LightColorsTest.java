package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalTime;
import java.util.Arrays;

/** The colours for the lights behind the TV, and the messages for their controller. */
public class LightColorsTest {
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF, GREY = 0xFF808080;

    /** Each third of a picture is filled with one colour. */
    private static int[] rich(int left, int middle, int right) {
        int[] pixels = new int[48 * 27];
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 48 < 16 ? left : i % 48 < 32 ? middle : right;
        return LightColors.rich(pixels, 48);
    }

    private static int r(int c) { return c >> 16 & 255; }
    private static int g(int c) { return c >> 8 & 255; }
    private static int b(int c) { return c & 255; }
    private static int most(int c) { return Math.max(r(c), Math.max(g(c), b(c))); }
    private static int least(int c) { return Math.min(r(c), Math.min(g(c), b(c))); }

    @Test public void everyThirdGivesItsOwnColour() {
        int[] c = rich(0xFFC02020, 0xFF20C040, 0xFF2040C0);
        assertEquals(most(c[0]), r(c[0]));
        assertEquals(most(c[1]), g(c[1]));
        assertEquals(most(c[2]), b(c[2]));
    }

    @Test public void theStrongestColourWinsAndNotTheAverage() {
        int[] pixels = new int[48 * 27];   // a blue sky over a smaller orange field: the average is grey
        for (int i = 0; i < pixels.length; i++) pixels[i] = i < 48 * 16 ? 0xFF3070D0 : 0xFFD09030;
        for (int c : LightColors.rich(pixels, 48)) assertTrue(Integer.toHexString(c), b(c) > r(c) + 100);
    }

    @Test public void paleColoursComeOutFull() {
        for (int pale : new int[]{0xFFB0C8E8, 0xFFE8C8B0, 0xFFC0E0C0, WHITE, GREY}) {
            for (int c : rich(pale, pale, pale)) assertTrue(Integer.toHexString(c), least(c) < most(c) * 0.3);
        }
    }

    @Test public void aBlackPictureIsWarmAndDim() {
        for (int c : rich(BLACK, BLACK, BLACK)) {
            assertTrue(Integer.toHexString(c), r(c) > g(c) && g(c) > b(c));
            assertTrue(Integer.toHexString(c), most(c) > 80 && most(c) < 130);
        }
        assertTrue(most(rich(WHITE, WHITE, WHITE)[1]) > 250);
    }

    @Test public void aDarkPictureStaysDimInItsOwnColour() {
        int[] pixels = new int[48 * 27];
        Arrays.fill(pixels, 0xFF101010);
        for (int x = 14; x < 34; x++) pixels[13 * 48 + x] = pixels[14 * 48 + x] = 0xFFE50914;   // a red name on black
        for (int c : LightColors.rich(pixels, 48)) {
            assertEquals(most(c), r(c));
            assertTrue(Integer.toHexString(c), most(c) < 150 && g(c) < 40);
        }
    }

    @Test public void aGreyThirdJoinsTheOthers() {
        int[] c = rich(GREY, 0xFF2040C0, 0xFF20C040);
        assertEquals(most(c[0]), b(c[0]));
        assertEquals(most(c[2]), g(c[2]));
    }

    @Test public void oneColourGivesThreeShadesOfIt() {   // else the lights would stand still
        int[] c = rich(0xFFE01010, 0xFFE01010, 0xFFE01010);
        assertNotEquals(c[0], c[1]);
        assertNotEquals(c[1], c[2]);
        for (int one : c) assertTrue(Integer.toHexString(one), r(one) > 200 && g(one) < 70 && b(one) < 90);
    }

    @Test public void onlyAFilmHasBars() {
        int[] pixels = new int[48 * 27];
        Arrays.fill(pixels, BLACK);
        for (int i = 48 * 6; i < 48 * 21; i++) pixels[i] = 0xFF4080C0;
        assertEquals(0x4080C0, LightColors.edges(pixels, 48, true)[5]);   // as it is, not fuller
        assertEquals(0, LightColors.edges(pixels, 48, false)[5]);         // the edge of the screen is black
        assertEquals(0x4080C0, LightColors.edges(pixels, 48, false)[Strip.WIDE + Strip.HIGH / 2]);
    }

    @Test public void theLineBetweenABarAndTheFilmDoesNotCount() {   // it is half black
        int[] pixels = new int[48 * 27];
        Arrays.fill(pixels, BLACK);
        for (int i = 48 * 3; i < 48 * 24; i++) pixels[i] = i / 48 == 3 || i / 48 == 23 ? 0xFF406080 : 0xFF80C0FF;
        int[] around = LightColors.edges(pixels, 48, true);
        assertEquals(0x80C0FF, around[5]);
        assertEquals(0x80C0FF, around[Strip.WIDE + Strip.HIGH + 5]);
    }

    @Test public void aSubtitleInABarDoesNotMakeItSmaller() {   // else the lights above and below show the bar: black
        int[] pixels = new int[48 * 27];
        Arrays.fill(pixels, BLACK);
        for (int i = 48 * 4; i < 48 * 23; i++) pixels[i] = 0xFF4080C0;
        for (int x = 14; x < 34; x++) pixels[48 * 25 + x] = WHITE;
        int[] around = LightColors.edges(pixels, 48, true);
        assertEquals(0x4080C0, around[5]);
        assertEquals(0x4080C0, around[Strip.WIDE + Strip.HIGH + 5]);
    }

    @Test public void onlyTheVeryEdgeCounts() {
        for (int width : new int[]{48, 96}) {
            int[] pixels = new int[width * width * 9 / 16];
            for (int i = 0; i < pixels.length; i++) {   // something red in a blue picture, a seventh of its height away from every edge
                int x = i % width * 48 / width, y = i / width * 48 / width;
                pixels[i] = x >= 4 && x < 44 && y >= 4 && y < 23 ? 0xFFFF0000 : 0xFF0000FF;
            }
            for (int c : LightColors.edges(pixels, width, true)) assertEquals(0x0000FF, c);
        }
    }

    @Test public void aBrightThingInTheDarkIsNoFilmWithBars() {   // its light must be where it is, and not in the corner
        for (int x = 0; x <= 42; x++) {
            for (int y : new int[]{0, 6, 12, 21}) {
                int[] pixels = new int[48 * 27];
                Arrays.fill(pixels, BLACK);
                for (int i = 0; i < 36; i++) pixels[(y + i / 6) * 48 + x + i % 6] = WHITE;
                assertArrayEquals(x + ", " + y, LightColors.edges(pixels, 48, false), LightColors.edges(pixels, 48, true));
            }
        }
    }

    @Test public void anOldFilmHasBarsAtItsSides() {
        int[] pixels = new int[48 * 27];
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 48 >= 6 && i % 48 < 42 ? 0xFF4080C0 : BLACK;
        assertEquals(0x4080C0, LightColors.edges(pixels, 48, true)[Strip.WIDE + Strip.HIGH / 2]);
    }

    @Test public void aTinyPictureIsNoProblem() {
        assertEquals(3, LightColors.rich(new int[3], 3).length);
        assertEquals(3, LightColors.rich(new int[]{WHITE}, 1).length);
    }

    // ---- the messages (Lights) ---------------------------------------------------------------------

    private static final int[] SUNSET = {0xFFFF5A00, 0xFFE01060, 0xFF3020D0};

    @Test public void aPictureNeverSwitchesTheLightsOn() {
        String picture = Lights.message(false, 50, "colours", SUNSET);
        assertEquals("{\"tt\":15,\"bs\":0,\"udpn\":{\"nn\":true},\"seg\":{\"id\":0,\"mi\":true,\"bri\":127,"
                + "\"col\":[\"FF5A00\",\"E01060\",\"3020D0\"],\"fx\":15,\"sx\":3,\"ix\":4,\"pal\":4}}", picture);
        // The controller also takes a brightness outside "seg" for "on".
        assertFalse(picture.replaceAll("\"seg\".*", "").contains("bri"));
        // Lights that go on also get the controller's own timer: dark after a quarter of an hour without the TV.
        assertEquals(picture.replaceFirst("\\{", "{\"on\":true,\"bri\":255,\"nl\":{\"on\":true,\"dur\":15,\"mode\":0,\"tbri\":0},"),
                Lights.message(true, 50, "colours", SUNSET));
    }

    @Test public void theChoicesForFilms() {
        String sound = Lights.message(true, 100, "sound", SUNSET), white = Lights.message(true, 25, "white", SUNSET);
        assertTrue(sound, sound.contains("\"bri\":255,\"col\":[\"FF5A00\",\"780833\",") && sound.contains("\"fx\":129,"));   // loud, quiet
        assertTrue(white, white.contains("\"bri\":63,") && white.matches(".*\\[\"(\\w{6})\",\"\\1\",\"\\1\"].*"));
        assertEquals("{\"on\":false,\"nl\":{\"on\":false},\"tt\":7,\"bs\":0,\"udpn\":{\"nn\":true}}", Lights.message(true, 50, "off", SUNSET));
    }

    @Test public void onlyWhenItIsDark() {
        for (String dark : new String[]{"17:30", "23:59", "00:00", "06:29"}) assertTrue(dark, Lights.evening(LocalTime.parse(dark)));
        for (String day : new String[]{"06:30", "12:00", "17:29"}) assertFalse(day, Lights.evening(LocalTime.parse(day)));
    }

    @Test public void theScreenSaverHasWeakerOrStrongerLightsButNeverDarkOnes() {
        assertEquals("as usual", 10, Lights.inSaver(10, 100));
        assertEquals(5, Lights.inSaver(10, 50));
        assertEquals(40, Lights.inSaver(10, 400));
        assertEquals("the lights have no more than 100", 100, Lights.inSaver(60, 200));
        assertEquals("a tenth of very little is still light", 1, Lights.inSaver(4, 10));
        for (int of : Lights.SAVER_BRIGHT) assertTrue(of + "", Lights.inSaver(1, of) >= 1 && Lights.inSaver(100, of) <= 100);
        assertEquals("until somebody chooses: as usual", 100, Lights.SAVER_BRIGHT[0]);
    }

    @Test public void theLightsGoBackAsTheyWere() {
        assertEquals("{\"tt\":7,\"on\":false,\"bri\":128,\"udpn\":{\"nn\":true,\"send\":true},\"seg\":[{\"id\":0,\"fx\":106}]}",
                Lights.asBefore("{\"on\":false,\"bri\":128,\"udpn\":{\"send\":true},\"seg\":[{\"id\":0,\"fx\":106}]}"));
        assertEquals("dark, also when they shone before; a segment stays on",
                "{\"tt\":7,\"on\":false,\"seg\":[{\"on\":true}]}", Lights.asBefore("{\"on\":true,\"seg\":[{\"on\":true}]}"));
    }

    @Test public void anAnswerEndsWhereItSaysAndNotWhenTheLineCloses() throws java.io.IOException {
        java.io.ByteArrayOutputStream answer = new java.io.ByteArrayOutputStream();
        answer.write("HTTP/1.0 200 OK\r\nContent-Length: 12\r\nConnection: close\r\n\r\n{\"on\":".getBytes("UTF-8"));
        assertFalse(Lights.complete(answer));
        answer.write("true}".getBytes("UTF-8"));
        assertFalse(Lights.complete(answer));
        answer.write('\n');
        assertTrue(Lights.complete(answer));
        answer.reset();
        answer.write("HTTP/1.0 200 OK\r\n\r\n{}".getBytes("UTF-8"));
        assertFalse("without a length the line has to close", Lights.complete(answer));
    }
}
