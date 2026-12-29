package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.BitmapShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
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
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pictures above the first row: what the selected tile suggests (config.xml, shelf_feeds). Four kinds of lists:
 * the newest trailers or episodes of a YouTube channel (from the public list every channel has, so there is no account
 * and no key), the newest videos of the channels that are watched most on this TV (WATCHED), what an app suggests
 * itself (OWN, see OwnLists), and what this country watches most on Netflix (TOP_TEN). What is liked here stands in
 * front (Taste). What was found stays in files/shelf (one file per list, one per picture): Home shows it at once, and
 * also when the internet is down.
 */
final class Shelf {
    /** Videos on one tile, and videos remembered per channel: enough for every teledrama of one evening. */
    static final int MAX = 18;
    /** Of an app's own suggestions. */
    private static final int OWN_MOST = 14;
    /** Lists that are no YouTube channel. */
    static final String WATCHED = "watched", OWN = "own", TOP_TEN = "top10";
    /** A channel's list without its short clips is called like the channel, with this in place of "UC". */
    private static final String CHANNEL_LIST = "UULF";
    /** In front of a channel's list: also videos that are neither a trailer nor an episode. */
    private static final String ALL = "+";
    /** The channels that are watched most, the newest videos of each, and how many days a video counts as new. */
    private static final int CHANNELS = 6, PER_CHANNEL = 3, NEW_DAYS = 21;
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
    /** Which of YouTube's suggestions are Shorts. Only for the background thread. */
    private final Map<String, Boolean> shorts = new HashMap<>();
    private static final String PICTURE = "https://i.ytimg.com/vi/";
    private static final Pattern ID = Pattern.compile("[\\w-]{11}");
    /** What a title must say for its video to be shown. */
    private static final Pattern KIND = Pattern.compile("\\b(trailer|teaser|episode \\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern EPISODE = Pattern.compile("\\bepisode \\d+\\b", Pattern.CASE_INSENSITIVE);
    /** "Name | Official Trailer | Netflix" and "Name - Launch Trailer | PS5 Games" (the last dash). */
    private static final Pattern BAR = Pattern.compile("\\s*\\|\\s*"), DASH = Pattern.compile("(.+)\\s[-\u2013\u2014]\\s(.+)");
    /** The parts of one video in the page's answer. */
    static final String STRING = "\"([^\"\\\\]*+(?:\\\\.[^\"\\\\]*+)*+)\"";
    private static final Pattern PAGE_ID = Pattern.compile("/vi/([\\w-]{11})/"),
            PAGE_TITLE = Pattern.compile("\"lockupMetadataViewModel\":\\{\"title\":\\{\"content\":" + STRING),
            PAGE_CHANNEL = Pattern.compile("\"text\":\\{\"content\":" + STRING),
            PAGE_AGE = Pattern.compile("\"(\\d+) (second|minute|hour|day|week|month|year)s? ago\""),
            ESCAPE = Pattern.compile("\\\\(?:u([0-9a-fA-F]{4})|(.))");

    /** One video, film or series. */
    static final class Item {
        final String id, date, channel, title;
        /** What opens it and the address of its picture; both empty for a video on YouTube, where the id is enough. */
        final String link, picture;
        /** "3 Body Problem: Season 2" of "3 Body Problem: Season 2 | Official Trailer | Netflix". */
        final String name;
        /** What the video is and whose it is: "Official Trailer \u00B7 Netflix". */
        final String note;
        /** What it is about, for Taste. */
        final String about;

        Item(String id, String date, String channel, String title) {
            this(id, date, channel, title, "", "", "", "");
        }

        /** @param note empty: made from the title */
        Item(String id, String date, String channel, String title, String link, String picture, String note, String about) {
            this.id = id;
            this.date = date;
            this.channel = channel;
            this.title = title;
            this.link = link;
            this.picture = picture;
            this.about = about;
            if (!link.isEmpty()) {   // an app's own name for it
                name = title;
                this.note = note;
                return;
            }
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
            this.note = !note.isEmpty() ? note : kind.isEmpty() ? channel : kind + "  \u00B7  " + channel;
        }

        /** One line of a list's file. */
        String line() {
            return String.join("\t", id, date, channel, title, link, picture, note, about) + "\n";
        }

        /** The other way round; null for a damaged line. */
        static Item of(String line) {
            String[] f = line.split("\t", 8);
            return f.length == 8 ? new Item(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7])
                    : f.length == 4 ? new Item(f[0], f[1], f[2], f[3]) : null;   // from an older version
        }

        @Override public boolean equals(Object o) { return o instanceof Item && ((Item) o).id.equals(id); }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private final Context ctx;
    private final File dir;
    /** Tile (a package, or the kind of an input tile) and the lists it shows. */
    private final Map<String, List<String>> feeds = new ConcurrentHashMap<>();
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = worker();
    private final ExecutorService decoder = worker();
    private Map<String, List<Item>> tiles = Collections.emptyMap();   // main thread
    private Set<Item> liked = Collections.emptySet();   // main thread
    /** The YouTube channel a video is from ("UC..."), by the video's id. Main thread. */
    private Map<String, String> channels = Collections.emptyMap();
    private volatile Item wanted;
    private volatile boolean asking;
    private long askedAt = -RETRY_MS;

    /**
     * @param dock    the packages of the first row: one without lists of its own shows what its app suggests
     * @param changed runs on the main thread when a tile has something new
     */
    Shelf(Context ctx, List<String> dock, Runnable changed) {
        this.ctx = ctx;
        this.changed = changed;
        dir = new File(ctx.getFilesDir(), "shelf");
        dir.mkdirs();
        here(Config.packageMap(Arrays.asList(ctx.getResources().getStringArray(R.array.shelf_feeds))), country())
                .forEach((tile, lists) -> {
                    if (!tile.contains(".") || installed(tile)) feeds.put(tile, Arrays.asList(lists.split("\\s+")));
                });
        for (String app : dock) if (app.contains(".")) feeds.putIfAbsent(app, Collections.singletonList(OWN));
        network.execute(this::show);   // not here: Home's first frame would wait for it
    }

    private boolean installed(String app) {
        try {
            ctx.getPackageManager().getPackageInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException no) {
            return false;
        }
    }

    /** The tile is in the first row now, whoever put it there: from now on it shows what its app suggests. */
    void add(String tile) {
        if (tile == null || !tile.contains(".") || feeds.putIfAbsent(tile, Collections.singletonList(OWN)) != null) return;
        askedAt = -RETRY_MS;
        refresh();
    }

    /** For an app that suggests nothing: a picture made of its own banner, or of its icon and colour, so that no tile of
     *  the first row leaves the screen black. */
    void poster(Drawable art, int colour, BiConsumer<Bitmap, int[]> done) {
        Drawable.ConstantState state = art.getConstantState();
        Drawable mine = state == null ? art : state.newDrawable(ctx.getResources()).mutate();   // the tile goes on using its own
        wanted = null;
        decoder.execute(() -> {
            int w = 1280, h = 720;
            Bitmap plain = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(plain);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new RadialGradient(w * 0.74f, h * 0.41f, w * 0.7f, 0xFF000000 | colour, 0xFF08090B, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            boolean banner = mine.getIntrinsicWidth() > mine.getIntrinsicHeight() * 1.3f;
            int wide = banner ? AppAdapter.POSTER_W_PX : 240, high = banner ? AppAdapter.POSTER_H_PX : 240, left = (int) (w * 0.74f) - wide / 2, top = (int) (h * 0.43f) - high / 2;   // clear of the round buttons
            Bitmap sharp = Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888);
            mine.setBounds(0, 0, wide, high);
            mine.draw(new Canvas(sharp));
            if (banner) {   // the same picture behind it, as large as the screen and quite out of focus
                paint.setShader(null);
                paint.setAlpha(150);
                Bitmap soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(sharp, 4, 3, true), 40, 24, true);
                canvas.drawBitmap(soft, null, new Rect(0, 0, w, h), paint);
                paint.setAlpha(255);
            }
            BitmapShader card = new BitmapShader(sharp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix place = new Matrix();
            place.setTranslate(left, top);
            card.setLocalMatrix(place);
            paint.setShader(card);
            canvas.drawRoundRect(left, top, left + wide, top + high, 28, 28, paint);
            int[] colours = LightColors.of(plain);
            Bitmap ready = softEdges(plain);
            main.post(() -> done.accept(ready, colours));
        });
    }

    /** What the tile suggests, the best first; empty when it has nothing. */
    List<Item> items(String tile) {
        return tiles.getOrDefault(tile, Collections.emptyList());
    }

    /** Something this TV's people often watch, and new: Home says "For you". */
    boolean isLiked(Item item) {
        return liked.contains(item);
    }

    /** The YouTube channel it is from ("UC..."), or null when that is not known. */
    String channelId(Item item) {
        return channels.get(item.id);
    }

    /** Somebody opened it, or went on to the next one without opening it. */
    void learn(Item item, boolean opened) {
        network.execute(() -> {
            Taste.of(ctx).learn(item, LocalDateTime.now(), opened);
            if (opened) show();   // the app covers Home now, so nothing jumps
        });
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

    /** Reads a picture away from the main thread, straight into graphics memory, and hands it over on the main thread
     *  with its three colours for the lights: null when the file is gone or broken. A picture nobody waits for any more
     *  is skipped. */
    void picture(Item item, BiConsumer<Bitmap, int[]> done) {
        wanted = item;
        decoder.execute(() -> {
            if (wanted != item) return;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inMutable = true;
            options.inSampleSize = Math.max(1, size(picture(item))[0] / 1280);
            Bitmap plain = BitmapFactory.decodeFile(picture(item).getPath(), options);
            int[] colours = plain == null ? null : LightColors.of(plain);   // before its edges fade
            Bitmap bitmap = softEdges(plain);
            main.post(() -> done.accept(bitmap, colours));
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

    /** One thread. What still comes after close() is left out: Home may have asked for a picture just before it went. */
    private static ExecutorService worker() {
        return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), new ThreadPoolExecutor.DiscardPolicy());
    }

    void close() {
        network.shutdownNow();
        decoder.shutdownNow();
    }

    // ---- storage ---------------------------------------------------------------------------------

    private File picture(Item item) {
        return new File(dir, item.id + ".jpg");
    }

    /** Width and height, -1 for a file that is no picture. */
    private static int[] size(File picture) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(picture.getPath(), options);
        return new int[]{options.outWidth, options.outHeight};
    }

    /** Every app has its own list, all other lists are the same on every tile. */
    private File list(String tile, String feed) {
        return new File(dir, (feed.equals(OWN) ? OWN + " " + tile : feed) + ".tsv");
    }

    /** Hands what is stored to the main thread. */
    private void show() {
        Taste taste = Taste.of(ctx);
        LocalDateTime now = LocalDateTime.now();
        Map<String, List<Item>> loaded = new HashMap<>();
        Map<String, String> from = new HashMap<>();
        Set<Item> known = new HashSet<>();
        feeds.forEach((tile, lists) -> {
            Map<String, List<Item>> found = new LinkedHashMap<>();
            Set<Item> chosen = new HashSet<>();
            for (String feed : lists) {
                List<Item> items = read(tile, feed);
                items.removeIf(item -> !picture(item).exists());
                found.put(feed, items);
                if (feed.contains(CHANNEL_LIST)) {
                    for (Item item : items) from.put(item.id, "UC" + feed.substring(feed.indexOf(CHANNEL_LIST) + CHANNEL_LIST.length()));
                } else {
                    chosen.addAll(items);
                }
            }
            List<Item> row = taste.order(row(found), chosen, now);
            if (row.size() > MAX) row = new ArrayList<>(row.subList(0, MAX));
            for (Item item : row) if (taste.liked(item, now)) known.add(item);
            loaded.put(tile, row);
        });
        main.post(() -> {
            tiles = loaded;
            liked = known;
            channels = from;
            changed.run();
        });
    }

    private List<Item> read(String tile, String feed) {
        List<Item> out = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(list(tile, feed).toPath())) {
                Item item = Item.of(line);
                if (item != null) out.add(item);
            }
        } catch (IOException ignored) {   // not fetched yet
        }
        return out;
    }

