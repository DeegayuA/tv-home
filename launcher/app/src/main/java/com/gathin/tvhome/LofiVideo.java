package com.gathin.tvhome;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.Window;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Real lofi videos as a scene of the screen saver (LofiDream). First the films that the owner sent for it
 * (FilmRules.SAVER), which the TV plays itself, then calm videos on YouTube (lofi_videos) in YouTube's own player. The lights behind the TV get their colours.
 * TubeActivity shows one video in it, for somebody who watches that one: see watch(). In place of the calm videos it plays
 * the songs that were played in YouTube on this TV (Songs), each to its end.
 *
 * It begins with a video that was not shown for the longest time, and goes on to another one now and then.
 * What does not play is left out; when nothing is left, the screen saver hears of it and shows a drawn scene.
 *
 * All methods are for the main thread and return at once. Before start() and after stop() nothing runs here.
 */
final class LofiVideo extends FrameLayout {
    /** In the launcher settings: the videos that were shown, by file name or id at YouTube, the last one at the end. */
    static final String SEEN_KEY = "saver_seen";
    /** The same: the videos from YouTube that have a bookmark, by id. Every second video is one of them (inTurn). */
    static final String LIKED_KEY = "saver_liked";
    private static final String TAG = "TvHome.Saver";

    /** A player that has said nothing after this time will not say anything. */
    private static final long ANSWER_MS = 12_000L;
    /** A lost network often comes back by itself: how long it may take, and how often it is looked for. */
    private static final long OFFLINE_MS = 30_000L, LOOK_MS = 5_000L;
    /** The network is there and a video still does not play: the next one. Not sooner, as an advertisement may run. */
    private static final long STUCK_MS = 180_000L;
    /** Where there are several own clips, each is repeated for at least this time. A video of YouTube makes room after. */
    private static final long CLIP_MS = 300_000L;
    /** The one picture that the lights get of an own film is from so far into it: the first one is often black or a title. */
    private static final long LATER_MS = 10_000L;
    /** How often the lights look at the picture, and how long after its start for the first time. */
    private static final long LOOK_AT_IT_MS = 80L, FIRST_LOOK_MS = 500L;
    /** The same for a video that somebody watches: the pause between two looks, so about 30 a second. */
    private static final long WATCH_IT_MS = 20L;
    private static final int SEEN_WIDTH = 96, SEEN_HEIGHT = 54;   // as LightColors
    private static final long STILL_MS = 1_000L, SHOW_MS = 250L;
    private static final int SEEN = 200;
    /** In place of a list of videos: the songs that were played in YouTube on this TV (Songs). No resource has this number. */
    static final int SONGS = 0;
    /** YouTube sends the quality that fits the size of its player, here in heights of the screen. When the video stands
     *  still for SLOW_MS the internet is too slow for this one. The next video, or the next day, tries a better one. */
    static final String SIZE_KEY = "saver_size", SIZE_DAY_KEY = "saver_size_day";
    private static final int[] LINES = {4320, 2160, 1440, 1080, 720, 480};
    private static final String[] SIZES = {"4", "2", "1.34", "1", "0.67", "0.45"};
    /** Which of them is 1080p. An app's window has no more pixels on a TV, and what moves fast needs the decoder's time. */
    private static final int FULL_HD = 3;
    /** Chosen on the page of the screen saver. The best size, in LINES, or 0: up to what the TV has the memory for (SMALL_TV,
     *  4K on the others), by the speed of the internet; films
     *  in HDR too; the data saver (0: off, 1: the smallest size, 2: and only for a while, see LofiDream); and after how many
     *  minutes another video comes, 0: at its end. */
    static final String BEST_KEY = "saver_best", HDR_KEY = "saver_hdr", DATA_KEY = "saver_data", CHANGE_KEY = "saver_change";
    static final int[] CHANGE = {30, 10, 60, 0};
    private static final long SLOW_MS = 5_000L;
    /** A TV with less memory than this, in bytes, has 1 GB: a page that plays 4K is too much for it. */
    private static final long SMALL_TV = 1_500_000_000L;
    private final boolean small;
    private static final int TIMEOUT_MS = 5_000;

