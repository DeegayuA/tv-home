package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class WatchingTest {
    private static final String HOME = "com.gathin.tvhome", TUBE = "com.google.android.youtube.tv";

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
