package com.gathin.tvhome;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What is watched most on Netflix in one country: the ten films and the ten series that Netflix names on its public
 * page every week. The Netflix app tells other programs nothing, so this list is what its tile suggests.
 */
final class TopTen {
    /** Followed by "/sri-lanka" for one country, and by "/tv" for the series. */
    static final String PAGE = "https://www.netflix.com/tudum/top10";
    static final String TITLE_PAGE = "https://www.netflix.com/title/";

    private static final String DATA = "models.graphql = JSON.parse('", ENTRY = "\"PulseTop10ItemEntity:[^\"]+\":\\{";
    private static final Pattern RANK = Pattern.compile("\"weeklyRank\":(\\d+)"),
            FILM = Pattern.compile("\"category\":\"[A-Z_]*(MOVIE|FILM)"),
            HOURS = Pattern.compile("\"weeklyHoursViewed\":\\d"),
            ID = Pattern.compile("\"videoId\":(\\d+)\\},\"artwork\""),
            SHOW_ID = Pattern.compile("\"__typename\":\"Show\",[^{}]*?\"videoId\":(\\d+)"),
            TITLE = Pattern.compile("\"top10Video\":\\{\"__typename\":\"\\w+\",\"title\":" + Shelf.STRING),
            SHOW = Pattern.compile("\"parentShow\":\\{\"__typename\":\"\\w+\",\"title\":" + Shelf.STRING),
            AGE = Pattern.compile("\"maturityRating\":" + Shelf.STRING),
            ABOUT = Pattern.compile("\"shortSynopsis\":" + Shelf.STRING),
            PICTURE = Pattern.compile("\"storyArt\":.{0,900}?\"url\":\"(https://[^\"\\\\]+)\"");

    /** The end of the page's address for a country: "sri-lanka". */
    static String place(String country) {
        return country.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", "-").replaceAll("^-|-$", "");
    }

    /** Netflix answers with this list when it has none for the country. Only the world's list counts hours. */
    static boolean isWorld(String page) {
        return HOURS.matcher(page).find();
    }

    /**
     * The titles in one page, the first of the list first.
     *
     * @param film   the line under a film's name, with %d for its place in the list
     * @param series the same for a series
     */
    static List<Shelf.Item> parse(String page, String film, String series) throws IOException {
        int from = page.indexOf(DATA) + DATA.length(), to = from;
        if (from < DATA.length()) throw new IOException("Netflix's page has no list");
        while (to < page.length() && page.charAt(to) != '\'') to += page.charAt(to) == '\\' ? 2 : 1;
        if (to >= page.length()) throw new IOException("Netflix's page ends in the middle of the list");
        String[] entries = Shelf.plain(page.substring(from, to)).split(ENTRY);
        LinkedHashSet<Shelf.Item> out = new LinkedHashSet<>();   // the page names every title twice, and a series once per season
        for (int i = 1; i < entries.length; i++) {
            String e = entries[i], id = first(SHOW_ID, e), title = first(SHOW, e), rank = first(RANK, e), picture = first(PICTURE, e);
            if (id.isEmpty()) id = first(ID, e);
            if (title.isEmpty()) title = first(TITLE, e);
            if (id.isEmpty() || title.isEmpty() || rank.isEmpty() || picture.isEmpty()) continue;
            boolean isFilm = FILM.matcher(e).find();
            String age = Shelf.plain(first(AGE, e));   // "16+": from what age, as Netflix says it for this country
            out.add(new Shelf.Item("nf" + id, "", isFilm ? "Netflix films" : "Netflix series", Shelf.plain(title), TITLE_PAGE + id, picture,
                    (age.isEmpty() ? "" : age + "  \u00B7  ") + String.format(Locale.ROOT, isFilm ? film : series, Integer.parseInt(rank)), Shelf.plain(first(ABOUT, e))));
        }
        if (out.isEmpty()) throw new IOException("No titles in Netflix's list");
        return new ArrayList<>(out);
    }

    private static String first(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1) : "";
    }
}
