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

    @Test public void aLongFolderIsShownInPartsAndTheFocusKeepsItsWay() {
        int part = ServersActivity.PART;
        assertEquals("the first part has no row that leads back", 0, ServersActivity.row(0, 0));
        assertEquals(part - 1, ServersActivity.row(part - 1, 0));
        assertEquals("a later part begins below that row", 1, ServersActivity.row(part, part));
        assertEquals(part, ServersActivity.row(2 * part - 1, part));
        assertEquals("a step down comes out on the first entry of the next part", 1, ServersActivity.rowAfter(0, part));
        assertEquals("a step back up comes out on the last entry of the part before", part, ServersActivity.rowAfter(2 * part, part));
        assertEquals("and in the first part that is one row higher", part - 1, ServersActivity.rowAfter(part, 0));
    }
}
