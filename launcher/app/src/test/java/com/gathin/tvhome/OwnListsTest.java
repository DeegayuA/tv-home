package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class OwnListsTest {
    private static final String APP = "com.example.films", PICTURE = "https://a.example/p.jpg", LINK = "intent:#Intent;end";

    @Test public void aFilmKeepsItsLinkAndItsPicture() {
        Shelf.Item film = OwnLists.item(APP, "Red River", "A film", PICTURE, LINK, false, "");
        assertEquals("Red River", film.name);
        assertEquals("A film", film.note);
        assertEquals(LINK, film.link);
        assertEquals(PICTURE, film.picture);
        assertEquals("the same film, the same file", film.id, OwnLists.item(APP, "Red River", "", PICTURE, LINK, false, "").id);
        assertNotEquals(film.id, OwnLists.item("com.example.other", "Red River", "", PICTURE, LINK, false, "").id);
        assertEquals("begun and not finished", "Go on", OwnLists.item(APP, "Red River", "A film", PICTURE, LINK, false, "Go on").note);
    }

    @Test public void aVideoOfYouTubeIsKnownByItsPicture() {
        String still = "https://i.ytimg.com/vi/5D3dPrhEoxs/hq720.jpg?x=1";
        Shelf.Item video = OwnLists.item(APP, "Meesha | Episode 114 | ITN", "1 day ago", still, LINK, false, "");
        assertEquals("5D3dPrhEoxs", video.id);
        assertEquals("", video.link);
        assertEquals("Meesha", video.name);
        assertEquals("1 day ago", video.note);
        assertEquals("a list of videos is no video", LINK, OwnLists.item(APP, "Mix", "", still, LINK, true, "").link);
    }

    @Test public void onlyWhatWasBegunSaysSo() {
        long now = 1_800_000_000_000L, day = 86_400_000L;
        int begun = 0, next = 1, saved = 3;   // Android's numbers for why an entry is there
        assertEquals("Go on", OwnLists.note(600, 1000, begun, now, now, "Go on"));
        assertEquals("an app that says nothing more", "Go on", OwnLists.note(0, 0, begun, 0, now, "Go on"));
        assertEquals("a next episode that somebody has begun", "Go on", OwnLists.note(600, 1000, next, now, now, "Go on"));
        assertEquals("", OwnLists.note(0, 1000, next, now, now, "Go on"));
        assertEquals("", OwnLists.note(0, 0, saved, now, now, "Go on"));
        assertEquals("the end is still to come", "Go on", OwnLists.note(950, 1000, begun, now, now, "Go on"));
        assertNull("as good as finished", OwnLists.note(951, 1000, begun, now, now, "Go on"));
        assertEquals("Go on", OwnLists.note(600, 1000, begun, now - 90 * day, now, "Go on"));
        assertNull("forgotten", OwnLists.note(600, 1000, begun, now - 91 * day, now, "Go on"));
    }

    @Test public void whatCannotBeShownIsLeftOut() {
        assertNull(OwnLists.item(APP, "", "x", PICTURE, LINK, false, ""));
        assertNull(OwnLists.item(APP, "x", "x", PICTURE, "", false, ""));
        assertNull(OwnLists.item(APP, "x", "x", "content://media/1", LINK, false, ""));
    }
}
