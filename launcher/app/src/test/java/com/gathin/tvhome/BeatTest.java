package com.gathin.tvhome;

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
        int[] now = Beat.lit(leds, past, 0, 0);
        assertTrue((now[50] & 255) > 100 && (now[0] & 255) < 40 && (now[99] & 255) < 40);
        past[0] = 0;
        past[23] = 1;
        int[] later = Beat.lit(leds, past, 0, 0);
        assertTrue((later[50] & 255) < 40 && (later[0] & 255) > 100);
    }

    @Test public void theColourStaysAndBlackStaysDark() {
        float[] loud = new float[24];
        Arrays.fill(loud, 1);
        int[] out = Beat.lit(new int[]{0x640000, 0}, loud, 0, 0);
        assertEquals(0, out[0] & 0xFFFF);
        assertEquals(0, out[1]);
        assertEquals(0, Beat.lit(new int[]{0}, loud, 1, 0)[0]);
    }

    @Test public void softMusicMovesTheLightsTooAndSilenceDoesNot() {
        Beat.Range range = new Beat.Range();
        for (int i = 0; i < 200; i++) range.part(i % 10 == 0 ? 12 : 4);
        assertTrue(range.part(12) > 0.8f);
        assertTrue(range.part(4) < 0.3f);
        assertEquals(0.5f, new Beat.Range().part(0), 0);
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
