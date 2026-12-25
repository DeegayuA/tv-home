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

    @Test public void whatCannotBeShownIsLeftOut() {
        assertNull(OwnLists.item(APP, "", "x", PICTURE, LINK, false, ""));
        assertNull(OwnLists.item(APP, "x", "x", PICTURE, "", false, ""));
        assertNull(OwnLists.item(APP, "x", "x", "content://media/1", LINK, false, ""));
    }
}
