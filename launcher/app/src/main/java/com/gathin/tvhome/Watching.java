package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.widget.Toast;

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
    /** For a shorter video it is not worth the seconds that another player needs. */
    private static final long SHORT_MS = 3 * 60_000L;
    /** The TV needs a moment to show an HDMI socket that Home opened. */
    private static final long INPUT_MS = 10_000L;
    /** Home without a key for this long, and without a screen saver: nobody needs the lights. */
    private static final long IDLE_MS = 15 * 60_000L;
    /** So often the TV's brightness is looked at: always, and while somebody is in the TV's settings. */
    private static final long LOOK_MS = 60_000L, LOOK_CLOSELY_MS = 1_000L;
    private static final String TV_SETTINGS = "com.android.tv.settings", YOUTUBE = "com.google.android.youtube.tv";
    private static final Set<String> MUSIC = new HashSet<>(Arrays.asList("com.google.android.youtube.tvmusic",
            "com.google.android.apps.youtube.music", "com.spotify.tv.android", "com.apple.android.music", "tunein.player",
            "com.amazon.mp3", "deezer.android.tv", "com.tidal.android"));
    /** What shows a film without a tile of its own: the phone's picture (AirPlay, Cast) and the TV's player for files. */
    private static final Set<String> PLAYERS = new HashSet<>(Arrays.asList("com.amlogic.airplay",
            "com.google.android.apps.mediashell", "com.tcl.ui_mediaCenter", "com.tcl.miracast"));

    /** What hangs on the HDMI socket that Home opened last, when that was, and the app of this TV that shows HDMI. */
    private static String input = HdmiTiles.TELEVISION, inputApp = "";
    private static long inputAt = -INPUT_MS;

    private final AccessibilityService ctx;
    private final Lights lights;
    private final NowPlaying player;
    private final TubeColours pictures;
    private final FilmColours films;
    private final EyeColours camera;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable watched = this::watched, idle = this::idle, look = this::look;
    private final BroadcastReceiver dreams = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            dreaming = Intent.ACTION_DREAMING_STARTED.equals(intent.getAction());
            FilmRules.front(ctx, dreaming ? "" : front);   // a film under the screen saver is paused
            if (!dreaming) key();
            update();
        }
    };
    private final Played played = new Played();
    private final Runnable switchedOn, switchedOff;
    private final String tvApp, stockHome;
    /** The app in front while the screen was on, and what that was when it went off: null for Home, "" when nobody knows.
     *  The TV's own home screen does not count: this one comes up behind the dark screen. */
    private String shown = "", before = "";
    /** The same for the next start of this app: an update or a shortage of memory may end it in standby, and Android brings
     *  the helper back in the dark. Written with every new window: at the switch-off it may be too late. */
    private static final String SHOWN_KEY = "front_at_switch_off", INPUT_KEY = "input_at_switch_off", SHOWN_BOOT_KEY = "front_boot";
    private String front = "";
    /** The video that went on in this app last (real). After Back it stays in YouTube's app. */
    private String opened = "";
    private NowPlaying.Track track;
    private boolean dreaming, awake = true, listening;

    /** @param tvApp config.xml live_tv_package: the app that shows HDMI when somebody uses the TV's own Source button
     *  @param switchedOn runs when the screen comes on again, and switchedOff when it goes off or was off already */
    Watching(AccessibilityService ctx, String tvApp, String stockHome, Runnable switchedOn, Runnable switchedOff) {
        this.ctx = ctx;
        this.tvApp = tvApp;
        this.stockHome = stockHome;
        this.switchedOn = switchedOn;
        this.switchedOff = switchedOff;
        if (inputApp.isEmpty()) inputApp = tvApp;
        lights = Lights.of(ctx);
        pictures = new TubeColours(ctx, lights::scene, this::update);
        films = new FilmColours(ctx, lights::scene, this::update);
        camera = new EyeColours(ctx, colours -> {
            if (colours == null) pictures.again();   // the lights did not listen to them meanwhile
            lights.seen(colours);
        }, this::update);
        player = new NowPlaying(ctx, now -> {
            track = now;
            update();
        });
        IntentFilter filter = new IntentFilter(Intent.ACTION_DREAMING_STARTED);
        filter.addAction(Intent.ACTION_DREAMING_STOPPED);
        ctx.registerReceiver(dreams, filter);
        // Android may start the helper anew while the screen is off.
        awake = ctx.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getState() != Display.STATE_OFF;
        String last = states().getString(SHOWN_KEY, null);
        int boot = OpenOnStart.boot(ctx);
        if (!awake) {
            shown = last;
            switchedOff.run();
        } else if (last != null && !last.equals(ctx.getPackageName()) && states().getInt(SHOWN_BOOT_KEY, boot) == boot) {
            // An update has ended the helper under an app. The window of that app is there already and does not come again:
            // without this the lights would stand still. Not after a restart of the TV, and Home comes by itself.
            main.post(() -> {
                if (front.isEmpty()) window(last);
            });
        }
        input = states().getString(INPUT_KEY, input);
        // Not the broadcasts for the screen: some TCL firmware keeps them from the app in front (ClockRefresh).
        ctx.getSystemService(DisplayManager.class).registerDisplayListener(this, main);
        listen();
        main.postDelayed(look, LOOK_MS);
    }

    /** The picture's brightness goes by the time of the day, and the lights go with it. Not while the screen is off. */
    private void look() {
        main.removeCallbacks(look);
        if (!awake) return;
        // Not a film on a page of this app either: it may have HDR.
        TvLight.look(ctx, front.equals(ctx.getPackageName()) && Lights.page == null && !dreaming && !TvLight.hdr());
        lights.follow();
        camera(source());   // the evening may have begun, and with it the lights
        main.postDelayed(look, front.equals(TV_SETTINGS) ? LOOK_CLOSELY_MS : LOOK_MS);
    }

    /** The camera looks at the screen while the lights show its picture. Not at the pages of this app and its screen saver:
     *  those tell their colours themselves, sooner and exactly. Only at its films, as nothing else can look at those. */
    private void camera(String source) {
        camera.show(!dreaming && TubeActivity.shown == null && (Lights.page == null || PageLight.filmInFront) && lights.wantsCamera(source));
    }

    /** Asks again with every new window until it is allowed: somebody may do that in the TV's settings at any time. */
    private void listen() {
        if (listening || !NowPlaying.allowed(ctx)) return;
        listening = true;
        player.start();
    }

    void close() {
        ctx.unregisterReceiver(dreams);
        ctx.getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        player.stop();
        pictures.stop();
        films.close();
        camera.show(false);
        main.removeCallbacksAndMessages(null);
    }

    /** Home opens an HDMI socket. @param place what hangs on it (HdmiTiles), or null when that is not known */
    static void input(String place) {
        input = place == null ? HdmiTiles.TELEVISION : place;
        inputAt = SystemClock.elapsedRealtime();
    }

    /** The TV was just switched on: whether nobody asked for what it shows. */
    boolean toTelevision() {
        // A console that is on may have woken the TV, and its socket may still need a moment to come up.
        if (HdmiTiles.consoleOn(ctx)) return false;
        // The TV brings its last socket back. If that was the console's: no television, a dark picture.
        if (front.equals(tvApp) && input.equals(HdmiTiles.GAMES)) return true;
        // Home was there and is not any more: somebody opens an app, and that has no window yet.
        if (before == null && front.equals(ctx.getPackageName()) && !MainActivity.inFront) return false;
        return OpenOnStart.toTelevision(front, before, tvApp, ctx.getPackageName(), stockHome);
    }

    /** The same for somebody who wants Home then. */
    boolean toHome() {
        if (MainActivity.inFront) {   // not "front is this app": that may still be TubeActivity, which has closed
            before = null;   // Home was there: what comes now, somebody has opened
            return false;
        }
        return OpenOnStart.toHome(front, before, tvApp, ctx.getPackageName(), stockHome);
    }

    /** The screen is off, as far as this helper knows: the word that it is on again may come a moment late. */
    boolean dark() {
        return !awake;
    }

    /** Its window comes back by itself when the TV is switched on: nobody has opened it. */
    boolean was(String pkg) {
        return pkg.equals(before);
    }

    /** The console's socket was in front when the TV was switched off. */
    boolean console() {
        return tvApp.equals(shown) && input.equals(HdmiTiles.GAMES);
    }

    /** Home stands behind the dark screen: what is over it at switch-on, somebody has opened. */
    void homeWaits() {
        if (!awake) shown = null;   // not in the note: an update in the dark would take Home for the app of last time
    }

    /** Home stood behind the dark screen, so it is on the screen already, unless something came over it. */
    boolean waited() {
        return before == null;
    }

    private void shows(String pkg) {
        shown = pkg;
        states().edit().putString(SHOWN_KEY, pkg).putString(INPUT_KEY, input)
                .putInt(SHOWN_BOOT_KEY, OpenOnStart.boot(ctx)).apply();
    }

    private SharedPreferences states() {
        return ctx.getSharedPreferences(OpenOnStart.BOOT_PREFS, Context.MODE_PRIVATE);
    }

    /** Info was held. In a game the lights go on to their next mode; else it is about a video (real). */
    void held() {
        if (dreaming || !Lights.GAMES.equals(source())) {
            real();
        } else if (lights.known()) {
            Context words = LauncherLocale.wrap(ctx);
            Toast.makeText(ctx, words.getString(R.string.lights_mode, words.getString(lights.nextGame())), Toast.LENGTH_SHORT).show();
            update();   // the camera opens for the picture, and closes after it
        }
    }

    /** The YouTube video in front goes on in this app, at the same second, where the lights see its picture
     *  (TubeActivity). Or back again. */
    private void real() {
        if (TubeActivity.shown != null) {
            TubeActivity.shown.back();
            return;
        }
        if (dreaming || !front.equals(YOUTUBE)) return;
        String id = pictures.video();
        if (track == null || id.isEmpty() || !pictures.fits()) {
            Toast.makeText(ctx, R.string.tube_unknown, Toast.LENGTH_SHORT).show();
            return;
        }
        opened = id;
        ctx.startActivity(new Intent(ctx, TubeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)   // not one that still waits
                .putExtra(TubeActivity.ID, id).putExtra(TubeActivity.TITLE, track.title)
                .putExtra(TubeActivity.AT, track.durationMs > 0 ? track.positionMs() : 0));   // a live one begins now
    }

    /** Another app's screen came to the front. */
    void window(String pkg) {
        if (!pkg.equals(ctx.getPackageName()) && SystemClock.elapsedRealtime() - inputAt < INPUT_MS) {
            inputApp = pkg;
            inputAt = -INPUT_MS;
        }
        front = pkg;
        if (MainActivity.inFront) opened = "";
        // After TubeActivity YouTube's app comes, also when the screen was off meanwhile.
        if (awake && !pkg.equals(stockHome)) {
            shows(TubeActivity.shown != null ? YOUTUBE : MainActivity.inFront ? null : pkg);
        }
        // YouTube's app was opened while the page waited: whoever leaves it does not want the old video again.
        if (pkg.equals(YOUTUBE) && TubeActivity.waits != null) TubeActivity.waits.finish();
        listen();
        key();
        if (awake) FilmRules.front(ctx, pkg);
        update();
        look();
    }

    /** Somebody pressed a button, or is there anyway: lights that rest go on again, and the time until they rest begins
     *  anew. */
    void key() {
        main.removeCallbacks(idle);
        main.postDelayed(idle, IDLE_MS);
        // Some TCL firmware does not tell an app that the screen is on again (see ClockRefresh): look at it.
        if (!awake) onDisplayChanged(Display.DEFAULT_DISPLAY);
        if (lights.resting()) lights.home(null);
    }

    private void idle() {
        if (Lights.HOME.equals(source()) && !dreaming && !SaverActivity.shown && hearsKeys()) lights.rest();
    }

    /** Not with key_filter off, or with a game controller (GamepadPassthrough): then nobody knows who is there. */
    private boolean hearsKeys() {
        AccessibilityServiceInfo info = ctx.getServiceInfo();
        return info != null && (info.flags & AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) != 0;
    }

    /** Something has changed: what is in front, what plays, or whether the lights shine. */
    void update() {
        if (!awake) return;
        NowPlaying.Track shown = track != null && track.pkg.equals(front) && !dreaming ? track : null;
        if (shown != null) lights.song(shown.title);   // before app(), which shows it
        films.play(shown == null || shown.pkg.equals(YOUTUBE) ? null : shown);
        if (shown == null || films.found()) pictures.stop();
        else pictures.play(shown, false);   // first, as source() asks whether this one is a song
        String source = source();
        camera(source);
        boolean wanted = lights.wantsPictures(source) && !camera.sees();   // the camera knows them better
        if (shown != null && !films.found()) pictures.play(shown, wanted);
        if (!dreaming && source != null) {   // the screen saver tells its colours itself
            if (!Lights.HOME.equals(source)) lights.app(source, TubeActivity.shown != null ? YOUTUBE : source.equals(Lights.page) ? source : front);
            // Music behind Home goes on to the next song: no reason to wake them.
            else if (!lights.resting() && !lights.tries()) lights.home(null);
        }
        lights.still(shown != null && !films.found() && pictures.still());
        films.show(wanted);   // after app(), which forgets the colours of the app before
        boolean tube = shown != null && shown.pkg.equals(YOUTUBE);
        count(tube ? shown.title : "", shown != null && shown.playing);
        // For "Your songs" in the screen saver. sure(): it is this video, and no advertisement under its title.
        if (tube && shown.playing && pictures.sure() && pictures.song() && !Songs.newest(ctx, pictures.video())) {
            Songs.add(ctx, pictures.video(), shown.title);
        }
        // Songs stay: their lights move with the music, by a choice of its own. And with a camera every video can stay.
        if (tube && shown.playing && TubeActivity.shown == null && lights.real() && !EyeColours.on(ctx) && Lights.YOUTUBE.equals(source)
                && lights.wantsPictures(source) && pictures.sure() && byItself(pictures.video(), opened, shown.durationMs)) real();
    }

    private void count(String video, boolean playing) {
        long left = played.left(video, playing, SystemClock.uptimeMillis());
        main.removeCallbacks(watched);
        if (left > 0) main.postDelayed(watched, left);
    }

    /** Which of the lights' settings belongs to what is in front; null leaves the lights as they are. */
    private String source() {
        if (TubeActivity.shown != null) return Lights.YOUTUBE;
        if (Lights.page != null && front.equals(ctx.getPackageName())) return Lights.page;
        boolean song = track != null && track.pkg.equals(front) && front.equals(YOUTUBE) && pictures.song();
        String source = source(front, ctx.getPackageName(), front.equals(inputApp) ? input : null, song,
                ctx.getPackageManager().getLeanbackLaunchIntentForPackage(front) != null);
        return films.found() && (source == null || source.equals(Lights.FILMS)) ? Lights.OWN
                : Lights.FILMS.equals(source) ? lights.own(front) : source;
    }

    /** A video that ran for some minutes: its series, its words and its channel go up in the suggestions. */
    private void watched() {
        if (track == null || !track.title.equals(played.video)) return;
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
        FilmRules.front(ctx, on ? front : "");
        if (on) {
            before = shown;
            switchedOn.run();
            key();
            update();
            look();
        } else {
            pictures.stop();
            films.play(null);
            camera.show(false);
            count("", false);
            switchedOff.run();
        }
    }

    @Override public void onDisplayAdded(int id) { }

    @Override public void onDisplayRemoved(int id) { }

    // ---- plain functions (WatchingTest) -----------------------------------------------------------

    /** How long the video in front has played. A pause, a look at Home or a screen that is off does not count, and does
     *  not begin anew either. */
    static final class Played {
        private String video = "";
        private long left, since = -1;   // -1: it does not play

        /**
         * @param now "" when there is no video in front
         * @return the time until it counts as watched; 0 when nothing has to be waited for
         */
        long left(String now, boolean playing, long time) {
            if (since >= 0) left -= time - since;
            since = -1;
            if (!now.isEmpty() && !now.equals(video)) {
                video = now;
                left = WATCHED_MS;
            }
            if (now.isEmpty() || !playing || left <= 0) return 0;
            since = time;
            return left;
        }
    }

    /** Whether this video goes on in this app by itself: once, and not a short one. */
    static boolean byItself(String video, String opened, long durationMs) {
        return !video.isEmpty() && !video.equals(opened) && (durationMs <= 0 || durationMs >= SHORT_MS);
    }

    /** Apps that are neither YouTube nor for music: each can have lights of its own. */
    static boolean film(String pkg, String home) {
        return !pkg.equals(inputApp) && Lights.FILMS.equals(source(pkg, home, null, false, true));
    }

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
