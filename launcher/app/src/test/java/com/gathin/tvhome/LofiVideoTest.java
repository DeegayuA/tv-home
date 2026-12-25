package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LofiVideoTest {
    /** Two own clips (0 and 1) and three videos on YouTube (2, 3 and 4); these do not play. */
    private static boolean[] bad(int... which) {
        boolean[] bad = new boolean[5];
        for (int i : which) bad[i] = true;
        return bad;
    }

    @Test public void clipsTakeTurnsAndSoDoYouTubesVideos() {
        assertEquals(1, LofiVideo.after(0, 1, 2, bad()));
        assertEquals(0, LofiVideo.after(1, 1, 2, bad()));
        assertEquals(2, LofiVideo.after(4, 1, 2, bad()));
        assertEquals(4, LofiVideo.after(2, -1, 2, bad()));
        assertEquals("the only one that is left plays again", 3, LofiVideo.after(3, 1, 2, bad(2, 4)));
    }

    @Test public void whatDoesNotPlayIsLeftOut() {
        assertEquals(4, LofiVideo.after(2, 1, 2, bad(2, 3)));
        assertEquals(3, LofiVideo.after(2, -1, 2, bad(2, 4)));
        assertEquals("no YouTube: the own clips", 0, LofiVideo.after(3, 1, 2, bad(2, 3, 4)));
        assertEquals("no clip can be opened: YouTube", 2, LofiVideo.after(1, 1, 2, bad(0, 1)));
        assertEquals(-1, LofiVideo.after(0, 1, 2, bad(0, 1, 2, 3, 4)));
        assertEquals("without own clips", 0, LofiVideo.after(4, 1, 0, bad(1, 2, 3, 4)));
        assertEquals("an empty list", -1, LofiVideo.after(0, 1, 0, new boolean[0]));
    }
}
