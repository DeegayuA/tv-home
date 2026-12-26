package com.gathin.tvhome;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * What the pages behind the gear and the moon share. They are laid out and used as the page "Lights": left and right
 * change a row, OK too, or it opens what is behind it. On the left are a drawn TV and one line about the row.
 */
abstract class RowsActivity extends Activity {
    private static final int MOVE_MS = 160;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    /** One line of the page. */
    final class Row {
        final View view;
        final TextView value;
        final int icon;
        final IntSupplier says;
        final Supplier<String> chosen;
        /** An arrow, -1 or 1. null: nothing to choose, OK opens something. */
        final IntConsumer change;
        final Runnable open;

        Row(int name, int icon, IntSupplier says, Supplier<String> chosen, IntConsumer change, Runnable open) {
            this(getText(name), icon, says, chosen, change, open);
            view.setId(name);   // Android gives the focus back by it when the page starts anew
        }

        /** A row for something that was found, such as a folder: its name is none of the app's own texts. */
        Row(CharSequence name, int icon, IntSupplier says, Supplier<String> chosen, IntConsumer change, Runnable open) {
            view = getLayoutInflater().inflate(R.layout.row_setting, list, false);
            value = (TextView) ((ViewGroup) view).getChildAt(1);
            ((TextView) ((ViewGroup) view).getChildAt(0)).setText(name);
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
    SharedPreferences choices;
    Config config;
    /** The next row begins a new group. */
    boolean gap;
    /** How long a movement takes. 0 until the page stands: nothing moves while it opens. */
    int motion;
    private ViewGroup list;
    private Row selected;
    private float density;
    private View frame, less, more;
    private ImageView icon;
    private TextView says;

    /** The rows, from the top. */
    abstract void fill();

    /** Draws the TV on the left, for what is chosen now. */
    abstract void draw();

    /** This row is selected: is there something else than the row's picture to see on the drawn TV? */
    abstract void look(boolean picture);

    /** A choice was saved. */
    abstract void changed();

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
        // Mirror text alignment without globally opting the launcher into RTL.
        if (getResources().getBoolean(R.bool.rtl_menu_bar))
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        fill();
        select(rows.get(0));
        rows.get(0).view.requestFocus();
    }

    /** For a page whose rows are what was found: all of them go. The new ones have to follow at once, and then select(). */
    void clear() {
        list.removeAllViews();
        rows.clear();
    }

    /** After clear() and the new rows: this one is selected, or the last one when there are fewer. */
    void select(int at) {
        Row row = rows.get(Math.min(at, rows.size() - 1));
        select(row);
        row.view.requestFocus();
        refresh();
    }

    /** A row that opens something. */
    void page(int name, int icon, int says, int value, Runnable open) {
        new Row(name, icon, () -> says, () -> getString(value), null, open);
    }

    @Override
    protected void onStart() {
        super.onStart();
        refresh();
        frame.post(this::pace);   // after the first frame, and not while the page opens
    }

    void pace() {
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
        look(row.icon == 0);
        text(says, says(row), 0);
    }

    private void step(Row row, int by) {
        row.change.accept(by);
        changed();
        show(by);
        pace();
    }

    void refresh() {
        show(0);
    }

    /** Everything as it is in the settings now. by: the new choice comes from the side of this arrow. */
    private void show(int by) {
        config = Config.load(this);
        for (Row row : rows) text(row.value, row.chosen.get(), row == selected ? by : 0);
        text(says, says(selected), 0);
        draw();
    }

    /** The line about a row. A page that has to count something in it says it itself. */
    String says(Row row) {
        return getString(row.says.getAsInt());
    }

    /** A row that has no meaning now: the arrows go past it. */
    static void enable(Row row, boolean on) {
        row.view.setEnabled(on);
        row.view.setAlpha(on ? 1 : 0.5f);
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

    String onOff(boolean on) {
        return getString(on ? R.string.on : R.string.off);
    }

    /** The place of a choice from a list; the first one until somebody chooses. */
    int at(String key, String[] values) {
        return Math.max(0, Arrays.asList(values).indexOf(choices.getString(key, null)));
    }

    void next(String key, String[] values, int by) {
        choices.edit().putString(key, values[Math.floorMod(at(key, values) + by, values.length)]).apply();
    }

    /** The one after this in the list; one that a theme has set and is not in it counts as the first. */
    static <T> T next(T[] values, T now, int by) {
        return values[Math.floorMod(Math.max(0, Arrays.asList(values).indexOf(now)) + by, values.length)];
    }

    /** The first of these that this TV has. */
    void open(Intent... intents) {
        if (!opens(intents)) Toast.makeText(this, R.string.not_available, Toast.LENGTH_LONG).show();
    }

    /** Opens the first of these that this TV has, and says whether there was one. */
    boolean opens(Intent... intents) {
        for (Intent intent : intents) {
            try {
                startActivity(intent);
                return true;
            } catch (ActivityNotFoundException | SecurityException notThisOne) {
            }
        }
        return false;
    }
}
