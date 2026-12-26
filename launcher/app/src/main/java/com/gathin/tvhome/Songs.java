package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The songs that were played in YouTube on this TV, for the kind "Your songs" of the screen saver (LofiVideo). The app is
 * not signed in to YouTube and cannot read the lists of an account: it only keeps what Watching sees playing here.
 * Lines "id|title", the newest first, in a file of their own: they are written with every new song, the settings are not.
 *
 * For the main thread, as all who call it are.
 */
final class Songs {
    private static final String NAME = "songs", KEY = "list";
    private static final int MOST = 200;

    private Songs() { }

    /** One that is there already comes to the front. */
    static void add(Context ctx, String id, String title) {
        save(ctx, with(read(ctx), id, title, MOST));
    }

    /** "id|title" of each, the newest first, as the lists of the other videos are (lofi_videos). */
    static String[] list(Context ctx) {
        String lines = read(ctx);
        return lines.isEmpty() ? new String[0] : lines.split("\n");
    }

    /** It is the newest one already: nothing to write. */
    static boolean newest(Context ctx, String id) {
        return read(ctx).startsWith(id + '|');
    }

    static void remove(Context ctx, String id) {
        save(ctx, with(read(ctx), id, null, MOST));
    }

    static void clear(Context ctx) {
        save(ctx, "");
    }

    /**
     * The lines without this song, and with it in front when it has a title (null takes it out). The oldest fall out.
     * A title is one line, whatever is in it; a "|" may stay, as only the first one of a line divides. An id that is not
     * one is not kept: it comes from a page in the internet, and goes to the player.
     */
    static String with(String lines, String id, String title, int most) {
        List<String> songs = new ArrayList<>();
        if (title != null && id.matches("[\\w-]+")) songs.add(id + '|' + title.replaceAll("\\s+", " ").trim());
        for (String line : lines.split("\n")) {
            if (!line.isEmpty() && !line.startsWith(id + '|') && songs.size() < most) songs.add(line);
        }
        return String.join("\n", songs);
    }

    private static String read(Context ctx) {
        return prefs(ctx).getString(KEY, "");
    }

    private static void save(Context ctx, String lines) {
        prefs(ctx).edit().putString(KEY, lines).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
