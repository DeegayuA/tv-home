package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.ThumbnailUtils;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.AsyncTask;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Behind the gear: the TV's own settings, and everything about Home. What has its own button on Home, the lights and the
 * screen saver, is not here again. The drawn TV shows Home as it is chosen.
 */
public final class LauncherSettingsActivity extends RowsActivity {
    /** In the result: Home goes into edit mode. */
    static final String EXTRA_REORDER = "com.gathin.tvhome.extra.REORDER_FROM_SETTINGS";
    private static final Integer[] COLUMNS = {4, 5, 6, 7}, ROWS = {0, 1, 2, 3}, DOCK = {30, 50, 70, 100};
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};

    private Row effects;
    private Preview preview;

    @Override
    void fill() {
        this.<TextView>findViewById(R.id.settingsTitle).setText(R.string.settings);
        preview = findViewById(R.id.settingsPreview);
        preview.setVisibility(View.VISIBLE);
        try {
            this.<TextView>findViewById(R.id.version).setText(getString(R.string.version_state,
                    getPackageManager().getPackageInfo(getPackageName(), 0).versionName));
        } catch (PackageManager.NameNotFoundException impossible) {   // it is this app
        }
        page(R.string.settings_tv, R.drawable.ic_settings, R.string.settings_tv_says, R.string.settings_open,
                () -> open(SystemSettings.intent(this, Settings.ACTION_SETTINGS)));
        // Firmware with its own settings app beside Android's (Xiaomi China is one) keeps pages there that the other has not.
        Intent vendor = SystemSettings.vendorIntent(this);
        if (vendor != null) page(R.string.native_settings, R.drawable.ic_settings, R.string.settings_tv_says, R.string.settings_open,
                () -> open(vendor));
        page(R.string.edit_home, R.drawable.ic_swap_vert, R.string.settings_edit_says, R.string.settings_open, () -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            finish();
        });
        page(R.string.site_add, R.drawable.ic_site, R.string.site_says, R.string.settings_open, () -> Sites.ask(this, null, added -> {
            MainActivity.seeTile(Sites.tile(added));
            changed();   // Home builds its tiles again
            Toast.makeText(this, R.string.site_added, Toast.LENGTH_LONG).show();
            finish();   // to Home, where the new tile has the focus
        }));
        // Once they are found they have their own button on Home, and one way there is enough.
        if (!Lights.of(this).known()) page(R.string.lights_title, R.drawable.lights_bulb, R.string.settings_lights_says,
                R.string.settings_open, () -> open(LightsActivity.intent(this, null)));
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
                    Songs.clear(this);   // what was played here is what was watched here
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
        page(R.string.about_tv, R.drawable.lights_tv, R.string.about_tv_says, R.string.settings_open, this::aboutTv);
        page(R.string.settings_default, R.drawable.lights_home, R.string.settings_default_says, R.string.settings_open,
                () -> open(new Intent(this, HomeSettingsActivity.class)));
        // A launcher may not restart the TV itself; the helper for the Home button can open the TV's own menu for it.
        if (HomeKeyService.canOpenPowerMenu()) page(R.string.power_menu, R.drawable.ic_power, R.string.settings_restart_says,
                R.string.settings_open, HomeKeyService::openPowerMenu);
    }

    @Override
    void draw() {
        enable(effects, config.animations);
        preview.show(config.columns, config.rowsBelowDock, config.dockOpacity / 100f, motion);
    }

    @Override
    void look(boolean picture) {
        preview.animate().alpha(picture ? 1 : 0.25f).setDuration(motion);
    }

    private String orOff(String text) {
        return text.isEmpty() ? getString(R.string.off) : text;
    }

    private String wallpaper() {
        String now = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        if (now == null) return getString(R.string.wallpaper_theme_default);
        if (now.equals("none")) return getString(R.string.wallpaper_none);
        if (now.equals(WallpaperRotation.CHOICE_ALL)) return getString(R.string.wallpaper_all);
        File dir = Config.dir(this);
        // Its name, if it has one, and of that the first part: "Swiss Alps, Switzerland" has room in the list only.
        return WallpaperCaptions.read(dir == null ? null : new File(dir, "wallpapers")).getOrDefault(now, now).split(",| & ", 2)[0];
    }

    /** For a TV that no computer can reach: one photo of this shows whose board it has, who opens its sockets, and whether a
     *  button comes through to an app at all. */
    private void aboutTv() {
        PackageManager pm = getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo now = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        StringBuilder facts = new StringBuilder(this.<TextView>findViewById(R.id.version).getText())
                .append("\nTV: ").append(Build.MANUFACTURER).append(", ").append(Build.MODEL).append(", ").append(Build.BOARD)
                .append(", ").append(Build.HARDWARE).append(", Android ").append(Build.VERSION.RELEASE)
                .append("\nHome button: ").append(now == null ? "-" : now.activityInfo.packageName)
                .append(HomeKeyService.running == null ? "" : ", helper on")
                .append("\nThe TV's own home: ").append(config.stockHomeRedirect)
                .append("\nTelevision: ").append(config.liveTvPackage)
                .append("\nSource list: ").append(config.sourcePanelService).append("\nSources: ");
        try {   // what such a list may be called here, as source_panels in config.xml wants it
            facts.append(pm.getInstalledPackages(PackageManager.MATCH_SYSTEM_ONLY | PackageManager.GET_ACTIVITIES).stream()
                    .filter(one -> one.activities != null).flatMap(one -> Arrays.stream(one.activities))
                    .filter(one -> one.exported && one.name.matches("(?i).*(source|input|hdmi)[^.]*"))
                    .map(LauncherSettingsActivity::screen).collect(Collectors.joining(", ")));
        } catch (RuntimeException tooMuch) {   // an app with very many screens does not fit into one answer of Android
            facts.append("?");
        }
        facts.append("\nHDMI opens in: ").append(screens(new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(TvContract.buildChannelUriForPassthroughInput("any"), TvContract.Channels.CONTENT_ITEM_TYPE)))
                .append("\nHomes: ").append(screens(home));
        TvInputManager tv = getSystemService(TvInputManager.class);
        if (tv != null) for (TvInputInfo one : tv.getTvInputList()) {
            facts.append("\n").append(one.loadLabel(this)).append(": ").append(one.getId());
        }
        // The first two words of a name say whose it is: com.cvte, com.toptech. From Android 11 on, an app sees only those that have
        // a tile, are a home or open HDMI, and those in the manifest's <queries>; the same goes for the sources above.
        facts.append("\nFrom: ").append(pm.getInstalledPackages(PackageManager.MATCH_SYSTEM_ONLY).stream()
                .map(one -> one.packageName.split("\\.")).filter(name -> name.length > 1 && !name[1].equals("android") && !name[1].equals("google"))
                .map(name -> name[0] + "." + name[1]).distinct().sorted().collect(Collectors.joining(", ")));
        AlertDialog box = new AlertDialog.Builder(this).setTitle(R.string.about_tv_press).setMessage(facts)
                .setPositiveButton(android.R.string.ok, null).create();
        List<String> pressed = new ArrayList<>();   // the newest first, so that one photo can show Menu and Source
        box.setOnKeyListener((dialog, code, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                pressed.add(0, KeyEvent.keyCodeToString(code) + ", " + code + ", " + event.getScanCode());
                box.setTitle(String.join("; ", pressed));
            }
            return false;
        });
        box.show();
        box.<TextView>findViewById(android.R.id.message).setTextSize(12);
    }

    /** The screens that say they do this, by the names their makers gave them. */
    private String screens(Intent task) {
        return getPackageManager().queryIntentActivities(task, PackageManager.MATCH_ALL).stream()
                .map(one -> screen(one.activityInfo)).collect(Collectors.joining(", "));
    }

    private static String screen(ActivityInfo one) {
        return new ComponentName(one.packageName, one.name).flattenToShortString();
    }

    /** What cannot be taken back is asked first. */
    private void ask(int what, Runnable then) {
        new AlertDialog.Builder(this).setMessage(what).setPositiveButton(android.R.string.ok, (dialog, which) -> then.run())
                .setNegativeButton(android.R.string.cancel, null).show();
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

    /** A TV that no computer has sent pictures to gets the photos that come with the app, and their names. A new version can
     *  bring more of them. */
    private void ownWallpapers(File folder) {
        try {
            List<String> own = Arrays.asList(getAssets().list("wallpapers"));
            List<File> there = WallpaperRotation.images(folder);
            if (!there.isEmpty() && there.stream().noneMatch(one -> own.contains(one.getName()))) return;
            if (!folder.isDirectory() && !folder.mkdirs()) return;
            for (String name : own) {
                File copy = new File(folder, name);
                if (there.contains(copy)) continue;
                try (InputStream in = getAssets().open("wallpapers/" + name)) {
                    Files.copy(in, copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException | RuntimeException noRoom) {   // or no storage: the list stays as short as it is
        }
    }

    /** The names of the wallpapers, each with its small picture. */
    private static ArrayAdapter<String> pictured(Context box, String[] names, Drawable[] small) {
        return new ArrayAdapter<String>(box, R.layout.row_wallpaper, names) {
            @Override
            public View getView(int at, View old, ViewGroup parent) {
                TextView line = (TextView) super.getView(at, old, parent);
                line.setCompoundDrawablesRelative(small[at], null, null, null);
                return line;
            }
        };
    }

    /** Loads the small pictures one after the other until the box closes, the ones in view first. Only their own line changes:
     *  a list that is told of new data builds every line again, and TalkBack reads the same name again. */
    private void loadSmall(AlertDialog box, List<File> images, Drawable[] small, int chosen) {
        Rect place = small[0].copyBounds();
        ListView list = box.getListView();
        int first = Math.max(0, Math.min(chosen, images.size() - 6));   // the box opens at the chosen line and shows about six
        AtomicBoolean open = new AtomicBoolean(true);
        box.setOnDismissListener(closed -> open.set(false));
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            for (int i = 0; i < images.size() && open.get(); i++) {
                int at = (first + i) % images.size();
                Bitmap picture = ThumbnailUtils.extractThumbnail(ClockScene.decode(images.get(at), place.width(), place.height(), false),
                        place.width(), place.height());
                if (picture != null) runOnUiThread(() -> {
                    small[at] = new BitmapDrawable(getResources(), picture);
                    small[at].setBounds(place);
                    TextView line = (TextView) list.getChildAt(at - list.getFirstVisiblePosition());   // null: not in view
                    if (line != null) line.setCompoundDrawablesRelative(small[at], null, null, null);
                });
            }
        });
    }

    private void showWallpaperPicker() {
        File dir = Config.dir(this), folder = dir == null ? null : new File(dir, "wallpapers");
        if (folder != null) ownWallpapers(folder);
        List<File> images = new java.util.ArrayList<>(WallpaperRotation.images(folder));
        java.util.Map<String, String> names = WallpaperCaptions.read(folder);
        boolean several = images.size() > 1;   // then all of them can take turns: the choice before "None"
        // A theme with a single wallpaper.jpg offers that picture too (Config maps the choice back to it).
        File single = dir == null ? null : new File(dir, Config.WALLPAPER_NAME);
        if (single != null && single.isFile()) images.add(0, single);
        String[] labels = new String[images.size() + (several ? 2 : 1)];
        for (int i = 0; i < images.size(); i++) labels[i] = names.getOrDefault(images.get(i).getName(), images.get(i).getName());
        if (several) labels[images.size()] = getString(R.string.wallpaper_all);
        labels[labels.length - 1] = getString(R.string.wallpaper_none);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, null);
        int checked = "none".equals(current) ? labels.length - 1
                : several && WallpaperRotation.CHOICE_ALL.equals(current) ? images.size() : indexOf(images, current);
        float density = getResources().getDisplayMetrics().density;
        Drawable grey = new ColorDrawable(0x1FFFFFFF);   // until the picture is there, and for the last lines, which have none
        grey.setBounds(0, 0, Math.round(96 * density), Math.round(54 * density));
        Drawable[] small = new Drawable[labels.length];
        Arrays.fill(small, grey);
        AlertDialog.Builder box = new AlertDialog.Builder(this);
        box.setTitle(R.string.wallpaper_label)
                .setSingleChoiceItems(pictured(box.getContext(), labels, small), checked, (dialog, which) -> {
                    dialog.dismiss();
                    choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, which == labels.length - 1 ? "none"
                            : which == images.size() ? WallpaperRotation.CHOICE_ALL : images.get(which).getName()).apply();
                    changed();
                    Toast.makeText(this, R.string.wallpaper_applied, Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .setNeutralButton(R.string.wallpaper_theme_default, (dialog, which) -> {
                    choices.edit().remove(Config.WALLPAPER_CHOICE_KEY).apply();
                    changed();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null);
        loadSmall(box.show(), images, small, checked);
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
    @Override
    void changed() {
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
}
