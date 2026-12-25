package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pictures above the first row: the newest trailers or episodes for the selected tile (config.xml, shelf_feeds).
 * They come from the public video list YouTube has for every channel, so there is no account and no key. What was
 * found stays in files/shelf (one list per channel, one picture per video): Home shows it at once, and also when the
 * internet is down.
 */
final class Shelf {
    /** Videos on one tile, and videos remembered per channel: enough for every teledrama of one evening. */
    static final int MAX = 18;
    /** A list younger than this is not asked for again; one that failed is tried again after RETRY_MS. */
    private static final long FRESH_MS = 3 * 3600_000L, RETRY_MS = 5 * 60_000L;
    private static final int TRIES = 3;
    private static final long PAUSE_MS = 2_000L;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    /** The question of YouTube's own mobile page: small and quick. The public feed (LIST) says "try later" to most
     *  questions since December 2026, so it is only asked when the page's answer cannot be read. */
    private static final String PAGE = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false";
    private static final String QUESTION = "{\"context\":{\"client\":{\"clientName\":\"MWEB\","
            + "\"clientVersion\":\"2.20261201.00.00\",\"hl\":\"en\"}},\"browseId\":\"VL%s\"}";
    private static final String LIST = "https://www.youtube.com/feeds/videos.xml?playlist_id=";
    private static final String PICTURE = "https://i.ytimg.com/vi/";
    private static final Pattern ID = Pattern.compile("[\\w-]{11}");
    /** What a title must say for its video to be shown. */
    private static final Pattern KIND = Pattern.compile("\\b(trailer|teaser|episode \\d+)\\b", Pattern.CASE_INSENSITIVE);
    /** "Name | Official Trailer | Netflix" and "Name - Launch Trailer | PS5 Games" (the last dash). */
    private static final Pattern BAR = Pattern.compile("\\s*\\|\\s*"), DASH = Pattern.compile("(.+)\\s[-\u2013\u2014]\\s(.+)");
    /** The parts of one video in the page's answer. */
    private static final String STRING = "\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\"";
    private static final Pattern PAGE_ID = Pattern.compile("/vi/([\\w-]{11})/"),
            PAGE_TITLE = Pattern.compile("\"lockupMetadataViewModel\":\\{\"title\":\\{\"content\":" + STRING),
            PAGE_CHANNEL = Pattern.compile("\"text\":\\{\"content\":" + STRING),
            PAGE_AGE = Pattern.compile("\"(\\d+) (second|minute|hour|day|week|month|year)s? ago\""),
            ESCAPE = Pattern.compile("\\\\(?:u([0-9a-fA-F]{4})|(.))");

    /** One video. */
    static final class Item {
        final String id, date, channel, title;
        /** "3 Body Problem: Season 2" of "3 Body Problem: Season 2 | Official Trailer | Netflix". */
        final String name;
        /** What the video is and whose it is: "Official Trailer \u00B7 Netflix". */
        final String note;

        Item(String id, String date, String channel, String title) {
            this.id = id;
            this.date = date;
            this.channel = channel;
            this.title = title;
            String[] parts = BAR.split(title);
            String first = parts.length > 0 ? parts[0].trim() : "", kind = "";
            for (int i = 1; i < parts.length && kind.isEmpty(); i++) if (KIND.matcher(parts[i]).find()) kind = parts[i];
            Matcher dash = DASH.matcher(first);
            if (kind.isEmpty() && dash.matches() && KIND.matcher(dash.group(2)).find()) {
                first = dash.group(1);
                kind = dash.group(2);
            }
            kind = kind.replaceAll("\\s-\\s\\(.*\\)$", "").trim();   // "Episode 19 - (2026-12-24)"
            name = first.isEmpty() ? title : first;
            note = kind.isEmpty() ? channel : kind + "  \u00B7  " + channel;
        }

        @Override public boolean equals(Object o) { return o instanceof Item && ((Item) o).id.equals(id); }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private final File dir;
    /** Tile (a package, or the name of an input tile) and the video lists it shows. */
    private final Map<String, List<String>> feeds = new HashMap<>();
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private Map<String, List<Item>> tiles = Collections.emptyMap();   // main thread
    private volatile Item wanted;
    private volatile boolean asking;
    private long askedAt = -RETRY_MS;

    /** @param changed runs on the main thread when a tile has new videos. */
    Shelf(Context ctx, Runnable changed) {
        this.changed = changed;
        dir = new File(ctx.getFilesDir(), "shelf");
        dir.mkdirs();
        Config.packageMap(Arrays.asList(ctx.getResources().getStringArray(R.array.shelf_feeds)))
                .forEach((tile, lists) -> feeds.put(tile, Arrays.asList(lists.split("\\s+"))));
        network.execute(this::show);   // not here: Home's first frame would wait for it
    }

