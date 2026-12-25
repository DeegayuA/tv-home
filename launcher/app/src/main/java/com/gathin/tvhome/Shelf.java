package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
    static final int MAX = 12;
    /** A list younger than this is not asked for again; one that failed is tried again after RETRY_MS. */
    private static final long FRESH_MS = 3 * 3600_000L, RETRY_MS = 5 * 60_000L;
    /** YouTube answers "try later" to about every second question. */
    private static final int TRIES = 6;
    private static final long PAUSE_MS = 2_000L;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    private static final String LIST = "https://www.youtube.com/feeds/videos.xml?playlist_id=";
    private static final String PICTURE = "https://i.ytimg.com/vi/";
    private static final Pattern ID = Pattern.compile("[\\w-]{11}");
    /** What a title must say for its video to be shown. */
    private static final Pattern KIND = Pattern.compile("\\b(trailer|teaser|episode \\d+)\\b", Pattern.CASE_INSENSITIVE);
    /** "Name | Official Trailer | Netflix" and "Name - Launch Trailer | PS5 Games" (the last dash). */
    private static final Pattern BAR = Pattern.compile("\\s*\\|\\s*"), DASH = Pattern.compile("(.+)\\s[-\u2013\u2014]\\s(.+)");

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
    private volatile Map<String, List<Item>> tiles;
    private volatile Item wanted;
    private long askedAt = -RETRY_MS;

    /** @param changed runs on the main thread when a tile has new videos. */
    Shelf(Context ctx, Runnable changed) {
        this.changed = changed;
        dir = new File(ctx.getFilesDir(), "shelf");
        dir.mkdirs();
        Config.packageMap(Arrays.asList(ctx.getResources().getStringArray(R.array.shelf_feeds)))
                .forEach((tile, lists) -> feeds.put(tile, Arrays.asList(lists.split("\\s+"))));
        tiles = load();
    }

    /** The tile's videos, newest first; empty when it has none. */
    List<Item> items(String tile) {
        return tiles.getOrDefault(tile, Collections.emptyList());
    }

    /** Asks for what is old. Cheap when nothing is, so Home calls it on every return and once a minute. */
    void refresh() {
        long now = SystemClock.elapsedRealtime();
        if (now - askedAt < RETRY_MS) return;
        askedAt = now;
        network.execute(this::update);
    }

    /** Reads a picture away from the main thread, straight into graphics memory, and hands it over on the main
     *  thread: null when the file is gone or broken. A picture nobody waits for any more is skipped. */
    void picture(Item item, Consumer<Bitmap> done) {
        wanted = item;
        decoder.execute(() -> {
            if (wanted != item) return;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inPreferredConfig = Bitmap.Config.HARDWARE;
            Bitmap bitmap = BitmapFactory.decodeFile(picture(item).getPath(), options);
            main.post(() -> done.accept(bitmap));
        });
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
                        String xml = new String(get(LIST + feed, TRIES), StandardCharsets.UTF_8);
                        // A channel's list is short and trailers drop out of it fast, so the remembered ones stay in.
                        List<Item> all = parse(xml);
                        all.addAll(items);
                        items = newest(all);
                        StringBuilder lines = new StringBuilder();
                        for (Item i : items) {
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
                if (Thread.interrupted()) return;   // Home was closed
            }
        }
        if (!news) return;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.getName().endsWith(".jpg") && !used.contains(f.getName())) f.delete();
        Map<String, List<Item>> loaded = load();
        main.post(() -> {
            tiles = loaded;
            changed.run();
        });
    }

    /** The large picture; a video without one (rare) is simply not shown (load). */
    private void fetchPicture(Item item) throws IOException {
        File file = picture(item);
        if (file.exists()) return;
        for (String size : new String[]{"maxresdefault", "hq720"}) {
            try {
                write(file, get(PICTURE + item.id + "/" + size + ".jpg", 1));
                return;
            } catch (java.io.FileNotFoundException noSuchSize) {   // 404
            }
        }
    }

    private static byte[] get(String url, int tries) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(8_000);
                c.setReadTimeout(10_000);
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

    /** The videos of one list that are trailers or episodes. */
    static List<Item> parse(String xml) {
        List<Item> out = new ArrayList<>();
        String[] entries = xml.split("<entry>");
        for (int i = 1; i < entries.length; i++) {
            String id = tag(entries[i], "yt:videoId"), title = tag(entries[i], "title");
            // The id becomes a file name, so nothing but an id gets through.
            if (!ID.matcher(id).matches() || !KIND.matcher(title).find()) continue;
            if (title.toLowerCase(Locale.ROOT).contains("red band")) continue;   // the violent cut; this is a family TV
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