    /** Never leaves half a file behind: the TV can lose power at any moment. */
    static void write(File file, byte[] data) throws IOException {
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
        Map<String, List<Item>> own = OwnLists.read(ctx);
        long installed = 0;   // a new version may read more out of a list
        try {
            installed = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).lastUpdateTime;
        } catch (PackageManager.NameNotFoundException ourselves) {
        }
        for (Map.Entry<String, List<String>> tile : feeds.entrySet()) {
            for (String feed : tile.getValue()) {
                File file = list(tile.getKey(), feed);
                List<Item> items = read(tile.getKey(), feed);
                long age = System.currentTimeMillis() - file.lastModified();
                if (feed.equals(OWN) || age < 0 || age > FRESH_MS || file.lastModified() < installed) {
                    try {
                        List<Item> fresh = feed.equals(OWN) ? withoutShorts(own.getOrDefault(tile.getKey(), Collections.emptyList()))
                                : feed.equals(TOP_TEN) ? topTen() : feed.equals(WATCHED) ? watched() : channel(items, feed);
                        StringBuilder lines = new StringBuilder();
                        for (Item i : fresh) {
                            used.add(i.id + ".jpg");   // first: if a later one fails, the next round has this one already
                            fetchPicture(i);
                            lines.append(i.line());
                        }
                        byte[] data = lines.toString().getBytes(StandardCharsets.UTF_8);
                        items = fresh;
                        // An app's list is read every time, but it seldom changes.
                        if (!feed.equals(OWN) || !file.exists() || !Arrays.equals(data, Files.readAllBytes(file.toPath()))) {
                            write(file, data);
                            news = true;
                        }
                    } catch (IOException e) {   // the old list stays; the next round asks again
                    }
                }
                for (Item i : items) used.add(i.id + ".jpg");
                if (network.isShutdown()) return;   // Home was closed; a new one may be loading the same lists
            }
            if (news) show();   // not at the end: on a slow line that takes minutes
        }
        if (!news) return;
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.getName().endsWith(".jpg") && !used.contains(f.getName())) f.delete();
    }

    /** YouTube suggests its Shorts among the films, and does not mark them. */
    private List<Item> withoutShorts(List<Item> suggested) throws IOException {
        List<Item> out = new ArrayList<>();
        for (Item i : suggested) {
            if (out.size() == OWN_MOST) break;
            if (i.link.isEmpty() && !shorts.containsKey(i.id)) shorts.put(i.id, isShort(i.id));
            if (!i.link.isEmpty() || !shorts.get(i.id)) out.add(i);
        }
        return out;
    }

    /** The address of a Short leads to a page; for every other video YouTube points to its usual page instead. */
    private static boolean isShort(String id) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://www.youtube.com/shorts/" + id).openConnection();
        c.setRequestMethod("HEAD");
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(8_000);
        c.setReadTimeout(10_000);
        try {
            return c.getResponseCode() == HttpURLConnection.HTTP_OK;
        } finally {
            c.disconnect();
        }
    }

    /** A channel's list is short and trailers drop out of it fast, so the remembered ones stay in. They stand first:
     *  "2 hours ago" of then is more exact than "1 day ago" of now. */
    private static List<Item> channel(List<Item> known, String feed) throws IOException {
        List<Item> all = new ArrayList<>(known);
        all.addAll(feed.startsWith(ALL) ? ask(feed.substring(ALL.length()), true) : ask(feed, false));
        return newest(all);
    }

    /** The newest videos of the channels that are watched most here, as a subscription would show them. */
    private List<Item> watched() throws IOException {
        List<Item> out = new ArrayList<>();
        String oldest = Instant.now().minus(NEW_DAYS, ChronoUnit.DAYS).toString();
        for (String channel : Taste.of(ctx).channels(CHANNELS, LocalDateTime.now())) {
            int from = out.size();
            for (Item i : ask(CHANNEL_LIST + channel.substring(2), true)) {
                if (out.size() - from == PER_CHANNEL || i.date.compareTo(oldest) < 0) break;
                out.add(new Item(i.id, i.date, i.channel, i.title, "", "", ctx.getString(R.string.shelf_new_from, i.channel), ""));
            }
        }
        return newest(out);
    }

    /** "LK". The time zone knows the country. The language does not: many TVs run in American English. */
    static String country() {
        String zone = android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().getID());
        return zone.length() == 2 ? zone : Locale.getDefault().getCountry();   // "001": the TV has only a time, no place
    }

    /** The lists of every tile in this country: "tv@LK" stands in place of "tv" there, and nowhere else. */
    static Map<String, String> here(Map<String, String> all, String country) {
        Map<String, String> out = new HashMap<>();
        all.forEach((tile, lists) -> {
            int at = tile.indexOf('@');
            if (at < 0) out.putIfAbsent(tile, lists);
            else if (tile.substring(at + 1).equals(country)) out.put(tile.substring(0, at), lists);
        });
        return out;
    }

    /** The most watched films and series in the country the TV stands in, one of each in turn. */
    private List<Item> topTen() throws IOException {
        Locale country = new Locale("", country());
        String page = TopTen.PAGE + "/" + TopTen.place(country.getDisplayCountry(Locale.ENGLISH));
        List<Item> films = topTen(page, country), series = topTen(page + "/tv", country), out = new ArrayList<>();
        for (int i = 0; i < Math.max(films.size(), series.size()); i++) {
            if (i < films.size()) out.add(films.get(i));
            if (i < series.size()) out.add(series.get(i));
        }
        return out;
    }

    private List<Item> topTen(String address, Locale country) throws IOException {
        String page = text(get(address, null, TRIES));
        String where = TopTen.isWorld(page) ? ctx.getString(R.string.shelf_the_world) : country.getDisplayCountry();
        return TopTen.parse(page, ctx.getString(R.string.shelf_film, where), ctx.getString(R.string.shelf_series, where));
    }

    /** @param all also videos that are neither a trailer nor an episode */
    private static List<Item> ask(String feed, boolean all) throws IOException {
        try {
            return parsePage(text(get(PAGE, String.format(QUESTION, feed), TRIES)), Instant.now().getEpochSecond(), all);
        } catch (IOException noAnswer) {
            return parse(text(get(LIST + feed, null, TRIES)), all);
        }
    }

    private static String text(byte[] data) {
        return new String(data, StandardCharsets.UTF_8);
    }

    /** The large picture; a video without one (rare) is simply not shown. */
    private void fetchPicture(Item item) throws IOException {
        File file = picture(item);
        if (file.exists()) return;
        if (!item.picture.isEmpty()) {
            try {
                write(file, get(item.picture, null, 1));
            } catch (IOException gone) {   // one picture of an app's list: the others can still come
                return;
            }
            int[] size = size(file);
            if (size[0] < 480 || size[0] < size[1] * 1.4f) file.delete();   // a poster on end, or a small logo
            return;
        }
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

    /**
     * What a tile shows: first the lists that are made for these people or this country, in their own order, then the
     * trailers and episodes of all channels, the newest first. A series or film stands there once, with its newest
     * episode or trailer; the others are on the page with all episodes.
     */
    static List<Item> row(Map<String, List<Item>> lists) {
        List<Item> front = new ArrayList<>(), channels = new ArrayList<>(), out = new ArrayList<>();
        lists.forEach((feed, items) -> (feed.startsWith("UU") ? channels : front).addAll(items));
        channels.sort((a, b) -> b.date.compareTo(a.date));
        front.addAll(channels);
        Set<String> names = new HashSet<>();
        for (Item i : new LinkedHashSet<>(front)) if (names.add(i.name.toLowerCase(Locale.ROOT))) out.add(i);
        return out;
    }

    /** Opens a video in YouTube's app for the TV, or on a TV without it in whatever plays such a link. */
    static Intent play(Context ctx, String id, String title) {
        TubeColours.opened(id, title);
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id))
                .setPackage("com.google.android.youtube.tv");
        return ctx.getPackageManager().resolveActivity(intent, 0) != null ? intent : intent.setPackage(null);
    }

    /** One of many on YouTube: Home offers all of them. */
    static boolean isEpisode(Item item) {
        return item.link.isEmpty() && EPISODE.matcher(item.title).find();
    }

    /** A trailer or an episode, and not the violent cut: this is a family TV. */
    private static boolean fits(String id, String title, boolean all) {
        return ID.matcher(id).matches() && (all || KIND.matcher(title).find())   // the id becomes a file name
                && !title.toLowerCase(Locale.ROOT).contains("red band");
    }

    /**
     * The trailers and episodes in the page's answer. It names no time but an age ("13 hours ago"), so the time is
     * reckoned from now (seconds since 1970), and the list's own order, newest first, is kept. A video without an age
     * is a premiere that nobody can watch yet.
     */
    static List<Item> parsePage(String json, long now) throws IOException {
        return parsePage(json, now, false);
    }

    /** @param all also videos that are neither a trailer nor an episode */
    static List<Item> parsePage(String json, long now, boolean all) throws IOException {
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
            if (fits(id.group(1), name, all)) {
                out.add(new Item(id.group(1), Instant.ofEpochSecond(last).toString(),
                        plain(channel.group(1)).replaceFirst("^(.+) and \\1 .*", "$1"), name));   // "TV Derana and TV Derana LIVE"
            }
        }
        if (!read) throw new IOException("No videos in the answer");
        return out;
    }

    /** The text of a JSON string. */
    static String plain(String json) {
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
        return parse(xml, false);
    }

    private static List<Item> parse(String xml, boolean all) {
        List<Item> out = new ArrayList<>();
        String[] entries = xml.split("<entry>");
        for (int i = 1; i < entries.length; i++) {
            String id = tag(entries[i], "yt:videoId"), title = tag(entries[i], "title");
            if (!fits(id, title, all)) continue;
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
