package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Knows what the TV shows now, for the lights behind it and for the suggestions: Home, an HDMI socket, a video, a song or
 * a film. It lives in the helper for the remote's buttons (HomeKeyService), which stays when Home does not. Nothing
 * looks at the screen, and nothing runs by itself: Android tells which app is in front and what plays.
 *
 * All methods are for the main thread.
 */
final class Watching implements DisplayManager.DisplayListener {
    /** After this time a video counts as watched. */
    private static final long WATCHED_MS = 5 * 60_000L;
    /** The TV needs a moment to show an HDMI socket that Home opened. */
    private static final long INPUT_MS = 10_000L;
    /** Home without a key for this long, and without a screen saver: nobody needs the lights. */
    private static final long IDLE_MS = 15 * 60_000L;
    private static final String YOUTUBE = "com.google.android.youtube.tv";
    private static final Set<String> MUSIC = new HashSet<>(Arrays.asList("com.google.android.youtube.tvmusic",
            "com.google.android.apps.youtube.music", "com.spotify.tv.android", "com.apple.android.music", "tunein.player",
            "com.amazon.mp3", "deezer.android.tv", "com.tidal.android"));
    /** What shows a film without a tile of its own: the phone's picture (AirPlay, Cast) and the TV's player for files. */
    private static final Set<String> PLAYERS = new HashSet<>(Arrays.asList("com.amlogic.airplay",
            "com.google.android.apps.mediashell", "com.tcl.ui_mediaCenter", "com.tcl.miracast"));

    /** What hangs on the HDMI socket that Home opened last, when that was, and the app of this TV that shows HDMI. */
    private static String input = HdmiTiles.TELEVISION, inputApp = "";
    private static long inputAt = -INPUT_MS;

    private final Context ctx;
    private final Lights lights;
    private final NowPlaying player;
    private final TubeColours pictures;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable watched = this::watched, idle = this::idle;
    private final BroadcastReceiver dreams = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            dreaming = Intent.ACTION_DREAMING_STARTED.equals(intent.getAction());
            update();
        }
    };
    private String front = "", counting = "";
    private NowPlaying.Track track;
    private boolean dreaming, awake = true;

    /** @param tvApp config.xml live_tv_package: the app that shows HDMI when somebody uses the TV's own Source button */
    Watching(Context ctx, String tvApp) {
        this.ctx = ctx;
        if (inputApp.isEmpty()) inputApp = tvApp;
        lights = Lights.of(ctx);
        pictures = new TubeColours(ctx, lights::scene);
        player = new NowPlaying(ctx, now -> {
            track = now;
            update();
        });
        IntentFilter filter = new IntentFilter(Intent.ACTION_DREAMING_STARTED);
        filter.addAction(Intent.ACTION_DREAMING_STOPPED);
        ctx.registerReceiver(dreams, filter);
        // Not the broadcasts for the screen: some TCL firmware keeps them from the app in front (ClockRefresh).
        ctx.getSystemService(DisplayManager.class).registerDisplayListener(this, main);
        if (NowPlaying.allowed(ctx)) player.start();
    }

    void close() {
        ctx.unregisterReceiver(dreams);
        ctx.getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        player.stop();
        pictures.stop();
        main.removeCallbacksAndMessages(null);
    }

    /** Home opens an HDMI socket. @param place what hangs on it (HdmiTiles), or null when that is not known */
    static void input(String place) {
        input = place == null ? HdmiTiles.TELEVISION : place;
        inputAt = SystemClock.elapsedRealtime();
    }

    /** Another app's screen came to the front. */
    void window(String pkg) {
        if (!pkg.equals(ctx.getPackageName()) && SystemClock.elapsedRealtime() - inputAt < INPUT_MS) {
            inputApp = pkg;
            inputAt = -INPUT_MS;
        }
        front = pkg;
        update();
    }

    /** Somebody pressed a button. */
    void key() {
        main.removeCallbacks(idle);
        main.postDelayed(idle, IDLE_MS);
        if (lights.resting()) update();
    }

    private void idle() {
        if (Lights.HOME.equals(source()) && !dreaming) lights.rest();
    }

    private void update() {
        if (!awake) return;
        String source = source();
        NowPlaying.Track shown = track != null && track.pkg.equals(front) && !dreaming ? track : null;
        if (shown == null) pictures.stop();
        else pictures.play(shown, lights.wantsPictures(source));
        if (!dreaming && source != null) {   // the screen saver tells its colours itself
            if (Lights.HOME.equals(source)) lights.home(null);
            else lights.app(source);
        }
        String video = shown == null || !shown.pkg.equals(YOUTUBE) ? "" : shown.title;
        if (video.equals(counting)) return;
        counting = video;
        main.removeCallbacks(watched);
        if (!video.isEmpty()) main.postDelayed(watched, WATCHED_MS);
    }

    /** Which of the lights' settings belongs to what is in front; null leaves the lights as they are. */
    private String source() {
        boolean song = track != null && track.pkg.equals(front) && pictures.song();
        return source(front, ctx.getPackageName(), front.equals(inputApp) ? input : null, song,
                ctx.getPackageManager().getLeanbackLaunchIntentForPackage(front) != null);
    }

    /** A video that ran for some minutes: its series, its words and its channel go up in the suggestions. */
    private void watched() {
        if (track == null || !track.title.equals(counting)) return;
        String channel = pictures.channel();
        Shelf.Item item = new Shelf.Item(pictures.video(), "", track.artist, track.title);
        AsyncTask.SERIAL_EXECUTOR.execute(() -> {   // it writes a file
            Taste taste = Taste.of(ctx);
            taste.learn(item, LocalDateTime.now(), true);
            if (!channel.isEmpty()) taste.watched(channel, LocalDateTime.now());
        });
    }

    @Override public void onDisplayChanged(int id) {
        if (id != Display.DEFAULT_DISPLAY) return;
        boolean on = ctx.getSystemService(DisplayManager.class).getDisplay(id).getState() != Display.STATE_OFF;
        if (on == awake) return;
        awake = on;
        lights.screen(on);
        if (on) update();
        else pictures.stop();
    }

    @Override public void onDisplayAdded(int id) { }

    @Override public void onDisplayRemoved(int id) { }

    // ---- plain functions (WatchingTest) -----------------------------------------------------------

    /**
     * @param input what hangs on the HDMI socket in front, or null for an app
     * @param tile  the app has a tile on Home: not the TV's settings, a keyboard or a panel
     */
    static String source(String pkg, String home, String input, boolean song, boolean tile) {
        if (pkg.equals(home)) return Lights.HOME;
        if (input != null) return input.equals(HdmiTiles.GAMES) ? Lights.GAMES : Lights.TV;
        if (song || MUSIC.contains(pkg)) return Lights.MUSIC;
        if (pkg.equals(YOUTUBE)) return Lights.YOUTUBE;
        return tile || PLAYERS.contains(pkg) ? Lights.FILMS : null;
    }
}
