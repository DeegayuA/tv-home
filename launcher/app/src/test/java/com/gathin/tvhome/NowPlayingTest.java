package com.gathin.tvhome;

import com.gathin.tvhome.NowPlaying.Track;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class NowPlayingTest {
    /** The clock of the TV when the app spoke. */
    private static final long THEN = 1_000_000;

    private static Track track(String title, boolean playing, float speed, long position, long updated) {
        return new Track("app", title, "channel", 84_000, playing, speed, position, updated, null);
    }

    @Test public void reckonsThePosition() {
        assertEquals(10_000, track("a", true, 1, 10_000, THEN).positionMs(THEN));
        assertEquals(15_000, track("a", true, 1, 10_000, THEN).positionMs(THEN + 5_000));
        assertEquals(20_000, track("a", true, 2, 10_000, THEN).positionMs(THEN + 5_000));
        assertEquals(10_000, track("a", false, 1, 10_000, THEN).positionMs(THEN + 5_000));   // paused
        assertEquals(84_000, track("a", true, 1, 10_000, THEN).positionMs(THEN + 500_000));   // the end
        assertEquals(0, track("a", false, 0, -1, THEN).positionMs(THEN));   // the app does not know it
        Track live = new Track("app", "a", "", -1, true, 1, 0, THEN, null);
        assertEquals(0, live.durationMs);
        assertEquals(500_000, live.positionMs(THEN + 500_000));
    }

    @Test public void onlyWhatMattersIsTold() {
        Track before = track("a", true, 1, 10_000, THEN);
        long now = THEN + 60_000;
        assertTrue(track("a", true, 1, 70_000, now).goesOnFrom(before, now));
        assertTrue(track("a", true, 1, 69_500, now).goesOnFrom(before, now));   // half a second late is no jump
        assertFalse(track("a", true, 1, 60_000, now).goesOnFrom(before, now));   // ten seconds back
        assertFalse(track("a", true, 1, 80_000, now).goesOnFrom(before, now));
        assertFalse(track("a", false, 1, 70_000, now).goesOnFrom(before, now));   // paused
        assertFalse(track("a", true, 1.5f, 70_000, now).goesOnFrom(before, now));
        assertFalse(track("b", true, 1, 70_000, now).goesOnFrom(before, now));
        assertFalse(new Track("app", "a", "channel", 15_000, true, 1, 10_000, THEN, null).goesOnFrom(before, THEN));   // its advertisement
        assertFalse(before.goesOnFrom(null, now));
        assertTrue(track("a", false, 1, 70_000, THEN).goesOnFrom(track("a", false, 1, 70_000, THEN - 9_000), now));
    }

    @Test public void theAppThatPlaysComesFirst() {
        Track old = track("old", true, 1, 0, THEN), young = track("young", true, 1, 0, THEN + 1);
        Track paused = track("paused", false, 1, 0, THEN + 9), later = track("later", false, 1, 0, THEN + 10);
        assertSame(young, Track.best(Arrays.asList(paused, old, young, later)));
        assertSame(young, Track.best(Arrays.asList(young, later, old, paused)));
        assertSame(later, Track.best(Arrays.asList(later, paused)));
        assertNull(Track.best(Collections.emptyList()));
    }
}
