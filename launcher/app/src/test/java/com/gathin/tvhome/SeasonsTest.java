package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.LocalDate;

public class SeasonsTest {
    private static void on(String look, String... days) {
        for (String day : days) assertEquals(day, look, Seasons.on(LocalDate.parse(day), "LK"));
    }

    /** The official days in Sri Lanka. */
    @Test public void festivalsOfTheMoonComeOnTheirDays() {
        on("vesak", "2024-05-23", "2025-05-12", "2026-05-30", "2027-05-19");
        on("poson", "2024-06-21", "2025-06-10", "2026-06-29", "2027-06-18");
        on("esala", "2024-08-19", "2025-08-08", "2026-08-27", "2027-08-16");
        on("sivarathri", "2024-03-08", "2025-02-26", "2026-02-15", "2027-03-06");
        on("deepavali", "2024-10-31", "2025-10-20", "2026-11-08", "2027-10-28");
        on("eid", "2024-04-11", "2025-03-31", "2026-03-21", "2026-05-28", "2027-03-10", "2027-05-17");
    }

    @Test public void theOthersHaveAFixedDay() {
        on("christmas", "2026-12-01", "2026-12-25", "2026-12-30");
        on("new-year", "2026-12-31", "2027-01-01", "2027-01-03");
        on("pongal", "2027-01-15");
        on("independence", "2027-02-04");
        on("avurudu", "2027-04-13", "2027-04-14");
        on("", "2027-01-10", "2027-07-05", "2027-09-20");
    }

    @Test public void otherCountriesHaveTheirOwn() {
        assertEquals("", Seasons.on(LocalDate.parse("2027-05-19"), "DE"));
        assertEquals("christmas", Seasons.on(LocalDate.parse("2026-12-10"), "DE"));
        assertEquals("", Seasons.on(LocalDate.parse("2026-12-10"), "SA"));
        assertEquals("deepavali", Seasons.on(LocalDate.parse("2026-11-08"), "IN"));
    }

    @Test public void everyLookHasItsDrawing() {
        assertEquals(Seasons.KEYS.length, Seasons.NAMES.length);
        for (int i = 2; i < Seasons.KEYS.length; i++) assertEquals(true, Seasons.picture(Seasons.KEYS[i]) != 0);
        assertEquals(0, Seasons.picture(""));
    }
}
