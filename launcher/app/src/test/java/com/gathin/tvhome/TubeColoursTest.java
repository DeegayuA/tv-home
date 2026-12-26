package com.gathin.tvhome;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class TubeColoursTest {
    /** As two pages said it in December 2026: a trailer of 31 seconds and an episode of 17 minutes. */
    private static final String TRAILER = "https://i.ytimg.com/sb/P3ZLKSosBAI/storyboard3_L$L/$N.jpg"
            + "?sqp=-oaymwENSDfyq4qpAwVwAcABBqLzl_8DBgjlvavZBg=="
            + "|48#27#100#10#10#0#default#rs$AOn4CLB6U-U4hUKhMv2GFL378IPmDX_mBQ"
            + "|80#45#32#10#10#1000#M$M#rs$AOn4CLDZwxtYTCOc8xPEF5HpXp0Gjr7BVg"
            + "|160#90#32#5#5#1000#M$M#rs$AOn4CLBaKkyh-lZrvcPH2haO6gzc-mw6rQ"
            + "|320#180#32#3#3#1000#M$M#rs$AOn4CLD4DATV2sKNGfNPlUf5lxX9zaX4Pg";
    private static final String EPISODE = "https://i.ytimg.com/sb/hPEGoea31Lc/storyboard3_L$L/$N.jpg"
            + "?sqp=-oaymwENSDfyq4qpAwVwAcABBqLzl_8DBgi1wbTZBg=="
            + "|48#27#100#10#10#0#default#rs$AOn4CLCuTk-CNgXUX-ZGabDji_ppHT1xXw"
            + "|80#45#105#10#10#10000#M$M#rs$AOn4CLBoxiUjWsH4C0QbWFgb4-36CtQZOw"
            + "|160#90#105#5#5#10000#M$M#rs$AOn4CLDQTYIIzEIoU8mPv1dyXHtIHBVN0w"
            + "|320#180#105#3#3#10000#M$M#rs$AOn4CLAm_Y2T0NFTsvtN3ODPnktSarP_zA";

    @Test public void findsTheSheetsOfAVideo() {
        TubeColours.Story trailer = TubeColours.Story.of(TRAILER), episode = TubeColours.Story.of(EPISODE);
        assertEquals("https://i.ytimg.com/sb/P3ZLKSosBAI/storyboard3_L1/M0.jpg?sqp=-oaymwENSDfyq4qpAwVwAcABBqLzl_8DBgjlvavZBg=="
                + "&sigh=rs$AOn4CLDZwxtYTCOc8xPEF5HpXp0Gjr7BVg", trailer.address(0));
        assertEquals("https://i.ytimg.com/sb/hPEGoea31Lc/storyboard3_L1/M1.jpg?sqp=-oaymwENSDfyq4qpAwVwAcABBqLzl_8DBgi1wbTZBg=="
                + "&sigh=rs$AOn4CLBoxiUjWsH4C0QbWFgb4-36CtQZOw", episode.address(1));
        assertEquals(32, trailer.count);
        assertEquals(105, episode.count);
        assertEquals(0, episode.sheet(99));   // ten rows of ten
        assertEquals(1, episode.sheet(100));
    }

    /** Picture n was taken after n times 1 or 10 seconds, so in the middle between two of them the next one is nearer. */
    @Test public void onlyWholeLinesAreHalved() {   // else every second picture gets half a line of its neighbour
        assertTrue(TubeColours.Story.half(160, 90));
        assertFalse(TubeColours.Story.half(80, 45));
        assertFalse(TubeColours.Story.half(48, 27));
    }

    @Test public void theNearestPicture() {
        TubeColours.Story trailer = TubeColours.Story.of(TRAILER), episode = TubeColours.Story.of(EPISODE);
        assertEquals(0, trailer.at(0));
        assertEquals(0, trailer.at(499));
        assertEquals(1, trailer.at(500));
        assertEquals(31, trailer.at(30_882));
        assertEquals(31, trailer.at(99_999));
        assertEquals(0, episode.at(4_999));
        assertEquals(1, episode.at(5_000));
        assertEquals(12, episode.at(124_999));
        assertEquals(104, episode.at(1_037_142));
    }

    @Test public void anAdvertisementUnderTheSameTitleDoesNotFit() {
        TubeColours.Story episode = TubeColours.Story.of(EPISODE);
        assertTrue(episode.fits(1_037_142));
        assertFalse(episode.fits(15_000));
        assertTrue(episode.fits(0));   // the app does not say how long it is
        assertTrue(TubeColours.Story.of(TRAILER).fits(30_882));
    }

    /** Live, an old video, or a page that has changed: nothing to find in it, and no crash. */
    @Test public void aPageWithoutSuchPictures() {
        for (String spec : new String[]{null, "", "|", "https://x/$L/$N", "https://x/$L/$N|48#27#100#10#10#0#default#s",
                "https://x/$L|80#45#32#10#10", "https://x/$L|80#45#many#10#10#1000#M$M#s", "https://x/$L|80#45#32#0#10#1000#M$M#s"}) {
            TubeColours.Story story = TubeColours.Story.of(spec);
            assertEquals(1, story.count);
            assertEquals(0, story.at(500_000));
            assertFalse(story.fits(500_000));   // so the cover is taken
            assertNull(story.colours(0));
        }
    }

    private static final String CHANNEL = "UCabcdefghijklmnopqrst-_";

    /** The part of a video's page that is read (shortened). The description is somebody's own text. */
    private static String about(String channel, String spec, String kind) {
        return "\"videoId\":\"P3ZLKSosBAI\",\"shortDescription\":\"\\\"category\\\":\\\"Music\\\"\"," + channel
                + (spec == null ? "" : "\"storyboards\":{\"playerStoryboardSpecRenderer\":{\"spec\":\"" + spec.replace("&", "\\u0026") + "\"}},")
                + kind;
    }

    @Test public void onePageSaysItAll() throws IOException {
        String channel = "\"channelId\":\"" + CHANNEL + "\",", part = about(channel, TRAILER, "\"category\":\"Music\",");
        TubeColours.Story song = TubeColours.Story.page(TubeColours.between(
                slow("<html>\"videoDetails\":{" + part + "\"publishDate\":\"2026\"", 100), "\"videoDetails\":{", "\"publishDate\""));
        assertTrue(song.song);
        assertEquals(CHANNEL, song.channel);
        assertEquals(TubeColours.Story.of(TRAILER).address(0), song.address(0));
        assertFalse(TubeColours.Story.page(about(channel, TRAILER, "\"category\":\"Film \\u0026 Animation\",")).song);
    }

    @Test public void whateverIsMissingInThePageStaysEmpty() {
        for (String nothing : new String[]{null, "", "\"channelId\":\"", "\"category\":\"Music", about("", null, "")}) {
            TubeColours.Story story = TubeColours.Story.page(nothing);
            assertFalse(story.song);
            assertEquals("", story.channel);
            assertEquals(1, story.count);
        }
        assertTrue(TubeColours.Story.page(about("", null, "\"category\":\"Music\"")).song);
        assertEquals(32, TubeColours.Story.page(about("", TRAILER, "")).count);
        assertEquals("not a channel", "", TubeColours.Story.page("\"channelId\":\"UC\\tx\"").channel);
    }

    /** The mark at the end has another name one day: what was read until then is still of use, and it is not the whole page. */
    @Test public void aPartWithoutItsEnd() throws IOException {
        InputStream page = slow("[from]it" + String.join("", Collections.nCopies(20_000, "0123456789")), 1000);
        String part = TubeColours.between(page, "[from]", "[to]");
        assertTrue(part.startsWith("it0123"));
        assertTrue(part.length() < 70_000 && page.available() > 100_000);
    }

    @Test public void theSameTitle() {
        assertEquals(TubeColours.key("Werwulf Featurette - Journey Through Hell (2026)"),
                TubeColours.key(" werwulf  Featurette\u00A0-\nJourney through HELL (2026)\u200B"));
        assertEquals(TubeColours.key("\u0DC1\u0DCA\u200D\u0DBB\u0DD3 | Episode 45"), TubeColours.key("\u0DC1\u0DCA\u0DBB\u0DD3 | episode 45"));
        assertNotEquals(TubeColours.key("Jahuta | Episode 255"), TubeColours.key("Jahuta | Episode 256"));
        assertNotEquals(TubeColours.key("Part 1/2"), TubeColours.key("Part 12"));
    }

    /** Videos in the answer to a search, in the three forms that YouTube has used (shortened). */
    private static final String ANSWER = "{\"contents\":["
            + "{\"videoWithContextRenderer\":{\"headline\":{\"runs\":[{\"text\":\"The \\\"Big\\\" One \\u0026 Co | Trailer 2\"}]},"
            + "\"lengthText\":{\"runs\":[{\"text\":\"2:31\"}]},\"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"aaaaaaaaaa1\"}}}},"
            + "{\"compactPlaylistRenderer\":{\"title\":{\"runs\":[{\"text\":\"The \\\"Big\\\" One \\u0026 Co | Trailer\"}]}}},"
            + "{\"compactVideoRenderer\":{\"videoId\":\"aaaaaaaaaa2\",\"title\":{\"runs\":[{\"text\":\"The \\\"Big\\\" One \\u0026 Co | Trailer\"}]},"
            + "\"lengthText\":{\"runs\":[{\"text\":\"1:02:31\"}]}}},"
            + "{\"lockupViewModel\":{\"contentImage\":{\"badge\":{\"text\":\"2:31\"}},\"metadata\":{\"lockupMetadataViewModel\":"
            + "{\"title\":{\"content\":\"The \\\"BIG\\\" One \\u0026 Co  | Trailer\"}}},\"contentId\":\"aaaaaaaaaa3\"}},"
            + "{\"videoWithContextRenderer\":{\"headline\":{\"runs\":[{\"text\":\"The \\\"Big\\\" One \\u0026 Co | Trailer\"}]},"
            + "\"navigationEndpoint\":{\"watchEndpoint\":{\"videoId\":\"aaaaaaaaaa4\"}}}}]}";   // live: no length

    @Test public void theVideoWithTheSameTitleAndLength() {
        Map<String, Long> found = TubeColours.found(ANSWER, "The \"Big\" One & Co | Trailer");
        assertEquals(Arrays.asList("aaaaaaaaaa2", "aaaaaaaaaa3"), new ArrayList<>(found.keySet()));
        assertEquals("aaaaaaaaaa3", TubeColours.choose(found, 151_480));
        assertEquals("aaaaaaaaaa3", TubeColours.choose(found, 154_000));
        assertEquals("aaaaaaaaaa2", TubeColours.choose(found, 3_750_900));
        assertNull(TubeColours.choose(found, 154_001));
        assertNull(TubeColours.choose(found, 0));
        assertEquals("aaaaaaaaaa1", TubeColours.choose(TubeColours.found(ANSWER, "The \"Big\" One & Co | Trailer 2"), 151_000));
    }

    @Test public void neverGuesses() {
        assertTrue(TubeColours.found(ANSWER, "The Big One").isEmpty());
        for (String answer : new String[]{"", "{}", "<html>503</html>", "\"lockupViewModel\":{\"title\":", "\"lockupViewModel\":"}) {
            assertTrue(TubeColours.found(answer, "").isEmpty());
        }
        assertNull(TubeColours.choose(Collections.emptyMap(), 151_000));
    }

    private static String video(String id, String title, String channel, String length) {
        return "{\"videoWithContextRenderer\":{\"headline\":{\"runs\":[{\"text\":\"" + title + "\"}]},\"lengthText\":{\"runs\":[{\"text\":\""
                + length + "\"}]},\"shortBylineText\":{\"runs\":[{\"text\":\"" + channel + "\"}]},\"videoId\":\"" + id + "\"}},";
    }

    /** Seen in December 2026: a title in another language in the search, and a length that is 4 seconds longer there. */
    @Test public void aVideoUnderAnotherTitle() {
        TubeColours.Found found = new TubeColours.Found();
        found.add(video("aaaaaaaaaa1", "Today's top news", "Senkathir \\u0026 Co", "9:19") + video("aaaaaaaaaa2", "Yesterday", "Senkathir \\u0026 Co", "12:00"),
                "\u0B87\u0BA9\u0BCD\u0BB1\u0BC8\u0BAF", "Senkathir & Co");
        assertEquals("aaaaaaaaaa1", found.choose(559_400));
        assertNull(found.choose(720_000));   // the second answer may be any video of theirs
        assertNull(found.choose(0));
        found = new TubeColours.Found();
        found.add(video("aaaaaaaaaa1", "Something", "Somebody else", "9:19"), "Another thing", "Senkathir");
        assertNull(found.choose(559_400));
        found.add(video("aaaaaaaaaa3", "$30 TV", "Linus", "28:44") + video("aaaaaaaaaa4", "$30 TV", "Copy", "28:49"), "$30 TV", "Linus");
        assertEquals("aaaaaaaaaa3", found.choose(1_720_000));
        assertNull(found.choose(30_000));   // an advertisement under its title
    }

    @Test public void onlyACoverStandsStill() {
        TubeColours.Story trailer = TubeColours.Story.of(TRAILER), live = TubeColours.Story.of(null);
        assertFalse(TubeColours.still("x", trailer, 30_882, false));
        assertFalse(TubeColours.still(null, null, 30_882, false));   // being looked for
        assertTrue(TubeColours.still(null, null, 30_882, true));     // YouTube wants no questions now
        assertTrue(TubeColours.still("", null, 30_882, false));      // not found
        assertTrue(TubeColours.still("x", live, 0, false));
    }

    @Test public void beingRefusedSaysNothingAboutAVideo() {
        assertTrue(TubeColours.isRefusal(429) && TubeColours.isRefusal(503));
        assertFalse(TubeColours.isRefusal(404) || TubeColours.isRefusal(200));
    }

    /** A line that delivers only a few bytes at a time. */
    private static InputStream slow(String text, int atOnce) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)) {
            @Override public synchronized int read(byte[] to, int off, int len) {
                return super.read(to, off, Math.min(len, atOnce));
            }
        };
    }

    @Test public void findsThePartWhereverThePageIsCut() throws IOException {
        String mark = "\"part\":{\"spec\":\"", wanted = "https://i/$L|80#45", rest = "\",\"end\":\"\"}";
        String page = "\u0DC1 \"part\",\"part\":{\"spec\":0},\"par" + mark + wanted + rest + mark + "another" + rest;
        for (int atOnce = 1; atOnce <= page.length(); atOnce++) {
            assertEquals("pieces of " + atOnce, wanted, TubeColours.between(slow(page, atOnce), mark, "\""));
            assertNull(TubeColours.between(slow(page.replace(mark, "\"part\":{\"other\":\""), atOnce), mark, "\""));
            assertNull(TubeColours.between(slow(mark + wanted, atOnce), mark, "\""));   // the line broke off
        }
    }

    @Test public void readsNoFurtherThanItHasTo() throws IOException {
        InputStream page = slow("[from]it[to]" + String.join("", Collections.nCopies(1000, "0123456789")), 100);
        assertEquals("it", TubeColours.between(page, "[from]", "[to]"));
        assertEquals(12 + 10_000 - 100, page.available());
    }

    @Test public void leavesOutWhatNobodySees() {
        int[] a = {0x804020, 0x000000, 0xFFFFFF};
        assertFalse(TubeColours.differ(a, a));
        assertFalse(TubeColours.differ(a, new int[]{0x833D23, 0x030303, 0xFCFCFC}));
        assertTrue(TubeColours.differ(a, new int[]{0x804020, 0x000000, 0xFFFFEE}));
        assertTrue(TubeColours.differ(a, new int[]{0x914020, 0x000000, 0xFFFFFF}));
    }

    @Test public void theColoursGlideAndAnotherSceneComesQuickly() {
        TubeColours.Story story = TubeColours.Story.of("https://i.ytimg.com/sb/x/storyboard3_L$L/$N.jpg|48#27#100#10#10#0#default#rs$a"
                + "|80#45#3#10#10#2000#M$M#rs$b");
        assertEquals(3, story.count);
        int[] red = {0xC00000}, almost = {0xB00000}, blue = {0x0000C0};
        story.colours.put(0, new int[][]{red, almost, blue});
        assertArrayEquals(red, story.moment(0, 0));
        assertArrayEquals(new int[]{0xB80000}, story.moment(1_000, 0));
        assertArrayEquals(almost, story.moment(2_400, 0));
        assertArrayEquals(blue, story.moment(3_600, 0));
        assertArrayEquals(blue, story.moment(99_000, 0));
    }

    /** A hundred more pictures are spread over the whole video: the first one is its beginning and the last one its end. */
    @Test public void bothSetsOfPicturesTogether() {
        TubeColours.Story story = TubeColours.Story.of("https://i.ytimg.com/sb/x/storyboard3_L$L/$N.jpg|48#27#3#10#10#0#default#rs$a"
                + "|80#45#2#10#10#10000#M$M#rs$b");
        assertEquals("https://i.ytimg.com/sb/x/storyboard3_L0/default.jpg&sigh=rs$a", story.whole.address(0));
        int[] red = {0xC00000}, blue = {0x0000C0}, green = {0x00C000};
        story.colours.put(0, new int[][]{red, green});
        int[] between = story.moment(4_000, 8_000);   // the others are not here yet
        assertNotEquals(blue[0], between[0]);
        story.whole.colours.put(0, new int[][]{red, blue, green});   // at 0, 4 and 8 seconds
        assertArrayEquals(red, story.moment(0, 8_000));
        assertArrayEquals(blue, story.moment(4_000, 8_000));
        assertArrayEquals(green, story.moment(8_000, 8_000));
        assertArrayEquals(green, story.moment(9_000, 8_000));   // a little longer than the app says
        assertArrayEquals("nobody knows how long it is", between, story.moment(4_000, 0));
        assertNull(TubeColours.Story.of("https://x/$L/$N|80#45#32#10#10#1000#M$M#s").whole);
    }

    /** One picture every ten seconds: no moment without a change, and no jump. */
    @Test public void inALongVideoTheColoursAreAlwaysOnTheirWay() {
        TubeColours.Story story = TubeColours.Story.of("https://i.ytimg.com/sb/x/storyboard3_L$L/$N.jpg|48#27#100#10#10#0#default#rs$a"
                + "|80#45#3#10#10#10000#M$M#rs$b");
        story.colours.put(0, new int[][]{{0xC00000}, {0x0000C0}, {0x00C000}});
        for (int ms = 0; ms < 20_000; ms += 500) {
            int now = story.moment(ms, 0)[0], next = story.moment(ms + 500, 0)[0], light = 0;
            assertNotEquals(now, next);
            for (int bits = 0; bits < 24; bits += 8) {
                assertTrue(ms + "", Math.abs((now >> bits & 255) - (next >> bits & 255)) < 48);
                light += (now >> bits & 255) * (now >> bits & 255);
            }
            assertEquals(ms + "", 0xC0 * 0xC0, light, 400);   // not darker on the way
        }
    }
}
