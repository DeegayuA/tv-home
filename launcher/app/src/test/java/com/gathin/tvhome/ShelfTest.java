package com.gathin.tvhome;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    @Test public void everyCountryHasItsOwnChannels() {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("tv@LK", "derana");
        all.put("tv", "watched");
        all.put("tv@IN", "zee");
        all.put("ps5", "games");
        assertEquals("derana", Shelf.here(all, "LK").get("tv"));
        assertEquals("zee", Shelf.here(all, "IN").get("tv"));
        assertEquals("watched", Shelf.here(all, "FJ").get("tv"));
        assertEquals("games", Shelf.here(all, "IN").get("ps5"));
        assertEquals(2, Shelf.here(all, "").size());
    }

    /** A mistyped channel leaves its tile without videos, and nothing says why. */
    @Test public void everyChannelInTheSettingsHasAWholeAddress() throws IOException {
        String config = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/res/values/config.xml")), "UTF-8");
        java.util.regex.Matcher channel = java.util.regex.Pattern.compile("UULF[\\w-]+").matcher(config);
        int found = 0;
        for (; channel.find(); found++) assertEquals(channel.group(), 26, channel.group().length());
        assertTrue(found > 7);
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

    /** One video as YouTube's mobile page describes it (shortened). */
    private static String video(String id, String title, String... texts) {
        StringBuilder out = new StringBuilder("{\"lockupViewModel\":{\"contentImage\":{\"url\":\"https://i.ytimg.com/vi/" + id
                + "/default.jpg\"},\"metadata\":{\"lockupMetadataViewModel\":{\"title\":{\"content\":\"" + title + "\"},\"rows\":[");
        for (String text : texts) out.append("{\"text\":{\"content\":\"").append(text).append("\"}},");
        return out.append("]}}}},").toString();
    }

    @Test public void readsTheListOfTheMobilePage() throws IOException {
        long now = 1_798_182_000L;   // 2026-12-25T07:00:00Z
        List<Shelf.Item> got = Shelf.parsePage("{\"contents\":["
                + video("aaaaaaaaaaa", "Soon | Official Trailer", "Netflix", "12 waiting", "Premieres 12/26/26, 5:00 AM")
                + video("SA3MBfLDwaw", "The \\\"Big\\\" One \\u0026 Co | Official Trailer | Netflix", "Netflix \\u0026 Co", "71 views", "58 minutes ago")
                + video("bbbbbbbbbbb", "Behind the scenes", "Netflix", "5K views", "1 hour ago")
                + video("5D3dPrhEoxs", "Jahuta | Episode 255 | Swarnavahini TV", "TV Derana and TV Derana LIVE", "9K views", "1 day ago")
                + video("ccccccccccc", "Haadu | Episode 29", "ITN", "9K views", "1 day ago")
                + video("../../x.jpg", "Bad | Episode 1", "ITN", "1 view", "2 days ago") + "]}", now);
        assertEquals(3, got.size());
        assertEquals("The \"Big\" One & Co", got.get(0).name);
        assertEquals("Official Trailer  \u00B7  Netflix & Co", got.get(0).note);
        assertEquals("2026-12-25T06:02:00Z", got.get(0).date);
        assertEquals("2026-12-24T07:00:00Z", got.get(1).date);
        assertEquals("TV Derana", got.get(1).channel);
        assertEquals("2026-12-24T06:59:59Z", got.get(2).date);   // same age, but further down in the list
        assertEquals(got, Shelf.newest(got));
    }

    @Test public void anAnswerWithoutVideosIsAnError() {
        for (String answer : new String[]{"", "{}", "<html>503</html>", "{\"lockupViewModel\":{\"new\":1}}"}) {
            try {
                Shelf.parsePage(answer, 0);
                fail(answer);
            } catch (IOException expected) {
            }
        }
    }

    @Test public void theNewestVideosEachOnce() {
        List<Shelf.Item> got = Shelf.newest(Arrays.asList(item("b", "2026-12-02"), item("c", "2026-12-03"), item("b", "2026-12-02"), item("a", "2026-12-01")));
        assertEquals(3, got.size());
        assertEquals("c", got.get(0).id);
        assertEquals("a", got.get(2).id);
        List<Shelf.Item> many = new ArrayList<>();
        for (int i = 10; i < 31; i++) many.add(item("v" + i, "2026-10-" + i));
        got = Shelf.newest(many);
        assertEquals(Shelf.MAX, got.size());
        assertEquals("v30", got.get(0).id);
        assertTrue(Shelf.newest(Collections.emptyList()).isEmpty());
    }

    /** A tile with a list for these people and two channels. */
    @Test public void everySeriesOnceWithItsNewestEpisode() {
        Shelf.Item own = new Shelf.Item("own", "", "app", "Blue Hill", "link", "picture", "note", "");
        Shelf.Item old = new Shelf.Item("e1", "2026-12-23", "ITN", "Meesha | Episode 113 | ITN");
        Shelf.Item fresh = new Shelf.Item("e2", "2026-12-24", "ITN", "Meesha | Episode 114 | ITN");
        Shelf.Item other = new Shelf.Item("e3", "2026-12-25", "TV Derana", "Red River | Episode 7");
        Map<String, List<Shelf.Item>> lists = new LinkedHashMap<>();
        lists.put("UULFone", Arrays.asList(old, fresh));
        lists.put("own", Arrays.asList(own, own));
        lists.put("UULFtwo", Collections.singletonList(other));
        assertEquals(Arrays.asList(own, other, fresh), Shelf.row(lists));
        assertTrue(Shelf.isEpisode(fresh));
        assertFalse(Shelf.isEpisode(own));
        assertFalse(Shelf.isEpisode(new Shelf.Item("t", "", "Netflix", "Episodes of a life | Official Trailer")));
    }

    @Test public void aLineOfTheFileGivesTheSameItemBack() {
        Shelf.Item film = new Shelf.Item("nf1", "", "Netflix films", "Red River", "https://a.example/1", "https://a.example/1.jpg", "No. 1", "A river, red");
        Shelf.Item back = Shelf.Item.of(film.line().trim());
        assertEquals(film, back);
        assertEquals(film.line(), back.line());
        Shelf.Item video = Shelf.Item.of("5D3dPrhEoxs\t2026-12-24T16:00:00Z\tITN\tMeesha | Episode 114 | ITN");   // from an older version
        assertEquals("Meesha", video.name);
        assertEquals("Episode 114  \u00B7  ITN", video.note);
        assertNull(Shelf.Item.of("half a li"));
    }
}
