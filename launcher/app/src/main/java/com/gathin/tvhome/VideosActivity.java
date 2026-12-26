package com.gathin.tvhome;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Intent;
import android.content.IntentSender;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * "My films": the films in the TV's own memory, to play and to delete, and in the same place the screen that shows
 * how to add some from a phone or a computer (VideoServer). Those can also go by themselves (FilmRules). Everything
 * slow runs on two threads, and only while this screen is up: the lists, deleting and the server on one, the still
 * pictures on the other.
 */
public final class VideosActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    /** Memory that films never fill: with less than this Android and all its apps become slow. */
    private static final long KEEP_FREE = 2_000_000_000L;
    /** The TV's own player shows films through the video chip, so 4K and HDR arrive on the screen as they are. */
    private static final ComponentName TV_PLAYER = new ComponentName("com.tcl.ui_mediaCenter",
            "com.tcl.common.mediaplayer.video.UI.VideoPlayerActivity");
    static final String VLC = "org.videolan.vlc";
    private static final int COLUMNS = 4;
    /** "Add films" and "Home servers" stand before the films. */
    private static final int TILES = 2;
    private static final int DELETE_REQUEST = 1, PLAY_REQUEST = 2;
    /** The words for FilmRules.ALL, in the same order. */
    private static final int[] RULES = {R.string.videos_rule_keep, R.string.videos_rule_watched, R.string.videos_rule_7,
            R.string.videos_rule_30, R.string.videos_rule_saver};

    /** One film. */
    private static final class Film {
        final File file;
        /** Its address in Android's own list of videos, or null while it is not in there. */
        final Uri uri;
        final long size, modified;
        /** Changes with the file, so that a film that was replaced gets a new picture. */
        final UUID id;
        /** What becomes of it, and when it goes (FilmRules). Null for a film that another app brought: that one stays. */
        String rule;
        long goes;

        Film(File file, Uri uri) {
            this.file = file;
            this.uri = uri;
            size = file.length();
            modified = file.lastModified();
            id = UUID.nameUUIDFromBytes((file.getPath() + '|' + size + '|' + modified).getBytes(StandardCharsets.UTF_8));
        }

        String title() {
            return VideoInfo.title(file.getName());
        }

        @Override public boolean equals(Object o) { return o instanceof Film && ((Film) o).id.equals(id); }
        @Override public int hashCode() { return id.hashCode(); }
    }

    /** What the card of a film shows besides its name. */
    private static final class Look {
        Bitmap picture;                    // null when none could be made
        String length = "";
        List<String> badges = Collections.emptyList();
    }

    private final ScheduledExecutorService disk = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService pictures = Executors.newSingleThreadExecutor();
    private final File movies = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
    private final File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
    /** Our own folder: the app may write here without a permission (Android 11 and later). */
    private final File dir = FilmRules.folder();
    private File cache;

    // Main thread.
    private List<Film> films = Collections.emptyList();
    /** About 1 MB each, so only those of the last cards that were on the screen. */
    private final LruCache<Film, Look> looks = new LruCache<>(40);
    private boolean resumed, looking, starting;
    /** What our own player got last, and what it has just given back because it cannot play it. */
    private Film asked, refused;
    private RecyclerView grid;
    private FilmCards cards;
    private PopupWindow panel;
    /** Runs while the screen for adding films is up, else null. */
    private ScheduledFuture<?> ticks;

    // Disk thread, for the screen that shows how to add films.
    private VideoServer server;
    /** The times of the files that were there when it opened: all others came in since. Not their names, for the phone can
     *  change those. */
    private final Set<Long> before = new HashSet<>();
    private String shownAddress;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_videos);
        cache = new File(getCacheDir(), "videos");
        grid = findViewById(R.id.videosGrid);
        grid.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        grid.setItemAnimator(null);   // a card whose picture arrives must not lose the focus
        grid.setHasFixedSize(true);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView list, int dx, int dy) {
                lookAtNext();
            }
        });
        Config config = Config.load(this);
        cards = new FilmCards(!config.animations ? 0 : config.reducedMotion ? Motion.REDUCED_MS : 160);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // First the film that was just watched is counted, then the list is read, so that its card says when it goes.
        FilmRules.front(this, getPackageName());
        AsyncTask.SERIAL_EXECUTOR.execute(() -> runOnUiThread(() -> {
            if (!isDestroyed()) load();
        }));
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        starting = false;
        if (refused != null) playElsewhere(refused);
        refused = null;
        lookAtNext();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (panel != null) panel.dismiss();
        if (ticks != null) closeAdd();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        disk.shutdown();   // what is waiting there still runs: the server stops
        pictures.shutdown();
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")   // its successor needs Android 13
    public void onBackPressed() {
        if (ticks == null) {
            super.onBackPressed();
            return;
        }
        closeAdd();
        load();
    }

    /** Menu on a film does what holding OK does. */
    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        View card = grid.getFocusedChild();
        if (keyCode == KeyEvent.KEYCODE_MENU && card != null
                && RemoteKeys.menuReleased(event.getAction(), event.getFlags()) && card.performLongClick()) return true;
        return super.onKeyUp(keyCode, event);
    }

    // ---- the list --------------------------------------------------------------------------------

    private void load() {
        disk.execute(this::read);
    }

    /** Disk thread. */
    private void read() {
        FilmRules.clean(this);
        FilmRules rules = FilmRules.of(this);
        List<Film> found = find();
        for (Film film : found) {
            if (!dir.equals(film.file.getParentFile())) continue;
            film.rule = rules.rule(film.file.getName());
            film.goes = rules.goes(film.file.getName());
        }
        Set<String> used = found.stream().map(film -> film.id.toString()).collect(Collectors.toSet());
        File[] old = cache.listFiles();
        if (old != null) for (File f : old) if (!used.contains(f.getName().replaceFirst("\\..*", ""))) f.delete();
        String free = freeForFilms();
        runOnUiThread(() -> show(found, free));
    }

    /** The films in Movies and Download that Android lets us see, the newest first. */
    private List<Film> find() {
        Uri list = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        Map<String, Film> found = new HashMap<>();
        try (Cursor c = getContentResolver().query(list, new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DATA},
                MediaStore.Video.Media.DATA + " LIKE ? OR " + MediaStore.Video.Media.DATA + " LIKE ?",
                new String[]{movies + "/%", downloads + "/%"}, null)) {
            while (c != null && c.moveToNext()) {
                found.put(c.getString(1), new Film(new File(c.getString(1)), ContentUris.withAppendedId(list, c.getLong(0))));
            }
        } catch (RuntimeException notNow) {   // no permission before Android 10, or the memory is not ready yet
        }
        File[] own = dir.listFiles();   // ours can always be read, also the one that Android has not listed yet
        if (own != null) for (File f : own) if (isVideo(f.getName())) found.putIfAbsent(f.getPath(), new Film(f, null));
        List<Film> films = new ArrayList<>(found.values());
        films.removeIf(film -> film.size == 0 || VideoInfo.arriving(film.file.getName()) != null);   // deleted, or half a film
        films.sort((a, b) -> Long.compare(b.modified, a.modified));
        return films;
    }

    private static boolean isVideo(String name) {
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        return type != null && type.startsWith("video/");
    }

    private String freeForFilms() {
        long free = Environment.getExternalStorageDirectory().getUsableSpace() - KEEP_FREE;
        return getString(R.string.videos_free, size(Math.max(0, free)));
    }

    private String size(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }

    private void show(List<Film> found, String free) {
        if (ticks != null) return;   // the screen for adding is up by now; the list is read again after it
        // The newest film is selected first. After that the same one again, or the one that took its place.
        View card = grid.getFocusedChild();
        int at = card == null ? TILES : grid.getChildAdapterPosition(card);
        if (card != null && at >= TILES && found.contains(films.get(at - TILES))) at = found.indexOf(films.get(at - TILES)) + TILES;
        // One of the two tiles stays. Past the last film it is the last one, and "Add films" when none is left.
        int selected = at < TILES ? at : found.isEmpty() ? 0 : Math.min(at, found.size() + TILES - 1);

        films = found;
        if (grid.getAdapter() == null) grid.setAdapter(cards);
        else cards.notifyDataSetChanged();
        grid.scrollToPosition(selected);
        findViewById(R.id.videosEmpty).setVisibility(films.isEmpty() ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.videosHint)).setText(films.isEmpty() ? "" : getString(R.string.videos_hint));
        ((TextView) findViewById(R.id.videosFree)).setText(free);
        grid.post(() -> {   // when the cards are there
            RecyclerView.ViewHolder select = grid.findViewHolderForAdapterPosition(selected);
            if (select != null) select.itemView.requestFocus();
            lookAtNext();
        });
    }

    // ---- what the cards show ---------------------------------------------------------------------

    /** Looks at the films whose cards are on the screen and only have a name so far, one after the other. Not while a
     *  film starts: that needs the video chip for itself. */
    private void lookAtNext() {
        if (looking || starting || !resumed) return;
        GridLayoutManager rows = (GridLayoutManager) grid.getLayoutManager();
        int last = Math.min(rows.findLastVisibleItemPosition(), films.size() + TILES - 1);
        for (int at = Math.max(rows.findFirstVisibleItemPosition(), TILES); at <= last; at++) {
            Film film = films.get(at - TILES);
            if (looks.get(film) != null) continue;
            looking = true;
            pictures.execute(() -> {
                Look look = look(film);
                runOnUiThread(() -> {
                    looking = false;
                    looks.put(film, look);
                    int now = films.indexOf(film);
                    if (now >= 0) cards.notifyItemChanged(now + TILES);
                    lookAtNext();
                });
            });
            return;
        }
    }

    /** From the cache, or the first time from the film itself. A film that cannot be read only has its name. */
    private Look look(Film film) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        Look look = new Look();
        File facts = new File(cache, film.id + ".txt"), picture = new File(cache, film.id + ".jpg");
        try {
            List<String> lines = facts.exists() ? Files.readAllLines(facts.toPath()) : Collections.emptyList();
            if (lines.isEmpty()) {
                lines = facts(film.file);
                cache.mkdirs();
                Files.write(facts.toPath(), lines);
            }
            long length = Long.parseLong(lines.get(0));
            look.length = length(length);
            look.badges = lines.subList(1, lines.size());
            if (!picture.exists()) makePicture(film.file, length, picture);
            look.picture = BitmapFactory.decodeFile(picture.getPath());
            if (look.picture == null) picture.delete();   // broken by a power cut: a new one next time
        } catch (IOException | RuntimeException unreadable) {   // the film, or a note that a power cut has damaged
            facts.delete();
        }
        return look;
    }

    /** The length in milliseconds, then the badges. This reads the film's description, not the film, so it is quick. */
    private static List<String> facts(File file) throws IOException {
        long length = 0;
        Set<String> badges = new LinkedHashSet<>();   // a Dolby Vision film can have a second track for other screens
        MediaExtractor film = new MediaExtractor();
        try {
            film.setDataSource(file.getPath());
            for (int i = 0; i < film.getTrackCount(); i++) {
                MediaFormat track = film.getTrackFormat(i);
                if (track.containsKey(MediaFormat.KEY_DURATION)) {
                    length = Math.max(length, track.getLong(MediaFormat.KEY_DURATION) / 1000);
                }
                String type = track.getString(MediaFormat.KEY_MIME);
                if (type == null || !type.startsWith("video/")) continue;
                badges.addAll(VideoInfo.badges(type, track.getInteger(MediaFormat.KEY_WIDTH), track.getInteger(MediaFormat.KEY_HEIGHT),
                        track.containsKey(MediaFormat.KEY_COLOR_TRANSFER) ? track.getInteger(MediaFormat.KEY_COLOR_TRANSFER) : 0,
                        track.containsKey(MediaFormat.KEY_HDR_STATIC_INFO),
                        track.containsKey(MediaFormat.KEY_HDR10_PLUS_INFO) || hdr10Plus(film, i)));
            }
        } finally {
            film.release();
        }
        List<String> facts = new ArrayList<>(badges);
        facts.add(0, String.valueOf(length));
        return facts;
    }

    private static boolean hdr10Plus(MediaExtractor film, int track) {
        if (Build.VERSION.SDK_INT < 28) return false;
        film.selectTrack(track);
        long size = film.getSampleSize();
        if (size < 0 || size > 20_000_000) return false;   // no picture, or a broken file: no picture is that large
        ByteBuffer picture = ByteBuffer.allocate((int) size);
        film.readSampleData(picture, 0);
        return VideoInfo.hdr10Plus(picture.array());
    }

    /** From a tenth into the film: past the dark beginning, and long before the end is given away. */
    private static void makePicture(File film, long length, File to) throws IOException {
        Bitmap frame;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(film.getPath());
            frame = Build.VERSION.SDK_INT < 27 ? reader.getFrameAtTime(length * 100)
                    : reader.getScaledFrameAtTime(length * 100, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 640, 360);
        } finally {
            reader.release();
        }
        if (frame == null) return;
        File part = new File(to.getPath() + ".part");
        try (OutputStream out = new FileOutputStream(part)) {
            frame.compress(Bitmap.CompressFormat.JPEG, 85, out);
        }
        part.renameTo(to);
    }

    private String length(long ms) {
        long minutes = Math.round(ms / 60_000.0);
        return ms <= 0 ? "" : ms < 60_000 ? getString(R.string.videos_seconds, ms / 1000)
                : minutes < 60 ? getString(R.string.videos_minutes, minutes)
                : getString(R.string.videos_hours, minutes / 60, minutes % 60);
    }

    /** "1 h 52 min · Goes tomorrow". Nothing about a film that stays. */
    private String note(Film film, String length) {
        if (film.rule == null || film.rule.equals(FilmRules.KEEP)) return length;
        int days = VideoInfo.days(System.currentTimeMillis(), film.goes, ZoneId.systemDefault());
        String goes = film.goes == 0 ? getString(rule(film)) : days == 0 ? getString(R.string.videos_goes_today)
                : days == 1 ? getString(R.string.videos_goes_tomorrow) : getString(R.string.videos_goes_days, days);
        return length.isEmpty() ? goes : length + " \u00B7 " + goes;
    }

    // ---- playing and deleting --------------------------------------------------------------------

    /** TCL's player takes the address as it is written: with "%20" for a space it finds no file. */
    private Intent tvPlayer(Film film) {
        return new Intent(Intent.ACTION_VIEW).setComponent(TV_PLAYER)
                .setDataAndType(Uri.parse("file://" + film.file.getPath()), "video/*");
    }

    /** VLC needs a task of its own: in ours it opens its player twice, and the two end each other.
     *  @param app a player, or null for any. */
    private Intent player(Film film, String app) {
        return player(film.uri != null ? film.uri : Uri.fromFile(film.file), app, place(film));
    }

    /** The same for any address, also that of a film on a media server (ServersActivity). */
    static Intent player(Uri film, String app, long place) {
        return new Intent(Intent.ACTION_VIEW).setPackage(app).setDataAndType(film, "video/*")
                .putExtra("position", place)   // VLC goes on there, in ms; our own player has left the film at this place
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Where our own player has left this film, in ms. 0: at its beginning, or never. */
    private long place(Film film) {
        return place(this, film.file.getPath());
    }

    /** @param key the path of a file, or the address of a film on a media server: what FilmActivity keeps it under */
    static long place(android.content.Context context, String key) {
        return context.getSharedPreferences("film_places", MODE_PRIVATE).getLong(key, 0);
    }

    /** Plays the film in the first of these players that is on this TV. */
    private void play(Film film, Intent... players) {
        if (starting) return;   // OK was pressed twice
        starting = true;
        Runnable start = new Runnable() {
            boolean done;

            @Override public void run() {
                if (done) return;
                done = true;
                if (!resumed) return;
                if (start(players)) {
                    opened(film);
                    return;
                }
                starting = false;
                Toast.makeText(VideosActivity.this, R.string.videos_no_player, Toast.LENGTH_LONG).show();
                lookAtNext();
            }
        };
        // The player needs the video chip for itself, so a still picture that is just being made is finished first.
        // Some films take very long to look at, though: nobody waits for those.
        pictures.execute(() -> runOnUiThread(start));
        grid.postDelayed(start, 1500);
    }

    /** Tells FilmRules, on the thread where it also hears which app is in front: this comes before the player does. */
    private void opened(Film film) {
        if (film.rule == null) return;
        long now = System.currentTimeMillis();
        File facts = new File(cache, film.id + ".txt");
        AsyncTask.SERIAL_EXECUTOR.execute(() -> {
            long length = 0;
            try {
                List<String> lines = facts.exists() ? Files.readAllLines(facts.toPath()) : Collections.emptyList();
                length = Long.parseLong((lines.isEmpty() ? facts(film.file) : lines).get(0));
            } catch (IOException | RuntimeException unreadable) {   // then nobody knows when it is over, and it stays
            }
            FilmRules.of(this).opened(film.file.getName(), length, now);
        });
    }

    private boolean start(Intent... players) {
        // Android stops an app that hands on the plain address of a file (file://), because the other app may not be
        // allowed to read it. The TV's own player is allowed to, and it understands no other kind of address. So the
        // check is off while the player starts, and on again after that.
        StrictMode.VmPolicy usual = StrictMode.getVmPolicy();
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        try {
            for (Intent player : players) {
                try {
                    // Only our own player says how it went (onActivityResult).
                    boolean ours = player.getComponent() != null && getPackageName().equals(player.getComponent().getPackageName());
                    startActivityForResult(player, ours ? PLAY_REQUEST : -1);
                    return true;
                } catch (ActivityNotFoundException | SecurityException notOnThisTv) {
                }
            }
            return false;
        } finally {
            StrictMode.setVmPolicy(usual);
        }
    }

    private void showChoices(Film film) {
        Map<Integer, Runnable> choices = new LinkedHashMap<>();
        choices.put(R.string.videos_play, () -> playBest(film));
        Intent vlc = player(film, VLC);
        if (vlc.resolveActivity(getPackageManager()) != null) choices.put(R.string.videos_play_vlc, () -> play(film, vlc));
        if (film.rule != null) choices.put(R.string.videos_rule, () -> showRules(film));
        choices.put(R.string.videos_delete, () -> {
            Map<Integer, Runnable> answers = new LinkedHashMap<>();
            answers.put(android.R.string.cancel, () -> { });   // first, so one OK too many deletes nothing
            answers.put(R.string.videos_delete, () -> disk.execute(() -> delete(film)));
            ask(getString(R.string.videos_delete_ask, film.title(), size(film.size)), answers);
        });
        LinearLayout rows = ask(film.title(), choices);
        if (film.rule != null) mark(rows, R.string.videos_rule, getString(rule(film)));
    }

    /** What can become of a film. The present rule is marked and selected. */
    private void showRules(Film film) {
        Map<Integer, Runnable> choices = new LinkedHashMap<>();
        for (int i = 0; i < RULES.length; i++) {
            String rule = FilmRules.ALL.get(i);
            choices.put(RULES[i], () -> {
                if (rule.equals(film.rule)) return;   // or its days would begin anew
                disk.execute(() -> {
                    if (film.file.exists()) FilmRules.of(this).set(film.file.getName(), rule, System.currentTimeMillis());
                    read();
                });
            });
        }
        mark(ask(film.title(), choices), rule(film), getString(R.string.videos_rule_now)).requestFocus();
    }

    private static int rule(Film film) {
        return RULES[FilmRules.ALL.indexOf(film.rule)];
    }

    /** Writes something at the end of the row with this answer. */
    private static View mark(LinearLayout rows, int answer, String text) {
        View row = rows.findViewWithTag(answer);
        TextView status = row.findViewById(R.id.status);
        status.setText(text);
        status.setTextSize(14);
        status.setVisibility(View.VISIBLE);
        return row;
    }

    /** In our own player. A film that this one cannot play comes back, and goes to the others (onResume). */
    private void playBest(Film film) {
        if (!starting) asked = film;
        play(film, new Intent(this, FilmActivity.class).setData(Uri.fromFile(film.file)));
    }

    /** The TV's own player stands still every second in films with Dolby Digital Plus sound, as it takes the time from
     *  the sound and gets that wrong (TCL C645). Without that sound it is the better one: it shows HDR as it is. */
    private void playElsewhere(Film film) {
        starting = true;   // no pictures of other films in between
        Intent tv = tvPlayer(film), vlc = player(film, VLC), any = player(film, null);
        disk.execute(() -> {
            boolean first = dolbyPlus(film.file) || place(film) > 0;   // only VLC goes on where the film stopped
            runOnUiThread(() -> {
                starting = false;
                if (resumed) play(film, first ? vlc : tv, first ? tv : vlc, any);
            });
        });
    }

    private static boolean dolbyPlus(File file) {
        MediaExtractor film = new MediaExtractor();
        try {
            film.setDataSource(file.getPath());
            for (int i = 0; i < film.getTrackCount(); i++) {
                String type = film.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (type != null && type.startsWith("audio/eac3")) return true;
            }
        } catch (IOException | RuntimeException unreadable) {   // the player will say so too
        } finally {
            film.release();
        }
        return false;
    }

    /** Disk thread. Our own films go at once, with their subtitles. For one that another app brought, Android itself asks. */
    private void delete(Film film) {
        String name = film.file.getName();
        List<String> all = film.rule == null ? Collections.emptyList() : FilmRules.with(name, dir.list());
        if (film.file.delete()) {
            for (String subtitles : all) new File(dir, subtitles).delete();   // the film itself is gone already
            if (film.rule != null) FilmRules.of(this).gone(name);
            read();
            return;
        }
        PendingIntent question = null;
        try {
            if (Build.VERSION.SDK_INT >= 30 && film.uri != null) {
                question = MediaStore.createDeleteRequest(getContentResolver(), Collections.singletonList(film.uri));
            }
        } catch (RuntimeException goneMeanwhile) {
        }
        IntentSender sender = question == null ? null : question.getIntentSender();
        runOnUiThread(() -> {
            if (!resumed) return;   // left meanwhile: no question over another app
            try {
                if (sender != null) {
                    startIntentSenderForResult(sender, DELETE_REQUEST, null, 0, 0, 0);
                    return;
                }
            } catch (IntentSender.SendIntentException notPossible) {
            }
            Toast.makeText(this, R.string.videos_not_deleted, Toast.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == DELETE_REQUEST) load();
        if (request == PLAY_REQUEST && result == RESULT_FIRST_USER) refused = asked;
    }

    /** A small panel in the middle: a name or a question, and one row per answer. The first one is selected.
     *  @return the rows, each with its answer as its tag */
    private LinearLayout ask(String text, Map<Integer, Runnable> answers) {
        LinearLayout box = (LinearLayout) getLayoutInflater().inflate(R.layout.popup_inputs, grid, false);
        PopupWindow popup = new PopupWindow(box, dp(400), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        TextView title = new TextView(this);
        title.setText(text);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(UiFont.get(this, R.string.font_medium));
        title.setPadding(dp(14), dp(12), dp(14), dp(14));
        box.addView(title, 0);
        LinearLayout rows = box.findViewById(R.id.rows);
        answers.forEach((answer, action) -> {
            View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
            for (int id : new int[]{R.id.icon, R.id.dot, R.id.status}) row.findViewById(id).setVisibility(View.GONE);
            TextView label = row.findViewById(R.id.title);
            row.setTag(answer);
            label.setText(answer);
            label.setTextSize(18);
            row.setOnClickListener(v -> {
                popup.dismiss();
                action.run();
            });
            rows.addView(row);
        });
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));   // needed for Back to dismiss
        popup.setAnimationStyle(0);
        popup.setOnDismissListener(() -> grid.setAlpha(1f));
        grid.setAlpha(0.3f);
        popup.showAtLocation(grid, Gravity.CENTER, 0, 0);
        rows.getChildAt(0).requestFocus();
        panel = popup;
        return rows;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ---- adding ----------------------------------------------------------------------------------

    /** Shows how to add films. The server runs exactly as long as this is on the screen. */
    private void openAdd() {
        grid.setAdapter(null);   // the films are new after this
        showAdd(true);
        disk.execute(this::startServer);
        ticks = disk.scheduleWithFixedDelay(this::tick, 0, 1, TimeUnit.SECONDS);
    }

    private void closeAdd() {
        ticks.cancel(false);
        ticks = null;
        disk.execute(() -> {
            if (server != null) server.stop();
            server = null;
        });
        showAdd(false);
    }

    private void showAdd(boolean on) {
        findViewById(R.id.videosAdd).setVisibility(on ? View.VISIBLE : View.GONE);
        findViewById(R.id.videosList).setVisibility(on ? View.GONE : View.VISIBLE);
        findViewById(R.id.videosHow).setVisibility(View.INVISIBLE);   // until tick() knows the address
        findViewById(R.id.videosProblem).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.videosTitle)).setText(on ? R.string.videos_add : R.string.videos_title);
        ((TextView) findViewById(R.id.videosHint)).setText(on ? R.string.videos_add_hint : R.string.videos_hint);
    }

    private void startServer() {
        before.clear();
        File[] now = dir.listFiles();
        if (now != null) for (File f : now) before.add(f.lastModified());
        try (InputStream in = getResources().openRawResource(R.raw.videos)) {
            byte[] page = new byte[in.available()];
            new DataInputStream(in).readFully(page);
            VideoServer fresh = new VideoServer(dir, KEEP_FREE, page, () -> { }, FilmRules.of(this));   // tick() sees what has come in
            fresh.start();
            server = fresh;
        } catch (IOException noServer) {   // tick() says so
        }
    }

    /** Once a second: the address, for the network can come and go, and what has arrived. */
    private void tick() {
        String host = server == null ? null : host();
        String address = host == null ? null : host + ":" + server.port() + "/" + server.code();
        Bitmap code = address == null || address.equals(shownAddress) ? null : picture(QrCode.of("http://" + address + "/"));
        shownAddress = address;
        String problem = getString(server == null ? R.string.videos_add_failed : R.string.videos_no_network);
        String arrivals = arrivals(), free = freeForFilms();
        runOnUiThread(() -> {
            if (ticks == null) return;   // left meanwhile
            findViewById(R.id.videosHow).setVisibility(address != null ? View.VISIBLE : View.GONE);
            findViewById(R.id.videosProblem).setVisibility(address == null ? View.VISIBLE : View.GONE);
            ((TextView) findViewById(R.id.videosProblem)).setText(problem);
            ((TextView) findViewById(R.id.videosAddress)).setText(address);
            if (code != null) ((ImageView) findViewById(R.id.videosCode)).setImageBitmap(code);
            ((TextView) findViewById(R.id.videosArrivals)).setText(arrivals);
            ((TextView) findViewById(R.id.videosFree)).setText(free);
        });
    }

    /** The TV's address at home, by cable or Wi-Fi, or null. A VPN has one too, but no phone in the room reaches that. */
    private String host() {
        ConnectivityManager networks = getSystemService(ConnectivityManager.class);
        for (Network network : networks.getAllNetworks()) {
            NetworkCapabilities is = networks.getNetworkCapabilities(network);
            LinkProperties link = networks.getLinkProperties(network);
            if (is == null || link == null || is.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    || !is.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !is.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
            for (LinkAddress address : link.getLinkAddresses()) {
                if (address.getAddress() instanceof Inet4Address) return address.getAddress().getHostAddress();
            }
        }
        return null;
    }

    /** One line for each film that is coming in or has come in since this screen opened, the latest first. */
    private String arrivals() {
        Map<String, String> lines = new TreeMap<>(Collections.reverseOrder());   // by time, then by name
        File[] now = dir.listFiles();
        if (now != null) for (File f : now) {
            long time = f.lastModified();
            if (time == 0 || before.contains(time)) continue;   // gone just now, or old
            String film = VideoInfo.arriving(f.getName()), name = film == null ? f.getName() : film;
            if (isVideo(name)) name = VideoInfo.title(name);   // subtitles keep their ending, or they look like the film
            lines.put(time + f.getName(), film == null ? getString(R.string.videos_done, name)
                    : getString(R.string.videos_arriving, name, size(f.length())));
        }
        return lines.isEmpty() ? getString(R.string.videos_waiting)
                : lines.values().stream().limit(4).collect(Collectors.joining("\n"));
    }

    /** The code as a picture: whole pixels for every square, and the white edge that cameras need to find it. */
    private Bitmap picture(boolean[][] code) {
        int n = code.length + 8;
        Bitmap small = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        small.eraseColor(Color.WHITE);
        for (int y = 0; y < code.length; y++) {
            for (int x = 0; x < code.length; x++) if (code[y][x]) small.setPixel(x + 4, y + 4, Color.BLACK);
        }
        int size = dp(312) / n * n;
        return Bitmap.createScaledBitmap(small, size, size, false);
    }

    // ---- the cards -------------------------------------------------------------------------------

    private static final class Card extends RecyclerView.ViewHolder {
        final ImageView icon, picture;
        final TextView name, note;
        final ViewGroup badges;

        Card(View view, int growMs) {
            super(view);
            icon = view.findViewById(R.id.videoIcon);
            picture = view.findViewById(R.id.videoPicture);
            name = view.findViewById(R.id.videoName);
            note = view.findViewById(R.id.videoNote);
            badges = view.findViewById(R.id.videoBadges);
            view.findViewById(R.id.videoBox).setClipToOutline(true);
            view.setOnFocusChangeListener((v, focused) ->
                    v.animate().scaleX(focused ? 1.06f : 1f).scaleY(focused ? 1.06f : 1f).setDuration(growMs));
        }
    }

    /** "Add films" and "Home servers", then the films. */
    private final class FilmCards extends RecyclerView.Adapter<Card> {
        private final int growMs;

        FilmCards(int growMs) {
            this.growMs = growMs;
            setHasStableIds(true);   // the focus stays on its film when the list is read again
        }

        @Override public int getItemCount() {
            return films.size() + TILES;
        }

        @Override public long getItemId(int position) {
            return position < TILES ? position : films.get(position - TILES).id.getMostSignificantBits();
        }

        @NonNull @Override public Card onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new Card(getLayoutInflater().inflate(R.layout.item_video, parent, false), growMs);
        }

        @Override public void onBindViewHolder(@NonNull Card card, int position) {
            Film film = position < TILES ? null : films.get(position - TILES);
            boolean add = position == 0;
            Look look = film == null ? null : looks.get(film);
            if (look == null) look = new Look();
            card.icon.setImageResource(film != null ? R.drawable.ic_play : add ? R.drawable.ic_video_add : R.drawable.ic_house);
            card.picture.setImageBitmap(look.picture);
            card.name.setText(film != null ? film.title() : getString(add ? R.string.videos_add : R.string.servers_title));
            card.note.setText(film != null ? note(film, look.length)
                    : getString(add ? R.string.videos_add_note : R.string.servers_note));
            for (int i = 0; i < card.badges.getChildCount(); i++) {
                TextView badge = (TextView) card.badges.getChildAt(i);
                badge.setVisibility(i < look.badges.size() ? View.VISIBLE : View.GONE);
                if (i < look.badges.size()) badge.setText(look.badges.get(i));
            }
            card.itemView.setOnClickListener(film != null ? v -> playBest(film) : add ? v -> openAdd()
                    : v -> startActivity(new Intent(VideosActivity.this, ServersActivity.class)));
            card.itemView.setOnLongClickListener(film == null ? null : v -> {
                showChoices(film);
                return true;
            });
            card.itemView.setLongClickable(film != null);
        }
    }
}
