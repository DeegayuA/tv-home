package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Process;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The colours of the YouTube video that plays, moment by moment, for the lights behind the TV. No app can see the
 * picture of a film on this TV. But the public page of every video names small pictures of it, the ones that show up
 * over the seek bar: a hundred on a sheet of 10 to 70 KB, one for every 1 to 10 seconds, and a hundred more for the
 * whole video, however long it is. With the play position (NowPlaying) they tell what is on the screen now. Of a sheet
 * only the colours are kept.
 *
 * A video without such pictures, and any other app, gives the colours of its cover. Only titles that YouTube itself
 * plays are ever sent to YouTube. The same page says whose video it is and whether it is a song.
 *
 * All methods are for the main thread and return at once. One background thread asks and reckons; after stop() there
 * is none, and no timer.
 */
final class TubeColours {
    private static final String YOUTUBE = "com.google.android.youtube.tv";
    /** The questions of YouTube's own page for phones: its answers are half as large as those of the big page. */
    private static final String SEARCH = "https://m.youtube.com/youtubei/v1/search?prettyPrint=false";
    private static final String QUESTION = "{\"context\":{\"client\":{\"clientName\":\"MWEB\","
            + "\"clientVersion\":\"2.20261201.00.00\",\"hl\":\"en\"}},\"query\":%s}";
    private static final String PAGE = "https://m.youtube.com/watch?hl=en&v=";
    /** The part of the page about the video, 8 KB, and in it the small pictures, the channel and the kind of video. */
    private static final String ABOUT = "\"videoDetails\":{", ABOUT_END = "\"publishDate\"",
            PICTURES = "\"playerStoryboardSpecRenderer\":{\"spec\":\"",
            CHANNEL = "\"channelId\":\"", KIND = "\"category\":\"";
    private static final int MAX_BYTES = 1024 * 1024, MAX_PART = 64 * 1024;

    /** A video that has just begun has the TV and the network to itself, and one that is skipped is never asked for. */
    private static final long SETTLE_MS = 1_000L;
    /** The lights blend into the next colours for STEP_MS, and the packets need a moment: so they start before the picture. */
    private static final long EARLY_MS = 150L;
    /** The next sheet is there before it is needed. */
    private static final long AHEAD_MS = 20_000L;
    /** So often the lights follow the video: something that moves must not go in steps. */
    private static final long STEP_MS = 50L;
    /** A change that the lights make as fast as this is a cut (Strip.fade). */
    private static final long CUT_MS = 300L;
    /** In a longer time than this between two pictures nobody knows which way something has moved. */
    private static final long NEAR_MS = 2_000L;
    /** After this time without a connection it is tried again. */
    private static final long AGAIN_MS = 10_000L;
    /** YouTube was asked too often from this home and says so: then nothing is asked for this time. */
    private static final long REFUSED_MS = 2 * 60_000L;
    /** The lengths that two pages give for one video under one title and channel differ by less. */
    private static final long CLOSE_MS = 10_000L;
    /** A smaller step than this, out of 255, nobody sees on a wall. */
    private static final int SEEN = 3;

    /** One video in the answer to a search. The page has changed the name of this part more than once. */
    private static final Pattern RESULT = Pattern.compile(
            "\"(?:videoWithContextRenderer|compactVideoRenderer|lockupViewModel)\":");
    private static final Pattern ID = Pattern.compile("\"(?:videoId|contentId)\":\"([\\w-]{11})\""),
            TITLE = Pattern.compile("\"(?:headline|title)\":\\{(?:\"runs\":\\[\\{)?\"(?:text|simpleText|content)\":"
                    + "\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\""),
            LENGTH = Pattern.compile("\"((?:\\d{1,3}:)?\\d{1,3}:\\d\\d)\""),
            ESCAPE = Pattern.compile("\\\\(?:u([0-9a-fA-F]{4})|(.))"),
            NOT_SEEN = Pattern.compile("[\\s\\p{Z}\\p{C}]+");

    /** Title and id of the videos that Home has opened. */
    private static final Map<String, String> OPENED = newest(50);

