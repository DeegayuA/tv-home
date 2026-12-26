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

    @Test public void aTimeOfTheListGoesOnAndRoundTheEnds() {
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 10, 1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 10, -1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 30, 1));
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 5, -1));
        assertEquals(5, SaverSettingsActivity.stepped(TIMES, 3, 1));
        assertEquals(30, SaverSettingsActivity.stepped(TIMES, 100, -1));
    }
}
