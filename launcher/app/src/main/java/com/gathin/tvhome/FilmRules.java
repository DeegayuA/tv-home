package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.AsyncTask;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What becomes of the films that were sent to this TV: each one stays until somebody deletes it, or goes by itself, one
 * day after it was watched or some days after somebody said so. That is one line per film in a small file of the app.
 *
 * This app's own player tells how much of a film it has shown (watched). The others do not: for them this counts how long
 * they were in front. The day in between leaves time to see the note on the film's card and to keep it.
 */
final class FilmRules {
    /** Stays; goes after watching; shows as the screen saver (and stays). Every other rule is a number of days. */
    static final String KEEP = "keep", WATCHED = "watched", SAVER = "saver";
    static final List<String> ALL = Arrays.asList(KEEP, WATCHED, "7", "30", SAVER);
    /** In place of a film's name: the rule for films that are still to come. */
    static final String NEW = "";
    private static final long DAY = 24 * 3_600_000L, LONGEST_PAUSE = 2 * 3_600_000L;
    /** So much of a film counts as all of it: few people watch the names at the end. */
    private static final double ENOUGH = 0.85;

    private static final class Film {
        String rule = KEEP;
        /** When its days began, or when it had been watched (0: not yet). */
        long from;
        /** How much of it was watched, 1 is all. */
        double share;
    }

    private static FilmRules instance;

    private final File file;
    private final Map<String, Film> films = new TreeMap<>();
    /** The film that was opened last, its length, its player, and since when that is in front (0: something else is). */
    private String playing;
    private long length, since;
    private String player;

    static synchronized FilmRules of(Context ctx) {
        if (instance == null) instance = new FilmRules(new File(ctx.getFilesDir(), "films"));
        return instance;
    }

    FilmRules(File file) {
        this.file = file;
        try {
            for (String line : Files.readAllLines(file.toPath())) {
                String[] f = line.split("\t", 4);
                Film film = new Film();
                film.rule = f[0];
                film.from = Long.parseLong(f[1]);
                film.share = Double.parseDouble(f[2]);
                if (ALL.contains(film.rule)) films.put(f[3], film);
            }
        } catch (IOException | RuntimeException ignored) {   // no rules yet, or a file that a power cut damaged: films stay
        }
    }

