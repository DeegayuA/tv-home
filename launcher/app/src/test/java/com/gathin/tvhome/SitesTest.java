package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class SitesTest {
    @Test public void aSiteKeepsItsKeyAndANewOneGetsTheFirstFreeNumber() {
        List<Sites.Site> all = Sites.with(new ArrayList<>(), null, "  My\tsite ", "example.org");
        all = Sites.with(all, null, "", "www.example.com/films?x=1");
        assertEquals("site1\thttps://example.org\tMy site\nsite2\thttps://www.example.com/films?x=1\texample.com\n",
                Sites.encode(all));
        all = Sites.with(Sites.decode(Sites.encode(all)), "site1", "Other", "192.0.2.7:8080");
        assertEquals("site1\thttp://192.0.2.7:8080\tOther\nsite2\thttps://www.example.com/films?x=1\texample.com\n",
                Sites.encode(all));
        all.remove(0);
        assertEquals("site1", Sites.freeKey(all));
    }

    @Test public void whatIsNoAddressIsNotSaved() {
        assertNull(Sites.with(new ArrayList<>(), null, "x", "  "));
        assertNull(Sites.with(new ArrayList<>(), null, "x", "file:///sdcard"));
        assertNull(Sites.with(new ArrayList<>(), null, "x", "https://"));
        assertNull(Sites.with(new ArrayList<>(), null, "x", "https://example.org/a\tb\nc\nd"));
    }

    @Test public void onlyWholeLinesAreSites() {
        assertEquals(1, Sites.decode("site1\thttps://example.org\tName\nbroken\nfilms\thttps://example.org\tx\nsite2\t\tx\n").size());
        assertEquals(0, Sites.decode("").size());
        assertTrue(Sites.is("site12"));
        assertFalse(Sites.is("films"));
        assertFalse(Sites.is("site"));
        assertFalse(Sites.is(null));
    }
}