    /** The small pictures of one video, or only its cover. */
    static final class Story {
        /** The address of a sheet, $M is its number. null: there is only the cover, or not even that. */
        private final String address;
        private final Bitmap art;
        private final int width, height, onSheet;
        final int count;
        /** Picture n shows the video after n times this, in ms. 0: they are spread over the whole video. */
        private final long interval;
        /** The other set, spread over the whole video, or null. Its first picture is the beginning and its last one the end. */
        Story whole;
        /** For each sheet the three colours of every picture on it. No pictures: the sheet was refused. */
        final Map<Integer, int[][]> colours = new HashMap<>();
        /** "UC...", or "" when the page does not say it. */
        String channel = "";
        boolean song;

        /** Only a cover, or null for nothing at all. */
        Story(Bitmap art) {
            this.art = art;
            address = null;
            width = height = 0;
            count = onSheet = 1;
            interval = 1;
        }

        /** @param f width, height, count, columns, rows, ms from one to the next, name of a sheet, signature */
        private Story(String address, String[] f) {
            this.address = address;
            art = null;
            width = Integer.parseInt(f[0]);
            height = Integer.parseInt(f[1]);
            count = Integer.parseInt(f[2]);
            onSheet = Integer.parseInt(f[3]) * Integer.parseInt(f[4]);
            interval = Long.parseLong(f[5]);
        }

        /** From the text in the page: the address, then one part for each size, from small to large. */
        static Story of(String spec) {
            String[] parts = spec == null ? new String[0] : spec.split("\\|");
            Story whole = null;
            for (int i = 1; i < parts.length; i++) {
                String[] f = parts[i].split("#");
                try {
                    Story story = new Story(parts[0].replace("$L", String.valueOf(i - 1)).replace("$N", f[6]) + "&sigh=" + f[7], f);
                    if (story.width <= 1 || story.height <= 1 || story.count <= 0 || story.onSheet <= 0) continue;
                    if (story.interval > 0) {
                        story.whole = whole;
                        return story;
                    }
                    if (story.count > 1) whole = story;   // the first part: a hundred for the whole video
                } catch (NumberFormatException | ArrayIndexOutOfBoundsException unknown) {   // the page has changed
                }
            }
            return new Story(null);
        }

        /** From the part of the page about the video, or null. Whatever is missing in it stays empty. */
        static Story page(String about) {
            String text = about == null ? "" : about, channel = value(text, CHANNEL);
            Story story = of(value(text, PICTURES));
            if (channel.matches("UC[\\w-]{22}")) story.channel = channel;
            story.song = value(text, KIND).equals("Music");
            return story;
        }

        int sheet(int picture) {
            return picture / onSheet;
        }

        String address(int sheet) {
            return address.replace("$M", String.valueOf(sheet));
        }

        /** The picture that was taken nearest to this moment. */
        int at(long ms) {
            return (int) Math.max(0, Math.min(count - 1, (ms + interval / 2) / interval));
        }

        /** The colours of this moment, or null: they glide from one picture to the next, and something bright that moves takes
         *  its light along. Another scene comes in the middle between the two, and quickly, when they are close to each
         *  other. In a longer time nobody knows when it came: then the colours are on their way all the time, as lights
         *  that stand still for seconds and jump look broken.
         *  @param durationMs of the video; 0: not known, then the pictures for the whole video cannot help */
        int[] moment(long ms, long durationMs) {
            int first = (int) Math.max(0, Math.min(count - 1, ms / interval));
            int[] a = colours(first), b = first + 1 < count ? colours(first + 1) : null;
            if (a == null || b == null) return colours(at(ms));
            long from = first * interval, to = from + interval;
            if (whole != null && durationMs > 0) {   // is one of the other set nearer?
                double step = durationMs / (whole.count - 1.0);
                int n = (int) Math.max(0, Math.min(whole.count - 2, ms / step));
                long before = (long) Math.floor(n * step), after = (long) Math.ceil((n + 1) * step);
                if (before > from && whole.colours(n) != null) {
                    a = whole.colours(n);
                    from = before;
                }
                if (after < to && whole.colours(n + 1) != null) {
                    b = whole.colours(n + 1);
                    to = after;
                }
            }
            float part = Math.min(1, (ms - from) / (float) Math.max(1, to - from));
            if (a.length != b.length) return part < 0.5f ? a : b;
            if (Strip.fade(a, b) < CUT_MS && to - from <= NEAR_MS) {
                int[] moving = Strip.slide(a, b, part);
                if (moving != null) return moving;
                part = Math.max(0, Math.min(1, 2 * part - 0.5f));
            }
            int[] out = new int[a.length];
            for (int i = 0; i < out.length; i++) out[i] = Strip.blend(a[i], b[i], part);
            return out;
        }

