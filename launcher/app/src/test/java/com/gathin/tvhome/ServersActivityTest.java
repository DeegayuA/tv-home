package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ServersActivityTest {
    @Test public void theLengthOfAFilmIsHoursAndMinutes() {
        assertEquals("1:42", ServersActivity.length(6_130_000));
        assertEquals("0:05", ServersActivity.length(5 * 60_000));
        assertEquals("a short clip is not 0:00", "0:01", ServersActivity.length(45_000));
        assertEquals("the server does not say it", "", ServersActivity.length(0));
    }
}
