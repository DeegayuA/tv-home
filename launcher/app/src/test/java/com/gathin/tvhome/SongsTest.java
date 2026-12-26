package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SongsTest {
    @Test public void theNewestIsFirstAndEachIsThereOnce() {
        String lines = Songs.with(Songs.with(Songs.with("", "a", "A", 200), "b", "B", 200), "c", "C", 200);
        assertEquals("c|C\nb|B\na|A", lines);
        assertEquals("played again: to the front, with its title of now", "a|A now\nc|C\nb|B", Songs.with(lines, "a", "A now", 200));
        assertEquals("ab is not a", "a|A\nab|AB", Songs.with("ab|AB", "a", "A", 200));
    }

    @Test public void theOldestFallOut() {
        assertEquals("c|C\na|A", Songs.with("a|A\nb|B", "c", "C", 2));
        assertEquals("one that is there takes no place", "b|B\na|A", Songs.with("a|A\nb|B", "b", "B", 2));
    }

    @Test public void aTitleIsOneLineWhateverIsInIt() {
        String lines = Songs.with("b|B", "a-_1", " One | two\nthree\r\n", 200);
        assertEquals("a-_1|One | two three\nb|B", lines);
        assertArrayEquals("as LofiVideo reads it", new String[]{"a-_1", "One | two three"}, lines.split("\n")[0].split("\\|", 2));
    }

    @Test public void whatIsNoIdIsNotKept() {
        assertEquals("b|B", Songs.with("b|B", "a|x", "A", 200));
        assertEquals("b|B", Songs.with("b|B", "a\nx", "A", 200));
        assertEquals("b|B", Songs.with("b|B", "", "A", 200));
    }

    @Test public void oneIsTakenOut() {
        assertEquals("b|B", Songs.with("a|A\nb|B", "a", null, 200));
        assertEquals("a|A\nb|B", Songs.with("a|A\nb|B", "c", null, 200));
        assertEquals("", Songs.with("a|A", "a", null, 200));
    }
}
