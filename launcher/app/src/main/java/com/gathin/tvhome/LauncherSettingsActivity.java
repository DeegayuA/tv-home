package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.ImageView;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * "Home screen settings", laid out and used as the page "Lights": left and right change a row, OK too, or it opens what is
 * behind it. The drawn TV shows Home as it is chosen. The TV's own settings stay one row away.
 */
public final class LauncherSettingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    /** In the result: Home goes into edit mode. */
    static final String EXTRA_REORDER = "com.gathin.tvhome.extra.REORDER_FROM_SETTINGS";
    private static final Integer[] COLUMNS = {4, 5, 6, 7}, ROWS = {0, 1, 2, 3}, DOCK = {30, 50, 70, 100};
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};
    private static final int MOVE_MS = 160;

    /** One line of the page. */
    private final class Row {
        final View view;
        final TextView value;
        final int icon;
        final IntSupplier says;
        final Supplier<String> chosen;
        /** An arrow, -1 or 1. null: nothing to choose, OK opens something. */
        final IntConsumer change;
        final Runnable open;

        Row(int name, int icon, IntSupplier says, Supplier<String> chosen, IntConsumer change, Runnable open) {
            view = getLayoutInflater().inflate(R.layout.row_setting, list, false);
            value = (TextView) ((ViewGroup) view).getChildAt(1);
            ((TextView) ((ViewGroup) view).getChildAt(0)).setText(name);
            view.setId(name);   // Android gives the focus back by it when the page starts anew
            this.icon = icon;
            this.says = says;
            this.chosen = chosen;
            this.change = change;
            this.open = open;
            view.setOnFocusChangeListener((v, focused) -> { if (focused) select(this); });
            view.setOnClickListener(v -> {
                if (open != null) open.run();
                else step(this, 1);
            });
            if (gap) ((LinearLayout.LayoutParams) view.getLayoutParams()).topMargin = Math.round(14 * density);
            gap = false;
            list.addView(view);
            rows.add(this);
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Interpolator ease = new DecelerateInterpolator(1.6f);
    private SharedPreferences choices;
    private Config config;
    private ViewGroup list;
    private Row selected, effects;
    /** The next row begins a new group. */
    private boolean gap;
    private float density;
    /** How long a movement takes. 0 until the page stands: nothing moves while it opens. */
    private int motion;
    private View frame, less, more;
    private ImageView icon;
    private TextView says;
    private Preview preview;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        config = Config.load(this);
        density = getResources().getDisplayMetrics().density;
        list = findViewById(R.id.settingsRows);
        frame = findViewById(R.id.settingsFrame);
        less = findViewById(R.id.settingsLess);
        more = findViewById(R.id.settingsMore);
        icon = findViewById(R.id.settingsIcon);
        says = findViewById(R.id.settingsSays);
        preview = findViewById(R.id.settingsPreview);
        try {
            this.<TextView>findViewById(R.id.version).setText(getString(R.string.version_state,
                    getPackageManager().getPackageInfo(getPackageName(), 0).versionName));
        } catch (PackageManager.NameNotFoundException impossible) {   // it is this app
        }
        // Mirror text alignment without globally opting the launcher into RTL.
        if (getResources().getBoolean(R.bool.rtl_menu_bar))
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        page(R.string.edit_home, R.drawable.ic_swap_vert, R.string.settings_edit_says, R.string.settings_open, () -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            finish();
        });
        page(R.string.lights_title, R.drawable.lights_bulb, R.string.settings_lights_says, R.string.settings_open,
                () -> open(LightsActivity.intent(this, null)));
        page(R.string.settings_set_up, R.drawable.lights_tv, R.string.settings_set_up_says, R.string.settings_open,
                () -> open(new Intent(this, SetUpActivity.class)));

        gap = true;
        new Row(R.string.settings_power, R.drawable.ic_power,
                () -> OpenOnStart.television(this) ? R.string.settings_power_tv_says
                        : OpenOnStart.home(this) ? R.string.settings_power_home_says : R.string.settings_power_same_says,
                () -> getString(OpenOnStart.POWER_NAMES[at(OpenOnStart.POWER_KEY, OpenOnStart.POWER)]),
                by -> next(OpenOnStart.POWER_KEY, OpenOnStart.POWER, by), null);
        if (config.openOnStartChoice) {
            new Row(R.string.open_on_start_label, R.drawable.ic_apps, () -> R.string.open_on_start_label, this::openOnStartLabel,
                    null, this::showOpenOnStartPicker);
        }
        new Row(R.string.settings_weather, R.drawable.weather_cloud, () -> R.string.settings_weather_says,
                () -> orOff(Weather.place(this)), null, this::askPlace);
        new Row(R.string.settings_season, R.drawable.lights_sun, () -> R.string.settings_season_says,
                () -> getString(Seasons.NAMES[at(Seasons.KEY, Seasons.KEYS)]), by -> next(Seasons.KEY, Seasons.KEYS, by), null);
        new Row(R.string.house_title, R.drawable.ic_house, () -> R.string.settings_house_says,
                () -> orOff(HouseActivity.address(this)), null, this::askHouse);

        gap = true;
        page(R.string.settings_saver, R.drawable.ic_saver, R.string.settings_saver_says, R.string.settings_saver_start,
                () -> open(new Intent(this, SaverActivity.class)));
        new Row(R.string.settings_scene, R.drawable.ic_picture, () -> R.string.settings_scene_says,
                () -> getString(LofiDream.SCENE_NAMES[at(LofiDream.SCENE_KEY, LofiDream.SCENES)]),
                by -> next(LofiDream.SCENE_KEY, LofiDream.SCENES, by), null);
        new Row(R.string.settings_sound, R.drawable.ic_sound_on, () -> R.string.settings_sound_says,
                () -> getString(LofiDream.SOUND_NAMES[at(LofiDream.SOUND_KEY, LofiDream.SOUNDS)]),
                by -> next(LofiDream.SOUND_KEY, LofiDream.SOUNDS, by), null);

        gap = true;
        new Row(R.string.settings_columns, 0, () -> R.string.settings_columns_says, () -> String.valueOf(config.columns),
                by -> choices.edit().putInt("columns", next(COLUMNS, config.columns, by)).apply(), null);
        new Row(R.string.settings_rows, 0, () -> R.string.settings_rows_says, () -> String.valueOf(config.rowsBelowDock),
                by -> choices.edit().putInt(Config.ROWS_BELOW_DOCK_KEY, next(ROWS, config.rowsBelowDock, by)).apply(), null);
        new Row(R.string.settings_dock, 0, () -> R.string.settings_dock_says,
                () -> getString(R.string.lightspage_percent, config.dockOpacity),
                by -> choices.edit().putInt(Config.DOCK_OPACITY_KEY, next(DOCK, config.dockOpacity, by)).apply(), null);
        new Row(R.string.dream_name, 0, () -> R.string.settings_clock_says,
                () -> "12".equals(config.clockFormat) ? getString(R.string.clock_format_12) : "24".equals(config.clockFormat)
                        ? getString(R.string.clock_format_24) : getString(R.string.clock_format_system),
                by -> choices.edit().putString(Config.CLOCK_FORMAT_KEY, next(CLOCK_FORMATS, config.clockFormat, by)).apply(), null);
        new Row(R.string.wallpaper_label, R.drawable.ic_picture, () -> R.string.settings_wallpaper_says, this::wallpaper,
                null, this::showWallpaperPicker);
        new Row(R.string.settings_animations, 0, () -> R.string.settings_animations_says, () -> onOff(config.animations),
                by -> choices.edit().putBoolean("animations", !config.animations)
                        .putBoolean("advanced_effects", !config.animations && config.advancedEffects).apply(), null);
        effects = new Row(R.string.settings_advanced, 0, () -> R.string.advanced_effects_warning,
                () -> onOff(config.animations && config.advancedEffects),
                by -> choices.edit().putBoolean("advanced_effects", config.animations && !config.advancedEffects).apply(), null);

        gap = true;
        page(R.string.settings_forget, R.drawable.lights_video, R.string.settings_forget_says, R.string.settings_forget_value,
                () -> ask(R.string.settings_forget_says, () -> {
                    AsyncTask.SERIAL_EXECUTOR.execute(() -> Taste.of(this).forget());   // a file
                    Toast.makeText(this, R.string.forget_taste_done, Toast.LENGTH_SHORT).show();
                }));
        page(R.string.settings_reset, R.drawable.ic_home_settings, R.string.settings_reset_says, R.string.settings_reset_value,
                () -> ask(R.string.settings_reset_says, () -> {
                    choices.edit().remove("columns").remove(Config.ROWS_BELOW_DOCK_KEY).remove("animations")
                            .remove("advanced_effects").remove(Config.WALLPAPER_CHOICE_KEY)
                            .remove(Config.DOCK_OPACITY_KEY).remove(Config.CLOCK_FORMAT_KEY).remove(OpenOnStart.KEY).apply();
                    changed();
                    refresh();
                    pace();
                }));
        page(R.string.privacy_title, R.drawable.ic_lock, R.string.settings_privacy_says, R.string.settings_open,
                () -> new AlertDialog.Builder(this).setTitle(R.string.privacy_title).setMessage(R.string.privacy_text)
                        .setPositiveButton(android.R.string.ok, null).show());
        page(R.string.settings_default, R.drawable.lights_home, R.string.settings_default_says, R.string.settings_open,
                () -> open(new Intent(this, HomeSettingsActivity.class)));
        page(R.string.settings_tv, R.drawable.ic_settings, R.string.settings_tv_says, R.string.settings_open,
                () -> open(SystemSettings.intent(this, Settings.ACTION_SETTINGS)));

        select(rows.get(0));
        rows.get(0).view.requestFocus();
    }

    /** A row that opens something. */
    private void page(int name, int icon, int says, int value, Runnable open) {
        new Row(name, icon, () -> says, () -> getString(value), null, open);
    }

    @Override
    protected void onStart() {
        super.onStart();
        refresh();
        frame.post(this::pace);   // after the first frame, and not while the page opens
    }

    private void pace() {
        motion = !config.animations || !ValueAnimator.areAnimatorsEnabled() ? 0
                : config.reducedMotion ? Motion.REDUCED_MS : MOVE_MS;
    }

    /** A choice changes when the button goes down, as on the page "Lights". */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        int by = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        // What opens something waits until the button is let go: else what comes next hears that.
        if (by == 0 && (!ok || selected.open != null)) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() > 0) return true;
        if (ok) {
            selected.view.performClick();
        } else if (selected.change != null) {
            selected.view.playSoundEffect(by < 0 ? SoundEffectConstants.NAVIGATION_LEFT : SoundEffectConstants.NAVIGATION_RIGHT);
            step(selected, by);
        }
        return true;
    }

    private void select(Row row) {
        selected = row;
        less.setVisibility(row.change == null ? View.INVISIBLE : View.VISIBLE);
        more.setVisibility(row.change == null ? View.INVISIBLE : View.VISIBLE);
        row.view.post(() -> frame.animate().translationY(row.view.getTop()).setDuration(motion).setInterpolator(ease));
        if (row.icon != 0) icon.setImageResource(row.icon);
        icon.animate().alpha(row.icon != 0 ? 0.92f : 0).setDuration(motion);
        preview.animate().alpha(row.icon != 0 ? 0.25f : 1).setDuration(motion);
        text(says, getString(row.says.getAsInt()), 0);
    }

    private void step(Row row, int by) {
        row.change.accept(by);
        changed();
        show(by);
        pace();
    }

    private void refresh() {
        show(0);
    }

    /** Everything as it is in the settings now. by: the new choice comes from the side of this arrow. */
    private void show(int by) {
        config = Config.load(this);
        for (Row row : rows) text(row.value, row.chosen.get(), row == selected ? by : 0);
        effects.view.setEnabled(config.animations);   // the arrows go past it
        effects.view.setAlpha(config.animations ? 1 : 0.5f);
        text(says, getString(selected.says.getAsInt()), 0);
        preview.show(config.columns, config.rowsBelowDock, config.dockOpacity / 100f, motion);
    }

    /** Something new comes up softly, from the right (by 1), the left (-1) or in its place (0). */
    private void text(TextView view, String text, int by) {
        if (TextUtils.equals(view.getText(), text)) return;
        view.setText(text);
        if (motion == 0) return;
        view.setAlpha(0);
        view.setTranslationX(by * 14 * density);
        view.animate().alpha(1).translationX(0).setDuration(motion).setInterpolator(ease);
    }

    private String onOff(boolean on) {
        return getString(on ? R.string.on : R.string.off);
    }

    private String orOff(String text) {
        return text.isEmpty() ? getString(R.string.off) : text;
    }

    private String wallpaper() {
        String now = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        return now == null ? getString(R.string.wallpaper_theme_default) : now.equals("none") ? getString(R.string.wallpaper_none) : now;
    }

    /** What cannot be taken back is asked first. */
    private void ask(int what, Runnable then) {
        new AlertDialog.Builder(this).setMessage(what).setPositiveButton(android.R.string.ok, (dialog, which) -> then.run())
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** The place of a choice from a list; the first one until somebody chooses. */
    private int at(String key, String[] values) {
        return Math.max(0, Arrays.asList(values).indexOf(choices.getString(key, null)));
    }

    private void next(String key, String[] values, int by) {
        choices.edit().putString(key, values[Math.floorMod(at(key, values) + by, values.length)]).apply();
    }

    /** The one after this in the list; one that a theme has set and is not in it counts as the first. */
    static <T> T next(T[] values, T now, int by) {
        return values[Math.floorMod(Math.max(0, Arrays.asList(values).indexOf(now)) + by, values.length)];
    }

    /** Home, as a drawing: the clock, the first row on its band, and the rows below it. */
    public static final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] now = {5, 1, 0.7f};
        private ValueAnimator way;

        public Preview(Context ctx, AttributeSet attributes) {
            super(ctx, attributes);
        }

        void show(int columns, int rows, float band, int motion) {
            float[] from = now.clone(), to = {columns, rows, band};
            if (way != null) way.cancel();
            way = ValueAnimator.ofFloat(0, 1).setDuration(motion * 2L);
            way.addUpdateListener(a -> {
                for (int i = 0; i < 3; i++) now[i] = from[i] + (to[i] - from[i]) * a.getAnimatedFraction();
                invalidate();
            });
            way.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), side = w * 0.05f, gap = w * 0.018f;
            canvas.clipRect(0, 0, w, h);
            paint.setColor(0xCCFFFFFF);
            canvas.drawRoundRect(side, h * 0.08f, side + w * 0.13f, h * 0.15f, 3, 3, paint);   // the clock
            paint.setColor(0x66FFFFFF);
            canvas.drawRoundRect(side, h * 0.19f, side + w * 0.09f, h * 0.22f, 2, 2, paint);
            float tile = (w - 2 * side - (now[0] - 1) * gap) / now[0], high = tile * 9 / 16, step = high + gap * 1.6f;
            float top = Math.max(h * 0.3f, h - side - high - now[1] * step);
            paint.setColor(Math.round(now[2] * 0x4D) << 24 | 0xFFFFFF);
            canvas.drawRoundRect(side - gap, top - gap, w - side + gap, top + high + gap, 8, 8, paint);
            for (int row = 0; row <= Math.ceil(now[1]); row++) {
                for (int i = 0; i < Math.ceil(now[0]); i++) {
                    float x = side + i * (tile + gap), y = top + row * step;
                    paint.setColor(row == 0 && i == 0 ? 0xFFFFFFFF : row == 0 ? 0xB38FA3C8 : 0x668FA3C8);
                    if (row > now[1]) paint.setAlpha(Math.round(paint.getAlpha() * (1 - (row - now[1]))));
                    if (x < w - side) canvas.drawRoundRect(x, y, Math.min(x + tile, w - side), y + high, 5, 5, paint);
                }
            }
        }
    }

    private void showWallpaperPicker() {
        File dir = Config.dir(this);
        List<File> images = new java.util.ArrayList<>(WallpaperRotation.images(
                dir == null ? null : new File(dir, "wallpapers")));
        // A theme with a single wallpaper.jpg offers that picture too (Config maps the choice back to it).
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile()) images.add(0, single);
        String[] labels = new String[images.size() + 1];
        for (int i = 0; i < images.size(); i++) labels[i] = images.get(i).getName();
        labels[images.size()] = getString(R.string.wallpaper_none);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        int checked = "none".equals(current) ? images.size()
                : indexOf(images, current);
        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == images.size()) {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, "none").apply();
                    } else {
                        choices.edit().putString(Config.WALLPAPER_CHOICE_KEY,
                                images.get(which).getName()).apply();
                    }
                    changed();
                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNeutralButton(R.string.wallpaper_theme_default, (dialog, which) -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    changed();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Off, then every app with a TV entry point by name. Saved at once; it is read on the next boot. */
    private void showOpenOnStartPicker() {
        PackageManager pm = getPackageManager();
        List<String[]> apps = new ArrayList<>();
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(tv, 0)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            boolean seen = false;
            for (String[] a : apps) seen |= a[1].equals(pkg);
            if (!seen) apps.add(new String[]{r.loadLabel(pm).toString(), pkg});
        }
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
        String[] labels = new String[apps.size() + 1];
        labels[0] = getString(R.string.off);
        String current = choices.getString(OpenOnStart.KEY, "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            labels[i + 1] = apps.get(i)[0];
            if (apps.get(i)[1].equals(current)) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.open_on_start_label)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) choices.edit().remove(OpenOnStart.KEY).apply();
                    else {
                        OpenOnStart.skipThisBoot(this);
                        choices.edit().putString(OpenOnStart.KEY, apps.get(which - 1)[1]).apply();
                    }
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The picked app's name, its package when it is gone, or Off. */
    private String openOnStartLabel() {
        String pkg = choices.getString(OpenOnStart.KEY, "");
        if (pkg.isEmpty()) return getString(R.string.off);
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private static int indexOf(List<File> images, String name) {
        if (name == null) return -1;
        for (int i = 0; i < images.size(); i++) {
            if (images.get(i).getName().equals(name)) return i;
        }
        return -1;
    }

    /**
     * A choice was saved. Home rebuilds when it next resumes because the change count moved, whether these
     * settings are left with Back or with the remote's Home button (which cancels the activity result).
     */
    private void changed() {
        setResult(RESULT_OK);
        choices.edit().putLong(Config.SETTINGS_REVISION_KEY,
                choices.getLong(Config.SETTINGS_REVISION_KEY, 0) + 1).apply();
    }

    /** The town for the weather. */
    private void askPlace() {
        EditText town = new EditText(this);
        town.setSingleLine();
        town.setText(Weather.place(this));
        town.selectAll();
        new AlertDialog.Builder(this)
                .setTitle(R.string.weather_town)
                .setMessage(R.string.weather_about)
                .setView(town)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> weatherIn(town.getText().toString().trim()))
                .setNeutralButton(R.string.off, (dialog, which) -> weatherIn(""))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void weatherIn(String town) {
        choices.edit().putString(Weather.PLACE_KEY, town).apply();
        changed();
        refresh();
    }

    /** Where somebody's own Home Assistant is. */
    private void askHouse() {
        EditText address = new EditText(this);
        address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint(R.string.house_hint);
        address.setText(HouseActivity.address(this));
        new AlertDialog.Builder(this)
                .setTitle(R.string.house_ask)
                .setMessage(R.string.house_about)
                .setView(address)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> houseAt(HouseActivity.address(address.getText().toString())))
                .setNeutralButton(R.string.off, (dialog, which) -> houseAt(""))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void houseAt(String address) {
        choices.edit().putString(HouseActivity.ADDRESS_KEY, address).apply();
        refresh();
        if (!address.isEmpty()) open(new Intent(this, HouseActivity.class));   // to sign in
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
        }
    }
}
