package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class FilmActivityTest {
    private static final long SECOND = 1_000L, MINUTE = 60 * SECOND, HOUR = 60 * MINUTE;

    @Test public void aFilmGoesOnALittleEarlier() {
        assertEquals("it had hardly begun", 0, FilmActivity.goOn(MINUTE - 1, 2 * HOUR));
        assertEquals(55 * SECOND, FilmActivity.goOn(MINUTE, 2 * HOUR));
        assertEquals(114 * MINUTE - 5 * SECOND, FilmActivity.goOn(114 * MINUTE, 2 * HOUR));
        assertEquals("only the names were left", 0, FilmActivity.goOn(114 * MINUTE + 1, 2 * HOUR));
        assertEquals("nobody knows how long it is", HOUR - 5 * SECOND, FilmActivity.goOn(HOUR, 0));
    }

    @Test public void aKeyThatIsHeldGoesFarther() {
        assertEquals(10 * SECOND, FilmActivity.far(0));
        assertEquals(10 * SECOND, FilmActivity.far(5));
        assertEquals(30 * SECOND, FilmActivity.far(10));
        assertEquals(30 * SECOND, FilmActivity.far(45));
        assertEquals(60 * SECOND, FilmActivity.far(50));
    }

    @Test public void subtitlesAreAsLastTime() {
        List<String> all = Arrays.asList("en", "de", "fr");   // the third one is a file beside the film
        assertEquals("nobody has ever chosen", 2, FilmActivity.subtitles(null, all, 2));
        assertEquals("and there is no file", -1, FilmActivity.subtitles(null, all, 3));
        assertEquals("off", -1, FilmActivity.subtitles("", all, 2));
        assertEquals(1, FilmActivity.subtitles("de", all, 2));
        assertEquals("not in this film", -1, FilmActivity.subtitles("it", all, 2));
        assertEquals(-1, FilmActivity.subtitles(null, Collections.emptyList(), 0));
    }

    @Test public void theNameOfAFileSaysItsLanguage() {
        assertEquals("en", FilmActivity.language("Film.mkv", "Film.en.srt"));
        assertEquals("deu", FilmActivity.language("A.Film.2008.mkv", "A.Film.2008.deu.srt"));
        assertEquals("pt-br", FilmActivity.language("Film.mkv", "Film.forced.pt-BR.SRT"));
        assertNull(FilmActivity.language("Film.mkv", "Film.srt"));
        assertNull(FilmActivity.language("Film.mkv", "Film.subtitles.srt"));
        assertNull("part of the film's name", FilmActivity.language("Film.en.mkv", "Film.en.srt"));
    }

    @Test public void aFilmThatStandsStillHasAWrongClock() {
        assertFalse(FilmActivity.wrongClock(7_700, 8_000));
        assertFalse(FilmActivity.wrongClock(8_300, 8_000));
        assertTrue("four times too slow", FilmActivity.wrongClock(2_000, 8_000));
        assertTrue("four times too fast", FilmActivity.wrongClock(32_000, 8_000));
        assertTrue(FilmActivity.wrongClock(0, 8_000));
    }
}
