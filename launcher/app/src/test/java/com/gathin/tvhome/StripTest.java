package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** Which LED shows which piece of the picture. */
public class StripTest {
    @Test public void bothWaysRoundAndFromAnyPlace() {
        float[] right = Strip.places(100, new int[]{90, 20, 40, 70});   // begins in the middle of the top
        assertEquals(0, right[90], 0.5);
        assertEquals(Strip.WIDE, right[20], 0.5);
        assertEquals(Strip.WIDE / 3f, right[0], 0.5);
        float[] left = Strip.places(100, new int[]{70, 40, 20, 90});
        assertEquals(0, left[70], 0.5);
        assertEquals(Strip.WIDE / 2f, left[55], 0.5);
        for (float at : left) assertTrue(at >= 0 && at < Strip.AROUND);
    }

    @Test public void aSideWithoutLeds() {   // from the bottom left up, over the top and down
        float[] at = Strip.places(100, new int[]{25, 75, 99, 0});
        assertEquals(Strip.WIDE / 2f, at[50], 0.5);
        assertEquals(2 * Strip.WIDE + Strip.HIGH, at[0], 0.01);
        assertEquals(Strip.WIDE + Strip.HIGH, at[99], 0.01);
    }

    @Test public void cornersInAnImpossibleOrder() {
        assertNull(Strip.places(100, new int[]{0, 50, 25, 75}));
        assertNull(Strip.places(100, new int[]{0, 0, 25, 75}));
        assertNull(Strip.places(100, new int[]{0, 25, 50, 100}));
        assertNull(Strip.corners("1,x"));
        assertArrayEquals(new int[]{1, 2, 3, 4}, Strip.corners("1,2,3,4"));
    }

    @Test public void theAddressThatSomebodyTypes() {
        for (String typed : new String[]{"192.0.2.6", " 192.0.2.6 ", "http://192.0.2.6/", "HTTP://192.0.2.6:80/settings?x", "192.0.2.6/"}) {
            assertEquals(typed, "192.0.2.6", Strip.host(typed));
        }
        assertEquals("wled-tv.local", Strip.host("wled-tv.local"));
        assertNull(Strip.host(" "));
        assertNull(Strip.host("http://"));
    }

    @Test public void theSameLightsAgain() {
        Strip.Box used = new Strip.Box("wled-tv", "", "192.0.2.6", 0);
        assertTrue(used.same(new Strip.Box("wled-tv", "TV", "192.0.2.9", 257)));   // a new address
        assertTrue(used.same(new Strip.Box("00005e005301", "TV", "192.0.2.6", 257)));   // the address was typed
        assertFalse(used.same(new Strip.Box("wled-kitchen", "Kitchen", "192.0.2.7", 60)));
        assertFalse(new Strip.Box("", "", null, 0).same(new Strip.Box("wled-tv", "TV", "192.0.2.6", 257)));   // none so far
    }

    /** The settings of a controller begin like this (WLED 16). */
    @Test public void theNameUnderWhichTheSearchFindsTheLights() {
        String config = "{\"rev\":[1,0],\"vid\":2605030,\"id\":{\"mdns\":\"%s\",\"name\":\"TV\",\"inv\":\"Light\",\"sui\":false},\"nw\":{}}";
        assertEquals("wled-tv", Lights.announced(String.format(config, "wled-tv")));
        assertNull(Lights.announced(String.format(config, "")));   // it does not announce itself
        assertNull(Lights.announced(null));   // no answer
    }

    @Test public void everyLedGetsItsEdge() {
        int[] pixels = new int[48 * 27];   // left half red, right half blue
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 48 < 24 ? 0xFFFF0000 : 0xFF0000FF;
        int[] all = LightColors.all(pixels, 48);
        assertEquals(3 + Strip.AROUND, all.length);
        float[] places = Strip.places(100, new int[]{0, 30, 50, 80});
        int[] leds = Strip.leds(places, Arrays.copyOfRange(all, 3, all.length), 50);
        for (int led : new int[]{3, 77, 90}) assertTrue(led + "", (leds[led] >> 16) > 100 && (leds[led] & 255) < 30);
        for (int led : new int[]{27, 40, 53}) assertTrue(led + "", (leds[led] & 255) > 70 && (leds[led] >> 16) < 30);
        for (int led : leds) assertTrue((led >> 16) <= 128);   // half as bright
    }