    private final Window window;
    private final Consumer<int[]> lights;
    private final Runnable playing, failed;
    private final SharedPreferences settings;
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File folder = FilmRules.folder();
    /** One opens and closes the decoder, which can take a while, always one after the other: the TV may have only one
     *  for 4K. The other looks into films and waits for the network, and must not keep the decoder waiting. */
    private final ExecutorService decoder = thread("saver-clip"), slow = thread("saver-look");
    private final Runnable look = this::look, follow = this::follow, change = this::change,
            smaller = () -> size(1);
    /** The colours that were found out so far. null: being looked for, or there are none. */
    private final Map<String, int[]> known = new HashMap<>();

    /** The own clips (file names) and then YouTube's videos (ids), their names for people, and what does not play.
     *  Empty before start(), and until the folder has been read. */
    private String[] videos = {}, names = {};
    private boolean[] bad = {};
    /** How many of them are own clips, which one is shown, and in which direction the next one is looked for. */
    private int clips, at, way = 1;
    /** Another number for every video that is shown, so that an answer which comes too late is not taken for a new one. */
    private volatile int turn;
    /** Counts the looks at the picture: only the newest one asks for the next. */
    private int looks;
    private boolean sound;
    private int[] told;

    private SurfaceView screen;
    private MediaPlayer player;
    private long since;

    private WebView web;
    /** Leads to the page with YouTube's player. */
    private WebMessagePort line;
    /** The player can be talked to. It does not play; it has reported an error; somebody has paused it, but not we. */
    private boolean ready, waiting, error, paused;
    /** The error says that this video is not for a player outside YouTube, or is no longer there. */
    private boolean gone;
    /** The videos are the songs. */
    private boolean songs;
    private Runnable late;
    /** Of watch(), else null: hears what the page says. And where in the video it begins, in ms. */
    private Consumer<String> watcher;
    private long from;

