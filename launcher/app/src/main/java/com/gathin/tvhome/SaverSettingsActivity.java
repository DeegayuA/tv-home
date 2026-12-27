package com.gathin.tvhome;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.AsyncTask;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.IntFunction;
import java.util.function.IntSupplier;

/** Everything about the screen saver (LofiDream), behind the moon on Home. Its first row starts it. */
public final class SaverSettingsActivity extends RowsActivity {
    private static final int[] CLOCKS = {R.string.saver_clock_weather, R.string.saver_clock_only, R.string.off},
            DATA = {R.string.off, R.string.saver_data_small, R.string.saver_data_short},
            DATA_SAYS = {R.string.saver_data_says, R.string.saver_data_small_says, R.string.saver_data_short_says},
            THREE = {0, 1, 2};
    /** Minutes without a press before the TV starts its screen saver, and minutes from then until the TV sleeps. */
    /** Minutes. Integer.MAX_VALUE: never. */
    static final int[] STARTS = {2, 5, 10, 15, 30, 60, Integer.MAX_VALUE}, LATER = {5, 10, 30, 60, 120, 240, Integer.MAX_VALUE};
    /** Settings.Secure.SLEEP_TIMEOUT, which the SDK hides. The TV counts it from the last press, not from the start. */
    private static final String SLEEP = "sleep_timeout";
    /** No TV offers a longer time than a day: what is above it means never. */
    private static final int DAY_MS = 24 * 60 * 60_000;

    /** Whether this app may move the TV's sleep too. Only a computer gives that right, over adb. */
    private boolean secure;

    /** The row of the picture, and the one that is only there while "Your songs" is chosen and there are some. */
    private Row best, kind, forget;
    private ImageView picture;
    /** The scene whose picture is on the drawn TV. */
    private String shown;

    @Override
    void fill() {
        this.<TextView>findViewById(R.id.settingsTitle).setText(R.string.settings_saver);
        findViewById(R.id.version).setVisibility(View.GONE);
        picture = findViewById(R.id.settingsPicture);
        page(R.string.settings_saver_start, R.drawable.ic_play, R.string.settings_saver_says, R.string.settings_open,
                () -> open(new Intent(this, SaverActivity.class)));

        gap = true;
        kind = new Row(R.string.settings_scene, R.drawable.ic_picture, () -> R.string.settings_scene_says,
                () -> getString(LofiDream.SCENE_NAMES[at(LofiDream.SCENE_KEY, LofiDream.SCENES)]),
                by -> next(LofiDream.SCENE_KEY, LofiDream.SCENES, by), null);
        forget = new Row(R.string.songs_forget, R.drawable.lights_music, () -> R.string.songs_none,
                () -> String.valueOf(Songs.list(this).length), null, () -> {
                    Songs.clear(this);
                    Toast.makeText(this, R.string.songs_forgotten, Toast.LENGTH_SHORT).show();
                    kind.view.requestFocus();   // this row goes away
                    shown = null;   // and the picture of the newest song with it
                    refresh();
                });
        new Row(R.string.settings_sound, R.drawable.ic_sound_on, () -> R.string.settings_sound_says,
                () -> getString(LofiDream.SOUND_NAMES[at(LofiDream.SOUND_KEY, LofiDream.SOUNDS)]),
                by -> next(LofiDream.SOUND_KEY, LofiDream.SOUNDS, by), null);
        row(R.string.saver_brightness, R.drawable.lights_sun, () -> R.string.saver_brightness_says,
                LofiDream.BRIGHTNESS_KEY, LofiDream.BRIGHTNESS,
                percent -> percent == 100 ? getString(R.string.saver_brightness_tv) : getString(R.string.lightspage_percent, percent));
        if (Lights.of(this).known()) {   // only where there are lights behind the TV
            row(R.string.saver_lights, R.drawable.lights_bulb, () -> R.string.saver_lights_says,
                    Lights.SAVER_BRIGHT_KEY, Lights.SAVER_BRIGHT,
                    percent -> percent == 100 ? getString(R.string.lightspage_dim_none) : getString(R.string.lightspage_percent, percent));
        }
        row(R.string.dream_name, R.drawable.lights_moon, () -> R.string.saver_clock_says,
                LofiDream.CLOCK_KEY, THREE, which -> getString(CLOCKS[which]));

        gap = true;
        int[] sizes = LofiVideo.sizes(lines());
        best = new Row(R.string.saver_quality, R.drawable.lights_tv, () -> R.string.saver_quality_says,
                () -> size(sizes[place(LofiVideo.BEST_KEY, sizes)]),
                by -> choices.edit().putInt(LofiVideo.BEST_KEY, sizes[Math.floorMod(place(LofiVideo.BEST_KEY, sizes) + by, sizes.length)])
                        .remove(LofiVideo.SIZE_KEY).apply(), null);   // what a slow internet has made of it begins again
        new Row(R.string.saver_hdr, R.drawable.lights_sun, () -> R.string.saver_hdr_says,
                () -> getString(choices.getBoolean(LofiVideo.HDR_KEY, true) ? R.string.saver_hdr_with : R.string.saver_hdr_without),
                by -> choices.edit().putBoolean(LofiVideo.HDR_KEY, !choices.getBoolean(LofiVideo.HDR_KEY, true)).apply(), null);
        row(R.string.saver_data, R.drawable.ic_wifi, () -> DATA_SAYS[place(LofiVideo.DATA_KEY, THREE)],
                LofiVideo.DATA_KEY, THREE, which -> getString(DATA[which]));
        row(R.string.saver_change, R.drawable.lights_video, () -> R.string.saver_change_says,
                LofiVideo.CHANGE_KEY, LofiVideo.CHANGE,
                minutes -> minutes == 0 ? getString(R.string.saver_change_end) : getString(R.string.saver_change_minutes, minutes));
        new Row(R.string.saver_liked, R.drawable.ic_video_add, () -> R.string.saver_liked_says,
                () -> String.valueOf(LofiVideo.liked(choices).size()), null, () -> {
                    if (LofiVideo.liked(choices).isEmpty()) return;
                    choices.edit().remove(LofiVideo.LIKED_KEY).apply();
                    Toast.makeText(this, R.string.saver_liked_forgotten, Toast.LENGTH_SHORT).show();
                    refresh();
                });

        gap = true;
        secure = checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED;
        new Row(R.string.saver_starts, R.drawable.lights_moon, () -> R.string.saver_starts_says,
                () -> starts() == Integer.MAX_VALUE ? getString(R.string.saver_sleep_never)
                        : getString(R.string.saver_change_minutes, starts()), by -> {
                    if (secure || Settings.System.canWrite(this)) times(start(by), later());
                    else allow();
                }, null);
        if (secure) {
            new Row(R.string.saver_sleep, R.drawable.lights_tv, () -> R.string.saver_sleep_says, this::sleeps,
                    by -> times(starts(), stepped(LATER, later(), by)), null);
        }
        page(R.string.saver_when, R.drawable.lights_tv, R.string.saver_when_says, R.string.settings_open,
                () -> open(new Intent("android.settings.DREAM_SETTINGS"), new Intent().setComponent(SetUpActivity.SAVER_PAGE)));
    }

