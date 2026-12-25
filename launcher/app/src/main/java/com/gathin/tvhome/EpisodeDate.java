package com.gathin.tvhome;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which episode of a teledrama a video is and when it was on TV: both stand in the title, in every channel's own way. */
final class EpisodeDate {
    /** "2026-12-24" (also with a blank in it), "24.12.2026", "24th December 2026", and "24th December" without a year. */
    static final Pattern DAY = Pattern.compile("(?<!\\d)(?:(20\\d\\d)\\s?[./\\-]\\s?(\\d{1,2})\\s?[./\\-]\\s?(\\d{1,2})"
            + "|(\\d{1,2})\\s?[./\\-]\\s?(\\d{1,2})\\s?[./\\-]\\s?(20\\d\\d)"
            + "|(\\d{1,2})(?:st|nd|rd|th)?\\s+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?"
            + "|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\b(?:[.,]?\\s+(20\\d\\d))?)(?!\\d)", Pattern.CASE_INSENSITIVE);
    /** "Episode 319", and "Episode 97 & 98" for two in one video. */
    static final Pattern NUMBER = Pattern.compile("\\bep(?:isodes?)?[\\s.:#\\-]*0*(\\d{1,4})(?!\\d)(?:\\s*(?:&|and)\\s*0*(\\d{1,4})(?!\\d))?",
            Pattern.CASE_INSENSITIVE);
    private static final String MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec";

    private EpisodeDate() {
    }

    /** The day in the title, or else the day the video came online, by the TV's clock; null when nothing says it. */
    static LocalDate of(Shelf.Item item) {
        LocalDate online = null;
        try {
            online = OffsetDateTime.parse(item.date).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
        } catch (DateTimeParseException none) {   // what an app suggests itself has no date
        }
        LocalDate day = of(item.title, online);
        return day != null ? day : online;
    }

    /**
     * The day in a title, or null.
     *
     * @param online when the video came online, or null. Some titles leave out the year: it is the nearest one then.
     */
    static LocalDate of(String title, LocalDate online) {
        for (Matcher m = DAY.matcher(title); m.find(); ) {
            try {
                if (m.group(1) != null) return LocalDate.of(number(m, 1), number(m, 2), number(m, 3));
                if (m.group(4) != null) return LocalDate.of(number(m, 6), number(m, 5), number(m, 4));
                int month = MONTHS.indexOf(m.group(8).substring(0, 3).toLowerCase(Locale.ROOT)) / 3 + 1;
                if (m.group(9) != null) return LocalDate.of(number(m, 9), month, number(m, 7));
                if (online == null) continue;
                LocalDate day = LocalDate.of(online.getYear(), month, number(m, 7));
                return day.isAfter(online.plusMonths(6)) ? day.minusYears(1)
                        : day.isBefore(online.minusMonths(6)) ? day.plusYears(1) : day;
            } catch (DateTimeException mistyped) {   // "31st November": perhaps there is another one
            }
        }
        return null;
    }

    private static int number(Matcher m, int group) {
        return Integer.parseInt(m.group(group));
    }

    /** 319 of "... | Episode 319 - (2026-12-24) | ITN", or null. */
    static Integer number(String title) {
        Matcher m = NUMBER.matcher(title);
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    /**
     * "Today", "Yesterday", "Thursday 24 December", and "Wed 24 December 2025" when it is not this year.
     *
     * @param day   null gives an empty text
     * @param words R.array.episode_days: the two words, then the two patterns
     */
    static String text(LocalDate day, LocalDate today, String[] words) {
        if (day == null) return "";
        if (day.equals(today)) return words[0];
        if (day.equals(today.minusDays(1))) return words[1];
        return DateTimeFormatter.ofPattern(words[day.getYear() == today.getYear() ? 2 : 3]).format(day);
    }
}