        /** Whether there are pictures, and of a video as long as this one: not for an advertisement under its title. */
        boolean fits(long durationMs) {
            return address != null && (durationMs <= 0
                    || Math.abs((count - 1) * interval - durationMs) <= interval + durationMs / 10);
        }

        /** null when they are not there, or not yet. */
        int[] colours(int picture) {
            int[][] sheet = colours.get(sheet(picture));
            return sheet != null && picture % onSheet < sheet.length ? sheet[picture % onSheet] : null;
        }

        static boolean half(int width, int height) {
            return width >= 80 && width % 2 == 0 && height % 2 == 0;
        }

        /** The colours of a whole sheet. It is read at half its size: enough for colours, and a quarter of the work. Small
         *  pictures, and those with an odd number of lines (80 x 45), are read as they are: half a line would go to the next. */
        private int[][] read(byte[] jpeg) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            int by = options.inSampleSize = half(width, height) ? 2 : 1;
            Bitmap sheet = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, options);
            List<int[]> out = new ArrayList<>();
            int w = width / by, h = height / by;
            int[] pixels = new int[w * h];
            for (int top = 0; sheet != null && top / by + h <= sheet.getHeight(); top += height) {
                for (int left = 0; left / by + w <= sheet.getWidth(); left += width) {
                    sheet.getPixels(pixels, 0, w, left / by, top / by, w, h);
                    out.add(LightColors.all(pixels, w));
                }
            }
            if (sheet != null) sheet.recycle();
            return out.toArray(new int[0][]);
        }
    }

    private final Consumer<int[]> lights;
    private final Runnable known;
    private final Handler main;
    private final Runnable show = this::show;
    /** What was found out about the last videos, so that nothing is asked twice: not after an advertisement, and not when
     *  somebody goes back to the video before. The videos with a title, and their small pictures. */
    private final Map<String, Found> searched = newest(16);
    private final Map<String, Story> stories = newest(16);
    /** What the background thread is working on. */
    private final Set<Object> busy = new HashSet<>();
    private ExecutorService worker;   // null after stop()
    /** What was told last, also when it is paused, and the same while it plays: else null. */
    private NowPlaying.Track track, playing;
    private boolean pictures, song;
    /** Title and channel of the track. */
    private String asked = "";
    /** Until this moment (uptime) YouTube wants no questions. */
    private long refused;
    /** Before this moment (uptime) nothing is asked about it. */
    private long settled;
    /** The cover of what plays. An app may tell a new title still with the cover of the song before. */
    private Story cover = new Story(null);
    private int[] shown;

    /** @param lights gets the colours of LightColors.all(), as 0xRRGGBB on the main thread: when the picture has
     *                changed enough to see it, and when a video goes on after a pause.
     * @param known  runs on the main thread when YouTube has answered: song(), channel() and video() may be new. It may
     *               call play() again. */
    TubeColours(Context ctx, Consumer<int[]> lights, Runnable known) {
        this.lights = lights;
        this.known = known;
        main = new Handler(ctx.getMainLooper());
    }

    /** Home opens this video itself, so it does not have to be searched for. */
    static void opened(String id, String title) {
        OPENED.put(key(title), id);
    }

    /** What plays now, also after every pause and every jump. null or paused: the last colours stay.
     *  @param pictures the colours of every moment are wanted, else those of the cover do */
    void play(NowPlaying.Track track, boolean pictures) {
        main.removeCallbacks(show);
        this.track = track;
        this.pictures = pictures;
        String now = track == null ? "" : key(track.title) + '\n' + key(track.artist);
        if (!now.equals(asked)) settled = SystemClock.uptimeMillis() + SETTLE_MS;
        asked = now;
        if (track == null || !track.playing) {
            playing = null;
            return;
        }
        if (playing == null) shown = null;   // meanwhile the lights may have had the colours of something else
        playing = track;
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                work.run();
            }, "colours"));
        }
        if (track.art != cover.art) cover = new Story(track.art);
        main.post(show);
    }

    /** The video is a song. While that is looked for it is what the one before was: between two songs nothing changes. */
    boolean song() {
        String id = id();
        Story story = id == null ? null : stories.get(id);
        boolean now = story != null ? story.song : !"".equals(id) && song;
        if (now != song) shown = null;   // the lights change to another choice, and get the colours again
        return song = now;
    }

    /** Not while an advertisement runs under the video's title: its second is not the video's. */
    boolean fits() {
        Story story = stories.get(video());
        return track != null && (story == null || story.address == null || story.fits(track.durationMs));
    }

    /** The video is known for sure, and no advertisement runs under its title. */
    boolean sure() {
        Story story = stories.get(video());
        return track != null && story != null && story.fits(track.durationMs);
    }

    /** What plays has only its cover, so its colours would stand still. Not while its pictures are looked for. */
    boolean still() {
        if (track == null) return false;
        String id = id();
        return still(id, id == null ? null : stories.get(id), track.durationMs, SystemClock.uptimeMillis() < refused);
    }

    static boolean still(String id, Story story, long durationMs, boolean refused) {
        return "".equals(id) || (story == null ? refused : !story.fits(durationMs));
    }

    /** The channel of the video ("UC..."), or "" as long as it is not known. */
    String channel() {
        Story story = stories.get(video());
        return story == null ? "" : story.channel;
    }

    /** The video's id, or "" as long as it is not known. */
    String video() {
        String id = id();
        return id == null ? "" : id;
    }

    void stop() {
        main.removeCallbacks(show);
        track = playing = null;
        song = false;
        busy.clear();
        if (worker != null) worker.shutdownNow();
        worker = null;
    }

    /** The lights had other colours meanwhile: they get those of this moment once more. */
    void again() {
        shown = null;
        main.post(show);
    }

    /** Shows the colours of this moment and comes back for the next picture. What is missing is looked for. */
    private void show() {
        main.removeCallbacks(show);
        if (playing == null) return;
        long now = SystemClock.uptimeMillis();
        if (now < settled) {   // here, as the answer about the video before leads here too
            main.postAtTime(show, settled);
            return;
        }
        Story story = story();
        if (story == null) return;
        long at = Math.max(0, playing.positionMs() + EARLY_MS + Lights.early);
        load(story, story.at(at));
        load(story, story.at(at + AHEAD_MS));
        if (story.whole != null) load(story.whole, 0);
        int[] colours = story.moment(at, playing.durationMs);
        boolean news = colours != null && (shown == null || differ(shown, colours));
        if (news) shown = colours;
        if (story.count > 1 && playing.speed > 0) main.postDelayed(show, STEP_MS);   // a cover stays as it is
        else if (now < refused) main.postAtTime(show, refused);
        if (news) lights.accept(colours);
    }

    /** The id of the track's video. "": it is none of YouTube's, or it was not found. null: nobody has looked yet. */
    private String id() {
        if (track == null || !track.pkg.equals(YOUTUBE) || track.title.isEmpty()) return "";
        String id = OPENED.get(key(track.title));
        if (id != null) return id;
        Found found = searched.get(asked);
        if (found == null) return null;
        id = found.choose(track.durationMs);
        return id == null ? "" : id;   // some other video would be worse than none
    }

    /** The small pictures of what plays, or its cover. null as long as they are looked for. */
    private Story story() {
        String id = id();
        Story story = id == null ? null : stories.get(id);
        if (story == null && !"".equals(id) && SystemClock.uptimeMillis() < refused) return cover;
        if (id == null) {
            String asked = this.asked, title = playing.title, artist = playing.artist;
            long durationMs = playing.durationMs;
            look(asked, () -> {
                Found videos = new Found();
                videos.add(search(title + " " + artist), title, artist);
                if (durationMs > 0 && videos.choose(durationMs) == null) {   // signs and small pictures in a title mislead the search
                    videos.add(search('"' + title.replace('"', ' ') + '"'), title, artist);
                }
                return () -> {
                    searched.put(asked, videos);
                    tell();
                };
            });
        } else if (id.isEmpty()) {
            return cover;
        } else if (story == null) {
            look(id, () -> {
                try (InputStream in = open(PAGE + id, null)) {
                    Story page = Story.page(between(in, ABOUT, ABOUT_END));
                    return () -> {
                        stories.put(id, page);
                        tell();
                    };
                }
            });
        }
        if (!pictures) return cover;
        return story == null || story.fits(playing.durationMs) ? story : cover;
    }

    private void tell() {
        if (worker != null) known.run();   // else stop() came first
    }

    /** Gets the colours of the sheet with this picture, or of the cover. */
    private void load(Story story, int picture) {
        int sheet = story.sheet(picture);
        if (story.colours.containsKey(sheet) || story.address == null && story.art == null) return;
        if (story.address != null && SystemClock.uptimeMillis() < refused) return;
        look(Arrays.asList(story, sheet), () -> {
            int[][] colours = story.address == null ? new int[][]{LightColors.of(story.art)}
                    : story.read(all(open(story.address(sheet), null)));
            return () -> story.colours.put(sheet, colours);
        });
    }

    /**
     * Finds something out in the background, one thing after the other and each of them once at a time.
     *
     * @param work what it returns keeps the result; it runs on the main thread, and then the lights are looked at again
     */
    private void look(Object what, Callable<Runnable> work) {
        if (!busy.add(what)) return;
        ExecutorService mine = worker;
        mine.execute(() -> {
            Runnable keep;
            try {
                keep = work.call();
            } catch (Refused later) {
                main.post(() -> {
                    refused = SystemClock.uptimeMillis() + REFUSED_MS;
                    busy.remove(what);
                    tell();
                    show();
                });
                return;
            } catch (IOException noConnection) {
                try {
                    if (!mine.isShutdown()) Thread.sleep(AGAIN_MS);
                } catch (InterruptedException stopped) {
                    return;
                }
                keep = () -> { };
            } catch (Exception unreadable) {   // it stays busy, so that it is not asked for again and again
                return;
            }
            if (mine.isShutdown()) return;
            Runnable answer = keep;
            main.post(() -> {
                busy.remove(what);
                answer.run();
                show();
            });
        });
    }

    // ---- network ----------------------------------------------------------------------------------

    /** Too many questions, or a server in trouble. It says nothing about the video, so that is asked for again. */
    private static final class Refused extends IOException {
    }

    private static String search(String words) throws IOException {
        return new String(all(open(SEARCH, String.format(QUESTION, JSONObject.quote(words)))), StandardCharsets.UTF_8);
    }

    /**
     * What is at this address. That there is nothing is an answer too, an empty one: it is not asked again.
     *
     * @param question sent along (JSON), or null for a plain address
     */
    private static InputStream open(String url, String question) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(10_000);
        if (question != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) {
                out.write(question.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = c.getResponseCode();
        if (code < 400) return c.getInputStream();
        c.disconnect();
        if (isRefusal(code)) throw new Refused();
        return new ByteArrayInputStream(new byte[0]);
    }

    private static byte[] all(InputStream from) throws IOException {
        try (InputStream in = from) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
            byte[] buffer = new byte[16 * 1024];
            for (int n; out.size() < MAX_BYTES && (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }

    // ---- plain functions (TubeColoursTest) --------------------------------------------------------

    /** What stands between two marks in a text that is far too long to keep; reading ends there. null: it is not in it.
     *  When the second mark does not come for MAX_PART, it is the text until there. */
    static String between(InputStream in, String from, String to) throws IOException {
        StringBuilder text = new StringBuilder();
        byte[] buffer = new byte[16 * 1024];
        boolean inside = false;
        for (int n; (n = in.read(buffer)) > 0; ) {
            text.append(new String(buffer, 0, n, StandardCharsets.ISO_8859_1));   // both marks are plain ASCII
            int start = inside ? 0 : text.indexOf(from);
            if (start < 0) {   // the end stays: it may be the first half of the mark
                text.delete(0, Math.max(0, text.length() - from.length()));
                continue;
            }
            if (!inside) text.delete(0, start + from.length());
            inside = true;
            int end = text.indexOf(to);
            if (end >= 0) return text.substring(0, end);
            if (text.length() > MAX_PART) return text.toString();
        }
        return null;
    }

    /** The JSON string behind this mark, or "". */
    private static String value(String text, String mark) {
        int from = text.indexOf(mark) + mark.length(), to = text.indexOf('"', from);
        return from < mark.length() || to < 0 ? "" : plain(text.substring(from, to));
    }

    static boolean isRefusal(int code) {
        return code == 429 || code >= 500;
    }

    /** What the search has found for one title. */
    static final class Found {
        private final Map<String, Long> titled = new LinkedHashMap<>(), first = new LinkedHashMap<>(), own = new LinkedHashMap<>();

        void add(String json, String title, String artist) {
            String wanted = key(title), channel = '"' + key(artist) + '"';
            titled.putAll(found(json, name -> key(name).equals(wanted), part -> true));
            if (artist.isEmpty()) return;
            Map<String, Long> all = found(json, name -> true, part -> true),
                    theirs = found(json, name -> true, part -> key(plain(part)).contains(channel));
            own.putAll(theirs);
            for (String id : all.keySet()) {
                if (theirs.containsKey(id)) first.put(id, theirs.get(id));
                break;
            }
        }

        /** The video that plays, or null. YouTube shows some titles in another language on the TV than in the search: then
         *  it is the first answer, when channel and length are right. */
        String choose(long durationMs) {
            String id = TubeColours.choose(titled, durationMs);
            if (id != null || durationMs <= 0) return id;
            for (Map.Entry<String, Long> video : titled.entrySet()) {
                if (own.containsKey(video.getKey()) && Math.abs(video.getValue() - durationMs) <= Math.min(CLOSE_MS, durationMs / 20)) return video.getKey();
            }
            return TubeColours.choose(first, durationMs);
        }
    }

    /** The videos with this title in the answer to a search, the best first: id and length in ms. */
    static Map<String, Long> found(String json, String title) {
        return found(json, name -> key(name).equals(key(title)), part -> true);
    }

    /** @param wanted says it of a title, fits of all that the answer tells about the video */
    private static Map<String, Long> found(String json, Predicate<String> wanted, Predicate<String> fits) {
        Map<String, Long> out = new LinkedHashMap<>();
        String[] results = RESULT.split(json);
        for (int i = 1; i < results.length; i++) {
            Matcher id = ID.matcher(results[i]), name = TITLE.matcher(results[i]), length = LENGTH.matcher(results[i]);
            if (!id.find() || !name.find() || !length.find()) continue;   // live, or not out yet
            long seconds = 0;
            for (String part : length.group(1).split(":")) seconds = seconds * 60 + Integer.parseInt(part);
            if (wanted.test(plain(name.group(1))) && fits.test(results[i])) out.put(id.group(1), seconds * 1000);
        }
        return out;
    }

    /** The first of these videos that is as long as the one that plays, or null. */
    static String choose(Map<String, Long> found, long durationMs) {
        for (Map.Entry<String, Long> video : found.entrySet()) {
            if (Math.abs(video.getValue() - durationMs) <= NowPlaying.SAME_LENGTH_MS) return video.getKey();
        }
        return null;
    }

    /** A title without spaces, capitals and signs that nobody sees: apps and pages differ in those. */
    static String key(String title) {
        return NOT_SEEN.matcher(title).replaceAll("").toLowerCase(Locale.ROOT);
    }

    /** The text of a JSON string. */
    private static String plain(String json) {
        Matcher m = ESCAPE.matcher(json);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String c = m.group(1) == null ? m.group(2) : String.valueOf((char) Integer.parseInt(m.group(1), 16));
            m.appendReplacement(out, Matcher.quoteReplacement(c));
        }
        return m.appendTail(out).toString();
    }

    /** Whether anybody would see this change. */
    static boolean differ(int[] a, int[] b) {
        for (int i = 0; i < a.length; i++) {
            for (int bits = 0; bits < 24; bits += 8) {
                if (Math.abs((a[i] >> bits & 255) - (b[i] >> bits & 255)) > SEEN) return true;
            }
        }
        return false;
    }

    /** A map that forgets what nobody has asked for the longest. */
    private static <T> Map<String, T> newest(int most) {
        return new LinkedHashMap<String, T>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, T> oldest) {
                return size() > most;
            }
        };
    }
}
