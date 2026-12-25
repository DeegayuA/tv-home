package com.gathin.tvhome;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class VideoInfoTest {
    private static final String HEVC = "video/hevc", DOLBY = "video/dolby-vision";
    private static final int UNKNOWN = 0, SDR = 3, PQ = 6, HLG = 7;

    private static void badges(List<String> got, String... expected) {
        assertEquals(Arrays.asList(expected), got);
    }

    @Test public void aTitleHasNoEndingAndNoDots() {
        assertEquals("Big Buck Bunny 2008 2160p", VideoInfo.title("Big.Buck.Bunny.2008.2160p.mkv"));
        assertEquals("Holiday at the sea", VideoInfo.title("Holiday_at_the_sea.m2ts"));
        assertEquals("Dr Strangelove", VideoInfo.title("Dr. Strangelove.MP4"));
        assertEquals("\u0da2\u0dc4\u0dd4\u0da7\u0dcf 12", VideoInfo.title("\u0da2\u0dc4\u0dd4\u0da7\u0dcf 12.ts"));
        assertEquals("No ending", VideoInfo.title("No ending"));
        assertEquals("Episode 3 The long title", VideoInfo.title("Episode 3. The long title.mov"));
        assertEquals(".mkv", VideoInfo.title(".mkv"));   // better than a card without a name
    }

    @Test public void countsDaysByTheCalendar() {
        ZoneId zone = ZoneId.of("Asia/Colombo");
        long evening = ZonedDateTime.of(2026, 12, 25, 23, 30, 0, 0, zone).toInstant().toEpochMilli(), hour = 3_600_000L;
        assertEquals(0, VideoInfo.days(evening, evening + hour / 4, zone));
        assertEquals(1, VideoInfo.days(evening, evening + hour, zone));
        assertEquals(1, VideoInfo.days(evening, evening + 24 * hour, zone));
        assertEquals(7, VideoInfo.days(evening, evening + 7 * 24 * hour, zone));
        assertEquals("late, but not gone yet", 0, VideoInfo.days(evening, evening - 48 * hour, zone));
    }

    @Test public void knowsAFileThatIsStillArriving() {
        assertEquals("Film.mkv", VideoInfo.arriving("Film.mkv.part"));
        assertEquals("Film.mkv", VideoInfo.arriving("Film.part.mkv"));
        assertEquals("A.Film.2008.mkv", VideoInfo.arriving("A.Film.2008.part.mkv"));
        assertNull(VideoInfo.arriving("Film.mkv"));
        assertNull(VideoInfo.arriving("The.Film.part.2.mkv"));
        assertNull(VideoInfo.arriving("Apart.mkv"));
    }

    @Test public void theSizeWithoutTheBlackBarsStillCounts() {
        badges(VideoInfo.badges(HEVC, 3840, 2160, SDR, false, false), "4K");
        badges(VideoInfo.badges(HEVC, 3840, 1600, SDR, false, false), "4K");
        badges(VideoInfo.badges(HEVC, 2880, 2160, SDR, false, false), "4K");
        badges(VideoInfo.badges(HEVC, 2160, 3840, SDR, false, false), "4K");
        badges(VideoInfo.badges(HEVC, 2560, 1440, SDR, false, false), "HD");
        badges(VideoInfo.badges(HEVC, 1920, 800, UNKNOWN, false, false), "HD");
        badges(VideoInfo.badges(HEVC, 1280, 720, UNKNOWN, false, false), "HD");
        badges(VideoInfo.badges(HEVC, 1024, 576, UNKNOWN, false, false));
        badges(VideoInfo.badges(HEVC, 720, 576, UNKNOWN, false, false));
    }

    @Test public void saysOnlyWhatIsTrueAboutTheColours() {
        badges(VideoInfo.badges(HEVC, 3840, 2160, PQ, true, false), "4K", "HDR10");
        badges(VideoInfo.badges(HEVC, 3840, 2160, PQ, false, false), "4K", "HDR10");
        badges(VideoInfo.badges(HEVC, 3840, 2160, PQ, true, true), "4K", "HDR10+");
        badges(VideoInfo.badges(HEVC, 3840, 2160, UNKNOWN, true, false), "4K", "HDR10");
        badges(VideoInfo.badges(HEVC, 3840, 2160, HLG, true, false), "4K", "HLG");
        badges(VideoInfo.badges(DOLBY, 3840, 2160, PQ, true, false), "4K", "Dolby Vision");
        badges(VideoInfo.badges(HEVC, 1920, 1080, SDR, true, true), "HD");
    }

    @Test public void findsTheNotesOfHdr10PlusInAPicture() {
        byte[] picture = new byte[100_000];
        byte[] notes = {(byte) 0xB5, 0, 0x3C, 0, 1, 4, 1};
        assertFalse(VideoInfo.hdr10Plus(picture));
        System.arraycopy(notes, 0, picture, 40, notes.length);
        assertTrue(VideoInfo.hdr10Plus(picture));
        picture[42] = 0x3B;   // another maker
        assertFalse(VideoInfo.hdr10Plus(picture));
        assertFalse(VideoInfo.hdr10Plus(new byte[0]));
        assertTrue(VideoInfo.hdr10Plus(notes));
    }
}
