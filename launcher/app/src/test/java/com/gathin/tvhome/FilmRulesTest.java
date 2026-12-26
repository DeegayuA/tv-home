package com.gathin.tvhome;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class FilmRulesTest {
    private static final long HOUR = 3_600_000L, DAY = 24 * HOUR, NOW = 1_767_000_000_000L;
    private static final String HOME = "home", PLAYER = "player", A = "A film.mkv", B = "B.mkv";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private FilmRules rules;

    @Before public void start() {
        rules = read();
    }

    private FilmRules read() {
        return new FilmRules(new File(folder.getRoot(), "films"));
    }

    /** Two hours of film; the player was in front for so many hours. */
    private void watch(long at, double hours) {
        rules.opened(A, 2 * HOUR, at);
        rules.front(PLAYER, HOME, at + 1000);
        rules.front(HOME, HOME, at + (long) (hours * HOUR));
    }

    @Test public void staysUntilSomebodySaysOtherwise() {
        rules.arrived(A, NOW);
        watch(NOW, 2);
        assertEquals(FilmRules.KEEP, rules.rule(A));
        assertEquals(0, rules.goes(A));
        assertTrue(rules.due(NOW + 1000 * DAY).isEmpty());
        assertEquals(FilmRules.KEEP, rules.rule("never heard of"));
    }

    @Test public void goesAfterSomeDays() {
        rules.set(A, "7", NOW);
        assertEquals(NOW + 7 * DAY, rules.goes(A));
        assertTrue(rules.due(NOW + 7 * DAY - 1).isEmpty());
        assertEquals(Collections.singletonList(A), read().due(NOW + 7 * DAY));   // also after a restart
        rules.set(A, FilmRules.KEEP, NOW + 6 * DAY);
        assertTrue(rules.due(NOW + 7 * DAY).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> rules.set(A, "0", NOW));
    }

    @Test public void goesOneDayAfterItWasWatched() {
        rules.set(A, FilmRules.WATCHED, NOW);
        watch(NOW, 1);
        assertEquals("half of it", 0, rules.goes(A));
        rules = read();
        watch(NOW + DAY, 0.8);   // the other half, without the names at the end
        long end = NOW + DAY + (long) (0.8 * HOUR);
        assertEquals(end + DAY, rules.goes(A));
        assertTrue(rules.due(end + DAY - 1).isEmpty());
        assertEquals(Collections.singletonList(A), rules.due(end + DAY));

        rules.opened(A, 2 * HOUR, end + DAY);   // somebody watches it again: not now
        rules.front(PLAYER, HOME, end + DAY + 1);
        assertTrue(rules.due(end + 2 * DAY).isEmpty());
        rules.front(HOME, HOME, end + DAY + HOUR);
        assertEquals(end + 2 * DAY + HOUR, rules.goes(A));
    }

    @Test public void saidAfterWatchingItHasOneDayLeft() {
        watch(NOW, 2);
        rules.set(A, FilmRules.WATCHED, NOW + 5 * DAY);
        assertEquals(NOW + 6 * DAY, rules.goes(A));
    }

    @Test public void countsOnlyWhileThePlayerIsInFront() {
        rules.set(A, FilmRules.WATCHED, NOW);
        rules.opened(A, 2 * HOUR, NOW);
        rules.front(HOME, HOME, NOW + 1);           // a panel of Home closes while the player starts
        rules.front(PLAYER, HOME, NOW + 1000);
        rules.front("news", HOME, NOW + HOUR);      // straight to another app, for a long time
        rules.front("other", HOME, NOW + 6 * HOUR);
        assertEquals(0, rules.goes(A));
        rules.front(PLAYER, HOME, NOW + 7 * HOUR);
        rules.front("", HOME, NOW + 8 * HOUR);      // the TV is switched off
        assertEquals(NOW + 8 * HOUR + DAY, rules.goes(A));
    }

    /** Else the hours of the next app would count, and the film would go although nobody has seen its end. */
    @Test public void ourOwnPlayerSaysHowMuchItHasShown() {
        rules.set(A, FilmRules.WATCHED, NOW);
        rules.opened(A, 2 * HOUR, NOW);
        rules.front(HOME, HOME, NOW + 1000);        // it is a page of this app
        rules.watched(A, 0.5, NOW + HOUR);
        rules.front("news", HOME, NOW + HOUR + 1);
        rules.front(HOME, HOME, NOW + 3 * HOUR);
        assertEquals("half of it", 0, rules.goes(A));
        rules.opened(A, 2 * HOUR, NOW + DAY);
        rules.watched(A, 0.4, NOW + DAY + HOUR);
        assertEquals(NOW + 2 * DAY + HOUR, rules.goes(A));
        rules.opened(A, 2 * HOUR, NOW + DAY + 2 * HOUR);
        rules.watched(A, 0, NOW + DAY + 2 * HOUR);  // it could not play it this time
        assertEquals("also after a restart", NOW + 2 * DAY + 2 * HOUR, read().goes(A));
    }

    @Test public void doubtMeansItStays() {
        rules.set(A, FilmRules.WATCHED, NOW);
        rules.opened(A, 0, NOW);                    // the length is not known
        rules.front(HOME, HOME, NOW + 3 * HOUR);
        rules.opened(A, 2 * HOUR, NOW);
        rules.front(HOME, HOME, NOW + 9 * HOUR);    // too long to be true
        rules.opened(A, 2 * HOUR, NOW);
        rules.front(HOME, HOME, NOW - DAY);         // the clock was set
        assertEquals(0, rules.goes(A));
    }

    @Test public void newFilmsGetTheirRuleAndOldOnesTakeItWithThem() {
        rules.set(FilmRules.NEW, "30", NOW);
        assertTrue(rules.due(NOW + 100 * DAY).isEmpty());
        rules.arrived(A, NOW);
        assertEquals("30", rules.rule(A));
        rules.renamed(A, B);
        assertEquals(FilmRules.KEEP, rules.rule(A));
        assertEquals(NOW + 30 * DAY, read().goes(B));
        rules.gone(B);
        assertEquals(0, read().goes(B));
        rules.set(A, FilmRules.SAVER, NOW);
        assertEquals(Collections.singletonList(A), read().with(FilmRules.SAVER));
        assertEquals(0, rules.goes(A));
    }

    @Test public void aFilmAndItsSubtitles() {
        String[] names = {"Film.mkv", "Film.srt", "Film.en.SRT", "Film.2.mkv", "Films.srt", "Film 2.srt"};
        assertEquals(Arrays.asList("Film.mkv", "Film.srt", "Film.en.SRT"), FilmRules.with("Film.mkv", names));
        assertEquals(Collections.emptyList(), FilmRules.with("Film.mkv", null));
        assertEquals("subtitles alone", Collections.singletonList("Film.srt"), FilmRules.with("Film.srt", names));
        // "Film.2.srt" is for the second film, and what two films share stays with the other one.
        String[] more = {"Film.mkv", "Film.2.mkv", "Film.2.srt", "Both.mkv", "Both.mp4", "Both.srt"};
        assertEquals(Collections.singletonList("Film.mkv"), FilmRules.with("Film.mkv", more));
        assertEquals(Arrays.asList("Film.2.mkv", "Film.2.srt"), FilmRules.with("Film.2.mkv", more));
        assertEquals(Collections.singletonList("Both.mkv"), FilmRules.with("Both.mkv", more));
    }

    @Test public void subtitlesHaveNoRuleAndAnOldRuleIsNotInherited() {
        rules.set(FilmRules.NEW, "7", NOW);
        rules.arrived("A film.srt", NOW);
        assertEquals(0, rules.goes("A film.srt"));
        rules.set(B, "30", NOW);       // deleted by another app
        rules.renamed(A, B);           // which has no rule
        assertEquals(FilmRules.KEEP, rules.rule(B));
    }

    @Test public void anotherFilmInTheSamePlayerDoesNotCount() {
        rules.set(A, FilmRules.WATCHED, NOW);
        rules.opened(A, 2 * HOUR, NOW);
        rules.front(PLAYER, HOME, NOW + 1000);
        rules.front(HOME, HOME, NOW + HOUR / 10);
        rules.front(PLAYER, HOME, NOW + HOUR);      // from the tile of the player: some other film
        rules.front(HOME, HOME, NOW + 3 * HOUR);
        assertEquals(0, rules.goes(A));
    }

    @Test public void aSecondLookIsRememberedAtOnce() {
        rules.set(A, FilmRules.WATCHED, NOW);
        watch(NOW, 2);
        rules.opened(A, 2 * HOUR, NOW + DAY / 2);
        assertEquals("after a power cut", 0, read().goes(A));
    }

    @Test public void aWrongClockTakesNoDaysAway() {
        rules.set(A, "7", NOW - 1000 * DAY);
        rules.set(B, "7", NOW);
        rules.clockWasWrong(NOW - DAY, NOW - 1000 * DAY);   // still wrong: wait
        assertEquals(NOW - 993 * DAY, rules.goes(A));
        rules.clockWasWrong(NOW - DAY, NOW + DAY);
        assertEquals(NOW + 8 * DAY, read().goes(A));
        assertEquals(NOW + 7 * DAY, rules.goes(B));
    }
}