    /** The tile's videos, newest first; empty when it has none. */
    List<Item> items(String tile) {
        return tiles.getOrDefault(tile, Collections.emptyList());
    }

    /** Asks for what is old. Cheap when nothing is, so Home calls it on every return and once a minute. One round at a
     *  time: on a line that answers nothing a round takes long, and the next ones would queue up behind it. */
    void refresh() {
        long now = SystemClock.elapsedRealtime();
        if (asking || now - askedAt < RETRY_MS) return;
        askedAt = now;
        asking = true;
        network.execute(() -> {
            try {
                update();
            } finally {
                asking = false;
            }
        });
    }

    /** Reads a picture away from the main thread, straight into graphics memory, and hands it over on the main
     *  thread: null when the file is gone or broken. A picture nobody waits for any more is skipped. */
    void picture(Item item, Consumer<Bitmap> done) {
        wanted = item;
        decoder.execute(() -> {
            if (wanted != item) return;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inMutable = true;
            Bitmap bitmap = softEdges(BitmapFactory.decodeFile(picture(item).getPath(), options));
            main.post(() -> done.accept(bitmap));
        });
    }

    /** Fades the picture out towards the text on the left and the tiles below, once and here, so that Home only has
     *  to draw it. The result lives in the graphics memory. */
    private static Bitmap softEdges(Bitmap bitmap) {
        if (bitmap == null) return null;
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        bitmap.setHasAlpha(true);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint();
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        paint.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0, 0x1C000000, 0x80000000, 0xEB000000, 0xFF000000}, new float[]{0f, 0.14f, 0.3f, 0.48f, 0.56f},
                Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF000000, 0x78000000, 0}, new float[]{0.72f, 0.9f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        Bitmap ready = bitmap.copy(Bitmap.Config.HARDWARE, false);
        if (ready == null) return bitmap;
        bitmap.recycle();
        return ready;
    }

    void close() {
        network.shutdownNow();
        decoder.shutdownNow();
    }

    // ---- storage ---------------------------------------------------------------------------------

    private File picture(Item item) {
        return new File(dir, item.id + ".jpg");
    }

    private File list(String feed) {
        return new File(dir, feed + ".tsv");
    }

    /** Hands what is stored to the main thread. */
    private void show() {
        Map<String, List<Item>> loaded = load();
        main.post(() -> {
            tiles = loaded;
            changed.run();
        });
    }

    private Map<String, List<Item>> load() {
        Map<String, List<Item>> out = new HashMap<>();
        feeds.forEach((tile, lists) -> {
            List<Item> items = new ArrayList<>();
            for (String feed : lists) items.addAll(read(feed));
            items.removeIf(item -> !picture(item).exists());
            out.put(tile, newest(items));
        });
        return out;
    }

