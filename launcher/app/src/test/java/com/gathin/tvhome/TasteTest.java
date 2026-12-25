package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.time.LocalDateTime;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TasteTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private static final LocalDateTime EVENING = LocalDateTime.of(2026, 12, 25, 20, 0);

    private static Shelf.Item episode(String id, String series, int number, String channel) {
        return new Shelf.Item(id, "2026-12-25", channel, series + " | Episode " + number + " | 2026-12-25");
    }

    private final Shelf.Item a1 = episode("a1", "Red River", 10, "One"), a2 = episode("a2", "Red River", 11, "One");
    private final Shelf.Item b = episode("b", "Blue Hill", 4, "Two"), c = episode("c", "Green Town", 7, "One");

    private Taste taste() throws Exception {
        return new Taste(new File(folder.getRoot(), "taste"));
    }

    @Test public void knowsNothingAndKeepsTheOrder() throws Exception {
        List<Shelf.Item> newestFirst = Arrays.asList(b, c, a1);
        assertEquals(newestFirst, taste().order(newestFirst, Collections.emptySet(), EVENING));
        assertFalse(taste().liked(a1, EVENING));
    }

    @Test public void theNextEpisodeOfWhatWasWatchedStandsFirstAndTheWatchedOneLast() throws Exception {
        taste().learn(a1, EVENING, true);
        Taste later = taste();   // read back from the file, as after a restart
        LocalDateTime tomorrow = EVENING.plusDays(1);
        assertEquals(Arrays.asList(a2, c, b, a1), later.order(Arrays.asList(a1, b, c, a2), Collections.emptySet(), tomorrow));
        assertEquals("a list made for this TV gives way only to what is really liked", Arrays.asList(a2, b, c, a1),
                later.order(Arrays.asList(a1, b, c, a2), Collections.singleton(b), tomorrow));
        assertTrue(later.liked(a2, tomorrow));
        assertFalse("the same channel alone is not enough", later.liked(c, tomorrow));
        assertFalse("watched already", later.liked(a1, tomorrow));
    }

    @Test public void passingOverCountsLessThanWatching() throws Exception {
        Taste taste = taste();
        taste.learn(a1, EVENING, true);
        for (int i = 0; i < 3; i++) taste.learn(a2, EVENING, false);
        assertTrue(taste.like(a2, EVENING) > taste.like(b, EVENING));
        for (int i = 0; i < 60; i++) taste.learn(b, EVENING, false);
        assertTrue(taste.like(b, EVENING) < taste.like(episode("d", "Unknown", 1, "Three"), EVENING));
    }

    @Test public void habitsFadeAndDependOnTheTimeOfTheDay() throws Exception {
        Taste taste = taste();
        taste.learn(a1, EVENING, true);
        double now = taste.like(a2, EVENING);
        assertTrue(taste.like(a2, EVENING.withHour(9)) < now);
        assertTrue(taste.like(a2, EVENING.plusDays(120)) < now);
        assertTrue(taste.like(a2, EVENING.plusDays(120)) > taste.like(b, EVENING.plusDays(120)));
    }

    @Test public void staysSmall() throws Exception {
        Taste taste = taste();
        for (int i = 0; i < 1500; i++) taste.learn(episode("v" + i, "Series" + i, 1, "Channel" + i % 7), EVENING, i % 3 == 0);
        assertTrue(new File(folder.getRoot(), "taste").length() < 200_000);
        assertTrue("the channels seen all the time are still known", taste.like(episode("x", "New", 1, "Channel3"), EVENING)
                > taste.like(episode("y", "New", 1, "Nobody"), EVENING));
    }

    @Test public void theChannelsThatAreWatchedMostStandFirst() throws Exception {
        Taste taste = taste();
        for (String channel : new String[]{"UCone", "UCtwo", "UCtwo", "UCthree"}) taste.watched(channel, EVENING);
        assertEquals("UCtwo", taste.channels(3, EVENING).get(0));
        assertEquals(3, taste.channels(9, EVENING).size());
        assertEquals(1, taste().channels(1, EVENING).size());
        taste.watched("UCone", EVENING.plusDays(200));
        assertEquals("habits change", "UCone", taste.channels(3, EVENING.plusDays(200)).get(0));
        taste.learn(new Shelf.Item("", "", "One", "A video without an id"), EVENING, true);
        assertFalse(taste.order(Arrays.asList(a1, b), Collections.emptySet(), EVENING).isEmpty());
    }
}
