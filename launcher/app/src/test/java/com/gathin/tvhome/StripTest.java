package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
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

    @Test public void everyLedGetsItsEdge() {
        int[] pixels = new int[48 * 27];   // left half red, right half blue
        for (int i = 0; i < pixels.length; i++) pixels[i] = i % 48 < 24 ? 0xFFFF0000 : 0xFF0000FF;
        int[] all = LightColors.all(pixels, 48);
        assertEquals(3 + Strip.AROUND, all.length);
        float[] places = Strip.places(100, new int[]{0, 30, 50, 80});
        int[] leds = Strip.leds(places, Arrays.copyOfRange(all, 3, all.length), 50);
        for (int led : new int[]{3, 77, 90}) assertTrue(led + "", (leds[led] >> 16) > 100 && (leds[led] & 255) < 30);
        for (int led : new int[]{27, 40, 53}) assertTrue(led + "", (leds[led] & 255) > 80 && (leds[led] >> 16) < 30);
        for (int led : leds) assertTrue((led >> 16) <= 128);   // half as bright
    }

    @Test public void blackBarsDoNotCount() {
        int[] pixels = new int[48 * 27];
        for (int i = 4 * 48; i < 23 * 48; i++) pixels[i] = 0xFF00FF00;
        assertEquals(0x00FF00, LightColors.edges(pixels, 48)[5]);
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
                    assertTrue(move + " " + Integer.toHexString(c), r >= 0x38 && r <= 0x81 && g < r && b < g);
                }
            }
            assertEquals(move.name(), move != Strip.Move.STILL, changes);
        }
    }

    @Test public void theUsualPlaceFitsAnyStrip() {
        for (int count : new int[]{30, 60, 144, 300, 700}) assertEquals(count, Strip.places(count, Strip.usual(count)).length);
        assertNull(Strip.places(0, Strip.usual(0)));
    }

    @Test public void threeColoursGoAround() {
        int[] around = Strip.around(new int[]{0xFF0000, 0x00FF00, 0x0000FF});
        assertEquals(0xFF0000, around[0]);
        assertEquals(0x0000FF, around[Strip.WIDE + 3]);
        assertEquals(0x0000FF, around[Strip.WIDE + Strip.HIGH]);
        assertEquals(0xFF0000, around[Strip.AROUND - 1]);
    }

    @Test public void packets() {
        assertArrayEquals(new byte[]{4, 3, 0, 1, 4, 5, 6}, Strip.bytes(new int[]{0x010203, 0x040506}, 1));
        assertEquals(4 + 3 * 489, Strip.bytes(new int[600], 0).length);
        assertEquals(4 + 3 * 111, Strip.bytes(new int[600], 489).length);
    }
}
