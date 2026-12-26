package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalTime;

/** The TV's brightness by the time of the day, and the lights that follow it. */
public class TvLightTest {
    @Test public void partsOfTheDay() {
        assertEquals(TvLight.DAY, TvLight.part(LocalTime.of(12, 0)));
        assertEquals(TvLight.EVENING, TvLight.part(LocalTime.of(20, 0)));
        assertEquals(TvLight.NIGHT, TvLight.part(LocalTime.of(23, 0)));
        assertEquals(TvLight.NIGHT, TvLight.part(LocalTime.of(3, 0)));
    }

    @Test public void theChosenLevelWins() {
        assertEquals(33, TvLight.level(TvLight.NIGHT, 33, 10));
        assertEquals(10, TvLight.level(TvLight.NIGHT, -1, 10));
        assertEquals(80, TvLight.level(TvLight.DAY, -1, 10));
        assertEquals(45, TvLight.level(TvLight.EVENING, -1, 90));
    }

    @Test public void theLightsFollow() {
        assertEquals(40, TvLight.percent(60, 40, 1));
        assertEquals(80, TvLight.percent(60, 40, 2));
        assertEquals(20, TvLight.percent(60, 40, 0.5f));
        assertEquals(100, TvLight.percent(60, 40, 4));
        assertEquals(60, TvLight.percent(60, -1, 2));
        assertEquals(2, TvLight.percent(60, 0, 2));   // 0 counts as 1
        assertEquals(1, TvLight.percent(60, 0, 1));
        assertEquals(1, TvLight.percent(60, 0, 0.5f));
        assertEquals(3, TvLight.percent(60, 6, 0.5f));
    }

    @Test public void byDayTheLightsAreTwiceAsBrightUntilSomebodyChooses() {
        assertEquals(2, Lights.DAY[0], 0);
        assertEquals(1, Lights.NIGHT[0], 0);
        assertEquals(Lights.DAY.length, Lights.NIGHT.length);
    }

    @Test public void knowsAPictureWithHdr() {
        for (String kind : new String[]{"HDR10", "HDR10_PLUS", "HLG", "HLG18", "DOLBY", "PRIMIUM"}) assertTrue(TvLight.hdr("EN_HDR_TYPE_" + kind));
        for (String kind : new String[]{"EN_HDR_TYPE_SDR", "EN_HDR_TYPE_UNKNOW", ""}) assertFalse(TvLight.hdr(kind));
    }

    @Test public void theScreenSaverStaysAsBrightInHdr() {
        TvLight.Steady steady = new TvLight.Steady();
        assertEquals(-1, steady.step(false, 30));
        assertEquals(-1, steady.step(false, 100));   // HDR begins, and the TV says it a moment later
        assertEquals(30, steady.step(true, 100));
        assertEquals(-1, steady.step(true, 30));
        assertEquals(30, steady.step(true, 100));    // the next video with HDR
        assertEquals(-1, steady.step(true, 60));     // by hand
        assertEquals(-1, steady.step(false, 40));    // and the usual one by hand
        assertEquals(-1, steady.step(false, 40));
        assertEquals(40, steady.step(true, 100));
        assertEquals(-1, steady.step(true, -1));     // another make of TV
    }
}
