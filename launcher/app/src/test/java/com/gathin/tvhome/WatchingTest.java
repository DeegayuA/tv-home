package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WatchingTest {
    private static final String HOME = "com.gathin.tvhome", TUBE = "com.google.android.youtube.tv";

    private static final long MINUTE = 60_000;

    @Test public void onlyTheTimeThatAVideoPlaysCounts() {
        Watching.Played played = new Watching.Played();
        assertEquals(5 * MINUTE, played.left("a", true, 0));
        assertEquals("a jump", 3 * MINUTE, played.left("a", true, 2 * MINUTE));
        assertEquals("paused", 0, played.left("a", false, 3 * MINUTE));
        assertEquals("Home", 0, played.left("", false, 50 * MINUTE));
        assertEquals(2 * MINUTE, played.left("a", true, 60 * MINUTE));
        assertEquals("watched, and only once", 0, played.left("a", true, 62 * MINUTE));
        assertEquals(0, played.left("a", true, 70 * MINUTE));
        assertEquals("the next one", 5 * MINUTE, played.left("b", true, 71 * MINUTE));
    }

    @Test public void aVideoOpensHereByItselfOnlyOnce() {
        assertTrue(Watching.byItself("b", "a", 10 * MINUTE));
        assertTrue("the app does not say how long it is", Watching.byItself("b", "", 0));
        assertFalse("after Back it stays in YouTube's app", Watching.byItself("a", "a", 10 * MINUTE));
        assertFalse("a short one", Watching.byItself("b", "a", MINUTE));
        assertFalse("not known", Watching.byItself("", "a", 10 * MINUTE));
    }

    @Test public void whatIsInFrontChoosesTheLights() {
        assertEquals(Lights.HOME, Watching.source(HOME, HOME, null, false, true));
        assertEquals(Lights.TV, Watching.source("com.example.tv", HOME, HdmiTiles.TELEVISION, false, false));
        assertEquals(Lights.GAMES, Watching.source("com.example.tv", HOME, HdmiTiles.GAMES, false, false));
        assertEquals("a socket with another name is a TV too", Lights.TV, Watching.source("com.example.tv", HOME, "hdmi2", false, false));
        assertEquals(Lights.YOUTUBE, Watching.source(TUBE, HOME, null, false, true));
        assertEquals("a song on YouTube", Lights.MUSIC, Watching.source(TUBE, HOME, null, true, true));
        assertEquals("before it plays anything", Lights.MUSIC, Watching.source("com.google.android.youtube.tvmusic", HOME, null, false, true));
        assertEquals(Lights.FILMS, Watching.source("com.netflix.ninja", HOME, null, false, true));
        assertEquals("the phone's picture", Lights.FILMS, Watching.source("com.amlogic.airplay", HOME, null, false, false));
        assertNull("the TV's own settings leave the lights as they are", Watching.source("com.android.tv.settings", HOME, null, false, false));
    }
}