    private List<Item> read(String feed) {
        List<Item> out = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(list(feed).toPath())) {
                String[] f = line.split("\t", 4);
                if (f.length == 4) out.add(new Item(f[0], f[1], f[2], f[3]));
            }
        } catch (IOException ignored) {   // not fetched yet
        }
        return out;
    }

    /** Never leaves half a file behind: the TV can lose power at any moment. */
    private static void write(File file, byte[] data) throws IOException {
        File part = new File(file.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(data);
            out.getFD().sync();   // or a power cut leaves an empty file under the final name
        }
        if (!part.renameTo(file)) throw new IOException("Cannot write " + file);
    }

    // ---- network ---------------------------------------------------------------------------------

    private void update() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        boolean news = false;
        Set<String> used = new HashSet<>();
        for (List<String> lists : feeds.values()) {
            for (String feed : lists) {
                List<Item> items = read(feed);
                long age = System.currentTimeMillis() - list(feed).lastModified();
                if (age < 0 || age > FRESH_MS) {
                    try {
                        // A channel's list is short and trailers drop out of it fast, so the remembered ones stay in.
                        // They stand first: "2 hours ago" of then is more exact than "1 day ago" of now.
                        List<Item> all = new ArrayList<>(items);
                        all.addAll(ask(feed));
                        items = newest(all);
                        StringBuilder lines = new StringBuilder();
                        for (Item i : items) {
                            used.add(i.id + ".jpg");   // first: if a later one fails, the next round has this one already
                            fetchPicture(i);
                            lines.append(i.id).append('\t').append(i.date).append('\t').append(i.channel).append('\t')
                                    .append(i.title).append('\n');
                        }
                        write(list(feed), lines.toString().getBytes(StandardCharsets.UTF_8));
                        news = true;
                    } catch (IOException e) {   // the old list stays; the next round asks again
                        items = read(feed);
                    }
                }
                for (Item i : items) used.add(i.id + ".jpg");
                if (network.isShutdown()) return;   // Home was closed; a new one may be loading the same lists
            }
        }
        if (!news) return;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.getName().endsWith(".jpg") && !used.contains(f.getName())) f.delete();
        show();
    }

    private static List<Item> ask(String feed) throws IOException {
        try {
            return parsePage(text(get(PAGE, String.format(QUESTION, feed), TRIES)), Instant.now().getEpochSecond());
        } catch (IOException noAnswer) {
            return parse(text(get(LIST + feed, null, TRIES)));
        }
    }

    private static String text(byte[] data) {
        return new String(data, StandardCharsets.UTF_8);
    }

    /** The large picture; a video without one (rare) is simply not shown (load). */
    private void fetchPicture(Item item) throws IOException {
        File file = picture(item);
        if (file.exists()) return;
        for (String size : new String[]{"maxresdefault", "hq720"}) {
            try {
                write(file, get(PICTURE + item.id + "/" + size + ".jpg", null, 1));
                return;
            } catch (java.io.FileNotFoundException noSuchSize) {   // 404
            }
        }
    }

    /** @param question sent along (JSON), or null for a plain address. */
    private static byte[] get(String url, String question, int tries) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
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
                try (InputStream in = c.getInputStream()) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
                    byte[] buffer = new byte[16 * 1024];
                    for (int n; (n = in.read(buffer)) > 0; ) {
                        out.write(buffer, 0, n);
                        if (out.size() > MAX_BYTES) throw new IOException("Too large: " + url);
                    }
                    return out.toByteArray();
                }
            } catch (IOException e) {
                if (attempt >= tries) throw e;
                SystemClock.sleep(PAUSE_MS);
            }
        }
    }

    // ---- plain functions (ShelfTest) --------------------------------------------------------------

    /** A trailer or an episode, and not the violent cut: this is a family TV. */
    private static boolean fits(String id, String title) {
        return ID.matcher(id).matches() && KIND.matcher(title).find()   // the id becomes a file name
                && !title.toLowerCase(Locale.ROOT).contains("red band");
    }

    /**
     * The trailers and episodes in the page's answer. It names no time but an age ("13 hours ago"), so the time is
     * reckoned from now (seconds since 1970), and the list's own order, newest first, is kept. A video without an age
     * is a premiere that nobody can watch yet.
     */
    static List<Item> parsePage(String json, long now) throws IOException {
        List<Item> out = new ArrayList<>();
        String[] entries = json.split("\"lockupViewModel\":");
        boolean read = false;
        long last = now;
        for (int i = 1; i < entries.length; i++) {
            Matcher id = PAGE_ID.matcher(entries[i]), title = PAGE_TITLE.matcher(entries[i]);
            Matcher channel = PAGE_CHANNEL.matcher(entries[i]), age = PAGE_AGE.matcher(entries[i]);
            if (!id.find() || !title.find() || !channel.find()) continue;
            read = true;
            if (!age.find()) continue;
            long unit = ChronoUnit.valueOf(age.group(2).toUpperCase(Locale.ROOT) + "S").getDuration().getSeconds();
            last = Math.min(last - 1, now - Long.parseLong(age.group(1)) * unit);
            String name = plain(title.group(1));
            if (fits(id.group(1), name)) {
                out.add(new Item(id.group(1), Instant.ofEpochSecond(last).toString(),
                        plain(channel.group(1)).replaceFirst("^(.+) and \\1 .*", "$1"), name));   // "TV Derana and TV Derana LIVE"
            }
        }
        if (!read) throw new IOException("No videos in the answer");
        return out;
    }

    /** The text of a JSON string. */
    private static String plain(String json) {
        Matcher m = ESCAPE.matcher(json);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String c = m.group(1) == null ? m.group(2) : String.valueOf((char) Integer.parseInt(m.group(1), 16));
            m.appendReplacement(out, Matcher.quoteReplacement(c));
        }
        return m.appendTail(out).toString().replaceAll("\\s+", " ").trim();
    }

    /** The trailers and episodes of the public feed. */
    static List<Item> parse(String xml) {
        List<Item> out = new ArrayList<>();
        String[] entries = xml.split("<entry>");
        for (int i = 1; i < entries.length; i++) {
            String id = tag(entries[i], "yt:videoId"), title = tag(entries[i], "title");
            if (!fits(id, title)) continue;
            Item item = new Item(id, tag(entries[i], "published"), tag(entries[i], "name"), title);
            if (!out.contains(item)) out.add(item);
        }
        return out;
    }

    private static String tag(String entry, String name) {
        int from = entry.indexOf("<" + name + ">"), to = entry.indexOf("</" + name + ">");
        if (from < 0 || to < from) return "";
        return entry.substring(from + name.length() + 2, to).replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
                .replaceAll("\\s+", " ").trim();
    }

    /** The newest videos, each once (the first one named wins). */
    static List<Item> newest(List<Item> items) {
        List<Item> out = new ArrayList<>(new LinkedHashSet<>(items));
        out.sort((a, b) -> b.date.compareTo(a.date));
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }
}
