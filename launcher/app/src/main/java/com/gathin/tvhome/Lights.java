package com.gathin.tvhome;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.net.ConnectivityManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.view.Display;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.Matcher;

/**
 * The lights behind the TV: LEDs on a WLED controller in the same Wi-Fi. A TV cannot look at the film it plays (copy
 * protection, HDMI), so Home sends the colours it knows: of its own picture, of the tile that was opened, or of a
 * YouTube video (TubeColours). The controller works out the movement, so a film costs the TV nothing: one small message
 * when something changes, and no timer. Nothing is written to the controller's memory; after a power cut it starts as
 * it always did.
 *
 * All methods are for the main thread and return at once. One background thread talks to the controller.
 */
final class Lights {
    static final String ON_KEY = "lights_on", BRIGHTNESS_KEY = "lights_brightness", DARK_ONLY_KEY = "lights_dark_only";
    /** The brightness goes up and down with the TV's (TvLight). */
    static final String FOLLOW_KEY = "lights_follow_tv";
    /** So many times as bright as the TV: by day the room is bright too, and the lights need more. The first is what
     *  everybody has who has not chosen. */
    static final String DAY_KEY = "lights_over_day", NIGHT_KEY = "lights_over_night";
    static final float[] DAY = {2, 4, 8, 0.5f, 1}, NIGHT = {1, 2, 4, 8, 0.5f};
    /** How the lights move (Strip.Move, in small letters). */
    static final String MOVE_KEY = "lights_move";
    /** So many changes of the LEDs a second; 0: as the TV can. */
    static final String SPEED_KEY = "lights_speed";
    /** So many times a second the app looks at its own picture for the colours: Home, the screen saver and TubeActivity.
     *  0: by itself. */
    static final String LOOKS_KEY = "lights_looks";
    static final int[] LOOKS = {0, 1, 2, 5, 10, 20, 30};
    /** 1: every video of YouTube's app goes on in this app by itself, where the lights see its picture (Watching). */
    static final String REAL_KEY = "lights_real";
    /** The range of their light. 0: as the picture on the TV, 1: SDR, 2: HDR. */
    static final String RANGE_KEY = "lights_range";
    private static final int SDR = 1, HDR = 2;
    /** Films: the lights cannot know their colours, so they may be weaker there. So much of the brightness, in percent. */
    static final String DIM_KEY = "lights_films_dim";
    static final int[] DIMS = {100, 50, 25, 10};
    /** The screen saver: so much of the usual brightness there, in percent. More too, where the wall is part of the show. */
    static final String SAVER_BRIGHT_KEY = "lights_saver_brightness";
    static final int[] SAVER_BRIGHT = {100, 200, 400, 10, 25, 50};
    /** The colours for games, as nothing tells an app what a console shows: those of Home, or a pair for loud and quiet. */
    static final String GAME_KEY = "lights_game";
    static final int[][] GAMES_COLOURS = {null, {0xFF3000, 0x0040FF, 0xFFFFFF}, {0xFF1800, 0xFF7000, 0x400000},
            {0xFF0000, 0x0000FF, 0x0000FF}, {0x30FF20, 0x00A080, 0xFFD000}, {0x9020FF, 0x0030A0, 0x00C0FF}};
    /** What Info goes through while somebody holds it in a game: the sound with each of these colours, and then these looks.
     *  The effect only when somebody has set one up for games, and the picture only with a camera. */
    private static final LightsActivity.Look[] AFTER_COLOURS = {LightsActivity.Look.CALM, LightsActivity.Look.WHITE,
            LightsActivity.Look.EFFECT, LightsActivity.Look.PICTURE};
    private static final long SOUND_TURN_MS = 3 * 60_000L;
    /** Which LED sits at which corner (Strip.places), and how many there are. */
    /** How strong the red, green and blue of the LEDs are, see Strip.even. */
    static final String EVEN_KEY = "lights_even";
    private static final String CORNERS_KEY = "lights_corners", COUNT_KEY = "lights_count";
    /** What the TV shows, and the key of the choice for it: "picture", "beat" (its colours, moved by the
     *  music), "calm", "sound", "white" or "off". */
    static final String HOME = "lights_home", TV = "lights_tv", GAMES = "lights_games", YOUTUBE = "lights_youtube",
            MUSIC = "lights_music", FILMS = "lights_films", OWN = "lights_own", SAVER = "lights_saver";
    /** Which of SOUNDS for songs, and which for television, games and films; 0: by turns. */
    static final String MUSIC_PATTERN_KEY = "lights_music_pattern", SOUND_PATTERN_KEY = "lights_sound_pattern";
    /** "Picture and music": the effects that take turns there (Effects.saved). Without it all that the controller has. */
    static final String MUSIC_EFFECTS_KEY = "lights_music_effects";
    /** So long one of them runs at most, also when the song goes on: a mix can take hours. */
    private static final long LONG_MS = 6 * 60_000L;
    /** The colours on the wall: 0 exactly as in the picture, 1 soft, 2 vibrant, 3 very vibrant, 4 warm. So full they are. */
    static final String FULL_KEY = "lights_fullness";
    private static final float[] FULL = {1f, 0.6f, 1.4f, 2f, 1f};
    private static final int WARM = 4;
    /** An app may have a choice of its own: this and its package name. Without one it has that of FILMS. */
    static final String APP = "lights_app_";
    /** For the choice "effect": its key and this lead to the effect with its settings (Effects.text), and to its name. */
    static final String EFFECT_KEY = "_effect", EFFECT_NAME_KEY = "_effect_name";
    /** Learned by itself: the controller, and how its lights were before. */
    private static final String ADDRESS_KEY = "lights_address", NAME_KEY = "lights_name", BEFORE_KEY = "lights_before";
    /** More controllers that show the same: a list with the service, name, address and count of each, and its state before. */
    private static final String OTHERS_KEY = "lights_others";
    private static final long QUIET_MS = 3_000L;
    /** The lights are dark because of this app, so the next picture lights them. When somebody else switched them off,
     *  a picture leaves them off. Kept in the settings, as the TV may end this app in standby. */
    private static final String DARK_KEY = "lights_dark";
    /** A picture sends its colours after this time: walking along the tiles is one message, not ten. */
    /** How soon a change comes, against the moment of the video that the player tells: in ms, by the choice. */
    static final String SOFT_KEY = "lights_soft", EARLY_KEY = "lights_early";
    static final int[] EARLY = {0, 200, 500, 1_000, -1_000, -500, -200};
    static volatile int early;
    private static final long PICTURE_MS = 600L;
    /** A camera that has just been opened needs some seconds for its first look. After standby the Wi-Fi has to come first. */
    private static final long FIRST_LOOK_MS = 8_000L;
    /** The controller goes dark by itself after ALONE minutes: no light burns all night because the TV has lost its power
     *  or the Wi-Fi. While the TV is on it says so every few minutes. */
    private static final int ALONE = 15;
    private static final long HERE_MS = 5 * 60_000L, SOON_MS = 10_000L, TIMER_MS = 300L, STEADY_MS = 20_000L;
    private static final long PAUSE_MS = 2_000L, SEARCH_MS = 8_000L, SEARCH_AGAIN_MS = 60_000L;
    private static final int TIMEOUT_MS = 3_000, WIFI_SECONDS = 30, MAX_BYTES = 64 * 1024;
    /** In place of a message: put the lights back as they were. */
    private static final String BACK = "back";
    private static final Pattern LENGTH = Pattern.compile("(?i)\r\ncontent-length: *(\\d{1,7})\r\n");

    private static Lights instance;