    /**
     * @param window the one this view is in: the lights look at its picture
     * @param lights gets the first colours of a video (LightColors.of) on the main thread; Lights.live the next ones,
     *               unless somebody watches it
     * @param playing runs on the main thread whenever a video begins, or goes on after a pause
     * @param failed runs once on the main thread when nothing can be played; everything is given back by then
     */
    LofiVideo(Context ctx, Window window, Consumer<int[]> lights, Runnable playing, Runnable failed) {
        super(ctx);
        this.window = window;
        this.lights = lights;
        this.playing = playing;
        this.failed = failed;
        settings = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ctx.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        small = memory.totalMem < SMALL_TV;
        audio = ctx.getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(music())
                .setOnAudioFocusChangeListener(change -> loud(change == AudioManager.AUDIOFOCUS_GAIN)).build();
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);   // the buttons belong to the screen saver, not to a page
    }

    /** @param lists videos on YouTube (string arrays), or SONGS alone, @param own also the owner's films, and those first */
    void start(boolean sound, boolean own, int... lists) {
        stop();
        this.sound = sound;
        show(own, lists);
    }

    /** Videos of another kind: the player stays, and so does the video in it until the first of them comes. */
    void show(boolean own, int... lists) {
        forget();
        names = new String[0];
        later(() -> own ? clips() : null, clips -> begin(clips, lists));
    }

    /**
     * One video for somebody who watches it, from this moment on: with its sound, and nothing comes after it. All its
     * colours go to the lights that the constructor got.
     *
     * @param watcher hears on the main thread what the page says: "state 1" plays, "state 2" is paused, "state 0" is the
     *                end, and twice a second "time 61.5 240", where it is and how long it is in seconds
     */
    void watch(String id, long ms, Consumer<String> watcher) {
        stop();
        sound = true;
        from = ms;
        this.watcher = watcher;
        videos = new String[]{id};
        names = new String[]{""};
        bad = new boolean[1];
        show(0);
    }

    /** For watch(): "play", "pause" or "seek 61.5". */
    void order(String word) {
        if (ready) say(word);
    }

    void sound(boolean on) {
        sound = on;
        if (ready) say("sound " + (on ? "on" : "off"));
        volume();
    }

    /** 1: the next video, -1: the one before. */
    void next(int by) {
        if (videos.length == 0) return;
        way = by < 0 ? -1 : 1;
        Arrays.fill(bad, false);   // somebody asks for it: perhaps it plays now
        show(Math.floorMod(at + by, videos.length));
    }

    /** The name of the video that is shown, or "" as long as that is not known. */
    String title() {
        return at < names.length ? names[at] : "";
    }

    /** A video from YouTube is shown, which can have a bookmark. Their own films and songs cannot: they chose those. */
    boolean likes() {
        return !songs && at >= clips && at < videos.length;
    }

    /** The video that is shown has a bookmark. */
    boolean liked() {
        return likes() && liked(settings).contains(videos[at]);
    }

    /** Gives the video that is shown a bookmark, or takes it away. The next time the list is made it counts (inTurn). */
    void like() {
        if (!likes()) return;
        Set<String> liked = liked(settings);
        if (!liked.remove(videos[at])) liked.add(videos[at]);
        settings.edit().putString(LIKED_KEY, String.join("\n", liked)).apply();
    }

    static Set<String> liked(SharedPreferences settings) {
        Set<String> liked = new LinkedHashSet<>(Arrays.asList(settings.getString(LIKED_KEY, "").split("\n")));
        liked.remove("");
        return liked;
    }

    /** Gives back the decoder, the WebView, the sound and all timers. The threads end by themselves. */
    void stop() {
        forget();
        closeClip();
        closePage();
        videos = names = new String[0];
        clips = at = 0;
        watcher = null;
        songs = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    // ---- the list ---------------------------------------------------------------------------------

    /** @param own the names of the files, or null when they could not be read. */
    private void begin(String[] own, int... lists) {
        Set<String> all = new LinkedHashSet<>();   // some are of two kinds
        songs = lists.length == 1 && lists[0] == SONGS;
        for (int list : lists) Collections.addAll(all, songs ? Songs.list(getContext()) : getResources().getStringArray(list));
        String[] tube = all.toArray(new String[0]);
        List<String> seen = seen();
        if (own != null) unseenFirst(own, seen);
        String last = seen.isEmpty() ? "" : seen.get(seen.size() - 1);
        if (songs) {
            mixed(tube, last);
        } else {
            unseenFirst(tube, seen);
            inTurn(tube, liked(settings), last);
        }
        clips = own == null ? 0 : own.length;
        videos = new String[clips + tube.length];
        names = new String[videos.length];
        bad = new boolean[videos.length];
        for (int i = 0; i < videos.length; i++) {
            String[] video = i < clips ? new String[]{own[i], VideoInfo.title(own[i])} : tube[i - clips].split("\\|", 2);
            videos[i] = video[0];
            names[i] = video[video.length - 1];
        }
        show(videos.length == 0 ? -1 : 0);
    }

    private List<String> seen() {
        return new ArrayList<>(Arrays.asList(settings.getString(SEEN_KEY, "").split("\n")));
    }

    /** A video plays: the next time it comes last. */
    private void remember() {
        List<String> seen = seen();
        seen.remove(videos[at]);
        seen.add(videos[at]);
        if (seen.size() > SEEN) seen = seen.subList(seen.size() - SEEN, seen.size());
        settings.edit().putString(SEEN_KEY, String.join("\n", seen)).apply();
    }

    /** The size of the player, for this internet. @param by 1: a smaller one, -1: a larger one, 0: the one that is right */
    private String size(int by) {
        long today = LocalDate.now().toEpochDay();
        int now = size(settings.getInt(SIZE_KEY, 0), by, today != settings.getLong(SIZE_DAY_KEY, today), best(settings.getInt(BEST_KEY, 0), small));
        settings.edit().putInt(SIZE_KEY, now).putLong(SIZE_DAY_KEY, today).apply();
        String size = SIZES[watcher != null ? Math.max(FULL_HD, now) : settings.getInt(DATA_KEY, 0) > 0 ? SIZES.length - 1 : now];
        if (ready) say("size " + size);
        return size;
    }

    static int size(int before, int by, boolean anotherDay, int best) {
        return Math.max(best, Math.min(SIZES.length - 1, before + by - (anotherDay ? 1 : 0)));
    }

    /** The place in SIZES of the best one that somebody allows. 8K only for those who ask for it, and so is 4K on a small TV. */
    static int best(int lines, boolean small) {
        for (int i = 0; i < LINES.length; i++) if (LINES[i] == lines) return i;
        return small ? FULL_HD : 1;
    }

    /** What there is to choose on a screen with so many lines: 0, by itself, and then from the best to the smallest. */
    static int[] sizes(int screen) {
        int[] fit = Arrays.stream(LINES).filter(lines -> lines <= Math.max(1080, screen)).toArray(), all = new int[fit.length + 1];
        System.arraycopy(fit, 0, all, 1, fit.length);
        return all;
    }

    /** Another video, unless this is the only one that plays. This one played for a long time: perhaps a better one does too. */
    private void change() {
        size(-1);
        int next = after(at, 1, clips, bad);
        if (next != at) show(next);
        else changeLater();
    }

    private void changeLater() {
        main.removeCallbacks(change);
        int minutes = settings.getInt(CHANGE_KEY, CHANGE[0]);
        if (minutes > 0) main.postDelayed(change, minutes * 60_000L);
    }

    /** Shows the video at this place, or gives up (-1). */
    private void show(int next) {
        forget();
        if (next < 0) {
            stop();
            failed.run();
            return;
        }
        at = next;
        waiting = error = gone = false;
        told = null;
        if (at < clips) {
            closePage();
            openClip();
            until(ANSWER_MS, () -> broken("does not open"));
        } else {
            closeClip();
            if (ready) say("video " + videos[at]);
            else if (web == null) later(this::page, this::openPage);   // else the page asks for it when it is ready
            until(ANSWER_MS, this::noTube);
        }
    }

    /** The video that is shown now is over: its timers, and the answers that are still to come. */
    private void forget() {
        turn++;
        main.removeCallbacksAndMessages(null);
        known.values().removeIf(Objects::isNull);
    }

    private void broken(String why) {
        Log.w(TAG, videos[at] + ": " + why);
        bad[at] = true;
        show(after(at, way, clips, bad));
    }

    /** What happens after this time if nothing plays until then. */
    private void until(long ms, Runnable then) {
        main.removeCallbacks(late);
        late = then;
        main.postDelayed(late, ms);
    }

    /** Works something out in the background. The result (null: it did not work) is dropped when another video is shown
     *  by then. */
    private <T> void later(Callable<T> work, Consumer<T> then) {
        int now = turn;
        slow.execute(() -> {
            if (turn != now) return;
            T result;
            try {
                result = work.call();
            } catch (Exception e) {   // no network, a damaged film, a TV without WebView
                Log.w(TAG, String.valueOf(e));
                result = null;
            }
            T answer = result;
            main.post(() -> {
                if (turn == now) then.accept(answer);
            });
        });
    }

    /** A thread for one thing after the other, which ends by itself when there is nothing to do. */
    private static ExecutorService thread(String name) {
        ThreadPoolExecutor one = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                work -> new Thread(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    work.run();
                }, name));
        one.allowCoreThreadTimeOut(true);
        return one;
    }

    // ---- own clips --------------------------------------------------------------------------------

    /** The films for the screen saver that are there, by name. */
    private String[] clips() {
        List<String> names = new ArrayList<>();
        boolean hdr = settings.getBoolean(HDR_KEY, true);
        for (String name : FilmRules.of(getContext()).with(FilmRules.SAVER)) {
            File film = new File(folder, name);
            if (VideoInfo.arriving(name) == null && film.length() > 0 && (hdr || !hdr(film))) names.add(name);
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names.toArray(new String[0]);
    }

    /** The TV turns to its full light for such a film. */
    private static boolean hdr(File film) {
        MediaExtractor tracks = new MediaExtractor();
        try {
            tracks.setDataSource(film.getPath());
            for (int i = 0; i < tracks.getTrackCount(); i++) {
                MediaFormat track = tracks.getTrackFormat(i);
                if ("video/dolby-vision".equals(track.getString(MediaFormat.KEY_MIME))) return true;
                int curve = track.containsKey(MediaFormat.KEY_COLOR_TRANSFER) ? track.getInteger(MediaFormat.KEY_COLOR_TRANSFER) : 0;
                if (curve == MediaFormat.COLOR_TRANSFER_ST2084 || curve == MediaFormat.COLOR_TRANSFER_HLG) return true;
            }
        } catch (IOException | RuntimeException damaged) {   // the player will say so too
        } finally {
            tracks.release();
        }
        return false;
    }

    private void openClip() {
        if (screen == null) {
            screen = new SurfaceView(getContext());
            screen.getHolder().addCallback(new SurfaceHolder.Callback() {
                @Override public void surfaceCreated(SurfaceHolder holder) { openClip(); }
                @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) { }
                @Override public void surfaceDestroyed(SurfaceHolder holder) { release(); }
            });
            addView(screen);
        }
        Surface surface = screen.getHolder().getSurface();
        if (surface == null || !surface.isValid()) return;   // it comes with the next layout, see surfaceCreated
        String path = new File(folder, videos[at]).getPath();
        MediaPlayer old = player, next = player = new MediaPlayer();
        next.setAudioAttributes(music());
        next.setOnPreparedListener(p -> {
            if (p == player) play();
        });
        next.setOnCompletionListener(p -> {
            if (p == player) show(after(at, 1, clips, bad));
        });
        next.setOnErrorListener((p, what, extra) -> {
            if (p == player) broken("error " + what + ", " + extra);
            return true;
        });
        next.setOnInfoListener((p, what, extra) -> {
            if (p == player && what == MediaPlayer.MEDIA_INFO_VIDEO_NOT_PLAYING) broken("sound without a picture");
            return true;
        });
        decoder.execute(() -> {
            if (old != null) old.release();
            try {
                next.setDataSource(path);
                next.setSurface(surface);
                next.prepareAsync();
            } catch (IOException | RuntimeException e) {
                main.post(() -> {
                    if (next == player) broken(e.toString());
                });
            }
        });
    }

    private void play() {
        main.removeCallbacks(late);
        try {
            player.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
            player.setLooping(true);
            volume();
            player.start();
        } catch (RuntimeException e) {   // the TV's media service has just ended
            broken(e.toString());
            return;
        }
        since = SystemClock.elapsedRealtime();
        remember();
        main.removeCallbacks(follow);
        main.postDelayed(follow, FIRST_LOOK_MS);
        playing.run();
    }

    /** The lights go with the video. One from YouTube is copied from the screen, so nothing has to be decoded for it. */
    private void follow() {
        MediaPlayer clip = player;
        if (clip == null && !ready) return;
        if (clip != null && clips > 1 && SystemClock.elapsedRealtime() - since > CLIP_MS) clip.setLooping(false);   // to its end, then the next
        main.removeCallbacks(follow);
        main.postDelayed(follow, 2 * STILL_MS);   // should no answer come
        String video = videos[at];
        Lights wall = Lights.of(getContext());
        if (!wall.wantsPictures(watcher == null ? Lights.HOME : Lights.YOUTUBE)) {   // but a calm light has the colours of the video too
            if (clip == null) light(video, () -> cover(video));
            return;
        }
        if (clip != null) {   // a film's pictures come from the TV's decoder, and nobody copies those: PageLight says why
            long position = clip.getCurrentPosition();
            float brightness = LofiDream.brightness(settings);   // the veil lies over the film too, and the file knows nothing of it
            // ponytail: one picture for the whole film. Read one every few seconds, if the wall should go with the film.
            light(video, () -> {   // past the end of a short film there may be no picture: then the one from before
                File file = new File(folder, video);
                Bitmap one = frame(file, Math.max(position, LATER_MS));
                return colours(dimmed(one != null ? one : frame(file, position), brightness));
            });
            return;
        }
        long began = SystemClock.uptimeMillis();
        int now = turn, mine = ++looks;
        Bitmap seen = Bitmap.createBitmap(SEEN_WIDTH, SEEN_HEIGHT, Bitmap.Config.ARGB_8888);
        PixelCopy.OnPixelCopyFinishedListener copied = result -> {
            if (turn != now) return;
            if (result == PixelCopy.SUCCESS) {
                later(() -> colours(seen), found -> {   // the next look only now: on a busy TV they must not queue up
                    tell(found);
                    if (mine != looks) return;   // play was pressed meanwhile: that look goes on, or there would be two of them
                    main.removeCallbacks(follow);
                    main.postDelayed(follow, wall.nextLook(watcher == null ? LOOK_AT_IT_MS : WATCH_IT_MS, began));
                });
            } else {   // Some TVs keep the picture to themselves: then the cover, only once for each video.
                light(video, () -> cover(video));
            }
        };
        try {
            PixelCopy.request(window, seen, copied, main);
        } catch (IllegalArgumentException e) {   // the surface has just gone
            seen.recycle();
        }
    }

    private static Bitmap frame(File clip, long ms) throws IOException {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(clip.getPath());
            return Build.VERSION.SDK_INT < 27 ? reader.getFrameAtTime(ms * 1000) : reader.getScaledFrameAtTime(ms * 1000,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SEEN_WIDTH, SEEN_HEIGHT);
        } finally {
            reader.release();
        }
    }

    /** As dark as the veil makes the screen (LofiDream.dim). On a copy, where the reader's picture cannot be drawn on. */
    private static Bitmap dimmed(Bitmap picture, float brightness) {
        if (picture == null || brightness >= 1) return picture;
        Bitmap own = picture.isMutable() ? picture : picture.copy(Bitmap.Config.ARGB_8888, true);
        if (own == null) return picture;   // no memory for a copy: rather too bright than no colours
        if (own != picture) picture.recycle();
        LofiDream.dim(own, brightness);
        return own;
    }

    /** A clip is only heard as long as no other app wants to be. YouTube's player sees to that itself. */
    private void volume() {
        if (sound && player != null) {
            loud(audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        } else {
            audio.abandonAudioFocusRequest(focus);
            loud(false);
        }
    }

    private void loud(boolean on) {
        if (player != null) player.setVolume(on ? 1 : 0, on ? 1 : 0);
    }

    private static AudioAttributes music() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    private void release() {
        MediaPlayer old = player;
        player = null;
        if (old != null) decoder.execute(old::release);
    }

    private void closeClip() {
        if (screen == null) return;
        release();
        volume();
        removeView(screen);
        screen = null;
    }

    // ---- YouTube ----------------------------------------------------------------------------------

    /** The page around YouTube's player. The question before it loads the browser, which takes about a second, here and
     *  not on the main thread; on a TV without one it fails. */
    private String page() throws IOException {
        WebSettings.getDefaultUserAgent(getContext());
        try (InputStream in = getResources().openRawResource(R.raw.lofi_player)) {
            byte[] page = new byte[in.available()];
            new DataInputStream(in).readFully(page);
            return new String(page, StandardCharsets.UTF_8);
        }
    }

    private void openPage(String page) {
        if (page == null) {
            noTube();
            return;
        }
        web = new WebView(getContext());
        WebSettings may = web.getSettings();
        may.setJavaScriptEnabled(true);
        may.setMediaPlaybackRequiresUserGesture(false);
        may.setAllowFileAccess(false);
        may.setAllowContentAccess(false);
        may.setSupportMultipleWindows(true);   // and nobody opens one when it is asked for, so there is none
        web.setWebViewClient(new WebViewClient() {
            /** Asked before the page itself goes anywhere else. It has no reason to. */
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (view == web && line == null) connect();
            }

            /** The TV needed the memory. Without this answer Android would end the home screen too. */
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                if (view == web) noTube();
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            /** Before a video starts, WebView shows a grey play button, or this. */
            @Override public Bitmap getDefaultVideoPoster() {
                return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
            }
        });
        web.setBackgroundColor(Color.BLACK);
        web.setAlpha(0.01f);   // the clock stays until the player is ready; at 0 the page would not be drawn, and wait
        addView(web);
        web.loadDataWithBaseURL(site(), page, "text/html", "utf-8", null);
    }

    /** Who shows the video: YouTube wants an app to say so, with its own name as the address of the page. */
    private String site() {
        return "https://" + getContext().getPackageName();
    }

    /** Gives the page a line to the app, which no other page and no script from outside can use, and the first video. */
    private void connect() {
        WebMessagePort[] ends = web.createWebMessageChannel();
        WebMessagePort mine = line = ends[0];
        mine.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
            @Override public void onMessage(WebMessagePort port, WebMessage message) {
                if (line == mine) hear(String.valueOf(message.getData()));
            }
        });
        String first = videos[at] + (watcher == null ? "" : " " + from / 1000f + " " + size(0));
        web.postWebMessage(new WebMessage(first, new WebMessagePort[]{ends[1]}), Uri.parse(site()));
        until(ANSWER_MS, this::noTube);
    }

    private void say(String word) {
        line.postMessage(new WebMessage(word));
    }

    /** What the page says about the player, with the numbers of YouTube's own description. */
    private void hear(String word) {
        if (watcher != null) watcher.accept(word);
        if (word.startsWith("time") && Log.isLoggable(TAG, Log.VERBOSE)) Log.v(TAG, word);   // to measure how late the lights are
        if (web == null || word.startsWith("time")) return;   // the watcher has just closed it, or there is nothing new
        Log.d(TAG, videos[at] + ": " + word);
        switch (word) {
            case "ready":
                ready = true;
                web.animate().alpha(1).setDuration(SHOW_MS);
                sound(sound);
                if (watcher == null) {   // else it begins by itself, which is quicker
                    size(0);
                    say("video " + videos[at]);
                }
                until(ANSWER_MS, this::noTube);
                break;
            case "error 0":   // not from YouTube: the page cannot get the player at all
                noTube();
                break;
            case "state 0":   // the end
                if (watcher == null) show(after(at, 1, clips, bad));
                break;
            case "state 1":   // it plays
                main.removeCallbacks(smaller);
                main.removeCallbacks(late);
                main.removeCallbacks(look);
                waiting = error = gone = false;
                playing.run();
                // What was wrong with the others may be over. A song that was refused stays out until the next start.
                if (!songs) Arrays.fill(bad, clips, bad.length, false);
                if (watcher == null) {
                    remember();
                    if (!songs) changeLater();   // a song plays to its end
                }
                main.removeCallbacks(follow);
                main.postDelayed(follow, watcher == null ? FIRST_LOOK_MS : 0);
                break;
            default:
                if (word.startsWith("quality")) break;   // for the log
                error |= word.startsWith("error");
                gone |= word.equals("error 100") || word.equals("error 101") || word.equals("error 150");
                paused = word.equals("state 2");
                main.removeCallbacks(smaller);
                if (paused && watcher != null) {   // somebody wants it so, and for as long as they like
                    main.removeCallbacks(late);
                    main.removeCallbacks(look);
                    waiting = false;
                    break;
                }
                // That loads the video again: not while somebody watches it. YouTube goes down by itself, only later.
                if (word.equals("state 3") && watcher == null) main.postDelayed(smaller, SLOW_MS);
                if (!waiting) until(OFFLINE_MS, this::noTube);
                if (!waiting || error) {
                    main.removeCallbacks(look);
                    main.postDelayed(look, error ? 0 : LOOK_MS);
                }
                waiting = true;
        }
    }

    /** Nothing plays. Is it this video, or the network? */
    private void look() {
        String id = videos[at];
        later(() -> {
            HttpURLConnection picture = picture(id, "default");
            try {
                return picture.getResponseCode();   // any answer will do
            } finally {
                picture.disconnect();
            }
        }, answer -> {
            if (!waiting) return;   // it plays again
            // Such a song would be refused every time: it leaves the list too. Any other error may be over tomorrow.
            if (answer != null && gone && songs) Songs.remove(getContext(), id);
            if (answer == null) main.postDelayed(look, LOOK_MS);
            else if (error) broken("refused");
            else if (!paused) until(STUCK_MS, () -> broken("does not play"));
            // Paused: YouTube asks whether anybody is there, or another app wants to be heard. So this was enough.
        });
    }

    /** YouTube cannot be reached: the own clips, if there are any. */
    private void noTube() {
        Log.w(TAG, "No YouTube");
        Arrays.fill(bad, clips, bad.length, true);
        show(after(at, way, clips, bad));
    }

    private void closePage() {
        if (web == null) return;
        if (line != null) line.close();
        line = null;
        ready = false;
        removeView(web);
        web.destroy();
        web = null;
    }

    // ---- colours ----------------------------------------------------------------------------------

    /** Gives the lights the colours of this picture. They are found out first if they are not known yet. */
    private void light(String picture, Callable<int[]> work) {
        if (known.containsKey(picture)) {
            tell(known.get(picture));
            return;
        }
        known.put(picture, null);   // so that it is not asked for twice
        later(work, colours -> {
            known.put(picture, colours);
            tell(colours);
        });
    }

    private void tell(int[] colours) {
        if (colours == null || told != null && !TubeColours.differ(colours, told)) return;
        boolean first = told == null;
        told = colours;
        if (first || watcher != null) lights.accept(colours);
        else Lights.of(getContext()).live(colours);
    }

    /** The colours of the picture that YouTube shows for a video. */
    private static int[] cover(String id) throws IOException {
        return colours(cover(id, 8));
    }

    /** That picture itself, for the page of the screen saver; null without internet. */
    static Bitmap still(String id) {
        try {
            return cover(id, 2);
        } catch (IOException e) {
            return null;
        }
    }

    private static Bitmap cover(String id, int every) throws IOException {
        BitmapFactory.Options small = new BitmapFactory.Options();
        small.inSampleSize = every;
        for (String size : new String[]{"maxresdefault", "hqdefault"}) {
            try (InputStream in = picture(id, size).getInputStream()) {
                return BitmapFactory.decodeStream(in, null, small);
            } catch (FileNotFoundException noSuchSize) {   // 404
            }
        }
        return null;
    }

    private static HttpURLConnection picture(String id, String size) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("https://i.ytimg.com/vi/" + id + "/" + size + ".jpg").openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        return c;
    }

    private static int[] colours(Bitmap picture) {
        if (picture == null) return null;
        int[] colours = LightColors.of(picture);
        picture.recycle();
        return colours;
    }

    // ---- plain functions (LofiVideoTest) ----------------------------------------------------------

    /** Shuffles them: first those that were never shown, then the others, and the one that was shown last comes last. */
    static void unseenFirst(String[] videos, List<String> seen) {
        Collections.shuffle(Arrays.asList(videos));
        Arrays.sort(videos, Comparator.comparingInt(video -> seen.indexOf(video.split("\\|", 2)[0])));
    }

    /** Shuffles them. The one that was shown last does not begin: never the same song twice in a row. */
    static void mixed(String[] videos, String last) {
        Collections.shuffle(Arrays.asList(videos));
        if (videos.length > 1 && videos[0].startsWith(last + '|')) Collections.swap(Arrays.asList(videos), 0, 1);
    }

    /** Every second video is one with a bookmark, as long as there are some. Both kinds keep their order. After a
     *  bookmarked video one without begins: so they take turns from one evening to the next as well. */
    static void inTurn(String[] videos, Set<String> liked, String last) {
        List<String> mine = new ArrayList<>(), others = new ArrayList<>();
        for (String video : videos) (liked.contains(video.split("\\|", 2)[0]) ? mine : others).add(video);
        boolean first = !liked.contains(last);
        for (int i = 0; i < videos.length; i++) {
            boolean turn = (i % 2 == 0) == first;
            videos[i] = (turn && !mine.isEmpty() || others.isEmpty() ? mine : others).remove(0);
        }
    }

    /**
     * The next video (way 1) or the one before (-1) that is not bad. The own clips, which are the first ones, stay among
     * themselves as long as one of them plays, and so do YouTube's. It can be the same one again. -1: all are bad.
     */
    static int after(int at, int way, int clips, boolean[] bad) {
        for (boolean same : new boolean[]{true, false}) {
            for (int i = 1; i <= bad.length; i++) {
                int next = Math.floorMod(at + way * i, bad.length);
                if (!bad[next] && (next < clips == at < clips) == same) return next;
            }
        }
        return -1;
    }
}
