package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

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

    @Test public void whatWasNotSeenForLongestComesFirst() {
        HashSet<String> first = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String[] videos = {"a|A", "b|B", "c|C", "d|D"};
            LofiVideo.unseenFirst(videos, Arrays.asList("gone", "c", "a"));
            first.add(videos[0]);
            assertEquals("c|C", videos[2]);
            assertEquals("shown last", "a|A", videos[3]);
        }
        assertEquals("new ones in any order", new HashSet<>(Arrays.asList("b|B", "d|D")), first);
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

    @Test public void aSlowInternetGetsASmallerVideoAndLaterAnotherTry() {
        assertEquals(1, LofiVideo.size(0, 1, false));
        assertEquals("720p is the least", 3, LofiVideo.size(3, 1, false));
        assertEquals(2, LofiVideo.size(3, 0, true));
        assertEquals("4K is the most", 0, LofiVideo.size(0, -1, true));
    }
}
