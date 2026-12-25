package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;

public class HdmiTilesTest {
    @Test public void aSocketKeepsItsKey() {
        assertEquals("hdmi1", HdmiTiles.key("HDMI 1", "com.tcl.tvinput/.TvPassThroughService/HW15"));
        assertEquals("hdmi2", HdmiTiles.key("HDMI 2 (eARC)", "x/HW16"));
        assertEquals("hdmi17", HdmiTiles.key("Eingang", "com.tcl.tvinput/.TvPassThroughService/HW17"));
        assertEquals("hdmi", HdmiTiles.key("Input", "a/b"));
    }

    @Test public void theNameTellsWhatHangsOnIt() {
        for (String tv : new String[]{"TV", "tv", "Dialog TV", "PEO TV", "Cable box", "Satellite"}) assertEquals(tv, HdmiTiles.TELEVISION, HdmiTiles.kind(tv));
        for (String game : new String[]{"PS5", "PS 4", "PlayStation 5", "Xbox Series X", "\uD83C\uDFAE Xbox", "Nintendo Switch", "Games"}) assertEquals(game, HdmiTiles.GAMES, HdmiTiles.kind(game));
        for (String other : new String[]{"HDMI 2", "Apple TV", "Fire TV Stick", "Laptop", "Blu-ray", "Epson", "Gamma"}) assertEquals(other, "", HdmiTiles.kind(other));
    }

    @Test public void onlyThePicturesThatFitTheName() {
        assertEquals("banner_tv", HdmiTiles.banner("TV"));
        assertEquals("banner_ps5", HdmiTiles.banner("PS5"));
        assertEquals("banner_ps5", HdmiTiles.banner("PlayStation 5"));
        assertNull(HdmiTiles.banner("PS4"));
        assertNull(HdmiTiles.banner("Dialog TV"));
    }
}
