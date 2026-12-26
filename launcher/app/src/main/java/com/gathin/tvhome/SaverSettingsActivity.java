package com.gathin.tvhome;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.AsyncTask;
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

        gap = true;
        page(R.string.saver_when, R.drawable.lights_tv, R.string.saver_when_says, R.string.settings_open,
                () -> open(new Intent("android.settings.DREAM_SETTINGS"), new Intent().setComponent(SetUpActivity.SAVER_PAGE)));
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