    @Test public void blackBarsDoNotCount() {
        int[] pixels = new int[48 * 27];
        for (int i = 4 * 48; i < 23 * 48; i++) pixels[i] = 0xFF00FF00;
        assertEquals(0x00FF00, LightColors.edges(pixels, 48, true)[5]);
    }

    /** "Very soft" takes 1.8 s, and while a video plays another change begins every 33 ms. */
    @Test public void aSoftChangeArrivesAlsoWhenItBeginsAnewAllTheTime() {
        int[] goal = {0x804020, 0x000005, 0x3C0500};
        float[] now = Strip.between(new float[9], new int[]{0x000000, 0x00003C, 0x05FF14}, 1);
        for (int i = 0; i < 500; i++) now = Strip.between(now, goal, 33 / 1800f);
        assertArrayEquals(goal, Strip.whole(now));
    }

    @Test public void everyMovementKeepsTheColours() {
        int[] leds = new int[300];
        Arrays.fill(leds, 0x804000);
        for (Strip.Move move : Strip.Move.values()) {
            boolean changes = false;
            for (long ms = 0; ms < 170_000; ms += 1_330) {
                int[] now = Strip.moved(leds, move, ms);
                changes |= !Arrays.equals(now, leds);
                for (int c : now) {
                    int r = c >> 16, g = c >> 8 & 255, b = c & 255;
                    assertTrue(move + " " + Integer.toHexString(c), r >= 0x56 && r <= 0x81 && g < r && b < g);
                }
            }
            assertEquals(move.name(), move != Strip.Move.STILL, changes);
        }
    }

    @Test public void theUsualPlaceFitsAnyStrip() {
        for (int count : new int[]{30, 60, 144, 300, 700}) assertEquals(count, Strip.places(count, Strip.usual(count)).length);
        assertNull(Strip.places(0, Strip.usual(0)));
    }

    @Test public void theMiddleOfTheBottom() {
        assertEquals(84, Strip.bottom(Strip.places(100, Strip.usual(100))));
        assertEquals(65, Strip.bottom(Strip.places(100, new int[]{0, 30, 50, 80})));
        assertEquals("the other way round", 15, Strip.bottom(Strip.places(100, new int[]{80, 50, 30, 0})));
    }

    @Test public void threeColoursGoAround() {
        int[] around = Strip.around(new int[]{0xFF0000, 0x00FF00, 0x0000FF});
        assertEquals(0xFF0000, around[0]);
        assertEquals(0x0000FF, around[Strip.WIDE + 3]);
        assertEquals(0x0000FF, around[Strip.WIDE + Strip.HIGH]);
        assertEquals(0xFF0000, around[Strip.AROUND - 1]);
    }

    @Test public void slowerWhileTheTvIsBusy() {
        Strip.Pace pace = new Strip.Pace();
        long now = 0;
        for (int i = 0; i < 300; i++) assertEquals(60, pace.speed(now += 17, true));
        int speed = 60;
        for (int i = 0; i < 400; i++) speed = pace.speed(now += 95, true);
        assertEquals(10, speed);
        for (int i = 0; i < 20_000; i++) speed = pace.speed(now += 1000 / speed + 1, true);
        assertEquals(60, speed);
        assertEquals(60, pace.speed(now += 60_000, false));   // still for a while: that is no delay
        assertEquals(60, pace.speed(now + 17, true));
    }

    @Test public void theStrongRange() {
        int[] dark = new int[Strip.AROUND], bright = new int[Strip.AROUND];
        Arrays.fill(dark, 0x400000);
        Arrays.fill(bright, 0xFF0000);
        float[] places = Strip.places(100, Strip.usual(100));
        assertTrue(Strip.leds(places, dark, 60, true)[0] < Strip.leds(places, dark, 60, false)[0]);
        assertTrue(Strip.leds(places, bright, 60, true)[0] > Strip.leds(places, bright, 60, false)[0]);
        assertEquals(0xFF0000, Strip.leds(places, bright, 100, true)[0]);
    }

    @Test public void darkColoursKeepTheirTone() {
        for (int[] dim : new int[][]{{0x503820, 20}, {0x5A3C28, 1}}) {   // an orange and a brown, and how bright the lights are
            int[] around = new int[Strip.AROUND];
            Arrays.fill(around, dim[0]);
            int[] leds = Strip.leds(Strip.places(300, Strip.usual(300)), around, dim[1]);
            for (int bits = 16; bits >= 0; bits -= 8) {
                double wanted = Math.pow((dim[0] >> bits & 255) / 255.0, 2.2) * Strip.EVEN[2 - bits / 8] / 100 * dim[1] / 100 * 255, sum = 0;
                for (int led : leds) sum += led >> bits & 255;
                assertEquals(wanted, sum / leds.length, 0.01);
            }
        }
    }

