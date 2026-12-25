package com.gathin.tvhome;

import android.content.Context;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneOffset;
import java.time.chrono.HijrahDate;
import java.time.temporal.ChronoField;
import java.util.Arrays;

/**
 * The festival looks of Home: a garland along the top of the screen, or lamps and elephants on the edge of the dock. They
 * come and go by themselves with the festivals of the country that the TV stands in. The drawings and the days are those
 * of the author's own website.
 */
final class Seasons {
    /** In the settings. Missing or AUTO: by date. OFF, or one of KEYS: that look on every day. */
    static final String KEY = "season", AUTO = "auto", OFF = "off";
    static final String[] KEYS = {AUTO, OFF, "christmas", "new-year", "pongal", "independence", "sivarathri", "avurudu",
            "vesak", "poson", "eid", "esala", "deepavali"};
    static final int[] NAMES = {R.string.season_auto, R.string.off, R.string.season_christmas, R.string.season_new_year,
            R.string.season_pongal, R.string.season_independence, R.string.season_sivarathri, R.string.season_avurudu,
            R.string.season_vesak, R.string.season_poson, R.string.season_eid, R.string.season_esala,
            R.string.season_deepavali};
    private static final int[] PICTURES = {0, 0, R.drawable.season_christmas, R.drawable.season_new_year,
            R.drawable.season_pongal, R.drawable.season_independence, R.drawable.season_sivarathri,
            R.drawable.season_avurudu, R.drawable.season_vesak, R.drawable.season_poson, R.drawable.season_eid,
            R.drawable.season_esala, R.drawable.season_deepavali};

    private Seasons() {
    }

    /** Today's look, or "". */
    static String now(Context context) {
        String chosen = context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getString(KEY, AUTO);
        return chosen.equals(OFF) ? "" : chosen.equals(AUTO) ? on(LocalDate.now(), Shelf.country()) : chosen;
    }

    /** The drawing of a look, or 0. */
    static int picture(String look) {
        int at = Arrays.asList(KEYS).indexOf(look);
        return at < 0 ? 0 : PICTURES[at];
    }

    /** These stand on the edge of the dock; the others hang from the top of the screen. */
    static boolean stands(String look) {
        return look.matches("pongal|esala|deepavali");
    }

    // ---- plain functions (SeasonsTest) ------------------------------------------------------------

    private static final String LANKA = "LK", HINDU = "LK IN NP MU", EID = "LK IN AE BD DZ EG ID JO KW MA MY NG OM PK QA SA TN TR",
            NO_CHRISTMAS = "AE DZ KW MA OM QA SA TN TR";

    /** The look of a day in a country ("LK"), or "". Of two festivals on one day the shorter one is shown. */
    static String on(LocalDate day, String country) {
        MonthDay now = MonthDay.from(day);
        boolean lanka = LANKA.equals(country), christmas = !NO_CHRISTMAS.contains(country);
        // The main days
        if (between(now, 12, 31, 12, 31) || between(now, 1, 1, 1, 1)) return "new-year";
        if (christmas && between(now, 12, 25, 12, 25)) return "christmas";
        if (lanka && between(now, 2, 4, 2, 4)) return "independence";
        if (lanka && between(now, 4, 13, 4, 14)) return "avurudu";
        // Those that follow the moon
        if (HINDU.contains(country)) {
            if (between(now, 1, 13, 1, 16)) return "pongal";
            int k = moons(day);
            for (int i = k - 1; i <= k + 1; i++) {
                LocalDate sivarathri = moon(i, 44), deepavali = moon(i, 23);
                if (between(MonthDay.from(sivarathri), 2, 11, 3, 11) && near(day, sivarathri, 0, 1)) return "sivarathri";
                if (between(MonthDay.from(deepavali), 10, 17, 11, 14) && near(day, deepavali, 2, 0)) return "deepavali";
            }
        }
        if (EID.contains(country)) {
            for (int i = -1; i <= 1; i++) {
                // In South Asia the day comes one day after the first day in the calendar of Saudi Arabia
                HijrahDate date = HijrahDate.from(day.plusDays(i));
                int month = date.get(ChronoField.MONTH_OF_YEAR), of = date.get(ChronoField.DAY_OF_MONTH);
                int later = "LK IN BD PK".contains(country) ? 1 : 0;
                if (month == 10 && of == 1 + later || month == 12 && of == 10 + later) return "eid";
            }
        }
        if (lanka) {
            int k = moons(day);
            for (int i = k - 1; i <= k + 1; i++) {
                LocalDate full = moon(i + 0.5, 14.8), next = moon(i + 1.5, 14.8);
                if (full.getMonth() == next.getMonth()) continue;   // of two full moons in a month the second one counts
                if (full.getMonthValue() == 5 && near(day, full, 3, 3)) return "vesak";
                if (full.getMonthValue() == 6 && near(day, full, 3, 3)) return "poson";
                if (full.getMonthValue() == 8 && near(day, full, 9, 1)) return "esala";
            }
            if (between(now, 2, 1, 2, 3)) return "independence";
            if (between(now, 4, 8, 4, 21)) return "avurudu";
        }
        if (between(now, 1, 2, 1, 3)) return "new-year";
        return christmas && between(now, 12, 1, 12, 30) ? "christmas" : "";
    }

    private static boolean between(MonthDay now, int month, int day, int lastMonth, int lastDay) {
        return !now.isBefore(MonthDay.of(month, day)) && !now.isAfter(MonthDay.of(lastMonth, lastDay));
    }

    private static boolean near(LocalDate day, LocalDate festival, int before, int after) {
        return !day.isBefore(festival.minusDays(before)) && !day.isAfter(festival.plusDays(after));
    }

    /** How many new moons there were since January 2000. */
    private static int moons(LocalDate day) {
        return (int) Math.round((day.toEpochDay() - 10962) / 29.530588861);
    }

    /**
     * The day in Sri Lanka some hours before a new moon (k is whole) or a full moon (k ends in .5). The largest terms of
     * Jean Meeus, Astronomical Algorithms, chapter 49. The hours are fitted to the official days of 2021 to 2027; in other
     * years a full moon day can be off by one.
     */
    static LocalDate moon(double k, double hours) {
        boolean full = k % 1 != 0;
        double sun = Math.toRadians(2.5534 + 29.1053567 * k), self = Math.toRadians(201.5643 + 385.81693528 * k);
        double node = Math.toRadians(160.7108 + 390.67050284 * k);
        double julian = 2451550.09766 + 29.530588861 * k + (full ? -0.40614 : -0.4072) * Math.sin(self)
                + (full ? 0.17302 : 0.17241) * Math.sin(sun) + 0.0161 * Math.sin(2 * self) + 0.0104 * Math.sin(2 * node)
                + 0.0073 * Math.sin(self - sun) - 0.0051 * Math.sin(self + sun) + 0.0021 * Math.sin(2 * sun);
        long ms = Math.round(((julian - 2440587.5) * 24 - hours) * 3_600_000);
        return Instant.ofEpochMilli(ms).atOffset(ZoneOffset.ofHoursMinutes(5, 30)).toLocalDate();
    }
}
