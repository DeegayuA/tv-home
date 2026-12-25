package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ShelfTest {
    private static String entry(String id, String title, String date) {
        return "<entry>\n  <id>yt:video:" + id + "</id>\n  <yt:videoId>" + id + "</yt:videoId>\n  <title>" + title + "</title>\n"
                + "  <author>\n   <name>Channel &amp; Co</name>\n  </author>\n  <published>" + date + "</published>\n"
                + "  <media:title>" + title + "</media:title>\n </entry>\n";
    }

    private static Shelf.Item item(String id, String date) {
        return new Shelf.Item(id, date, "c", "t trailer");
    }

    @Test public void keepsTrailersAndEpisodesOnly() {
        List<Shelf.Item> got = Shelf.parse("<feed><title>Videos</title>"
                + entry("_7NcHgMewJk", "3 Body Problem: Season 2 | Official Trailer | Netflix", "2026-12-23T15:00:00+00:00")
                + entry("bg1h3wk8ywY", "Raising The Cannons | Sneak Peek | Netflix", "2026-12-16T17:00:00+00:00")
                + entry("gty4k0h06iY", "The Third Parent Red Band Trailer #1 (2027)", "2026-12-17T18:42:00+00:00")
                + entry("5D3dPrhEoxs", "Jahuta (\u0da2\u0dc4\u0dd4\u0da7\u0dcf) | Episode 255 | Swarnavahini TV", "2026-12-24T16:00:00+00:00")
                + "</feed>");
        assertEquals(2, got.size());
        assertEquals("3 Body Problem: Season 2", got.get(0).name);
        assertEquals("Official Trailer  \u00B7  Channel & Co", got.get(0).note);
        assertEquals("Jahuta (\u0da2\u0dc4\u0dd4\u0da7\u0dcf)", got.get(1).name);
        assertEquals("Episode 255  \u00B7  Channel & Co", got.get(1).note);
    }

    private static void title(String title, String name, String note) {
        Shelf.Item item = new Shelf.Item("i", "", "Channel", title);
        assertEquals(name, item.name);
        assertEquals(note, item.note);
    }

    @Test public void splitsTheTitlesOfEveryChannel() {
        title("Neuromancer \u2014 Vitals | Official Teaser | Apple TV", "Neuromancer \u2014 Vitals", "Official Teaser  \u00B7  Channel");
        title("Fate/Extra Record - Demo Announcement Trailer | PS5 & PS4 Games", "Fate/Extra Record", "Demo Announcement Trailer  \u00B7  Channel");
        title("Marambari - \u0db8\u0dcf\u0dbb\u0db8\u0dca\u0db6\u0dbb\u0dd3 | Episode 45 | 2026-12-24 | Hiru TV",
                "Marambari - \u0db8\u0dcf\u0dbb\u0db8\u0dca\u0db6\u0dbb\u0dd3", "Episode 45  \u00B7  Channel");
        title("Meesha | Episode 114 - (2026-12-24) | ITN", "Meesha", "Episode 114  \u00B7  Channel");
        title("Spider-Man Trailer #1 (2027)", "Spider-Man Trailer #1 (2027)", "Channel");
        title("| Trailer", "| Trailer", "Trailer  \u00B7  Channel");
        title("|", "|", "Channel");
    }

    @Test public void anIdThatIsNoIdNeverBecomesAFileName() {
        assertTrue(Shelf.parse(entry("../../x.jpg", "A | Trailer", "2026")).isEmpty());
        assertTrue(Shelf.parse(entry("", "A | Trailer", "2026")).isEmpty());
        assertTrue(Shelf.parse("<html>503</html>").isEmpty());
        assertTrue(Shelf.parse("<entry><yt:videoId>").isEmpty());
    }

    @Test public void theNewestVideosEachOnce() {
        List<Shelf.Item> got = Shelf.newest(Arrays.asList(item("b", "2026-12-02"), item("c", "2026-12-03"), item("b", "2026-12-02"), item("a", "2026-12-01")));
        assertEquals(3, got.size());
        assertEquals("c", got.get(0).id);
        assertEquals("a", got.get(2).id);
        List<Shelf.Item> many = new ArrayList<>();
        for (int i = 10; i < 30; i++) many.add(item("v" + i, "2026-11-" + i));
        got = Shelf.newest(many);
        assertEquals(Shelf.MAX, got.size());
        assertEquals("v29", got.get(0).id);
        assertTrue(Shelf.newest(Collections.emptyList()).isEmpty());
    }
}
