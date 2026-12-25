package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.util.List;

public class TopTenTest {
    private static final String FILM = "No. %d of the films", SERIES = "No. %d of the series";

    /** One title as the page describes it (shortened). show: the number and name of the series it is a season of. */
    private static String entry(String kind, int place, String hours, int id, String title, int show, String showName) {
        return "\"PulseTop10ItemEntity:top10-x-" + id + "\":{\"top10\":{\"category\":\"" + kind + "\",\"weeklyRank\":" + place
                + ",\"weeklyHoursViewed\":" + hours + ",\"videoId\":" + id + "},\"artwork\":{\"logoArt\":{\"url\":\"https://a.example/logo.png\"},"
                + "\"storyArt\":{\"urlsSized({\\\\\"sizes\\\\\":{\\\\\"width\\\\\":1200}})\":[{\"url\":\"https://a.example/" + id + ".jpg?r=1\"}]}},"
                + "\"top10Video\":{\"__typename\":\"Top10PulseVideo\",\"title\":\"" + title + "\",\"shortSynopsis\":\"About \\\\u0027" + id + "\\\\u0027.\","
                + (show == 0 ? "" : "\"maturityRating\":\"16+\",") + "\"parentShow\":" + (show == 0 ? "null" : "{\"__typename\":\"Show\",\"title\":\"" + showName + "\"}") + "}"
                + (show == 0 ? "" : ",\"parent\":{\"__typename\":\"Show\",\"unifiedEntityId\":\"Video:" + show + "\",\"videoId\":" + show + "}") + "},";
    }

    private static String page(String... entries) {
        return "<html><script>models.graphql = JSON.parse('{" + String.join("", entries).replace("'", "\\x27") + "}');</script></html>";
    }

    @Test public void theFilmsAndSeriesOfOneCountry() throws IOException {
        String page = page(entry("MOVIES", 1, "null", 11, "Red River", 0, ""), entry("MOVIES", 1, "null", 11, "Red River", 0, ""),
                entry("TV", 2, "null", 21, "Season 2", 20, "Blue Hill"));
        List<Shelf.Item> got = TopTen.parse(page, FILM, SERIES);
        assertEquals("each title once", 2, got.size());
        assertEquals("nf11", got.get(0).id);
        assertEquals("Red River", got.get(0).name);
        assertEquals("No. 1 of the films", got.get(0).note);
        assertEquals("https://a.example/11.jpg?r=1", got.get(0).picture);
        assertTrue(got.get(0).link.endsWith("/title/11"));
        assertEquals("a season is opened as its series", "nf20", got.get(1).id);
        assertEquals("Blue Hill", got.get(1).name);
        assertEquals("with the age it is for", "16+  \u00B7  No. 2 of the series", got.get(1).note);
        assertFalse(TopTen.isWorld(page));
        assertTrue("only the list of the world counts hours", TopTen.isWorld(page(entry("ENGLISH_MOVIES", 1, "41800000", 12, "A", 0, ""))));
    }

    @Test public void aPageWithoutAListIsAnError() {
        for (String page : new String[]{"", "<html>503</html>", "models.graphql = JSON.parse('{\"cut off", page()}) {
            try {
                TopTen.parse(page, FILM, SERIES);
                fail(page);
            } catch (IOException expected) {   // the old list stays
            }
        }
    }

    @Test public void theCountryInTheAddress() {
        assertEquals("sri-lanka", TopTen.place("Sri Lanka"));
        assertEquals("trinidad-and-tobago", TopTen.place("Trinidad and Tobago"));
        assertEquals("", TopTen.place(""));
    }
}