    /** A picture that hardly changes does not make low lights glitter. */
    @Test public void lowLightsStayCalm() {
        int[] around = new int[Strip.AROUND];
        Arrays.fill(around, 0x808080);
        int[] before = Strip.leds(Strip.places(300, Strip.usual(300)), around, 2);
        Arrays.fill(around, 0x828282);
        int[] after = Strip.leds(Strip.places(300, Strip.usual(300)), around, 2);
        int changed = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) changed++;
        assertTrue("LEDs that changed: " + changed, changed > 0 && changed < 45);
    }

    @Test public void blackIsDark() {
        int[] pixels = new int[48 * 27];
        Arrays.fill(pixels, 0xFF080808);   // as black as a small JPEG gets
        int[] around = Strip.around(LightColors.all(pixels, 48));
        for (Strip.Move move : Strip.Move.values()) {
            for (int led : Strip.moved(Strip.leds(Strip.places(300, Strip.usual(300)), around, 100), move, 7_000)) assertEquals(0, led);
        }
        int[] dirty = new int[Strip.AROUND], dark = new int[Strip.AROUND];
        Arrays.fill(dirty, 0x100E10);
        Arrays.fill(dark, 0x202020);
        for (int led : Strip.leds(Strip.places(300, Strip.usual(300)), dirty, 100)) assertEquals(0, led);
        assertTrue(Strip.leds(Strip.places(300, Strip.usual(300)), dark, 100)[5] > 0);   // a dark scene is not black
        for (int i = 0; i < pixels.length; i++) if (i % 48 > 23) pixels[i] = 0xFFFF0000;   // only the right half shows something
        around = Strip.around(LightColors.all(pixels, 48));
        assertEquals(0, around[Strip.AROUND - 3] >> 16 & 0xF0);
        assertEquals(0xFF, around[Strip.WIDE + 3] >> 16);
    }

    @Test public void aCutIsFastAndASmallChangeSoft() {
        int[] red = {0xC00000, 0xC00000}, almost = {0xB80000, 0xC00800}, blue = {0x0000C0, 0x0000C0}, black = new int[2];
        assertEquals(200, Strip.fade(red, blue));
        assertEquals(200, Strip.fade(red, black));
        assertTrue(Strip.fade(red, almost) > 400);
        assertEquals(500, Strip.fade(black, black));
        assertEquals("a cut is there at once", 60, Strip.fade(red, blue, 5_000));
        assertEquals("in a video a change ends when the next one comes", 100, Strip.fade(red, almost, 100));
        assertEquals("one change alone is soft", Strip.fade(red, almost), Strip.fade(red, almost, 5_000));
    }

    @Test public void fullerAndPaler() {
        assertArrayEquals(new int[]{0x804000, 0}, Strip.vivid(new int[]{0x804000, 0}, 1));
        assertArrayEquals(new int[]{0x803510}, Strip.vivid(new int[]{0x806050}, 2.333333f));
        assertArrayEquals("nothing pale is left, and it is no red", new int[]{0x802B00, 0x804000, 0x808080},
                Strip.vivid(new int[]{0x804020, 0x804000, 0x808080}, 2));
        assertArrayEquals(new int[]{0x806040}, Strip.vivid(new int[]{0x804000}, 0.5f));
        assertArrayEquals(new int[]{0xFFE5BF, 0xFF0000, 0}, Strip.warm(new int[]{0xFFFFFF, 0xFF0000, 0}));
    }

    @Test public void packets() {
        assertArrayEquals(new byte[]{4, 3, 0, 1, 4, 5, 6}, Strip.bytes(new int[]{0x010203, 0x040506}, 1));
        assertEquals(4 + 3 * 489, Strip.bytes(new int[600], 0).length);
        assertEquals(4 + 3 * 111, Strip.bytes(new int[600], 489).length);
    }

    @Test public void anotherStripShowsTheSame() {
        assertArrayEquals(new int[]{1, 1, 2, 2}, Strip.stretched(new int[]{1, 2}, 4));
        assertArrayEquals(new int[]{1, 3}, Strip.stretched(new int[]{1, 2, 3, 4}, 2));
        assertArrayEquals(new int[]{7}, Strip.stretched(new int[]{7}, 1));
    }

    @Test public void theRainbowHasAColourForEveryPlace() {
        int[] all = Strip.rainbow();
        assertEquals(3 + Strip.AROUND, all.length);
        assertEquals(0xFF, all[0] >> 16);   // red, full
        for (int c : all) assertEquals(0, c >>> 24);
    }

    @Test public void theColoursOfTheLedsCanBeMatched() {
        assertArrayEquals(new int[]{100, 90, 60}, Strip.even("100,90,60"));
        assertArrayEquals(new int[]{100, 10, 60}, Strip.even("400,-3, 60"));
        for (String broken : new String[]{null, "", "1,2", "a,b,c"}) assertArrayEquals(Strip.EVEN, Strip.even(broken));
        assertArrayEquals("the usual ones of before", Strip.EVEN, Strip.even("100,96,79"));
        int[] white = MatchActivity.around(0xFFFFFF);
        try {
            Strip.even = new int[]{100, 50, 20};
            assertEquals(0xFF8033, Strip.leds(new float[]{7}, white, 100)[0]);
        } finally {
            Strip.even = Strip.EVEN;
        }
    }

    @Test public void theLedsShowTheBarsOfTheScreen() {
        int[] bars = MatchActivity.around(-1);
        assertEquals(Strip.AROUND, bars.length);
        assertEquals(0xFFFFFF, bars[0]);                                  // the first bar
        assertEquals(0x0000FF, bars[Strip.WIDE - 1]);                     // the last one, at the top right
        assertEquals(0x0000FF, bars[Strip.WIDE]);                         // and down the right side
        assertEquals(0xFFFFFF, bars[Strip.WIDE + Strip.HIGH]);            // white at the bottom right
        assertEquals(0x000000, bars[2 * Strip.WIDE + Strip.HIGH - 1]);    // black at the bottom left
        assertEquals(0xFFFFFF, bars[Strip.AROUND - 1]);
    }

    /** A dark picture with one bright place around its edge. */
    private static int[] spot(int colour, int... places) {
        int[] out = new int[3 + Strip.AROUND];
        for (int place : places) out[3 + Math.floorMod(place, Strip.AROUND)] = colour;
        return out;
    }

    @Test public void lightThatMovesSlidesAlongTheEdge() {
        int[] a = spot(0xFFFFFF, 10, 11), b = spot(0xFFFFFF, 14, 15);
        assertArrayEquals(a, Strip.slide(a, b, 0));
        assertArrayEquals(spot(0xFFFFFF, 12, 13), Strip.slide(a, b, 0.5f));
        assertArrayEquals(b, Strip.slide(a, b, 1));
        // over the top left corner, where the count begins again, both ways round
        assertArrayEquals(spot(0xFFFFFF, 0, 1), Strip.slide(spot(0xFFFFFF, -2, -1), spot(0xFFFFFF, 2, 3), 0.5f));
        assertArrayEquals(spot(0xFFFFFF, 0, 1), Strip.slide(spot(0xFFFFFF, 2, 3), spot(0xFFFFFF, -2, -1), 0.5f));
    }

    @Test public void anotherSceneDoesNotSlide() {
        int[] a = spot(0xFFFFFF, 10, 11);
        assertNull("too far", Strip.slide(a, spot(0xFFFFFF, 40, 41), 0.5f));
        assertNull("another colour", Strip.slide(a, spot(0xFF0000, 13, 14), 0.5f));
        assertNull("far more light", Strip.slide(a, spot(0xFFFFFF, 8, 9, 10, 11, 12, 13, 14, 15), 0.5f));
        assertNull("black", Strip.slide(a, spot(0), 0.5f));
        assertNull("only three colours", Strip.slide(new int[3], new int[3], 0.5f));
    }

    /** The light as a whole goes down without a jump, keeps its colour, and ends in black. */
    @Test public void theLightComesAndGoesSoftly() {
        int[] leds = {0xFF8040};
        int last = 256;
        for (int ms = 0; ms <= 700; ms += 16) {
            int red = Strip.dimmed(leds, 1 - Strip.ease(ms / 700f))[0] >> 16;
            assertTrue(ms + " ms: from " + last + " to " + red, red <= last && last - red < 16);
            last = red;
        }
        assertEquals(0, Strip.dimmed(leds, 1 - Strip.ease(1.1f))[0]);
        assertEquals(0xFF8040, Strip.dimmed(leds, Strip.ease(2))[0]);
    }
}
