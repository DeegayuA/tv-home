package com.gathin.tvhome;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * "Lights": the page for the LED strip behind the TV (Lights). On the left a drawn TV whose wall shows at once what is
 * chosen, on the right the choices. The strip shows the selected row at once, and a new choice when the remote rests for
 * a moment. When the page closes it shows Home again.
 */
public final class LightsActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    private static final String COLOURS = "com.gathin.tvhome.extra.COLOURS";
    private static final String[] WLED_APPS = {"com.ymp.wled.tv", "ca.cgagnier.wlednativeandroid"};
    /** In the order of Strip.Move. */
    private static final int[] MOVES = {R.string.lightspage_move_auto, R.string.lightspage_move_waves, R.string.lightspage_move_run,
            R.string.lightspage_move_flow, R.string.lightspage_move_sparkle, R.string.lightspage_move_still};
    /** In the order of Lights.GAMES_COLOURS. */
    static final int[] GAMES = {R.string.lightspage_game_home, R.string.lightspage_game_race, R.string.lightspage_game_shooter,
            R.string.lightspage_game_police, R.string.lightspage_game_nature, R.string.lightspage_game_night};
    /** By turns, and then in the order of Lights.SOUNDS. */
    private static final int[] SOUNDS = {R.string.lightspage_move_auto, R.string.lightspage_pattern_waves, R.string.lightspage_pattern_middle,
            R.string.lightspage_pattern_flame, R.string.lightspage_pattern_balls, R.string.lightspage_pattern_meter,
            R.string.lightspage_pattern_puddles, R.string.lightspage_pattern_ripples};
    /** A held button changes the strip so often at most. */
    private static final long REST_MS = 60L;
    /** Lights that were not found: somebody may be plugging them in right now. */
    private static final long SEARCH_AGAIN_MS = 5_000L;
    private static final int MOVE_MS = 160;

    /** What the lights can do. In the settings it is the name in small letters. */
    enum Look {
        PICTURE(R.string.lightspage_picture, R.string.lightspage_picture_says),
        BEAT(R.string.lightspage_beat, R.string.lightspage_beat_says),
        SOUND(R.string.lightspage_sound, R.string.lightspage_sound_says),
        EFFECT(R.string.lightspage_effect, R.string.lightspage_effect_says),
        CALM(R.string.lightspage_calm, R.string.lightspage_calm_says),
        WHITE(R.string.lightspage_white, R.string.lightspage_white_says, 0xFFE6CC, 0xFFE6CC, 0xFFE6CC),
        OFF(R.string.off, R.string.lightspage_dark_says, 0, 0, 0);

        final String key = name().toLowerCase(Locale.ROOT);
        final int title, says;
        /** On the wall of the drawn TV: left, middle, right. None: the colours of the picture on Home. */
        final int[] colours;

        Look(int title, int says, int... colours) {
            this.title = title;
            this.says = says;
            this.colours = colours;
        }
    }

    /** Television, consoles and films of other apps: only a camera sees their picture (EyeActivity). */
    private static final Look[] UNSEEN = {Look.SOUND, Look.EFFECT, Look.CALM, Look.WHITE, Look.OFF},
            SEEN = {Look.PICTURE, Look.SOUND, Look.EFFECT, Look.CALM, Look.WHITE, Look.OFF};

    /** One line of the page. */
    private final class Row {
        final ViewGroup view;
        /** What is chosen, at the right. (The app's row has only its name.) */
        final TextView value;
        final int icon, about;
        /** The setting of a row that chooses a look. The first of its looks counts until somebody chooses. */
        final String key;
        Look[] looks;
        /** For a row that keeps a number: the names of 0, 1, 2 ... */
        int[] names;
        String number;

        Row(int id, int icon, int about, String key, Look... looks) {
            view = findViewById(id);
            value = (TextView) view.getChildAt(view.getChildCount() - 1);
            this.icon = icon;
            this.about = about;
            this.key = key;
            this.looks = looks;
            view.forceHasOverlappingRendering(false);   // a dimmed row costs no extra layer
            view.setOnFocusChangeListener((v, focused) -> { if (focused) select(this); });
            view.setOnClickListener(v -> change(this, 1, true));
            rows.add(this);
        }

        Row names(String number, int... names) {
            this.number = number;
            this.names = names;
            return this;
        }

        int chosen() {
            return Math.floorMod(settings.getInt(number, 0), names.length);
        }

        Look look() {
            return next(looks, settings.getString(key, null), 0);
        }
    }

    private final Interpolator ease = new DecelerateInterpolator(1.6f);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable rested = this::tell;
    private final Runnable search = this::search;
    private final List<Row> rows = new ArrayList<>();
    private Lights lights;
    private SharedPreferences settings;
    private Row on, brightness, follow, byTime, move, speed, strong, game, sound, music, full, real, dim, darkOnly, leds, match, eye, app, apps, rest, selected;
    /** The rows that hardly anybody needs: they come below "More settings", when somebody asks for them. */
    private final List<Row> extra = new ArrayList<>();
    /** The row whose look the drawn TV and the strip show. */
    private String shown = Lights.HOME;
    private Intent wled;
    private int[] home;
    /** How long a movement takes. 0 until the page stands: nothing moves while it opens. */
    private int motion;
    private boolean visible, telling;
    private Glow glow;
    private ImageView picture, icon;
    private TextView found, says, about;
    private ProgressBar level;
    private View frame, less, more;

    /** @param colours of the picture on Home (left, middle, right, 0xRRGGBB), or null. */
    static Intent intent(Context ctx, int[] colours) {
        return new Intent(ctx, LightsActivity.class).putExtra(COLOURS, colours);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_lights);
        lights = Lights.of(this);
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        glow = findViewById(R.id.lightsGlow);
        picture = findViewById(R.id.lightsPicture);
        icon = findViewById(R.id.lightsIcon);
        found = findViewById(R.id.lightsFound);
        says = findViewById(R.id.lightsSays);
        about = findViewById(R.id.lightsAbout);
        level = findViewById(R.id.lightsLevel);
        frame = findViewById(R.id.lightsFrame);
        less = findViewById(R.id.lightsLess);
        more = findViewById(R.id.lightsMore);

        on = new Row(R.id.lightsOn, R.drawable.lights_bulb, 0, null);
        brightness = new Row(R.id.lightsBrightness, R.drawable.lights_sun, R.string.lightspage_brightness_about, null);
        follow = new Row(R.id.lightsFollow, R.drawable.lights_tv, R.string.lightspage_follow_about, null);
        byTime = new Row(R.id.lightsByTime, R.drawable.lights_moon, R.string.lightspage_by_time_about, null);
        if (TvLight.now() < 0) {   // another make of TV does not say it
            follow.view.setVisibility(View.GONE);
            byTime.view.setVisibility(View.GONE);
        }
        full = new Row(R.id.lightsFull, R.drawable.lights_bulb, R.string.lightspage_full_about, null).names(Lights.FULL_KEY,
                R.string.lightspage_full_exact, R.string.lightspage_full_soft, R.string.lightspage_full_vibrant,
                R.string.lightspage_full_very, R.string.lightspage_full_warm);
        move = new Row(R.id.lightsMove, R.drawable.lights_music, R.string.lightspage_move_about, null);
        // In the order of Lights.DAY and Lights.NIGHT.
        Row day = new Row(R.id.lightsDay, R.drawable.lights_sun, R.string.lightspage_day_about, null).names(Lights.DAY_KEY,
                R.string.lightspage_over_2, R.string.lightspage_over_4, R.string.lightspage_over_8,
                R.string.lightspage_over_half, R.string.lightspage_over_1);
        Row night = new Row(R.id.lightsNight, R.drawable.lights_moon, R.string.lightspage_night_about, null).names(Lights.NIGHT_KEY,
                R.string.lightspage_over_1, R.string.lightspage_over_2, R.string.lightspage_over_4,
                R.string.lightspage_over_8, R.string.lightspage_over_half);
        if (TvLight.now() < 0) {
            day.view.setVisibility(View.GONE);
            night.view.setVisibility(View.GONE);
        }
        new Row(R.id.lightsSoft, R.drawable.lights_video, R.string.lightspage_soft_about, null).names(Lights.SOFT_KEY,
                R.string.lightspage_speed_auto, R.string.lightspage_soft_once, R.string.lightspage_soft_soft,
                R.string.lightspage_soft_very);
        new Row(R.id.lightsEarly, R.drawable.lights_video, R.string.lightspage_early_about, null).names(Lights.EARLY_KEY,
                R.string.lightspage_early_same, R.string.lightspage_early_200, R.string.lightspage_early_500,
                R.string.lightspage_early_1000, R.string.lightspage_late_1000, R.string.lightspage_late_500,
                R.string.lightspage_late_200);
        new Row(R.id.lightsLooks, R.drawable.lights_video, R.string.lightspage_looks_about, null).names(Lights.LOOKS_KEY,
                R.string.lightspage_speed_auto, R.string.lightspage_looks_1, R.string.lightspage_looks_2,
                R.string.lightspage_looks_5, R.string.lightspage_looks_10, R.string.lightspage_looks_20, R.string.lightspage_looks_30);
        speed = new Row(R.id.lightsSpeed, R.drawable.lights_video, R.string.lightspage_speed_about, null);
        strong = new Row(R.id.lightsStrong, R.drawable.lights_sun, R.string.lightspage_strong_about, null).names(Lights.RANGE_KEY,
                R.string.lightspage_strong_auto, R.string.lightspage_strong_sdr, R.string.lightspage_strong_hdr);
        Row homeRow = new Row(R.id.lightsHome, R.drawable.lights_home, R.string.lightspage_home_about, Lights.HOME,
                Look.PICTURE, Look.EFFECT, Look.WHITE, Look.OFF);
        Row saverRow = new Row(R.id.lightsSaver, R.drawable.lights_moon, R.string.lightspage_saver_about, Lights.SAVER,
                Look.PICTURE, Look.BEAT, Look.CALM, Look.SOUND, Look.EFFECT, Look.WHITE, Look.OFF);
        new Row(R.id.lightsTv, R.drawable.lights_tv, R.string.lightspage_tv_about, Lights.TV, UNSEEN);
        new Row(R.id.lightsGames, R.drawable.lights_games, R.string.lightspage_games_about, Lights.GAMES, UNSEEN);
        game = new Row(R.id.lightsGame, R.drawable.lights_games, R.string.lightspage_game_about, null).names(Lights.GAME_KEY, GAMES);
        sound = new Row(R.id.lightsSoundPattern, R.drawable.lights_music, R.string.lightspage_sound_pattern_about, null)
                .names(Lights.SOUND_PATTERN_KEY, SOUNDS);
        new Row(R.id.lightsYoutube, R.drawable.lights_video, R.string.lightspage_youtube_about, Lights.YOUTUBE,
                Look.PICTURE, Look.BEAT, Look.SOUND, Look.EFFECT, Look.CALM, Look.WHITE, Look.OFF);
        real = new Row(R.id.lightsReal, R.drawable.lights_video, R.string.lightspage_real_about, null).names(Lights.REAL_KEY,
                R.string.lightspage_real_info, R.string.lightspage_real_itself);
        new Row(R.id.lightsMusic, R.drawable.lights_music, R.string.lightspage_music_about, Lights.MUSIC,
                lights.hears() ? Look.BEAT : Look.SOUND, lights.hears() ? Look.SOUND : Look.BEAT, Look.PICTURE, Look.EFFECT, Look.CALM,
                Look.WHITE, Look.OFF);
        music = new Row(R.id.lightsMusicPattern, R.drawable.lights_music, R.string.lightspage_music_pattern_about, null)
                .names(Lights.MUSIC_PATTERN_KEY, SOUNDS);
        new Row(R.id.lightsFilms, R.drawable.lights_films, R.string.lightspage_films_about, Lights.FILMS, UNSEEN);
        new Row(R.id.lightsOwn, R.drawable.lights_films, R.string.lightspage_own_about, Lights.OWN,
                Look.PICTURE, Look.BEAT, Look.SOUND, Look.EFFECT, Look.CALM, Look.WHITE, Look.OFF);
        apps = new Row(R.id.lightsApps, R.drawable.lights_films, R.string.lightspage_apps_about, null);
        dim = new Row(R.id.lightsDim, R.drawable.lights_sun, R.string.lightspage_dim_about, null).names(Lights.DIM_KEY,
                R.string.lightspage_dim_none, R.string.lightspage_dim_half, R.string.lightspage_dim_quarter, R.string.lightspage_dim_tenth);
        darkOnly = new Row(R.id.lightsDarkOnly, R.drawable.lights_moon, 0, null);
        leds = new Row(R.id.lightsLeds, R.drawable.lights_bulb, R.string.lightspage_leds_about, null);
        match = new Row(R.id.lightsMatch, R.drawable.lights_sun, R.string.lightspage_match_about, null);
        eye = new Row(R.id.lightsEye, R.drawable.lights_camera, R.string.lightspage_eye_about, null);
        rest = new Row(R.id.lightsRest, R.drawable.lights_sun, 0, null);
        extra.addAll(Arrays.asList(homeRow, saverRow, speed, strong, game, sound, music, darkOnly));
        if (byTime.view.getVisibility() == View.VISIBLE) extra.add(byTime);
        ViewGroup list = findViewById(R.id.lightsRows);
        for (Row row : extra) {
            list.removeView(row.view);
            list.addView(row.view);
            row.view.setVisibility(View.GONE);
        }
        app = new Row(R.id.lightsApp, R.drawable.lights_bulb, 0, null);
        for (String name : WLED_APPS) {
            if (wled == null) wled = getPackageManager().getLeanbackLaunchIntentForPackage(name);
            if (wled == null) wled = getPackageManager().getLaunchIntentForPackage(name);
        }
        app.view.setVisibility(wled != null ? View.VISIBLE : View.GONE);

        int[] colours = getIntent().getIntArrayExtra(COLOURS);
        home = full(colours != null ? colours : lights.colours());
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xD9000000 | home[0], 0xD9000000 | home[1], 0xD9000000 | home[2]});
        sky.setCornerRadius(px(4));
        sky.setDither(true);
        picture.setBackground(sky);
        picture.setClipToOutline(true);   // the hills get the corners of the sky
        View tv = findViewById(R.id.lightsScreen);
        glow.post(() -> glow.around(tv, () -> show(0)));

        select(on);
        on.view.requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        for (Row row : rows) {   // the camera may have learnt the screen on the page behind this one
            if (Lights.TV.equals(row.key) || Lights.GAMES.equals(row.key) || Lights.FILMS.equals(row.key)) {
                row.looks = EyeColours.on(this) ? SEEN : UNSEEN;
            }
        }
        show(0);
        Config config = Config.load(this);
        motion = !config.animations || !ValueAnimator.areAnimatorsEnabled() ? 0
                : config.reducedMotion ? Motion.REDUCED_MS : MOVE_MS;
        search();
    }

    /** Not later: the app that comes now tells the strip its own look. Home's brings the last choice along. */
    @Override
    protected void onPause() {
        handler.removeCallbacks(rested);
        telling = false;
        lights.preview(null, null);
        lights.home(null);
        super.onPause();
    }

    @Override
    protected void onStop() {
        visible = false;
        handler.removeCallbacks(search);
        glow.stop();
        super.onStop();
    }

    /** A choice changes when the button goes down. Android's own click waits until it comes up again. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        int by = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        if (by == 0 && !ok) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        boolean first = event.getRepeatCount() == 0;
        if (ok) {
            if (first) selected.view.performClick();
        } else if (!opens(selected) && (first || selected == brightness)) {   // the looks would fly past
            selected.view.playSoundEffect(
                    by < 0 ? SoundEffectConstants.NAVIGATION_LEFT : SoundEffectConstants.NAVIGATION_RIGHT);
            change(selected, by, false);
        }
        return true;
    }

    /** Without the sound of the TV the microphone of the lights has to do. */
    @Override
    public void onRequestPermissionsResult(int request, String[] names, int[] answers) {
        if (!lights.hears()) {
            SharedPreferences.Editor edit = settings.edit();
            for (Row row : rows) if (row.key != null && row.look() == Look.BEAT) edit.putString(row.key, Look.SOUND.key);
            edit.apply();
        }
        show(0);
        tell();
    }

    private void search() {
        lights.status(text -> {
            if (!visible) return;
            text(found, text != null ? text : getString(R.string.lightspage_none), 0);
            handler.removeCallbacks(search);
            if (text == null) handler.postDelayed(search, SEARCH_AGAIN_MS);
        });
    }

    private void select(Row row) {
        selected = row;
        // Not before the row has its place: Android selects it earlier when it brings this page back.
        less.setVisibility(opens(row) ? View.INVISIBLE : View.VISIBLE);   // nothing to choose there
        more.setVisibility(opens(row) ? View.INVISIBLE : View.VISIBLE);
        row.view.post(() -> frame.animate().translationY(row.view.getTop()).setDuration(motion).setInterpolator(ease));
        icon.setImageResource(row.icon);
        rise(icon, 0);
        show(0);
        if (!visible) return;   // the page only opens: the strip shows Home
        handler.removeCallbacks(rested);
        tell();
    }

    /** OK opens another page: nothing to choose with the arrows. */
    private boolean opens(Row row) {
        return row == app || row == apps || row == leds || row == match || row == eye || row == rest;
    }

    /** The LEDs show the selected row. What has no look of its own is shown on the rainbow, or with the sound. */
    private void tell() {
        telling = false;
        lights.preview(selected == move || selected == speed || selected == strong || selected == full ? "picture"
                : selected == sound || selected == music || selected == game ? "sound" : null,
                selected == speed ? Strip.Move.RUN : null);   // smoothness needs something that runs
        lights.app(shown, getPackageName());
    }

    /** @param ok OK instead of an arrow: it opens the app, and goes on from the brightest to the darkest. */
    private void change(Row row, int by, boolean ok) {
        if (row == leds || row == match || row == eye) {
            startActivity(new Intent(this, row == leds ? StripActivity.class : row == match ? MatchActivity.class : EyeActivity.class));
            return;
        }
        if (row == apps) {
            chooseApp();
            return;
        }
        if (ok && row.key != null && row.look() == Look.EFFECT) {
            startActivity(EffectsActivity.intent(this, row.key, ((TextView) row.view.getChildAt(0)).getText()));
            return;
        }
        if (ok && row.key != null && row.look() == Look.BEAT) {
            chooseMusic();
            return;
        }
        if (row == rest) {
            boolean show = extra.get(0).view.getVisibility() != View.VISIBLE;
            for (Row one : extra) one.view.setVisibility(show ? View.VISIBLE : View.GONE);
            show(0);
            if (show) extra.get(0).view.post(() -> extra.get(0).view.requestFocus());   // so that they come into view
            return;
        }
        if (row == app) {
            try {
                startActivity(wled);
            } catch (ActivityNotFoundException | SecurityException e) {   // removed in the meantime
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (row == on) {
            lights.setOn(!lights.on());
        } else {
            SharedPreferences.Editor edit = settings.edit();
            if (row == brightness) {   // from what it is now, and from then on by hand
                edit.putInt(Lights.BRIGHTNESS_KEY, percent(lights.percent(), by, ok)).putBoolean(Lights.FOLLOW_KEY, false);
            } else if (row.names != null) {
                edit.putInt(row.number, Math.floorMod(row.chosen() + by, row.names.length));
            } else if (row == speed) {
                edit.putInt(Lights.SPEED_KEY, speed(settings.getInt(Lights.SPEED_KEY, 0), by));
            } else if (row == move) {
                Strip.Move[] all = Strip.Move.values();
                edit.putString(Lights.MOVE_KEY, all[Math.floorMod(lights.move().ordinal() + by, all.length)].name().toLowerCase(Locale.ROOT));
            } else if (row == follow) edit.putBoolean(Lights.FOLLOW_KEY, !settings.getBoolean(Lights.FOLLOW_KEY, true));
            else if (row == byTime) TvLight.byTime(settings, !settings.getBoolean(TvLight.BY_TIME_KEY, false));
            else if (row == darkOnly) edit.putBoolean(Lights.DARK_ONLY_KEY, !settings.getBoolean(Lights.DARK_ONLY_KEY, true));
            else {
                Look next = next(row.looks, row.look().key, by);
                edit.putString(row.key, next.key);
                if (next == Look.BEAT && !lights.hears()) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            }
            edit.apply();
            if (!telling) telling = handler.postDelayed(rested, REST_MS);
        }
        show(by);
    }

    /** Each app can have lights of its own. */
    private void chooseApp() {
        PackageManager all = getPackageManager();
        TreeMap<String, String> found = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (ResolveInfo one : all.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String pkg = one.activityInfo.packageName;
            if (Watching.film(pkg, getPackageName())) found.put(one.loadLabel(all).toString(), pkg);
        }
        String[] names = found.keySet().toArray(new String[0]), lines = new String[names.length];
        for (int i = 0; i < names.length; i++) lines[i] = names[i] + (settings.contains(Lights.APP + found.get(names[i])) ? "  \u2713" : "");
        new AlertDialog.Builder(this).setTitle(R.string.lightspage_apps)
                .setItems(lines, (dialog, i) -> startActivity(EffectsActivity.intent(this, Lights.APP + found.get(names[i]), names[i])))
                .show();
    }

    /** "Picture and music": which effects of the controller take turns, one for each song. The LEDs show the marked one. */
    private void chooseMusic() {
        lights.music(found -> {
            if (!visible || !hasWindowFocus()) return;   // the page has gone, or OK was pressed twice
            if (found == null || found.isEmpty() || !lights.layers()) {
                Toast.makeText(this, found == null ? R.string.lightspage_none : R.string.lightspage_beat_none, Toast.LENGTH_LONG).show();
                return;
            }
            List<String> effects = new ArrayList<>(found.keySet()), names = new ArrayList<>(found.values());
            names.add(0, getString(R.string.lightspage_beat_all));
            List<String> chosen = Effects.chosen(effects, settings.getString(Lights.MUSIC_EFFECTS_KEY, null));
            boolean[] ticks = new boolean[names.size()];
            ticks[0] = chosen.size() == effects.size();
            for (int i = 1; i < ticks.length; i++) ticks[i] = !ticks[0] && chosen.contains(effects.get(i - 1));
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.lightspage_beat_choose)
                    .setMultiChoiceItems(names.toArray(new String[0]), ticks, (d, i, ticked) -> {
                        if (i == 0) Arrays.fill(ticks, false);
                        List<String> now = new ArrayList<>();
                        for (int k = 1; k < ticks.length; k++) if (ticks[k]) now.add(effects.get(k - 1));
                        ticks[0] = now.isEmpty();   // the list looks into ticks whenever it draws a line
                        ListView list = ((AlertDialog) d).getListView();
                        for (int k = 0; k < ticks.length; k++) list.setItemChecked(k, ticks[k]);
                        settings.edit().putString(Lights.MUSIC_EFFECTS_KEY, Effects.saved(now)).apply();
                    }).create();
            dialog.setOnDismissListener(d -> {
                if (visible) tell();
            });
            dialog.show();
            dialog.getListView().setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                    lights.trial(i == 0 ? null : effects.get(i - 1));
                }

                @Override public void onNothingSelected(AdapterView<?> parent) { }
            });
        });
    }

    /** Everything as it is in the settings now. by: the arrow that was pressed; the new choice comes from its side. */
    private void show(int by) {
        if (!visible) return;
        boolean shine = lights.on(), dark = settings.getBoolean(Lights.DARK_ONLY_KEY, true);
        int percent = lights.percent();
        Look look = Look.OFF;
        shown = Lights.HOME;
        for (Row row : rows) {
            if (row.key != null) {
                String effect = settings.getString(row.key + Lights.EFFECT_NAME_KEY, null);
                text(row.value, row.look() == Look.EFFECT && effect != null ? effect : getString(row.look().title), by);
                // The drawn TV shows the selected row; while that one has no look, the first that is not dark.
                if (row == selected || selected.key == null && look == Look.OFF && row.look() != Look.OFF) {
                    look = row.look();
                    shown = row.key;
                }
            }
            if (row.names != null) text(row.value, getString(row.names[row.chosen()]), by);
            if (row == selected && (row == game || row == sound)) shown = Lights.GAMES;
            if (row == selected && row == music) shown = Lights.MUSIC;
            if (row == selected && row == dim) shown = Lights.FILMS;
            if (row != on && row != app) fade(row.view, shine ? 1 : row == selected ? 0.75f : 0.4f);
        }
        text(on.value, getString(shine ? R.string.on : R.string.off), by);
        text(darkOnly.value, getString(dark ? R.string.on : R.string.off), by);
        text(follow.value, getString(settings.getBoolean(Lights.FOLLOW_KEY, true) ? R.string.on : R.string.off), by);
        text(byTime.value, getString(settings.getBoolean(TvLight.BY_TIME_KEY, false) ? R.string.on : R.string.off), by);
        text(move.value, getString(MOVES[lights.move().ordinal()]), by);
        int times = settings.getInt(Lights.SPEED_KEY, 0);
        text(speed.value, times == 0 ? getString(R.string.lightspage_speed_auto) : getString(R.string.lightspage_speed_times, times), by);
        text(rest.value, getString(extra.get(0).view.getVisibility() == View.VISIBLE ? R.string.lightspage_rest_less : R.string.lightspage_rest_more), 0);
        text(match.value, getString(R.string.lightspage_match_open), 0);
        text(eye.value, getString(EyeColours.on(this) ? R.string.on : R.string.off), 0);
        text(apps.value, getString(R.string.lightspage_apps_open), 0);
        text(leds.value, getString(lights.placed() ? R.string.lightspage_leds_done : R.string.lightspage_leds_open), 0);
        brightness.value.setText(getString(R.string.lightspage_percent, percent));
        level.setProgress(percent, motion > 0);
        less.setAlpha(opens(selected) ? 0 : selected == brightness && percent <= 1 ? 0.3f : 1);
        more.setAlpha(selected == brightness && percent >= 100 ? 0.3f : 1);

        text(says, getString(says(look, shine, dark)), 0);
        int quiet = selected == on && shine && dark ? R.string.lightspage_on_about
                : selected == darkOnly && dark ? R.string.lightspage_dark_only_about : selected.about;
        text(about, quiet == 0 ? "" : getString(quiet), 0);

        fade(picture, shine && look == Look.PICTURE || look == Look.BEAT ? 1 : 0);
        icon.setImageAlpha(shine || selected == on || opens(selected) ? 235 : 128);
        // The eye sees half of the light as three quarters.
        glow.show(look.colours.length > 0 ? look.colours : home, shine ? (float) Math.pow(percent / 100f, 1 / 2.2) : 0,
                motion, (look == Look.SOUND || look == Look.BEAT) && motion == MOVE_MS);
    }

    /** What the selected row does, in one short line. */
    private int says(Look look, boolean shine, boolean dark) {
        if (selected == on) return shine ? R.string.lightspage_on_says : R.string.lightspage_off_says;
        if (selected == brightness) return R.string.lightspage_brightness_says;
        if (selected == darkOnly) return dark ? R.string.lightspage_dark_only_says : R.string.lightspage_always_says;
        if (selected == app) return R.string.lightspage_app_says;
        if (selected == rest) return R.string.lightspage_rest_says;
        if (selected == apps) return R.string.lightspage_apps_says;
        if (selected == match) return R.string.lightspage_match_says;
        if (selected == eye) return R.string.lightspage_eye_says;
        if (selected == leds) return R.string.lightspage_leds_says;
        if (selected == sound || selected == music) return R.string.lightspage_pattern_says;
        if (selected == dim) return R.string.lightspage_dim_says;
        if (selected == full) return R.string.lightspage_full_says;
        if (selected == real) return R.string.lightspage_real_says;
        if (selected == game) return R.string.lightspage_game_says;
        if (selected == speed) return R.string.lightspage_speed_says;
        if (selected == strong) return R.string.lightspage_strong_says;
        if (selected == move) return R.string.lightspage_move_says;
        if (selected == follow) return R.string.lightspage_follow_says;
        if (selected == byTime) return R.string.lightspage_by_time_says;
        if (Lights.DAY_KEY.equals(selected.number) || Lights.NIGHT_KEY.equals(selected.number)) return R.string.lightspage_over_says;
        if (Lights.LOOKS_KEY.equals(selected.number)) return R.string.lightspage_looks_says;
        if (selected.names != null) return Lights.SOFT_KEY.equals(selected.number) ? R.string.lightspage_soft_says : R.string.lightspage_early_says;
        // Where the picture is not among the choices, the page says why.
        boolean hidden = look == Look.SOUND && !Arrays.asList(selected.looks).contains(Look.PICTURE);
        return hidden ? R.string.lightspage_sound_only_says : look.says;
    }

    private void text(TextView view, String text, int by) {
        if (TextUtils.equals(view.getText(), text)) return;
        view.setText(text);
        rise(view, by);
    }

    /** Something new comes up softly, from the right (by 1), the left (-1) or in its place (0). */
    private void rise(View view, int by) {
        if (motion == 0) return;
        view.setAlpha(0);
        view.setTranslationX(by * px(14));
        view.animate().alpha(1).translationX(0).setDuration(motion).setInterpolator(ease);
    }

    private void fade(View view, float alpha) {
        if (((Float) alpha).equals(view.getTag())) return;
        view.setTag(alpha);
        if (motion == 0) view.setAlpha(alpha);
        else view.animate().alpha(alpha).setDuration(motion);
    }

    private float px(float dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    /**
     * The light on the wall around the drawn TV. A small picture holds how much of the left, the middle and the right
     * colour reaches each place; a colour matrix turns it into the light of this moment. So other colours, another
     * brightness and the breathing cost one rectangle for each picture on the screen, and at most 30 of them a second.
     */
    public static final class Glow extends View {
        private static final long FRAME_MS = 33L, BREATH_MS = 3_800L;
        /** The size of a cell of the small picture, and how far the strip sits inside the edges of the TV. */
        private static final float CELL_DP = 3, INSIDE_DP = 6, GAP_DP = 14;

        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Runnable step = this::step;
        /** Red, green and blue of the three colours: on the wall now, where they came from and where they go. */
        private final float[] now = new float[9];
        private float[] from = new float[9], to = new float[9];
        private long since;
        private int duration;
        private boolean breathes;

        public Glow(Context ctx, AttributeSet attrs) {
            super(ctx, attrs);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));   // light on the dark wall
        }

        /** Works out where the light goes. Takes a moment, so not on the main thread; then calls ready. */
        void around(View tv, Runnable ready) {
            float cell = CELL_DP * getResources().getDisplayMetrics().density, in = INSIDE_DP / CELL_DP;
            int width = (int) Math.ceil(getWidth() / cell), height = (int) Math.ceil(getHeight() / cell);
            float left = (tv.getLeft() - getLeft()) / cell + in, right = (tv.getRight() - getLeft()) / cell - in;
            float top = (tv.getTop() - getTop()) / cell + in, bottom = (tv.getBottom() - getTop()) / cell - in;
            Matrix scale = new Matrix();
            scale.setScale(cell, cell);
            new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                Bitmap wall = Bitmap.createBitmap(wall(width, height, left, top, right, bottom, GAP_DP / CELL_DP),
                        width, height, Bitmap.Config.ARGB_8888);
                BitmapShader light = new BitmapShader(wall, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                light.setLocalMatrix(scale);
                post(() -> {
                    paint.setShader(light);
                    ready.run();
                });
            }, "lights page").start();
        }

        /** The light turns into this one within some milliseconds, and then breathes slowly or stands still. */
        void show(int[] colours, float strength, int duration, boolean breathes) {
            if (paint.getShader() == null) return;   // not ready yet
            float[] light = new float[9];
            for (int i = 0; i < 9; i++) light[i] = (colours[i / 3] >> 16 - i % 3 * 8 & 255) / 255f * strength;
            if (!Arrays.equals(light, to) || breathes != this.breathes) {
                from = now.clone();
                to = light;
                since = SystemClock.uptimeMillis();
                this.duration = duration;
                this.breathes = breathes;
            }
            stop();
            step();
        }

        void stop() {
            removeCallbacks(step);
        }

        private void step() {
            long passed = SystemClock.uptimeMillis() - since;
            float done = passed < duration ? (float) passed / duration : 1;
            float breath = breathes ? 0.86f + 0.14f * (float) Math.cos(2 * Math.PI * passed / BREATH_MS) : 1;
            float[] matrix = new float[20];
            matrix[18] = 1;
            for (int i = 0; i < 9; i++) {
                matrix[i % 3 * 5 + i / 3] = now[i] = (from[i] + (to[i] - from[i]) * done) * breath;
            }
            paint.setColorFilter(new ColorMatrixColorFilter(matrix));
            invalidate();
            if (done < 1 || breathes) postDelayed(step, FRAME_MS);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (paint.getShader() != null) canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
    }

    // ---- plain functions (LightsPageTest) ---------------------------------------------------------

    /** The look before (-1) or after (1) this one, round and round. A name that is not among them counts as the first. */
    static Look next(Look[] looks, String now, int by) {
        int at = 0;
        for (int i = 0; i < looks.length; i++) if (looks[i].key.equals(now)) at = i;
        return looks[(at + by + looks.length) % looks.length];
    }

    /** The next choice, or the one before: by itself (0), 60, 30, 20, 15, 10. */
    static int speed(int now, int by) {
        int at = 0, n = Strip.SPEEDS.length + 1;
        for (int i = 1; i < n; i++) if (Strip.SPEEDS[i - 1] == now) at = i;
        at = Math.floorMod(at + by, n);
        return at == 0 ? 0 : Strip.SPEEDS[at - 1];
    }

    /** The next of 1, 5, 10, 15 ... 100, or the one before. round: after 100 comes 1. */
    static int percent(int now, int by, boolean round) {
        int next = by > 0 ? (now / 5 + 1) * 5 : ((now + 4) / 5 - 1) * 5;
        return round && next > 100 ? 1 : Math.max(1, Math.min(100, next));
    }

    /** The same colours, the strongest one as bright as it can be: how bright the lights are is another row. */
    static int[] full(int[] colours) {
        int most = 1;
        for (int c : colours) most = Math.max(most, Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)));
        int[] out = new int[3];
        for (int i = 0; i < 9; i++) out[i / 3] = out[i / 3] << 8 | (colours[i / 3] >> 16 - i % 3 * 8 & 255) * 255 / most;
        return out;
    }

    /**
     * The light of a strip along the four edges of a TV, on a wall behind it (gap away): for each cell how much of the
     * left colour (as red), of the middle one (green) and of the right one (blue). Along the top and the bottom one
     * colour runs into the next.
     */
    static int[] wall(int width, int height, float left, float top, float right, float bottom, float gap) {
        int[] out = new int[width * height];
        double middle = (left + right) / 2, near = gap * gap;
        for (int i = 0; i < out.length; i++) {
            double x = i % width + 0.5, y = i / width + 0.5;
            double l = lamps(near + (x - left) * (x - left), top - y, bottom - y), m = 0;
            double r = lamps(near + (x - right) * (x - right), top - y, bottom - y);
            for (int edge = 0; edge < 2; edge++) {
                double far = edge == 0 ? y - top : y - bottom, s = near + far * far;
                double half = lamps(s, left - x, middle - x), towards = rising(s, left - x, middle - x, half);
                l += half - towards;
                m += towards;
                half = lamps(s, middle - x, right - x);
                towards = rising(s, middle - x, right - x, half);
                m += half - towards;
                r += towards;
            }
            // 1 at the strip itself. Then as the eye sees it: near the strip even more light makes little difference. The
            // choices at the right stay in the dark.
            double all = l + m + r, light = near / 2 * all;
            light = Math.min(1, 6 * light / (1 + 5 * light)) * (1 - Math.pow(x / width, 6)) * 255 / all;
            out[i] = 0xFF000000 | (int) (l * light + 0.5) << 16 | (int) (m * light + 0.5) << 8 | (int) (r * light + 0.5);
        }
        return out;
    }

    /** The light of a row of lamps from a to b, seen from 0. Each one gives 1 / distance³; s: the square of how far
     *  away the row passes. */
    private static double lamps(double s, double a, double b) {
        return (b / Math.sqrt(s + b * b) - a / Math.sqrt(s + a * a)) / s;
    }

    /** The same when the lamps get brighter from a (dark) to b (full). all: lamps(s, a, b). */
    private static double rising(double s, double a, double b, double all) {
        return (1 / Math.sqrt(s + a * a) - 1 / Math.sqrt(s + b * b) - a * all) / (b - a);
    }
}
