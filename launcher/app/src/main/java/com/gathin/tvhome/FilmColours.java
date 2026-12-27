package com.gathin.tvhome;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The colours of a film from the TV's own memory or a USB stick, while some player shows it. No app may look at the
 * picture of another one's film, but the file is there to be read: the player tells its name and where it is in it.
 *
 * A video file has a whole picture at every cut and every few seconds, and only changes in between. Those whole pictures
 * are read a little ahead, small, and each of them is shown at its moment. That is one picture to decode every few
 * seconds, on a chip that can do several films at once.
 *
 * All methods are for the main thread and return at once.
 */
final class FilmColours {
    /** A film that has just begun has the TV to itself. */
    private static final long SETTLE_MS = 1_500L;
    private static final long STEP_MS = 100L, EARLY_MS = 150L, AHEAD_MS = 15_000L;
    /** Some files have only whole pictures: not every one of them is read. */
    private static final long CLOSEST_MS = 500L;
    /** A file without an index is read from its beginning for every jump: too much beside a film. */
    private static final long NO_INDEX_MS = 60_000L;
    /** A change that the lights make as fast as this is a cut (Strip.fade). */
    private static final long CUT_MS = 300L;
    private static final int WIDTH = 96, HEIGHT = 54;

    private final Context ctx;
    private final Consumer<int[]> lights;
    private final Runnable known;
    private final Handler main;
    private final Runnable step = this::step;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        work.run();
    }, "film colours"));
    private NowPlaying.Track track;
    private String title = "";
    /** The length that was known when the file was looked for: a player may say it a moment after the title. */
    private long length;
    private Film film;
    private boolean wanted;
    private long settled;
    private int[] shown;

    /** @param lights gets the colours of LightColors.of() when they have changed enough to see it
     *  @param known  runs when the file of what plays was found: found() is true now */
    FilmColours(Context ctx, Consumer<int[]> lights, Runnable known) {
        this.ctx = ctx;
        this.lights = lights;
        this.known = known;
        main = new Handler(ctx.getMainLooper());
    }

    /** What plays now, also after every pause and jump. null: nothing of the kind. */
    void play(NowPlaying.Track now) {
        track = now;
        String name = now == null ? "" : now.title;
        long length = now == null ? 0 : now.durationMs;
        if (name.equals(title) && (film != null || length == this.length)) return;
        title = name;
        this.length = length;
        forget();
        if (name.isEmpty()) return;
        worker.execute(() -> {
            File file = find(ctx, name, length);
            main.post(() -> {
                if (file == null || !name.equals(title) || film != null) return;
                film = new Film(file);
                settled = SystemClock.uptimeMillis() + SETTLE_MS;
                known.run();
            });
        });
    }

    /** What plays is a file that this app can read. */
    boolean found() {
        return film != null;
    }

    /** @param wanted the lights show the colours of the picture now */
    void show(boolean wanted) {
        this.wanted = wanted;
        shown = null;   // meanwhile the lights may have had other colours
        step();
    }

    /** For good. */
    void close() {
        play(null);
        worker.shutdown();
    }

    private void forget() {
        main.removeCallbacks(step);
        Film old = film;
        film = null;
        shown = null;
        if (old != null) worker.execute(old::close);
    }

    private void step() {
        main.removeCallbacks(step);
        Film film = this.film;
        if (film == null || film.unreadable || !wanted || track == null) return;
        long now = SystemClock.uptimeMillis();
        if (now < settled) {
            main.postAtTime(step, settled);
            return;
        }
        if (!track.playing) {
            still(film, track.positionMs());
            return;
        }
        long at = Math.max(0, track.positionMs() + EARLY_MS + Lights.early);
        if (!film.busy) {
            film.busy = true;
            worker.execute(() -> {
                film.read(at);
                film.busy = false;
            });
        }
        int[] colours = at(film.scenes, at);
        main.postDelayed(step, STEP_MS);
        if (colours == null || shown != null && !TubeColours.differ(shown, colours)) return;
        shown = colours;
        lights.accept(colours);
    }

    /** A film that stands still shows one picture, and its colours are read once: after a pause, after a jump, and when
     *  the page of the film comes back after standby. */
    private void still(Film film, long at) {
        worker.execute(() -> {
            film.read(at);
            int[] colours = at(film.scenes, at);
            main.post(() -> {
                if (colours == null || film != this.film || !wanted || track == null || track.playing
                        || track.positionMs() != at) return;
                shown = colours;
                lights.accept(colours);
            });
        });
    }

    /** The file with this name, or null. Players leave the ending away. Not for the main thread. */
    private static File find(Context ctx, String title, long length) {
        File[] own = FilmRules.folder().listFiles();   // ours can always be read, also what Android has not listed yet
        if (own != null) for (File file : own) {
            if (!FilmRules.subtitles(file.getName()) && named(title, file.getName())) return file;
        }
        try (Cursor c = ctx.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Video.Media.DATA, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION},
                null, null, null)) {
            while (c != null && c.moveToNext()) {
                File file = new File(c.getString(0));
                boolean bothSay = length > 0 && c.getLong(2) > 0;
                if (!named(title, file.getName()) && !title.equals(c.getString(1)) && !(bothSay && tidied(title, file.getName()))) continue;
                // A film on Netflix may have the name of a file.
                if (bothSay && Math.abs(length - c.getLong(2)) > NowPlaying.SAME_LENGTH_MS) continue;
                if (file.canRead()) return file;
            }
        } catch (RuntimeException notAllowed) {   // no permission, or the memory is not ready yet
        }
        return null;
    }

    /** A small copy of the whole picture nearest to this moment, or null. */
    private static Bitmap frame(MediaMetadataRetriever reader, long us) {
        return Build.VERSION.SDK_INT < 27 ? reader.getFrameAtTime(us)
                : reader.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, WIDTH, HEIGHT);
    }

    /** One open file. Only "scenes", "busy" and "unreadable" are for the main thread too. */
    private static final class Film {
        private final File file;
        /** When a whole picture is shown, and its colours. */
        volatile NavigableMap<Long, int[]> scenes = new ConcurrentSkipListMap<>();
        volatile boolean busy, unreadable;
        private MediaExtractor parts;
        private MediaMetadataRetriever pictures;
        /** The scenes are known from here to there. */
        private long from, to = -1, last;

        Film(File file) {
            this.file = file;
        }

        /** Finds the whole pictures from this moment to a little later. */
        void read(long at) {
            if (unreadable) return;
            try {
                if (parts == null) open();
                if (at < from || at > to) jump(at);
                while (!unreadable && to < at + AHEAD_MS) {
                    long us = parts.getSampleTime();
                    if (us < 0) {   // the end
                        to = Long.MAX_VALUE;
                        return;
                    }
                    long ms = us / 1000;
                    if ((parts.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 && ms - last >= CLOSEST_MS) {
                        last = ms;
                        Bitmap picture = frame(pictures, us);
                        if (picture != null) {
                            scenes.put(ms, LightColors.of(picture));
                            picture.recycle();
                        }
                    }
                    to = Math.max(to, ms);
                    parts.advance();
                }
            } catch (IOException | RuntimeException broken) {   // or a kind of film that this TV cannot read
                Log.w("FilmColours", "no colours", broken);
                unreadable = true;
            }
        }

        private void open() throws IOException {
            parts = new MediaExtractor();
            parts.setDataSource(file.getPath());
            int video = 0;
            while (!String.valueOf(parts.getTrackFormat(video).getString(MediaFormat.KEY_MIME)).startsWith("video/")) video++;
            parts.selectTrack(video);
            pictures = new MediaMetadataRetriever();
            pictures.setDataSource(file.getPath());
        }

        private void jump(long at) {
            parts.seekTo(at * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            scenes = new ConcurrentSkipListMap<>();
            from = to = Math.min(at, Math.max(0, parts.getSampleTime() / 1000));
            last = -CLOSEST_MS;
            if (at - from > NO_INDEX_MS) unreadable = true;
        }

        void close() {
            if (parts != null) parts.release();
            try {
                if (pictures != null) pictures.release();
            } catch (Exception ignored) {   // some versions of Android declare one
            }
            unreadable = true;
        }
    }

    // ---- plain functions (FilmColoursTest) --------------------------------------------------------

    /** Whether a player that says this title shows the file with this name. */
    static boolean named(String title, String file) {
        int end = file.lastIndexOf('.');
        return title.equals(file) || end > 0 && title.equals(file.substring(0, end));
    }

    /** The same for VLC, which tidies names up: "A Film S01E01" for "A.Film.S01E01.1080p.mkv". What is left of the name
     *  stands in it, in the same order. Other names can hold a short title too, so the length has to agree as well. */
    static boolean tidied(String title, String file) {
        String name = file.toLowerCase(Locale.ROOT);
        int at = 0;
        for (String word : title.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            int found = name.indexOf(word, at);
            if (found < 0) return false;
            at = found + word.length();
        }
        return at > 0;
    }

    /** The colours of this moment, or null: within a scene they glide from one whole picture to the next, and a cut
     *  comes with the next one. */
    static int[] at(NavigableMap<Long, int[]> scenes, long ms) {
        Map.Entry<Long, int[]> now = scenes.floorEntry(ms), next = scenes.higherEntry(ms);
        if (now == null) return null;
        int[] a = now.getValue(), b = next == null ? null : next.getValue();
        if (b == null || a.length != b.length || Strip.fade(a, b) <= CUT_MS) return a;
        float part = (ms - now.getKey()) / (float) (next.getKey() - now.getKey());
        int[] out = new int[a.length];
        for (int i = 0; i < out.length; i++) out[i] = Strip.mix(a[i], b[i], part);
        return out;
    }
}