    private int starts() {
        return minutes(Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, 600_000));
    }

    /** The TV's time in minutes. "Never" is the largest number there: Integer.MAX_VALUE. (SaverSettingsActivityTest) */
    static int minutes(int millis) {
        return millis > DAY_MS ? Integer.MAX_VALUE : Math.max(1, millis / 60_000);
    }

    /** And back, for the TV. */
    static int millis(int minutes) {
        return minutes > DAY_MS / 60_000 ? Integer.MAX_VALUE : minutes * 60_000;
    }

    /** Minutes from the start of the screen saver to the TV's sleep; Integer.MAX_VALUE when the TV does not sleep by this. */
    private int later() {
        int sleep = Settings.Secure.getInt(getContentResolver(), SLEEP, -1);
        return sleep <= 0 || starts() == Integer.MAX_VALUE ? Integer.MAX_VALUE : Math.max(1, Math.round(sleep / 60_000f) - starts());
    }

    private String sleeps() {
        int later = later();
        return later == Integer.MAX_VALUE ? getString(R.string.saver_sleep_never)
                : later >= 120 && later % 60 == 0 ? getString(R.string.saver_sleep_hours, later / 60)
                : getString(R.string.saver_sleep_minutes, later);
    }

    /** The next start. Without the right to move the TV's sleep only a start before it: a later one would never show. */
    private int start(int by) {
        int sleep = Settings.Secure.getInt(getContentResolver(), SLEEP, -1), next = starts();
        for (int tries = 0; tries < STARTS.length; tries++) {
            next = stepped(STARTS, next, by);
            if (secure || sleep <= 0 || next == Integer.MAX_VALUE || next * 60_000 < sleep) break;
        }
        return next;
    }

    /** later() before this page set the start to "never"; 0: it did not. */
    private int before;

    /** Both of the TV's times. Its sleep is counted from the last press too, so it moves along with the start. */
    private void times(int start, int later) {
        boolean never = starts() == Integer.MAX_VALUE;
        int sleep = Settings.Secure.getInt(getContentResolver(), SLEEP, -1);
        if (!never && start == Integer.MAX_VALUE) before = later;
        // Back from "never": the TV has kept its sleep, and later() cannot say how long after the start that was.
        if (never && start != Integer.MAX_VALUE && sleep > 0) later = before > 0 ? before : Math.max(LATER[0], sleep / 60_000 - start);
        try {
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_OFF_TIMEOUT, millis(start));
            if (secure) {   // without a screen saver the TV's sleep stays as it is
                if (later == Integer.MAX_VALUE) Settings.Secure.putInt(getContentResolver(), SLEEP, -1);
                else if (start != Integer.MAX_VALUE) Settings.Secure.putInt(getContentResolver(), SLEEP, (start + later) * 60_000);
            }
        } catch (RuntimeException refused) {   // a TV that keeps these times to itself
            open(new Intent("android.settings.DREAM_SETTINGS"), new Intent().setComponent(SetUpActivity.SAVER_PAGE));
        }
    }

    /** Android lets an app change the TV's times only after somebody has switched that on, on the TV's own page. Some TVs
     *  have no such page: there only a computer can allow it (README), and the row says that instead of promising a page. */
    private void allow() {
        boolean page = opens(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())),
                new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS));
        Toast.makeText(this, page ? R.string.saver_allow : R.string.saver_no_page, Toast.LENGTH_LONG).show();
    }

    /** The neighbour of now in the rising numbers, round the ends. now itself need not be one of them. */
    static int stepped(int[] numbers, int now, int by) {
        int at = 0;
        while (at < numbers.length && numbers[at] < now) at++;   // the first that is not smaller
        if ((at == numbers.length || numbers[at] != now) && by > 0) at--;   // between two: right takes the larger one
        return numbers[Math.floorMod(at + by, numbers.length)];
    }

    /** A row that keeps one of these numbers; the first one until somebody chooses. */
    private void row(int name, int icon, IntSupplier says, String key, int[] numbers, IntFunction<String> called) {
        new Row(name, icon, says, () -> called.apply(numbers[place(key, numbers)]),
                by -> choices.edit().putInt(key, numbers[Math.floorMod(place(key, numbers) + by, numbers.length)]).apply(), null);
    }

    private int place(String key, int[] numbers) {
        int now = choices.getInt(key, numbers[0]);
        for (int i = 0; i < numbers.length; i++) if (numbers[i] == now) return i;
        return 0;
    }

    private String size(int lines) {
        return lines == 0 ? getString(R.string.lightspage_speed_auto)
                : getString(R.string.saver_quality_up_to, lines == 4320 ? "8K" : lines == 2160 ? "4K" : lines + "p");
    }

    /** How many lines the TV's screen has. An app's own window can have fewer. */
    private int lines() {
        int lines = 0;
        for (Display.Mode mode : getWindowManager().getDefaultDisplay().getSupportedModes()) {
            lines = Math.max(lines, Math.min(mode.getPhysicalWidth(), mode.getPhysicalHeight()));
        }
        return lines;
    }

    private boolean songs() {
        return LofiDream.SCENES[at(LofiDream.SCENE_KEY, LofiDream.SCENES)].equals(LofiDream.SONGS);
    }

    /** While "Your songs" is chosen, the line about the picture tells how many there are and where they come from. */
    @Override
    String says(Row row) {
        if (row != forget && (row != kind || !songs())) return super.says(row);
        int kept = Songs.list(this).length;
        return kept == 0 ? getString(R.string.songs_none) : getString(R.string.songs_kept, kept);
    }

    /** One of the videos of the chosen kind, as bright as it is going to be. A drawn scene has no picture before it runs. */
    @Override
    void draw() {
        enable(best, place(LofiVideo.DATA_KEY, THREE) == 0);   // the data saver has the last word
        String[] songs = Songs.list(this);
        forget.view.setVisibility(songs() && songs.length > 0 ? View.VISIBLE : View.GONE);
        picture.setImageAlpha(Math.round(255 * LofiDream.brightness(choices)));
        String scene = LofiDream.SCENES[at(LofiDream.SCENE_KEY, LofiDream.SCENES)];
        if (scene.equals(shown)) return;
        shown = scene;
        picture.animate().alpha(0).setDuration(motion);
        // The newest song stands for them. With none the lofi videos play, and example() shows one of those.
        String video = scene.equals(LofiDream.SONGS) && songs.length > 0 ? songs[0].split("\\|", 2)[0]
                : LofiDream.example(getResources(), scene);
        if (video == null) return;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            Bitmap still = LofiVideo.still(video);
            runOnUiThread(() -> {
                if (still == null || isDestroyed() || !scene.equals(shown)) return;   // the arrows have gone on
                picture.setImageBitmap(still);
                picture.animate().alpha(1).setDuration(motion);
            });
        });
    }

    @Override
    void look(boolean picture) {
    }

    /** Home does not have to be built again for any of this. */
    @Override
    void changed() {
    }
}