    /** The folder for films that a phone sent. The app may write there without a permission. */
    static File folder() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "TV Home");
    }

    synchronized String rule(String name) {
        Film film = films.get(name);
        return film == null ? KEEP : film.rule;
    }

    synchronized void set(String name, String rule, long now) {
        if (!ALL.contains(rule)) throw new IllegalArgumentException(rule);
        Film film = films.computeIfAbsent(name, n -> new Film());
        film.rule = rule;
        film.from = rule.equals(WATCHED) && film.share < ENOUGH ? 0 : now;
        save();
    }

    /** A film came in. Another one may have had its name before. Subtitles have no rule: they go with their film. */
    synchronized void arrived(String name, long now) {
        if (subtitles(name)) return;
        films.remove(name);
        set(name, rule(NEW), now);
    }

    synchronized void renamed(String name, String to) {
        Film film = films.remove(name);
        films.remove(to);   // of a film that is long gone
        if (film != null) films.put(to, film);
        if (name.equals(playing)) playing = to;
        save();
    }

    synchronized void gone(String name) {
        if (films.remove(name) != null) save();
    }

    /** When it goes by itself, or 0. */
    synchronized long goes(String name) {
        Film film = films.get(name);
        if (film == null || film.from == 0 || film.rule.equals(KEEP) || film.rule.equals(SAVER)) return 0;
        return film.from + DAY * (film.rule.equals(WATCHED) ? 1 : Integer.parseInt(film.rule));
    }

    /** The names with this rule. */
    synchronized List<String> with(String rule) {
        List<String> names = new ArrayList<>();
        films.forEach((name, film) -> {
            if (film.rule.equals(rule) && !name.equals(NEW)) names.add(name);
        });
        return names;
    }

    synchronized List<String> due(long now) {
        List<String> names = new ArrayList<>();
        for (String name : films.keySet()) {
            boolean shown = name.equals(playing) && since != 0;
            if (!name.equals(NEW) && !shown && goes(name) != 0 && goes(name) <= now) names.add(name);
        }
        return names;
    }

    /** Deletes what is due, with its subtitles. Not for the main thread. */
    static void clean(Context ctx) {
        FilmRules rules = of(ctx);
        File folder = folder();
        if (folder.list() == null) return;   // the memory is not ready yet, or no film ever came
        long now = System.currentTimeMillis();
        try {
            rules.clockWasWrong(ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).firstInstallTime, now);
        } catch (PackageManager.NameNotFoundException ourselves) {
            return;
        }
        for (String name : rules.due(now)) {
            for (String part : with(name, folder.list())) new File(folder, part).delete();
            if (!new File(folder, name).exists()) rules.gone(name);
        }
    }

    /** After a power cut the TV has an old date until it finds the internet. Days that began before this app came to the
     * TV began with such a date: they begin now. */
    synchronized void clockWasWrong(long installed, long now) {
        if (now < installed) return;
        boolean changed = false;
        for (Film f : films.values()) if (f.from != 0 && f.from < installed) {
            f.from = now;
            changed = true;
        }
        if (changed) save();
    }

    static boolean subtitles(String name) {
        return name.regionMatches(true, name.length() - 4, ".srt", 0, 4);
    }

    /** "Film." of "Film.mkv". */
    private static String base(String name) {
        return name.substring(0, name.lastIndexOf('.') + 1);
    }

    /** A film and its subtitles: "Film.mkv", "Film.srt" and "Film.en.srt", out of these names. */
    static List<String> with(String film, String[] names) {
        List<String> out = new ArrayList<>();
        if (names != null) for (String name : names) {
            if (name.equals(film) || !subtitles(film) && subtitles(name) && name.startsWith(base(film))
                    && !othersToo(film, name, names)) out.add(name);
        }
        return out;
    }

    /** "Film.2.srt" is for "Film.2.mkv" and not for "Film.mkv"; "Film.srt" stays as long as there is a "Film.mp4" too. */
    private static boolean othersToo(String film, String subtitles, String[] names) {
        for (String other : names) {
            if (!other.equals(film) && !subtitles(other) && base(other).length() >= base(film).length()
                    && subtitles.startsWith(base(other))) return true;
        }
        return false;
    }

    // ---- watching --------------------------------------------------------------------------------

    /** A player gets this film now. @param length in milliseconds, 0 when it is not known */
    synchronized void opened(String name, long length, long now) {
        playing = name;
        this.length = length;
        player = null;
        since = now;
        Film film = films.get(name);
        if (film != null && film.rule.equals(WATCHED) && film.from != 0) {   // somebody watches it once more
            film.from = 0;
            save();
        }
    }

    /** This app is in front now, or none ("") because the screen is off. @param home our own name */
    synchronized void front(String app, String home, long now) {
        if (playing == null) return;
        if (player == null && !app.equals(home) && !app.isEmpty()) player = app;   // the first one after opened()
        if (player != null && app.equals(home)) player = "-";   // back at Home: what it shows next may be another film
        boolean shown = app.equals(player);
        if (shown && since == 0) since = now;
        if (shown || since == 0) return;
        long time = now - since;
        since = 0;
        // Much longer than the film: the TV did other things meanwhile, and nobody told this class.
        if (length <= 0 || time < 0 || time > length + LONGEST_PAUSE) return;
        add(playing, (double) time / length, now);
    }

    /** front(), from the main thread. */
    static void front(Context ctx, String app) {
        long now = System.currentTimeMillis();
        AsyncTask.SERIAL_EXECUTOR.execute(() -> of(ctx).front(app, ctx.getPackageName(), now));
    }

    /** This app's own player (FilmActivity) has closed the film after so much of it. Said also when that is nothing: the
     *  app that comes next is not the player of this film, and is not counted. */
    synchronized void watched(String name, double share, long now) {
        playing = null;
        add(name, share, now);
    }

    private void add(String name, double share, long now) {
        Film film = films.computeIfAbsent(name, n -> new Film());
        film.share += share;
        if (film.rule.equals(WATCHED) && film.share >= ENOUGH) film.from = now;
        save();
    }

    private void save() {
        StringBuilder out = new StringBuilder();
        films.forEach((name, f) -> out.append(f.rule).append('\t').append(f.from).append('\t').append(f.share).append('\t')
                .append(name).append('\n'));
        try {
            Shelf.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {   // no space left: the films stay
        }
    }
}
