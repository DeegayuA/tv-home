package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SaverSettingsActivityTest {
    private static final int[] TIMES = {5, 10, 30};

    /** The TV's own page offers other times than this one: 9 minutes must not jump over 10. */
    @Test public void aTimeBetweenTwoGoesToItsNeighbour() {
        assertEquals(10, SaverSettingsActivity.stepped(TIMES, 9, 1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 9, -1));
    }

    /** The virtual TV showed "After 35791 minutes": Android keeps "never" as the largest number. */
    @Test public void neverIsNoNumberOfMinutes() {
        assertEquals(Integer.MAX_VALUE, SaverSettingsActivity.minutes(Integer.MAX_VALUE));
        assertEquals("Android takes its shortest time for 0", 1, SaverSettingsActivity.minutes(0));
        assertEquals(10, SaverSettingsActivity.minutes(600_000));
        assertEquals("less than a minute still counts as one", 1, SaverSettingsActivity.minutes(15_000));
        assertEquals(Integer.MAX_VALUE, SaverSettingsActivity.millis(Integer.MAX_VALUE));
        assertEquals(600_000, SaverSettingsActivity.millis(10));
        assertEquals("from never the arrows lead to the first and the last time",
                2, SaverSettingsActivity.stepped(SaverSettingsActivity.STARTS, Integer.MAX_VALUE, 1));
        assertEquals(60, SaverSettingsActivity.stepped(SaverSettingsActivity.STARTS, Integer.MAX_VALUE, -1));
    }

    @Test public void aTimeOfTheListGoesOnAndRoundTheEnds() {
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 10, 1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 10, -1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 30, 1));
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 5, -1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 3, 1));
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 100, -1));
    }
}