    private final Context application;
    private final SharedPreferences settings;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        work.run();
    }, "lights"));
    private final Runnable picture = () -> show(false), here = this::here;
    private boolean waiting;   // for the next here()
    /** What the TV shows now, and the app in front: the screen saver may lie over it. null: Home. */
    private String source = HOME, open, openedBy;
    /** Home's colours (warm until its first picture), and those of the video that plays or null. */
    private int[] home = LightColors.rich(new int[3], 3), scene;
    /** Switched on by hand: they shine by day too, until the TV goes to sleep. */
    private boolean always;
    /** And after Android has restarted the app, or an update. The value is the start of the TV that it belongs to. */
    private static final String ALWAYS_KEY = "lights_always";
    private boolean resting, saver;
    private final Strip strip = new Strip();
    /** Where every LED sits. null: nobody knows yet how many there are. */
    private float[] places;
    /** The set-up shows single LEDs. */
    private boolean setUp;
    /** The page Lights tries a setting: "picture" with the colours of the rainbow, or "sound". */
    private volatile String preview;
    private Strip.Move previewMove;
    /** What the controller shows by itself should the packets for single LEDs stop. It is told once, and not with every
     *  picture: a message makes it stumble. */
    private int[] under;
    /** The controller's effects for "Picture and music" (Effects.music). null: it has not said them yet. */
    private Map<String, String> pulses;
    private boolean learning;   // it is asked for them
    private long learntAt = -SEARCH_AGAIN_MS;
    /** The one that runs, the one that somebody looks at in the list (or null), and the song or video it runs for. */
    private String pulse, trial, song = "";
    private long pulseAt = -LONG_MS;
    private final Random random = new Random();
    /** The effect as the controller gets it, to lie over the picture (layer). null: the picture alone, or another look. */
    private volatile String layer;
    /** The controller does not let this app lay anything over the picture: the app moves the lights itself (Beat). */
    private volatile boolean plain;
    /** The number of LEDs has been asked for. */
    private boolean asked;
    private volatile boolean asleep;
    /** The newest message that is not delivered yet; an older one is forgotten. */
    private final AtomicReference<String> wanted = new AtomicReference<>();
    private volatile long searchedAt = -SEARCH_AGAIN_MS;
    /** After the TV was switched on nothing shines before this moment: it may go from Home to an HDMI socket at once, and
     *  the lights come up one time, with what stays. */
    private static final long SETTLE_MS = 1_500L;
    private long settled;
    private final Runnable settle = () -> show(true);
    /** The lights are dark between two looks. */
    private boolean dipped;
    private String sent;   // background thread, like the next two
    private long fadedAt, othersAt;   // othersAt: one of them did not answer, not before then again
    private boolean lost;
    /** The layer that the controller has. "": one that is not known, null: none. looked: an old one would have been seen. */
    private String laid;
    private boolean looked;
    /** The live colours are for the picture's segment alone (mainOnly). Without a layer too, when a PIN keeps that setting. */
    private boolean apart;
    /** This app has lit them, and has not switched them off since. */
    private boolean lit;
    /** When they shone, as far as this app knows. 0: at the last look somebody had switched them off. */
    private long shoneAt;

    private Lights(Context application) {
        this.application = application;
        settings = application.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        Strip.even = Strip.even(settings.getString(EVEN_KEY, null));
        always = settings.getInt(ALWAYS_KEY, -2) == OpenOnStart.boot(application);
        places();
        strip.others = others();
        // The app may have been restarted while they shone: their timer still needs renewing, and may be nearly over.
        lit = on() && settings.contains(BEFORE_KEY) && !settings.getBoolean(DARK_KEY, false);
        waiting = lit && main.postDelayed(here, SOON_MS);
    }

    static synchronized Lights of(Context ctx) {
        if (instance == null) instance = new Lights(ctx.getApplicationContext());
        return instance;
    }

    boolean on() {
        return settings.getBoolean(ON_KEY, false);
    }

    boolean real() {
        return settings.getInt(REAL_KEY, 0) == 1;
    }

    /** The controller was found once. */
    boolean known() {
        return settings.contains(ADDRESS_KEY);
    }

    /** Home's colours now. */
    int[] colours() {
        return home;
    }

    /** The screen saver has ended: Home shows the picture from before, and does not tell its colours again. */
    void restore(int[] colours) {
        home = colours;
        // Else Watching tells what is in front now. Not on the way to standby: the lights would come on again.
        if (HomeKeyService.running == null && application.getSystemService(PowerManager.class).isInteractive()) show(false);
    }

    /** On remembers how the lights are now and shows the colours; off puts the lights back. */
    void setOn(boolean on) {
        always = on;
        resting = false;
        settings.edit().putBoolean(ON_KEY, on).putInt(ALWAYS_KEY, on ? OpenOnStart.boot(application) : -2).apply();
        searchedAt = -SEARCH_AGAIN_MS;   // somebody is looking at the lights
        plain = false;
        if (on) {
            show(true);
            return;
        }
        send(BACK);
        main.removeCallbacks(here);   // it sends that once more, if the controller is away just now
        waiting = main.postDelayed(here, HERE_MS);
    }

    /** Info twice on the remote: whatever they do now, the other. true: they shine. */
    boolean toggle() {
        boolean on = !(on() && shines());   // switched on, but waiting for the evening: somebody wants light now
        setOn(on);
        return on;
    }

    /** Info held in a game: its lights go on to the next mode. Dark ones only come on, with the mode they have.
     *  @return the name of the mode */
    int nextGame() {
        boolean dark = !(on() && shines());
        boolean camera = EyeColours.on(application);   // while the lights are dark it is closed, and sees nothing
        int mode = gameMode(camera ? wish(GAMES) : choice(GAMES), settings.getInt(GAME_KEY, 0)), colours = GAMES_COLOURS.length;
        if (!dark || mode < 0) {
            mode = nextGame(mode, settings.contains(GAMES + EFFECT_KEY), camera);
            settings.edit().putString(GAMES, mode < colours ? "sound" : AFTER_COLOURS[mode - colours].key)
                    .putInt(GAME_KEY, mode < colours ? mode : 0).apply();
        }
        if (dark) setOn(true);
        else show(true);   // somebody asks for light, also when another app has switched it off
        return mode < colours ? LightsActivity.GAMES[mode] : AFTER_COLOURS[mode - colours].title;
    }

    /** The number of a mode for games: first those of GAMES_COLOURS, then AFTER_COLOURS. -1: another look, like off. */
    static int gameMode(String look, int colours) {
        for (int i = 0; i < AFTER_COLOURS.length; i++) if (AFTER_COLOURS[i].key.equals(look)) return GAMES_COLOURS.length + i;
        return look.equals("sound") ? Math.floorMod(colours, GAMES_COLOURS.length) : -1;
    }

    static int nextGame(int mode, boolean effect, boolean camera) {
        for (int next = mode + 1; next < GAMES_COLOURS.length + AFTER_COLOURS.length; next++) {
            LightsActivity.Look look = next < GAMES_COLOURS.length ? null : AFTER_COLOURS[next - GAMES_COLOURS.length];
            if ((effect || look != LightsActivity.Look.EFFECT) && (camera || look != LightsActivity.Look.PICTURE)) return next;
        }
        return 0;
    }

    /** Until it is null again the lights show what a setting does, not what the TV shows. */
    void preview(String look, Strip.Move move) {
        preview = look;
        previewMove = move;
        trial = null;
        strip.quick = look != null;
    }

    /** The list of the music effects: the lights show this one over the picture. null: the one that runs anyway. */
    void trial(String effect) {
        preview("beat", null);
        trial = effect;
        show(false);
    }

    /** Another choice. app() shows at once what one for films looks like, and home(null) ends that. */
    void changed() {
        show(false);
    }

    /** Home or the screen saver shows a picture with these colours. null: Home came to the front, or a button was
     *  pressed, and it still is the last one. */
    void home(int[] colours) {
        if (colours == null) {
            resting = false;
            open = null;
        } else {   // Home's next picture comes by itself, and does not end the rest
            home = colours;
        }
        source = HOME;
        scene = told = null;
        main.removeCallbacks(picture);
        if (on()) main.postDelayed(picture, PICTURE_MS);
    }

    /** The video of the screen saver shows another picture: its colours follow at once, after the first ones of home(). */
    void live(int[] colours) {
        if (!source.equals(HOME)) return;
        home = colours;
        if (choice(HOME).matches("picture|beat")) {
            show(false);
        } else {   // one message when the picture stands still, not twenty a second
            main.removeCallbacks(picture);
            main.postDelayed(picture, PICTURE_MS + lookEvery(0));   // longer than from one look to the next
        }
    }

    /** The choice for an app: its own, or the one for all of them. */
    String own(String pkg) {
        return settings.contains(APP + pkg) ? APP + pkg : FILMS;
    }

    /** Names of the controller's effects, what each can be told, and the names of its palettes: three lists in JSON, or
     *  null when it does not answer. */
    void effects(Consumer<String[]> done) {
        network.execute(() -> {
            String[] out = {ask("/json/effects", null), ask("/json/fxdata", null), ask("/json/palettes", null)};
            main.post(() -> done.accept(Arrays.asList(out).contains(null) ? null : out));
        });
    }

    /** The music effects of the controller that can lie over a picture (Effects.music). Empty: it cannot do that. null: it
     *  does not answer. */
    void music(Consumer<Map<String, String>> done) {
        if (pulses != null && !pulses.isEmpty()) {
            done.accept(pulses);
            return;
        }
        network.execute(() -> {
            String state = ask("/json/state", null), names = ask("/json/effects", null), about = ask("/json/fxdata", null);
            Map<String, String> found = null;
            try {
                if (state != null && names != null && about != null) {
                    found = canLayer(state) ? Effects.music(EffectsActivity.list(names), EffectsActivity.list(about)) : Collections.emptyMap();
                }
            } catch (JSONException otherDevice) {   // no answer then
            }
            Map<String, String> all = found;
            main.post(() -> {
                if (all != null) pulses = all;
                done.accept(all);
            });
        });
    }

    /** Asks for them before the first song. true: the answer is on its way, and the lights change when it is here. */
    private boolean learns() {
        long now = SystemClock.elapsedRealtime();
        if (pulses == null && !learning && now - learntAt >= SEARCH_AGAIN_MS) {
            learntAt = now;
            learning = true;
            music(found -> {
                learning = false;
                show(false);
            });
        }
        return learning;
    }

    /** false: the controller has refused a layer, and until the TV is switched on again nobody asks it any more. Or there are
     *  more strips: they get only the colours that this app sends, and would stand still while the first one moves. */
    boolean layers() {
        return !plain && strip.others.isEmpty();
    }

    /** What plays now, by its title or any other name of its own. Another one gets another music effect, with the next colours
     *  or the next app(). */
    void song(String title) {
        if (title.isEmpty() || title.equals(song)) return;   // between two songs there may be no title for a moment
        song = title;
        pulseAt = -LONG_MS;
    }

    /** The music effect for now. No timer: show() comes at least every few minutes. */
    private String pulse() {
        if (trial != null) return trial;
        List<String> from = Effects.chosen(new ArrayList<>(pulses.keySet()), settings.getString(MUSIC_EFFECTS_KEY, null));
        long now = SystemClock.elapsedRealtime();
        if (!from.contains(pulse) || now - pulseAt >= LONG_MS) {
            pulse = Effects.next(from, pulse, random);
            pulseAt = now;
        }
        return pulse;
    }

    String address() {
        return settings.getString(ADDRESS_KEY, null);
    }

    /** See Strip.places. null: nobody knows yet how many LEDs there are. */
    float[] around() {
        return places;
    }

    /** Our screen saver runs, or has ended: it tells its colours as Home does, but has a choice of its own. */
    void saver(boolean runs) {
        saver = runs;
        if (runs) resting = false;   // it may start after the lights went to rest behind Home
    }

    private boolean still;

    /** An app or a TV input is in front (TV to FILMS). Only a new one switches dark lights on: not the same one again,
     *  also when the screen saver over it has ended.
     *  @param by the app itself, as many share one choice */
    void app(String now, String by) {
        boolean opened = !now.equals(open);
        // From one video to the next in the same app, songs or not, the last colours stay until the new ones are there. So do
        // those of the camera: it sees the next app at once.
        if (!by.equals(openedBy) || opened && !(tube(now) && tube(open))) {
            told = null;
            if (!eye) scene = null;
        }
        source = open = now;
        openedBy = by;
        resting = false;
        main.removeCallbacks(picture);
        show(opened);
    }

    /** The setting that the page in front goes by, when that is a page of this app with a picture of its own: a film or a
     *  website (PageLight). Else null. */
    static String page;

    void page(String now) {
        page = now;
        if (now != null) app(now, now);
        else if (HomeKeyService.running == null) home(null);   // with the helper, Watching hears what comes to the front
    }

    /** A page of this app tries a look: that ends with the page (home), not with the word that its window is there. */
    boolean tries() {
        return open != null && application.getPackageName().equals(openedBy);
    }

    private static boolean tube(String source) {
        return YOUTUBE.equals(source) || MUSIC.equals(source);   // null: nothing was open yet
    }

    /** The video in front shows another picture (TubeColours). Its colours follow, but dark lights stay dark. */
    void scene(int[] colours) {
        if (source.equals(HOME)) return;
        told = colours;
        if (eye) return;
        scene = colours;
        if (choice(source).matches("picture|sound|beat")) show(false);
    }

    /** A camera looks at the screen, and knows the colours of whatever is on it (EyeColours). */
    private boolean eye;
    /** It was opened a moment ago, and its first look may still come: the lights keep the colours they have until then, and
     *  change once instead of twice. */
    private boolean awaits;
    /** The last time no look came. Then nobody waits for the camera, as it may not be there at all. */
    private boolean absent;
    private final Runnable late = () -> {
        awaits = false;
        absent = true;
        show(false);
    };
    /** The last colours from scene(). While a camera sees the screen they wait here. */
    private int[] told;

    /** The camera was just opened, or it closes. */
    void camera(boolean opens) {
        main.removeCallbacks(late);
        awaits = opens && !absent;
        if (awaits) main.postDelayed(late, FIRST_LOOK_MS);
    }

    /** @param colours null: the camera does not see the screen any more. */
    void seen(int[] colours) {
        eye = colours != null;
        main.removeCallbacks(late);
        awaits = false;
        scene = eye ? colours : told;
        if (eye) {
            absent = false;
            if (!source.equals(HOME) && choice(source).matches("picture|beat")) show(false);
        } else {   // not at once: an app(), a home() or our screen saver may follow, and the lights do not change twice
            main.postDelayed(() -> {
                if (!source.equals(HOME) && !saver) show(false);
            }, PICTURE_MS);
        }
    }

    /** With a camera the lights would show the picture of this. null: of what they show now, as that stays. */
    boolean wantsCamera(String source) {
        String now = source == null ? this.source : source;
        return on() && shines() && !now.equals(HOME) && wish(now).matches(hears() ? "picture|beat" : "picture");
    }

    /** Of what plays there is only a cover: the lights move with its sound then, where they would follow the picture. */
    void still(boolean now) {
        if (still == now) return;
        still = now;
        show(false);
    }

    /** The time until the next look at the picture. */
    long lookEvery(long usual) {
        int times = LOOKS[Math.floorMod(settings.getInt(LOOKS_KEY, 0), LOOKS.length)];
        return times == 0 ? usual : 1000 / times;
    }

    /** The same from the end of a look that began at this uptime: a look takes its time, and "30 a second" means 30. */
    long nextLook(long usual, long began) {
        long every = lookEvery(0);
        return every == 0 ? usual : Math.max(0, began + every - SystemClock.uptimeMillis());
    }

    /** The colours of every scene are of use: else nobody has to look for them. */
    boolean wantsPictures(String source) {
        return on() && shines() && source != null && choice(source).matches("picture|sound|beat");
    }

    /** Nobody is in front of the TV: dark until home(null), app() or screen(true). */
    void rest() {
        if (!on() || asleep || saver) return;   // the screen saver starts in the same minute, and shines
        resting = true;
        main.removeCallbacks(picture);
        send(OFF);
    }

    /** The TV may have another brightness now. The same message is not sent twice. */
    void follow() {
        if (settings.getBoolean(FOLLOW_KEY, true) && !setUp) show(false);
    }

    /** How bright the lights are: as bright as the TV, or as chosen. */
    int percent() {
        int chosen = settings.getInt(BRIGHTNESS_KEY, 50);
        if (!settings.getBoolean(FOLLOW_KEY, true)) return chosen;
        boolean night = evening(LocalTime.now());
        float[] times = night ? NIGHT : DAY;
        return TvLight.percent(chosen, TvLight.now(), times[Math.floorMod(settings.getInt(night ? NIGHT_KEY : DAY_KEY, 0), times.length)]);
    }

    /** The same in the screen saver, which has so many percent of it: never dark, and never more than the lights can. */
    static int inSaver(int percent, int of) {
        return Math.max(1, Math.min(100, percent * of / 100));
    }

    private boolean wide() {
        int range = settings.getInt(RANGE_KEY, 0);
        return range == HDR || range != SDR && TvLight.hdr();
    }

    Strip.Move move() {
        try {
            return Strip.Move.valueOf(settings.getString(MOVE_KEY, "auto").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return Strip.Move.AUTO;
        }
    }

    private void places() {
        int[] corners = Strip.corners(settings.getString(CORNERS_KEY, null));
        places = corners == null ? null : Strip.places(count(), corners);
        if (places == null) places = Strip.places(count(), Strip.usual(count()));
    }

    boolean placed() {
        return settings.contains(CORNERS_KEY);
    }

    int count() {
        return settings.getInt(COUNT_KEY, 0);
    }

    /** Tells the controller how many LEDs the strip has, for good. done: with the number it has now. */
    void count(int leds, Consumer<Integer> done) {
        network.execute(() -> {
            if (laid != null) leave(settings.getString(BEFORE_KEY, null), ask("/json/cfg", null));   // this saves all settings
            String config = ask("/json/cfg", null), changed = config == null ? null : resized(config, leds);
            if (changed != null && ask("/json/cfg", changed) != null) {
                SystemClock.sleep(TIMER_MS);   // it sets up its pins again
                ask("/json/state", "{\"seg\":{\"id\":0,\"start\":0,\"stop\":" + leds + "}}");
                String before = settings.getString(BEFORE_KEY, null);
                SharedPreferences.Editor edit = settings.edit().putInt(COUNT_KEY, leds);
                if (before != null) edit.putString(BEFORE_KEY, before.replace("\"stop\":" + count() + ",", "\"stop\":" + leds + ","));
                edit.apply();
            }
            main.post(() -> {
                places();
                done.accept(count());
            });
        });
    }

    /** The part about the LEDs in the controller's settings, with another length for the last strip; or null. */
    static String resized(String config, int leds) {
        try {
            JSONObject led = new JSONObject(config).getJSONObject("hw").getJSONObject("led");
            JSONArray strips = led.getJSONArray("ins");
            JSONObject last = strips.getJSONObject(strips.length() - 1);
            int length = leds - last.getInt("start");
            if (length < 1) return null;
            last.put("len", length);
            led.put("total", leds);
            return new JSONObject().put("hw", new JSONObject().put("led", led)).toString();
        } catch (JSONException unknown) {
            return null;
        }
    }

    /** Every controller in the network, and those in use that the search does not find. The one behind the TV comes first. Up to
     *  20 seconds.
     *  @param typed only the one at this address, for a network in which the search finds nothing; or null */
    void find(String typed, Consumer<List<Strip.Box>> done) {
        network.execute(() -> {
            List<Strip.Box> boxes = new ArrayList<>(), known = typed == null ? others() : new ArrayList<>();
            if (typed == null) for (NsdServiceInfo found : scan(null, true)) {
                Strip.Box box = box(found.getServiceName(), found.getHost().getHostAddress());
                if (box != null) boxes.add(box);
            }
            known.add(typed == null ? used() : new Strip.Box("", "", typed, 0));
            for (Strip.Box one : known) {
                Strip.Box box = boxes.stream().anyMatch(one::same) ? null : box(null, one.address);
                if (box != null && boxes.stream().noneMatch(box::same)) boxes.add(box);
            }
            boxes.sort(Comparator.comparing(one -> !used().same(one)));
            main.post(() -> done.accept(boxes));
        });
    }

    /** What is remembered of the controller behind the TV. */
    private Strip.Box used() {
        return new Strip.Box(settings.getString(NAME_KEY, ""), "", settings.getString(ADDRESS_KEY, null), 0);
    }

    /** No other one is behind the TV so far. */
    boolean fits(Strip.Box box) {
        return !known() || used().same(box);
    }

    /** @param service the name under which the search has found it; null: it was not found, and tells its name itself */
    private Strip.Box box(String service, String address) {
        String info = ask(address, "/json/info", null);
        if (info == null) return null;
        try {
            JSONObject answer = new JSONObject(info);
            int count = answer.getJSONObject("leds").getInt("count");
            String name = service != null ? service : announced(ask(address, "/json/cfg", null));
            return new Strip.Box(name != null ? name : answer.optString("mac", address), answer.getString("name"), address, count);
        } catch (JSONException otherDevice) {
            return null;
        }
    }

    /** The set-up lights whole strips, so that somebody sees which ones they are. */
    void showStrips(List<Strip.Box> boxes) {
        setUp = true;
        strip.others = boxes.subList(1, boxes.size());
        int[] leds = new int[boxes.get(0).count];
        Arrays.fill(leds, 0x404040);
        strip.show(boxes.get(0).address, leds, false, Strip.Move.STILL, 0);
        strip.open();
        strip.glow(true, 0);
    }

    /** From now on these strips: the first one is behind the TV, the others show the same. Those that are no longer in
     *  use get back what they showed before. */
    void choose(List<Strip.Box> boxes, Runnable done) {
        network.execute(() -> {
            Strip.Box first = boxes.get(0);
            String before = settings.getString(BEFORE_KEY, null);
            boolean same = used().same(first);
            SharedPreferences.Editor edit = settings.edit();
            if (!same) {
                if (laid != null) leave(before, ask("/json/cfg", null));
                laid = null;
                if (before != null) ask("/json/state", asBefore(before));
                edit.remove(BEFORE_KEY).remove(CORNERS_KEY);
            }
            JSONArray list = new JSONArray();
            try {
                JSONArray old = new JSONArray(settings.getString(OTHERS_KEY, "[]"));
                for (int i = 0; i < old.length(); i++) {
                    JSONObject one = old.getJSONObject(i);
                    if (one.has("before")) ask(one.getString("address"), "/json/state", asBefore(one.getString("before")));
                }
                for (Strip.Box box : boxes.subList(1, boxes.size())) {
                    list.put(new JSONObject().put("service", box.service).put("name", box.name).put("address", box.address).put("count", box.count));
                }
            } catch (JSONException broken) {   // none then
            }
            edit.putString(NAME_KEY, first.service).putString(ADDRESS_KEY, first.address).putInt(COUNT_KEY, first.count)
                    .putString(OTHERS_KEY, list.toString()).apply();
            sent = null;
            lost = false;
            othersAt = 0;
            main.post(() -> {
                if (!same) {
                    pulses = null;
                    learntAt = -SEARCH_AGAIN_MS;
                    plain = false;
                }
                places();
                done.run();
            });
        });
    }

    private List<Strip.Box> others() {
        List<Strip.Box> out = new ArrayList<>();
        try {
            JSONArray list = new JSONArray(settings.getString(OTHERS_KEY, "[]"));
            for (int i = 0; i < list.length(); i++) {
                JSONObject one = list.getJSONObject(i);
                out.add(new Strip.Box(one.getString("service"), one.getString("name"), one.getString("address"), one.getInt("count")));
            }
        } catch (JSONException broken) {   // none then
        }
        return out;
    }

    /** The other strips get the same message. One that does not answer never holds up the one behind the TV for long:
     *  it is left alone for a minute, and then looked for, as it may have a new address. */
    private void tellOthers(String message, boolean back) {
        if (settings.getString(OTHERS_KEY, "[]").equals("[]") || SystemClock.elapsedRealtime() < othersAt) return;
        try {
            JSONArray list = new JSONArray(settings.getString(OTHERS_KEY, "[]"));
            List<NsdServiceInfo> now = lost ? scan(null, true) : new ArrayList<>();
            lost = false;
            for (int i = 0; i < list.length(); i++) {
                JSONObject one = list.getJSONObject(i);
                for (NsdServiceInfo found : now) {
                    if (found.getServiceName().equals(one.getString("service"))) one.put("address", found.getHost().getHostAddress());
                }
                String address = one.getString("address"), state = one.has("before") || back ? null : ask(address, "/json/state", null);
                if (state != null) one.put("before", state);
                if (back && !one.has("before")) continue;
                if (one.has("before") && ask(address, "/json/state", back ? asBefore(one.getString("before")) : message) != null) {
                    if (back) one.remove("before");
                } else {
                    lost = true;
                    othersAt = SystemClock.elapsedRealtime() + SEARCH_AGAIN_MS;
                }
            }
            settings.edit().putString(OTHERS_KEY, list.toString()).apply();
            if (!setUp) strip.others = others();
        } catch (JSONException broken) {   // none then
        }
    }

    /** The set-up lights single LEDs (0xRRGGBB, one for each). null: it is over. */
    void setUp(int[] leds) {
        String address = settings.getString(ADDRESS_KEY, null);
        setUp = leds != null;
        strip.others = setUp ? Collections.emptyList() : others();
        if (setUp && address != null) {
            strip.show(address, leds, false, Strip.Move.STILL, 0);
            strip.open();
            strip.glow(true, 0);
        } else {
            strip.stop();
            strip.close();
            show(true);
        }
    }

    /** MatchActivity shows these colours around the TV (as Strip.leds takes them), not too dark to compare them. */
    void match(int[] around) {
        if (places != null) setUp(Strip.leds(places, around, Math.max(30, percent())));
    }

    /** @param corners the LED at the top left, top right, bottom right and bottom left. */
    void place(int[] corners) {
        settings.edit().putString(CORNERS_KEY, corners[0] + "," + corners[1] + "," + corners[2] + "," + corners[3]).apply();
        places();
    }

    boolean resting() {
        return resting;
    }

    /** false: the TV goes to standby. true: it is back, and so are the lights. */
    void screen(boolean awake) {
        asleep = !awake;
        resting = false;
        main.removeCallbacks(picture);
        main.removeCallbacks(settle);
        if (awake) {
            plain = false;
            settled = SystemClock.elapsedRealtime() + SETTLE_MS;
            main.postDelayed(settle, SETTLE_MS);
        } else if (on()) {
            always = false;
            settings.edit().putBoolean(DARK_KEY, true).remove(ALWAYS_KEY).apply();
            send(OFF);
        }
    }

    /** The controller's name and its number of LEDs, or null when none answers. Takes up to 20 seconds then. */
    void status(Consumer<String> done) {
        network.execute(() -> {
            String info = ask("/json/info", null), text = null;
            if (info == null && search()) info = ask("/json/info", null);
            if (info != null) {
                try {
                    JSONObject answer = new JSONObject(info);
                    settings.edit().putInt(COUNT_KEY, answer.getJSONObject("leds").getInt("count")).apply();
                    main.post(this::places);
                    text = LauncherLocale.wrap(application).getString(R.string.lights_found,
                            answer.getString("name"), answer.getJSONObject("leds").getInt("count"));
                } catch (JSONException ignored) {   // another device has this address now
                }
            }
            String found = text;
            main.post(() -> done.accept(found));
        });
    }

    /** @param light also when somebody switched the lights off by hand. */
    private void show(boolean light) {
        // Some TCL firmware does not tell an app that the screen is on again (see ClockRefresh): look at it.
        asleep = asleep && application.getSystemService(DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY).getState() != Display.STATE_ON;
        if (!on() || asleep || resting || setUp || SystemClock.elapsedRealtime() < settled) return;
        if (!waiting) waiting = main.postDelayed(here, HERE_MS);
        if (places == null && known() && !asked) {
            asked = true;
            status(text -> show(false));
        }
        String look = !shines() ? "off" : preview != null ? preview : choice(source);
        if (still && !eye && !awaits && preview == null && look.equals("picture") && !source.equals(HOME)) look = hears() ? "beat" : "sound";
        if (light && !look.equals("off")) settings.edit().putBoolean(DARK_KEY, true).apply();
        int percent = percent();
        if (source.equals(FILMS) || source.startsWith(APP)) percent = Math.max(1, percent * DIMS[Math.floorMod(settings.getInt(DIM_KEY, 0), DIMS.length)] / 100);
        if (source.equals(HOME) && saver) percent = inSaver(percent, settings.getInt(SAVER_BRIGHT_KEY, 100));
        Strip.soft = Strip.SOFT[Math.floorMod(settings.getInt(SOFT_KEY, 0), Strip.SOFT.length)];
        // With few looks the colours are on their way from one to the next all the time, instead of waiting and jumping.
        if (Strip.soft == 0 && (eye || source.equals(HOME) || page != null || TubeActivity.shown != null) && lookEvery(0) >= 500) Strip.soft = (int) lookEvery(0);
        early = EARLY[Math.floorMod(settings.getInt(EARLY_KEY, 0), EARLY.length)];
        int[] colours = scene != null && !look.equals("calm") ? scene : home;
        int[] game = GAMES_COLOURS[Math.floorMod(settings.getInt(GAME_KEY, 0), GAMES_COLOURS.length)];
        if (source.equals(GAMES) && game != null && !look.equals("picture")) colours = game;
        boolean trying = look.equals("picture") && preview != null;
        if (trying) colours = Strip.rainbow();
        String address = settings.getString(ADDRESS_KEY, null), over = null;
        boolean beat = look.equals("beat"), single = places != null && address != null && (beat || look.equals("picture"));
        boolean wide = single && wide();
        if (single && beat) {   // the controller moves the light with the music, over the picture; or the app does it (Beat)
            if (layers() && learns()) return;
            percent = room(percent, wide);
            if (layers() && pulses != null && !pulses.isEmpty()) {
                over = layer(places.length, Strip.bottom(places), grey(percent, wide), Effects.values(pulse()));
            }
        }
        strip.music = beat && over == null;
        if (single) {
            look = "picture";
            int tone = Math.floorMod(settings.getInt(FULL_KEY, 0), FULL.length);
            int[] around = Strip.vivid(Strip.around(colours), FULL[tone]);
            strip.show(address, Strip.leds(places, tone == WARM ? Strip.warm(around) : around, percent, wide), !trying,
                    over != null ? Strip.Move.STILL : trying && previewMove != null ? previewMove : move(), settings.getInt(SPEED_KEY, 0));
            if (under == null) under = colours;
            colours = under;
            if (over != null) {   // below a layer nothing else dims them (layered)
                double part = Math.pow(percent / 100.0, 1 / 2.2);
                colours = new int[]{Strip.light(colours[0], part, 0), Strip.light(colours[1], part, 0), Strip.light(colours[2], part, 0)};
            }
        } else {
            under = null;
            strip.stop();
            if (beat) look = "sound";
        }
        int pattern = settings.getInt(source.equals(MUSIC) ? MUSIC_PATTERN_KEY : SOUND_PATTERN_KEY, 0);
        int turn = pattern > 0 && pattern <= SOUNDS.length ? pattern - 1 : (int) (SystemClock.elapsedRealtime() / SOUND_TURN_MS % TURNS);
        boolean dark = settings.getBoolean(DARK_KEY, false);
        layer = over;   // before send(), which reads it on another thread
        if (look.equals("effect")) {
            int[] effect = Effects.values(settings.getString((source.equals(HOME) && saver ? SAVER : source) + EFFECT_KEY, null));
            int[] set = GAMES_COLOURS[Math.floorMod(effect[Effects.COLOURS], GAMES_COLOURS.length)];
            String message = message(dark, percent, look, set != null ? set : colours, Effects.json(effect));
            if (effect[Effects.MIRROR] == 0) message = message.replace("\"mi\":true", "\"mi\":false");
            send(preview == null ? message : message.replace(fade(QUICK), fade(TRY)));
        } else {
            String message = message(dark, percent, look, colours, SOUNDS[turn]);
            send(over == null || preview == null ? message : message.replace(fade(QUICK), fade(TRY)));
        }
    }

    /** The TV is still on. Also the moment to see whether the evening has begun, or is over. */
    private void here() {
        waiting = false;
        if (application.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY).getState()
                == Display.STATE_OFF) {
            if (!asleep) screen(false);   // the helper for the Home button is off, and nobody else tells it
            return;
        }
        network.execute(() -> {
            if (on()) stay();   // lights that somebody has switched off are not kept on
            else if (BACK.equals(wanted.get())) tell();   // the controller was away then: once more, and without a search
        });
        show(false);
    }

    private String choice(String source) {
        String look = wish(source);
        if (source.equals(HOME) && saver) return look;
        // Of these nobody but a camera knows the picture, once it has looked. The page Lights shows what it will look like.
        if (look.equals("picture") && !eye && !awaits && (source.equals(TV) || source.equals(GAMES) || source.equals(FILMS) || source.startsWith(APP))
                && !(tries() && EyeColours.on(application))) return "sound";
        return look.equals("beat") && !hears() ? "sound" : look;   // the controller has a microphone of its own
    }

    /** What somebody has chosen for this, whether it can be had now or not. */
    private String wish(String source) {
        return settings.getString(source.equals(HOME) && saver ? SAVER : source, source.equals(MUSIC) ? "beat" : "picture");
    }

    /** Somebody has allowed the app to hear the sound of the TV. */
    boolean hears() {
        return application.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean shines() {
        return always || !settings.getBoolean(DARK_ONLY_KEY, true) || evening(LocalTime.now());
    }

    /** From half past five in the evening to half past six in the morning. */
    static boolean evening(LocalTime now) {
        return now.isBefore(LocalTime.of(6, 30)) || !now.isBefore(LocalTime.of(17, 30));
    }

    /** The message whose turn has not come yet. The same one does not wait twice, or behind a controller without power
     *  they pile up as fast as the picture changes. */
    private volatile String queued;

    private void send(String message) {
        if (message.equals(OFF) || message.equals(BACK)) strip.stop();
        wanted.set(message);
        if (message.equals(queued)) return;
        queued = message;
        network.execute(() -> deliver(message));
    }

    // ---- network ----------------------------------------------------------------------------------

    private void deliver(String message) {
        if (message.equals(queued)) queued = null;   // first: what comes from now on needs another turn
        if (!message.equals(wanted.get())) return;   // delivered, or a newer one waits: no queue for a dead controller
        bring();
        strip.close();   // also when nobody answers: no packets for nothing
    }

    private void bring() {
        faded();
        ConnectivityManager wifi = application.getSystemService(ConnectivityManager.class);
        for (int i = 0; i < WIFI_SECONDS && wifi.getActiveNetwork() == null; i++) SystemClock.sleep(1000L);   // standby
        if (tell()) return;
        if (settings.contains(ADDRESS_KEY)) {   // it was busy, or the Wi-Fi is not quite there yet
            SystemClock.sleep(PAUSE_MS);
            if (tell()) return;
        }
        if (SystemClock.elapsedRealtime() - searchedAt < SEARCH_AGAIN_MS || search() && tell()) return;
        // Switched off in the settings, and gone: the next search may find a new controller in its place.
        if (BACK.equals(wanted.get())) settings.edit().remove(NAME_KEY).apply();
    }

    /** New colours in the middle of a fade make the lights jump: waits for its end. Only "off" goes at once, as the Wi-Fi
     *  may be gone soon after the screen and who switches them off wants them dark, and what somebody tries on the page Lights. */
    private void faded() {
        while (SystemClock.elapsedRealtime() < fadedAt && preview == null && !OFF.equals(wanted.get())
                && !BACK.equals(wanted.get())) SystemClock.sleep(50L);
    }

    /** Starts the controller's timer again, which it only does after it was off for a moment. Never while the lights are
     *  dark: it would take that for their brightness, and stay dark when somebody switches them on. */
    private void stay() {
        faded();
        String address = settings.getString(ADDRESS_KEY, null), info = lit ? ask(address, "/json/info", null) : null;
        if (info != null) {
            if (laid != null) apart = alone(info);   // no longer when it has started anew: then the next tell() lays the layer again
            long now = SystemClock.elapsedRealtime(), runs = uptime(info);
            if (shoneAt == 0 || now - runs <= shoneAt) shoneAt = stay(address) ? now : 0;
            // It has lost its power for a moment, and is dark now or shows a look of its own. Whether somebody had switched the
            // lights off just before that, nobody can tell. One that starts again and again would only flicker: it has to run
            // for a while first.
            else if (runs >= STEADY_MS) main.post(() -> show(true));
        }
        if (SystemClock.elapsedRealtime() >= othersAt) for (Strip.Box box : others()) stay(box.address);
        fadedAt = SystemClock.elapsedRealtime() + 200L;
    }

    /** @return whether they shine. No answer says nothing: as at the last look then */
    private boolean stay(String address) {
        String now = lit ? ask(address, "/json/state", null) : null;
        if (now == null) return shoneAt != 0;
        if (!now.startsWith("{\"on\":true")) return false;
        ask(address, "/json/state", "{" + TIMER_OFF + fade(1) + "}");
        SystemClock.sleep(TIMER_MS);
        ask(address, "/json/state", "{" + TIMER + fade(1) + "}");
        return true;
    }

    /** Delivers the newest message; false when the controller does not answer. */
    private boolean tell() {
        String message = wanted.get(), before = settings.getString(BEFORE_KEY, null);
        boolean back = message.equals(BACK), switches = message.startsWith("{\"on\":");
        String look = message.substring(Math.max(0, message.indexOf("\"seg\"")));   // the same one is not sent twice
        boolean off = message.equals(OFF), dimmed = (back || off) && strip.shines();
        String dark = dimmed ? DARK : OFF;
        if (!looked && before != null) {   // this app may have ended while a layer lay over the picture
            String now = ask("/json/state", null);
            if (now == null) return false;
            if (now.contains(DODGE) && !before.contains(DODGE)) laid = "";
        }
        looked = true;
        String over = back || off || plain ? null : layer;
        if (back || off) {   // dark first: what the controller shows by itself has other colours
            if (dimmed) {
                strip.glow(false, GONE * 100L);
                SystemClock.sleep(GONE * 100L + 50L);
            }
            if (back && before != null && ask("/json/state", dark) != null && !dimmed) SystemClock.sleep(GONE * 100L + 50L);
            if (back && laid != null && !leave(before, ask("/json/cfg", null))) return false;   // before the old look comes
        } else if (dipped || strip.wanted() != strip.shines() || switches && !lit || (over == null) != (laid == null)
                || over != null && !apart) {
            return turn(message, look, over, before, switches);
        }
        // While the TV is on they only go off when they are on: else somebody did it, and Home leaves them dark.
        boolean filmOff = off && !asleep;
        boolean needed = back ? before != null : switches && !filmOff || (over == null ? !look.equals(sent) : !over.equals(laid));
        if (needed && (before == null || filmOff)) {
            String now = ask("/json/state", null);
            if (now == null) return false;
            if (before == null) settings.edit().putString(BEFORE_KEY, now).apply();
            needed = !filmOff || now.startsWith("{\"on\":true");
        }
        if (needed) {
            // Below a layer the picture's segment stays as it is: only the effect over it is another one.
            String text = back ? asBefore(before) : off ? dark : message.substring(0, message.length() - look.length())
                    + (over != null ? "\"seg\":" + over + "}" : apart && strip.wanted() ? layered(look, count(), null) : look);
            if (off) settings.edit().putBoolean(DARK_KEY, true).apply();   // first: they may be dark though the answer gets lost
            if (ask("/json/state", text) == null) return false;
            if (back || switches) {
                lit = !back && !off;
                shoneAt = SystemClock.elapsedRealtime();
            }
            fadedAt = SystemClock.elapsedRealtime() + (back || off ? GONE : QUICK) * 100L + 100L;
            if (switches) settings.edit().putBoolean(DARK_KEY, off).apply();
            tellOthers(off ? dark : message, back);
            if (over != null) laid = over;
        }
        if (off && laid != null) leave(before, ask("/json/cfg", null));   // in the dark. If not now, the next look does it
        if (back) settings.edit().remove(BEFORE_KEY).remove(DARK_KEY).apply();
        sent = look;
        wanted.compareAndSet(message, null);
        return true;
    }

    /**
     * From dark to light, or between the colours for single LEDs (Strip) and an effect of the controller. It cannot
     * blend those two, and would show old colours in between: so the old look goes down, everything changes in the dark,
     * and the new one comes up. So does a layer over the picture, which needs another setting of the controller.
     */
    private boolean turn(String message, String look, String over, String before, boolean switches) {
        String now = ask("/json/state", null);
        if (now == null) return false;
        if (before == null) settings.edit().putString(BEFORE_KEY, now).apply();
        boolean shone = now.startsWith("{\"on\":true"), light = shone || switches || dipped, single = strip.wanted();
        // These take a moment: not in the dark. The setting for a layer may be there without one: somebody has saved the
        // controller's settings during a song.
        String info = single ? ask("/json/info", null) : "";
        if (info == null) return false;
        boolean sets = over != null || laid != null || alone(info);
        String config = sets ? ask("/json/cfg", null) : null;
        if (sets && config == null) return false;   // no answer. That is not a refusal yet
        if (shone) {
            boolean soft = strip.shines();
            if (soft) {
                strip.glow(false, DIP * 100L);
                SystemClock.sleep(DIP * 100L + 50L);
            }
            dipped = true;   // first: they may be dark though the answer gets lost
            if (ask("/json/state", "{\"on\":false," + fade(soft ? 0 : DIP) + "}") == null) return false;
            SystemClock.sleep(soft ? 50L : DIP * 100L + 50L);
        }
        if (!single) {
            strip.close();
            SystemClock.sleep(100L);   // it hears that no more colours come
        }
        if (sets) {
            if (over != null) laid = "";   // from here on there is something to take away again
            split(config, over != null);
            info = ask("/json/info", null);   // this counts: the answer to split() may have got lost
            if (info == null) return false;
        }
        apart = alone(info);
        boolean refused = over != null && !apart;
        if (refused) over = null;
        if (over == null && laid != null && ask("/json/state", flat(before)) == null) return false;
        if (ask("/json/state", "{" + fade(0) + "," + (over != null || apart && single ? layered(look, count(), over) : look)) == null) return false;
        laid = over;
        if (refused) {
            plain = true;
            main.post(() -> show(false));   // with the app's own movement
        }
        if (single) {
            strip.open();
            SystemClock.sleep(100L);   // the first, dark ones
        }
        if (light && ask("/json/state", "{\"on\":true,\"bri\":255," + (switches || lit ? TIMER : "") + fade(single ? 0 : COME) + "}") == null) return false;
        if (single) strip.glow(true, COME * 100L);
        dipped = false;
        if (switches) {
            lit = true;
            shoneAt = SystemClock.elapsedRealtime();
            settings.edit().putBoolean(DARK_KEY, false).apply();
        }
        fadedAt = SystemClock.elapsedRealtime() + COME * 100L + 100L;
        tellOthers(message, false);
        sent = look;
        wanted.compareAndSet(message, null);
        return true;
    }

    /** The live colours are for the picture's segment alone, or for the whole strip as usual. With a PIN for its settings the
     *  controller refuses it: alone() tells. */
    private void split(String config, boolean on) {
        String only = mainOnly(config, on);
        if (only != null) ask("/json/cfg", only);
    }

    /** Takes the layer away, in the dark. The setting comes first: with it every message would freeze the picture's segment.
     *  The layer goes also when the setting has to stay, and turn() tries that again. false: no answer. */
    private boolean leave(String before, String config) {
        if (config == null) return false;
        split(config, false);
        if (ask("/json/state", flat(before)) == null) return false;
        laid = null;
        return true;
    }

    /** Looks for a WLED controller in the network and remembers it: always the same one, in a home with several. */
    private boolean search() {
        searchedAt = SystemClock.elapsedRealtime();
        List<NsdServiceInfo> found = scan(settings.getString(NAME_KEY, null), false);
        if (found.isEmpty()) return false;
        settings.edit().putString(ADDRESS_KEY, found.get(0).getHost().getHostAddress())
                .putString(NAME_KEY, found.get(0).getServiceName()).apply();
        return true;
    }

    /** The WLED controllers that answer in this network. @param known only the one with this name, or null
     *  @param all false: the first one is enough */
    private List<NsdServiceInfo> scan(String known, boolean all) {
        NsdManager nsd = null;
        Map<String, NsdServiceInfo> out = new LinkedHashMap<>();
        BlockingQueue<NsdServiceInfo> found = new LinkedBlockingQueue<>();
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo service) { found.add(service); }
            @Override public void onServiceLost(NsdServiceInfo service) { }
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onStartDiscoveryFailed(String type, int error) { }
            @Override public void onStopDiscoveryFailed(String type, int error) { }
        };
        // Without it many TVs do not hear the answer: their Wi-Fi drops what is not addressed to them alone.
        WifiManager.MulticastLock ear = application.getSystemService(WifiManager.class).createMulticastLock("lights");
        try {
            ear.acquire();
            nsd = application.getSystemService(NsdManager.class);   // not on the main thread: it connects first
            nsd.discoverServices("_wled._tcp.", NsdManager.PROTOCOL_DNS_SD, listener);
            while (out.isEmpty() || all) {
                NsdServiceInfo service = found.poll(out.isEmpty() ? SEARCH_MS : QUIET_MS, TimeUnit.MILLISECONDS);
                if (service == null) break;
                String name = service.getServiceName();
                if (known != null && !known.equals(name) || out.containsKey(name)) continue;
                BlockingQueue<NsdServiceInfo> resolved = new LinkedBlockingQueue<>();
                nsd.resolveService(service, new NsdManager.ResolveListener() {   // one after the other: Android wants it so
                    @Override public void onServiceResolved(NsdServiceInfo answer) { resolved.add(answer); }
                    @Override public void onResolveFailed(NsdServiceInfo answer, int error) { }
                });
                NsdServiceInfo answer = resolved.poll(SEARCH_MS, TimeUnit.MILLISECONDS);
                if (answer != null && answer.getHost() != null) out.put(name, answer);
            }
        } catch (InterruptedException | RuntimeException e) {   // no such service on this TV
        } finally {
            try {
                nsd.stopServiceDiscovery(listener);
            } catch (RuntimeException ignored) {   // it never started
            }
            if (ear.isHeld()) ear.release();
        }
        return new ArrayList<>(out.values());
    }

    /**
     * One question (POST with a body, else GET) and the answer, or null. By hand, as Android blocks HttpURLConnection
     * without encryption, which the controller does not have. HTTP/1.0: the answer comes in one piece.
     */
    private String ask(String path, String body) {
        return ask(settings.getString(ADDRESS_KEY, null), path, body);
    }

    private String ask(String address, String path, String body) {
        if (address == null) return null;
        String question = body == null ? "GET " + path + " HTTP/1.0\r\n\r\n"
                : "POST " + path + " HTTP/1.0\r\nContent-Type: application/json\r\nContent-Length: "
                        + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body;
        try (Socket line = new Socket()) {
            line.connect(new InetSocketAddress(address, 80), TIMEOUT_MS);
            line.setSoTimeout(TIMEOUT_MS);
            line.getOutputStream().write(question.getBytes(StandardCharsets.UTF_8));
            InputStream in = line.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; out.size() < MAX_BYTES && !complete(out) && (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            String answer = out.toString("UTF-8");
            int head = answer.indexOf("\r\n\r\n");
            return answer.matches("(?s)HTTP/1\\.\\d 200 .*") && head > 0 ? answer.substring(head + 4) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The answer is here, as long as it says it is. WLED 16 promises to close the line then, and leaves it open. */
    static boolean complete(ByteArrayOutputStream answer) {
        String text = new String(answer.toByteArray(), StandardCharsets.ISO_8859_1);   // one character per byte
        int head = text.indexOf("\r\n\r\n");
        Matcher length = LENGTH.matcher(text);
        return head > 0 && length.find() && length.start() < head
                && text.length() - head - 4 >= Integer.parseInt(length.group(1));
    }

    // ---- the controller's language (LightColorsTest) ----------------------------------------------

    /** Fades in tenths of a second: lights that go off, that come on, down between two looks, and another picture. */
    private static final int GONE = 7, COME = 12, DIP = 4, QUICK = 15, TRY = 3;
    private static final String TIMER = "\"nl\":{\"on\":true,\"dur\":" + ALONE + ",\"mode\":0,\"tbri\":0},", TIMER_OFF = "\"nl\":{\"on\":false},";
    private static final String OFF = "{\"on\":false," + TIMER_OFF + fade(GONE) + "}";
    /** The same when this app has dimmed the LEDs already (Strip.glow): in a fade the controller's own colours would light up. */
    private static final String DARK = "{\"on\":false," + TIMER_OFF + fade(0) + "}";
    /** Effect "Running" with a gradient: a soft wave between the middle colour and the two others that takes 44
     *  seconds. No gap, no edge, no change of brightness as a whole; three times the same colour stands still. */
    private static final String FLOW = "\"fx\":15,\"sx\":3,\"ix\":4,\"pal\":4";
    /** Effect "Pixelwave": the controller hears the TV, and the loudness runs along the strip as soft waves. The strip
     *  as a whole hardly changes, so nothing flashes. Above ix 64 loud sounds overflow and flicker. */
    private static final String SOUND = "\"fx\":129,\"sx\":160,\"ix\":64,\"pal\":2";
    /** And others that take turns with it: "Gravcenter" grows from the middle with the loudness, "Midnoise" too but
     *  uneven like a flame, "Juggles" is a few balls that go faster. The last three are livelier, so only by choice:
     *  "Noisemeter", "Puddles" and "Ripple Peak". */
    private static final int TURNS = 4;
    private static final String[] SOUNDS = {SOUND, "\"fx\":156,\"sx\":128,\"ix\":128,\"pal\":4",
            "\"fx\":135,\"sx\":128,\"ix\":128,\"pal\":4", "\"fx\":130,\"sx\":128,\"ix\":160,\"pal\":4",
            "\"fx\":136,\"sx\":200,\"ix\":128,\"pal\":4", "\"fx\":134,\"sx\":200,\"ix\":128,\"pal\":4",
            "\"fx\":148,\"sx\":200,\"ix\":128,\"pal\":4"};
    /** Neutral on the wall: such LEDs are bluish with all three parts alike. Not full, as white needs the most power.
     *  It is Strip.EVEN in the numbers of a picture (gamma 2.2), as the controller takes them. */
    private static final int WHITE = 0xB29D8D;

    /**
     * What the controller has to do. on: switch the lights on as well; without it dark lights stay dark. mi: the strip
     * is mirrored, so its two ends always meet in the same colour, wherever its first LED is.
     */
    static String message(boolean on, int percent, String look, int[] colours) {
        return message(on, percent, look, colours, SOUND);
    }

    static String message(boolean on, int percent, String look, int[] colours, String effect) {
        if (look.equals("off")) return OFF;
        boolean chosen = look.equals("effect"), sound = look.equals("sound") || chosen;
        int[] c = look.equals("white") ? new int[]{WHITE, WHITE, WHITE}
                : sound ? new int[]{level(colours[0], 255), level(colours[1], 120), chosen ? level(colours[2], 255) : colours[2]}   // loud, quiet, not used
                : colours;
        return "{" + (on ? "\"on\":true,\"bri\":255," + TIMER : "") + fade(QUICK)
                + ",\"seg\":{\"id\":0,\"mi\":true,\"bri\":" + percent * 255 / 100
                + String.format(Locale.ROOT, ",\"col\":[\"%06X\",\"%06X\",\"%06X\"],",
                        c[0] & 0xFFFFFF, c[1] & 0xFFFFFF, c[2] & 0xFFFFFF)
                + (sound ? effect : FLOW) + "}}";
    }

    /** How a segment lies over the one below: "dodge". It makes that one brighter where it shines itself, by its own
     *  brightness, and leaves it as it is where it is black. The colours stay, and black stays black. */
    private static final String DODGE = "\"bm\":14";

    /** "Picture and music" needs room above the picture: it never gets brighter than this. (The strong range adds half.) */
    static int room(int percent, boolean wide) {
        return Math.min(percent, wide ? 37 : 55);
    }

    /** How bright an effect may be over a picture of this brightness: it makes it three times as bright, or as bright as the
     *  LEDs can get. With more the colours would turn white. */
    static int grey(int percent, boolean wide) {
        return (int) (255 * (1 - Math.max(1 / 3.0, percent * (wide ? 1.5 : 1) / 100)));
    }

    /** A music effect of the controller in a segment of its own over the picture, in grey ("pal" 2 is the first colour).
     *  @param from the LED where a mirrored effect begins, @param effect Effects.values */
    static String layer(int leds, int from, int grey, int[] effect) {
        int[] its = effect.clone();
        its[Effects.PALETTE] = 2;
        String colour = String.format(Locale.ROOT, "\"%1$02X%1$02X%1$02X\"", grey);
        return "{\"id\":1,\"start\":0,\"stop\":" + leds + ",\"grp\":1,\"spc\":0,\"of\":" + from
                + ",\"on\":true,\"bri\":255,\"frz\":false,\"rev\":false,\"mi\":true," + DODGE
                + ",\"col\":[" + colour + ",\"000000\"," + colour + "]," + Effects.json(its) + "}";
    }

    /** The picture with a layer over it. Its segment shows the live colours just as they come: every LED its own.
     *  @param over null: no layer, but the live colours still are for this segment alone (apart) */
    static String layered(String look, int leds, String over) {
        return "\"seg\":[{\"id\":0,\"start\":0,\"stop\":" + leds + ",\"grp\":1,\"spc\":0,\"of\":0,\"on\":true,\"bri\":255,\"rev\":false,\"mi\":false,"
                + look.substring(look.indexOf("\"col\""), look.length() - 1) + (over == null ? "" : "," + over) + "]}";
    }

    /** Without the layer. The picture's segment is again as it was before this app, see layered. */
    static String flat(String before) {
        String place = found("\"start\":.*?\"of\":\\d+", before), way = found("\"rev\":(true|false)", before);
        return "{" + fade(0) + ",\"seg\":[{\"id\":0,\"frz\":false" + (place == null ? "" : "," + place) + (way == null ? "" : "," + way)
                + "},{\"id\":1,\"stop\":0}]}";
    }

    /** Layers need WLED 16 ("bm") and its microphone, and no second segment of somebody else. */
    static boolean canLayer(String state) {
        return state.contains("\"bm\":") && state.contains("\"AudioReactive\":{\"on\":true")
                && !state.contains("{\"id\":" + (state.contains(DODGE) ? 2 : 1) + ",");
    }

    /** "Use main segment only" for the live colours, until the controller starts anew ("sv": nothing is saved). It takes a
     *  few values that are missing in such a message for their usual ones, so they go along as they are. null: not known.
     *  The empty PIN: a controller that has one refuses at once, also when somebody has just typed it. Else it would refuse
     *  the way back some minutes later. */
    static String mainOnly(String config, boolean on) {
        String led = found("\"fps\":\\d+(,\"rgbwm\":\\d+)?", config), gamma = found("\"gc\":\\{[^}]*\\}", config);
        String remote = found("\"linked_remote\":(\\[[^\\]]*\\]|\"[^\"]*\")", config);
        if (led == null || gamma == null) return null;
        return "{" + (on ? "\"pin\":\"\"," : "") + (remote == null ? "" : "\"nw\":{" + remote + "},") + "\"hw\":{\"led\":{" + led
                + "}},\"light\":{" + gamma + "},\"if\":{\"live\":{\"mso\":" + on + "}},\"sv\":false}";
    }

    /** The name under which the search finds a controller with these settings; null when it does not announce itself. */
    static String announced(String config) {
        String name = found("\"mdns\":\"[^\"]+\"", config);
        return name == null ? null : name.substring(8, name.length() - 1);
    }

    /** What the controller says about itself (/json/info): the live colours are for one segment alone (mainOnly). */
    static boolean alone(String info) {
        return found("\"liveseg\":\\d", info) != null;   // else -1
    }

    /** So long the controller has been running (/json/info). One that says nothing about it: always. */
    static long uptime(String info) {
        String runs = found("\"uptime\":\\d+", info);
        return runs == null ? Long.MAX_VALUE / 2 : Long.parseLong(runs.substring(9)) * 1000L;
    }

    private static String found(String what, String in) {
        Matcher found = in == null ? null : Pattern.compile(what).matcher(in);
        return found != null && found.find() ? found.group() : null;
    }

    /** nn: do not tell other WLED lamps in the house. */
    private static String fade(int tenths) {
        return "\"tt\":" + tenths + ",\"bs\":0,\"udpn\":{\"nn\":true}";
    }

    /** The colour with its strongest part at top (of 255). */
    private static int level(int colour, int top) {
        int r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255;
        int most = Math.max(1, Math.max(r, Math.max(g, b)));
        return r * top / most << 16 | g * top / most << 8 | b * top / most;
    }

    /** The controller's own answer about its state, as a message that fades back to it. But dark, also when it was on: who
     *  switches the lights off does not want to see them shine as they did before this app. */
    static String asBefore(String state) {
        return state.replaceFirst("^\\{\"on\":true", "{\"on\":false").replaceFirst("\\{", "{\"tt\":" + GONE + ",").replace("\"udpn\":{", "\"udpn\":{\"nn\":true,");
    }
}
