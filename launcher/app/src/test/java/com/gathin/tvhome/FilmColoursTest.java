package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.TreeMap;

public class FilmColoursTest {
    @Test public void aPlayerSaysTheNameWithOrWithoutItsEnding() {
        assertTrue(FilmColours.named("A.Film.S01E01.1080p", "A.Film.S01E01.1080p.mkv"));
        assertTrue(FilmColours.named("A film.mp4", "A film.mp4"));
        assertFalse(FilmColours.named("A film", "A film 2.mp4"));
        assertFalse(FilmColours.named("", ".mp4"));
    }

    @Test public void vlcTidiesTheNameUp() {
        assertTrue(FilmColours.tidied("A Long Film S01E01 HEV", "A.Long.Film.S01E01.1080p.HEV.mkv"));
        assertFalse("another part", FilmColours.tidied("A Long Film S01E02 HEV", "A.Long.Film.S01E01.1080p.HEV.mkv"));
        assertFalse("another order", FilmColours.tidied("Film Long", "A.Long.Film.mkv"));
        assertFalse(FilmColours.tidied("", "A.Long.Film.mkv"));
    }

    @Test public void coloursGlideInASceneAndJumpWithACut() {
        TreeMap<Long, int[]> scenes = new TreeMap<>();
        assertNull("nothing is known yet", FilmColours.at(scenes, 5_000));
        scenes.put(1_000L, new int[]{0x808080});
        scenes.put(3_000L, new int[]{0xA0A0A0});
        scenes.put(9_000L, new int[]{0x0000FF});
        assertNull("before the first one", FilmColours.at(scenes, 500));
        assertArrayEquals(new int[]{0x808080}, FilmColours.at(scenes, 1_000));
        assertArrayEquals("half way", new int[]{0x909090}, FilmColours.at(scenes, 2_000));
        assertArrayEquals("a cut comes with the next picture", new int[]{0xA0A0A0}, FilmColours.at(scenes, 8_999));
        assertArrayEquals(new int[]{0x0000FF}, FilmColours.at(scenes, 9_000));
        assertArrayEquals("the last one stays", new int[]{0x0000FF}, FilmColours.at(scenes, 60_000));
    }
}
