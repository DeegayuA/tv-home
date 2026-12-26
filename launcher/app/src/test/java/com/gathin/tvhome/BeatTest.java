package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class BeatTest {
    @Test public void aBeatStartsInTheMiddleAndRunsToTheEnds() {
        int[] leds = new int[100];
        Arrays.fill(leds, 0x646464);
        float[] past = new float[24];
        past[0] = 1;
        int[] now = Beat.lit(leds, past, 0, 0, 0);
        assertTrue((now[50] & 255) > 200);
        assertEquals("the picture's own light", 100, now[0] & 255);
        assertEquals(100, now[99] & 255);
        past[0] = 0;
        past[23] = 1;
        int[] later = Beat.lit(leds, past, 0, 0, 0);
        assertEquals(100, later[50] & 255);
        assertTrue((later[0] & 255) > 200);
    }

    @Test public void silenceLeavesThePictureAsItIs() {
        int[] leds = new int[256];
        for (int i = 0; i < leds.length; i++) leds[i] = i << 16 | 255 - i << 8 | i / 2;
        for (int ms = 0; ms < 5_000; ms += 90) assertArrayEquals(leds, Beat.lit(leds, new float[24], 0.5f, 0, ms));
    }

    @Test public void sparksMakeTheColourBrighterAndNotWhite() {
        int[] leds = new int[300];
        Arrays.fill(leds, 0x402000);
        int sparks = 0;
        for (int c : Beat.lit(leds, new float[24], 0, 1, 0)) {
            if (c == 0x402000) continue;
            sparks++;
            assertEquals(Integer.toHexString(c), 0xC06000, c);
        }
        assertTrue("sparks: " + sparks, sparks > 0 && sparks < 60);
    }

    /** From one step of the wave to the next no LED makes a jump that can be seen. */
    @Test public void theWaveRunsOnBetweenItsSteps() {
        int[] leds = new int[100];
        Arrays.fill(leds, 0x505050);
        float[] past = new float[24], next = new float[24];
        past[3] = next[4] = 1;
        int[] end = Beat.lit(leds, past, 1, 0, 0), begin = Beat.lit(leds, next, 0, 0, 0);
        for (int i = 0; i < leds.length; i++) assertEquals(begin[i] & 255, end[i] & 255, 1);
        int[] before = Beat.lit(leds, past, 0.4f, 0, 0), after = Beat.lit(leds, past, 0.6f, 0, 0);
        for (int i = 0; i < leds.length; i++) assertEquals(before[i] & 255, after[i] & 255, 50);
    }

    @Test public void theColourStaysAndBlackStaysDark() {
        float[] loud = new float[24];
        Arrays.fill(loud, 1);
        int[] out = Beat.lit(new int[]{0x640000, 0}, loud, 0, 0, 0);
        assertEquals(0, out[0] & 0xFFFF);
        assertEquals(0, out[1]);
        assertEquals(0, Beat.lit(new int[]{0}, loud, 0, 1, 0)[0]);
    }

    @Test public void softMusicMovesTheLightsTooAndSilenceDoesNot() {
        Beat.Range range = new Beat.Range();
        for (int i = 0; i < 200; i++) range.part(i % 10 == 0 ? 12 : 4);
        assertTrue(range.part(12) > 0.8f);
        assertTrue(range.part(4) < 0.3f);
        assertEquals(0, new Beat.Range().part(0), 0);
    }

    @Test public void onlyTheAskedTonesCount() {
        byte[] tones = new byte[32];
        tones[4] = 30;
        tones[5] = 40;
        assertEquals(50, Beat.loud(tones, 2, 3), 0.01);
        assertEquals(0, Beat.loud(tones, 3, 200), 0);
        assertEquals(0, Beat.loud(tones, 40, 200), 0);
    }
}
