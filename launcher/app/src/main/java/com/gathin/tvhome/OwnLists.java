package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import android.util.Log;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the apps on this TV suggest themselves, made for the person who is signed in there. Android keeps these lists for
 * home screens; reading them needs the permission below, which the owner gives once (Launcher settings, or adb).
 */
final class OwnLists {
    static final String PERMISSION = "android.permission.READ_TV_LISTINGS";
    /** Read per app: its first lists. Shelf leaves out YouTube's Shorts and keeps the first ones. */
    private static final int MOST = 40;
    private static final Pattern VIDEO = Pattern.compile("^https?://i\\d?\\.ytimg\\.com/vi(?:_webp)?/([\\w-]{11})/.*");
    private static final String[] COLUMNS = {TvContract.PreviewPrograms.COLUMN_PACKAGE_NAME, TvContract.PreviewPrograms.COLUMN_TITLE,
            TvContract.PreviewPrograms.COLUMN_SHORT_DESCRIPTION, TvContract.PreviewPrograms.COLUMN_POSTER_ART_URI,
            TvContract.PreviewPrograms.COLUMN_INTENT_URI, TvContract.PreviewPrograms.COLUMN_TYPE, TvContract.PreviewPrograms.COLUMN_BROWSABLE};
    /** The same of "watch next", and how far somebody came, how long it is, why it is there and when it was last used. */
    private static final String[] NEXT_COLUMNS = {TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME, TvContract.WatchNextPrograms.COLUMN_TITLE,
            TvContract.WatchNextPrograms.COLUMN_SHORT_DESCRIPTION, TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContract.WatchNextPrograms.COLUMN_INTENT_URI, TvContract.WatchNextPrograms.COLUMN_TYPE, TvContract.WatchNextPrograms.COLUMN_BROWSABLE,
            TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS};
    private static final long OLD_MS = 90L * 24 * 60 * 60 * 1000;

    static boolean allowed(Context ctx) {
        return ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Package and what it suggests, what was begun and not finished first. */
    static Map<String, List<Shelf.Item>> read(Context ctx) {
        Map<String, List<Shelf.Item>> out = new HashMap<>();
        if (!allowed(ctx)) return out;
        read(ctx, TvContract.WatchNextPrograms.CONTENT_URI, NEXT_COLUMNS, out);
        read(ctx, TvContract.PreviewPrograms.CONTENT_URI, COLUMNS, out);
        return out;
    }

    private static void read(Context ctx, Uri table, String[] columns, Map<String, List<Shelf.Item>> out) {
        // No conditions in the question: Android refuses them to everything but its own programs.
        try (Cursor c = ctx.getContentResolver().query(table, columns, null, null, null)) {
            while (c != null && c.moveToNext()) {
                List<Shelf.Item> items = out.computeIfAbsent(text(c, 0), p -> new ArrayList<>());
                if (items.size() >= MOST || c.getInt(6) == 0) continue;   // 0: taken off the list
                String note = columns == COLUMNS ? "" : note(c.getLong(7), c.getLong(8), c.getInt(9), c.getLong(10),
                        System.currentTimeMillis(), ctx.getString(R.string.shelf_continue));
                if (note == null) continue;
                Shelf.Item item = item(text(c, 0), text(c, 1), text(c, 2), text(c, 3), text(c, 4),
                        c.getInt(5) == TvContract.PreviewPrograms.TYPE_PLAYLIST, note);
                if (item != null && !items.contains(item)) items.add(item);
            }
        } catch (RuntimeException e) {   // a TV without these lists
            Log.w("TvHome", "No lists of the apps", e);
        }
    }

    /**
     * What to say of an entry of "watch next". What was begun says so; what was only saved for later, or is a new episode,
     * keeps its own words (""). Null, and it is left out, when it is as good as finished or nobody touched it for 90 days:
     * apps do not always take such entries away. What an app does not say is 0.
     */
    static String note(long position, long duration, int why, long used, long now, String begun) {
        if (duration > 0 && position > duration * 0.95 || used > 0 && now - used > OLD_MS) return null;
        return why == TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE || position > 0 && position < duration ? begun : "";
    }

    private static String text(Cursor c, int column) {
        String value = c.getString(column);
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }

    /** One line of the lists; null when it cannot be shown. */
    static Shelf.Item item(String pkg, String title, String text, String picture, String link, boolean playlist, String note) {
        if (title.isEmpty() || link.isEmpty() || !picture.startsWith("https://")) return null;
        Matcher video = VIDEO.matcher(picture);
        boolean tube = video.matches() && !playlist;
        if (note.isEmpty()) note = text;
        // The name of the picture's file comes from the link, so that the same film keeps the same one.
        return tube ? new Shelf.Item(video.group(1), "", "", title, "", "", note, text)
                : new Shelf.Item(String.format(Locale.ROOT, "%08x%08x", pkg.hashCode(), link.hashCode()), "", pkg, title, link, picture, note, text);
    }

    /** Opens a link of these lists in its own app only: a link must not reach anything else with this app's rights. */
    static Intent open(String link, String pkg) throws URISyntaxException {
        Intent intent = Intent.parseUri(link, Intent.URI_INTENT_SCHEME);
        intent.setSelector(null);
        intent.setClipData(null);
        intent.setFlags(0);
        if (intent.getComponent() != null && !pkg.equals(intent.getComponent().getPackageName())) intent.setComponent(null);
        intent.setPackage(pkg);
        if (pkg.equals("com.netflix.ninja")) intent.putExtra("source", "30");   // or Netflix only opens its first page
        return intent;
    }
}
