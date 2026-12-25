package com.gathin.tvhome;

import android.media.MediaFormat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What "My films" (VideosActivity) says about a film, worked out from its file name and its video track. */
final class VideoInfo {
    /** A file that is still arriving: "Film.mkv.part" or "Film.part.mkv". */
    private static final Pattern PART = Pattern.compile("(.+)\\.part(\\.\\w+)?");
    /** How the brightness notes of HDR10+ start inside a picture: country, maker and kind of the note. */
    private static final String PLUS = "\u00B5\0\u003C\0\1\4";

    private VideoInfo() {
    }

    /** "Big Buck Bunny 2008" of "Big.Buck_Bunny.2008.mkv". */
    static String title(String file) {
        String title = file.replaceFirst("\\.\\w{1,5}$", "").replaceAll("[._\\s]+", " ").trim();
        return title.isEmpty() ? file : title;
    }

    /** How often one has to sleep until then: 0 is today (or should be over already), 1 is tomorrow. */
    static int days(long now, long then, ZoneId zone) {
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        return (int) Math.max(0, ChronoUnit.DAYS.between(today, Instant.ofEpochMilli(then).atZone(zone).toLocalDate()));
    }

    /** The name a file will have once it has arrived, or null when it is all there. */
    static String arriving(String file) {
        Matcher m = PART.matcher(file);
        return m.matches() ? m.group(1) + (m.group(2) == null ? "" : m.group(2)) : null;
    }

    /**
     * The badges that are true for one video track. The limits are lower than the names promise, because films lose
     * their black bars: a 4K film can be 3840 x 1600 or 2880 x 2160.
     *
     * @param transfer    MediaFormat.KEY_COLOR_TRANSFER, 0 when the film does not say
     * @param mastering   the film says how bright it was made (hdr-static-info)
     * @param plus        and does so for every scene (HDR10+)
     */
    static List<String> badges(String mime, int width, int height, int transfer, boolean mastering, boolean plus) {
        List<String> badges = new ArrayList<>();
        int longer = Math.max(width, height), shorter = Math.min(width, height);   // phones also film upright
        if (longer >= 3600 || shorter >= 2000) badges.add("4K");
        else if (longer >= 1200 || shorter >= 700) badges.add("HD");
        if (MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION.equals(mime)) badges.add("Dolby Vision");
        else if (transfer == MediaFormat.COLOR_TRANSFER_HLG) badges.add("HLG");
        else if (transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == 0 && mastering) badges.add(plus ? "HDR10+" : "HDR10");
        return badges;
    }

    /** Whether a film's first picture carries the notes of HDR10+. They are in there only; the film's own description
     *  says HDR10. They come before the picture itself, so its first part is enough. */
    static boolean hdr10Plus(byte[] picture) {
        return new String(picture, 0, Math.min(picture.length, 64 * 1024), StandardCharsets.ISO_8859_1).contains(PLUS);
    }
}
