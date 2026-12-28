package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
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

    @Test public void everySecondVideoHasABookmark() {
        HashSet<String> liked = new HashSet<>(Arrays.asList("c", "e"));
        String[] videos = {"a|A", "b|B", "c|C", "d|D", "e|E"};
        LofiVideo.inTurn(videos, liked, "a");
        assertArrayEquals(new String[]{"c|C", "a|A", "e|E", "b|B", "d|D"}, videos);
        videos = new String[]{"a|A", "b|B", "c|C", "d|D", "e|E"};
        LofiVideo.inTurn(videos, liked, "e");
        assertArrayEquals("after a bookmarked one, one without begins", new String[]{"a|A", "c|C", "b|B", "e|E", "d|D"}, videos);
        LofiVideo.inTurn(videos, new HashSet<>(), "e");
        assertArrayEquals("without bookmarks nothing moves", new String[]{"a|A", "c|C", "b|B", "e|E", "d|D"}, videos);
        LofiVideo.inTurn(videos, new HashSet<>(Arrays.asList("a", "b", "c", "d", "e")), "x");
        assertArrayEquals("all of them bookmarked: the same", new String[]{"a|A", "c|C", "b|B", "e|E", "d|D"}, videos);
    }

    @Test public void songsAreMixedAndNoneComesTwiceInARow() {
        HashSet<String> first = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String[] songs = {"a|A", "ab|AB", "c|C"};
            LofiVideo.mixed(songs, "a");
            first.add(songs[0]);
            assertEquals("all are still there", new HashSet<>(Arrays.asList("a|A", "ab|AB", "c|C")), new HashSet<>(Arrays.asList(songs)));
        }
        assertEquals(new HashSet<>(Arrays.asList("ab|AB", "c|C")), first);
        String[] only = {"a|A"};
        LofiVideo.mixed(only, "a");
        assertArrayEquals("the only one plays again", new String[]{"a|A"}, only);
        LofiVideo.mixed(new String[0], "");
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
        int best = LofiVideo.best(0, false);
        assertEquals(2, LofiVideo.size(1, 1, false, best));
        assertEquals("480p is the least", 5, LofiVideo.size(5, 1, false, best));
        assertEquals(4, LofiVideo.size(5, 0, true, best));
        assertEquals("4K is the most", 1, LofiVideo.size(1, -1, true, best));
        assertEquals("unless somebody wants 8K", 0, LofiVideo.size(1, -1, false, LofiVideo.best(4320, false)));
        assertEquals("or less", 3, LofiVideo.size(1, -1, true, LofiVideo.best(1080, false)));
        assertEquals("a TV with 1 GB of memory", 3, LofiVideo.size(3, -1, true, LofiVideo.best(0, true)));
        assertEquals("unless somebody wants 4K there", 1, LofiVideo.best(2160, true));
    }

    @Test public void theChoiceEndsWithTheScreen() {
        assertArrayEquals(new int[]{0, 2160, 1440, 1080, 720, 480}, LofiVideo.sizes(2160));
        assertEquals(4320, LofiVideo.sizes(4320)[1]);
        assertArrayEquals(new int[]{0, 1080, 720, 480}, LofiVideo.sizes(720));
    }
}
