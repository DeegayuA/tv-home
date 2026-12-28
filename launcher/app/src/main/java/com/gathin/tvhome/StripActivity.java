package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * "Set up the LEDs": finds the lights, and asks for every corner of the TV which LED sits there. One LED shines, the
 * arrows move it along the strip, OK is the answer. At the end every edge of the TV gets its own colour, on the wall
 * and on the screen, so that anybody sees whether it is right.
 */
public final class StripActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    private static final long SEARCH_AGAIN_MS = 5_000L;
    /** So many LEDs a controller can have. */
    private static final int MOST = 1_000;
    private static final long REST_MS = 700L;
    private static final int CHOOSE = -3, SEARCH = -2, COUNT = -1, CHECK = 4;
    /** The strip runs the other way: Right is one LED back. */
    private static final String TURNED_KEY = "lights_turned";
    private static final int[] SAYS = {R.string.strip_top_left, R.string.strip_top_right, R.string.strip_bottom_right,
            R.string.strip_bottom_left, R.string.strip_check};
    /** Top, right, bottom, left. */
    private static final int[] SIDES = {0xFF2020, 0x20FF20, 0x2040FF, 0xFFC000};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable search = this::search, resize = this::resize;
    private final int[] corners = new int[4];
    private Lights lights;
    private SharedPreferences settings;
    private List<Strip.Box> boxes = Collections.emptyList();
    private int step = SEARCH, count, wanted, at, chosen;
    /** lit: the LEDs show the set-up. busy: the app talks to the controller, and no button counts. */
    private boolean visible, lit, busy;
    /** The address of the lights that somebody has typed, or null, and the box that asks for it while it is open. */
    private String typed;
    private AlertDialog box;
    private TextView found, says, about;
    private Tv tv;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_strip);
        lights = Lights.of(this);
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        found = findViewById(R.id.stripFound);
        says = findViewById(R.id.stripSays);
        about = findViewById(R.id.stripAbout);
        tv = findViewById(R.id.stripTv);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        lit = busy = false;
        step = SEARCH;
        about.setText("");
        search();
    }

    @Override
    protected void onStop() {
        visible = false;
        handler.removeCallbacksAndMessages(null);
        if (lit) lights.setUp(null);
        super.onStop();
    }

    private void search() {
        says.setText(R.string.lightspage_searching);
        tv.show(SEARCH);
        String asked = typed;
        lights.find(asked, all -> {
            // The box searches anew when it closes, and then only the answer to that counts.
            if (!visible || box != null || step != SEARCH || busy || !Objects.equals(asked, typed)) return;
            handler.removeCallbacks(search);
            all.removeIf(one -> one.count < 4);
            boxes = all;
            chosen = 0;
            if (all.isEmpty()) {
                says.setText(R.string.lightspage_none);
                about.setText(typed == null ? getString(R.string.strip_type) : getString(R.string.strip_typed, typed));
                handler.postDelayed(search, SEARCH_AGAIN_MS);
            } else if (all.size() == 1 && (asked != null || lights.fits(all.get(0)))) {
                use();
            } else {
                step = CHOOSE;
                choose();
            }
        });
    }

    /** The search does not reach the lights in every network: here somebody types their address. */
    private void ask() {
        handler.removeCallbacks(search);   // the answer from the address would have to wait for it
        EditText address = new EditText(this);
        address.setSingleLine();
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint(R.string.strip_hint);
        address.setText(typed);
        box = new AlertDialog.Builder(this)
                .setTitle(R.string.strip_ask)
                .setMessage(R.string.strip_ask_about)
                .setView(address)
                .setPositiveButton(android.R.string.ok, (dialog, button) -> typed = Strip.host(address.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener(dialog -> {
                    box = null;
                    if (!visible || step != SEARCH) return;
                    about.setText("");
                    search();
                })
                .show();
        address.setOnEditorActionListener((v, action, event) -> {   // a real key comes twice: down and up
            if (event == null || event.getAction() == KeyEvent.ACTION_DOWN) box.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
    }

    /** Several controllers: the chosen one shines. After the last one comes "all of them". A single one comes here when the
     *  one behind the TV does not answer: it would lose its corners. */
    private void choose() {
        boolean other = boxes.size() == 1, all = chosen == boxes.size();
        found.setText(other ? getString(R.string.strip_other) : getString(R.string.strip_several, boxes.size()));
        says.setText(all ? getString(R.string.strip_all) : name(boxes.get(chosen)));
        about.setText(other ? R.string.strip_other_about : all ? R.string.strip_all_about : R.string.strip_choose_about);
        lit = true;
        lights.showStrips(all ? boxes : boxes.subList(chosen, chosen + 1));
    }

    private String name(Strip.Box box) {
        return getString(R.string.lights_found, box.name, box.count);
    }

    /** The chosen one is the strip behind the TV. With all of them, the longest is. */
    private void use() {
        List<Strip.Box> used = new ArrayList<>(boxes);
        if (chosen < boxes.size()) used = Collections.singletonList(boxes.get(chosen));
        else used.sort((a, b) -> b.count - a.count);
        busy = true;
        String name = name(used.get(0));
        lights.choose(used, () -> {
            busy = false;
            if (!visible) return;
            found.setText(name);
            count = wanted = lights.count();
            if (!lights.on()) lights.setOn(true);
            go(COUNT);
        });
    }

    private void go(int next) {
        step = next;
        if (step == COUNT) at = 0;
        says.setText(step == COUNT ? getString(R.string.strip_count, wanted) : getString(SAYS[step]));
        about.setText(step == COUNT ? R.string.strip_count_about : step == CHECK ? R.string.strip_check_about : R.string.strip_about);
        tv.show(step);
        light();
    }

    /** The controller learns the new number, and keeps it in its memory: more when the remote rests, as it cannot light
     *  them before, and fewer with OK. */
    private void resize() {
        busy = true;
        lights.count(wanted, now -> {
            busy = false;
            if (!visible) return;
            boolean less = wanted < count;
            if (less && now != wanted) {   // the controller did not take it
                about.setText(R.string.lightspage_none);
                return;
            }
            count = wanted = now;
            go(less ? 0 : COUNT);   // with fewer LEDs OK was the question
        });
    }

    private void light() {
        lit = true;
        if (step == CHECK) {
            int[] around = new int[Strip.AROUND];
            for (int i = 0; i < around.length; i++) {
                around[i] = SIDES[i < Strip.WIDE ? 0 : i < Strip.WIDE + Strip.HIGH ? 1 : i < 2 * Strip.WIDE + Strip.HIGH ? 2 : 3];
            }
            lights.setUp(Strip.leds(Strip.places(count, corners), around, 60));
            return;
        }
        int[] leds = new int[count];
        if (step == COUNT) {
            int last = Math.min(wanted, count) - 1;
            Arrays.fill(leds, 0, last, 0x000018);
            leds[0] = 0x00FF00;
            leds[last] = 0xFF0000;
            lights.setUp(leds);
            return;
        }
        leds[0] = 0x002000;   // the start and the end of the strip
        leds[count - 1] = 0x300000;
        leds[(at + 1) % count] = leds[(at + count - 1) % count] = 0x000030;
        leds[at] = 0xC0C0C0;
        lights.setUp(leds);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean ok = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        int by = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        if (step >= 0 && step < CHECK && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                settings.edit().putBoolean(TURNED_KEY, !settings.getBoolean(TURNED_KEY, false)).apply();
                about.setText(R.string.strip_turned);
            }
            return true;
        }
        if (!ok && (step == SEARCH || by == 0)) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN || busy) return true;
        if (step == SEARCH) {
            if (event.getRepeatCount() == 0 && box == null) ask();
        } else if (step == CHOOSE) {
            if (event.getRepeatCount() > 0) return true;
            if (ok) {
                use();
            } else if (boxes.size() > 1) {
                chosen = Math.floorMod(chosen + by, boxes.size() + 1);
                choose();
            }
        } else if (step == COUNT) {
            if (by != 0) {
                wanted = Math.max(4, Math.min(MOST, wanted + by * (event.getRepeatCount() > 20 ? 5 : 1)));
                says.setText(getString(R.string.strip_count, wanted));
                light();
                handler.removeCallbacks(resize);
                if (wanted > count) handler.postDelayed(resize, REST_MS);
            } else if (event.getRepeatCount() == 0 && wanted == count) {
                go(0);
            } else if (event.getRepeatCount() == 0 && wanted < count) {
                resize();
            }
        } else if (by != 0 && step < CHECK) {
            if (settings.getBoolean(TURNED_KEY, false)) by = -by;
            at = Math.floorMod(at + by * (event.getRepeatCount() > 8 ? 4 : 1), count);
            light();
        } else if (ok && event.getRepeatCount() == 0) {
            if (step == CHECK) {
                lights.place(corners);
                finish();
                return true;
            }
            corners[step] = at;
            if (step == 3 && Strip.places(count, corners) == null) {
                go(0);
                about.setText(R.string.strip_again);
            } else {
                go(step + 1);
            }
        }
        return true;
    }

    @Override
    public void onBackPressed() {
        if (step < 0) super.onBackPressed();
        else go(step == CHECK ? 0 : step - 1);
    }

    /** A drawn TV with the corner that is asked for, or at the end the colours of its edges. */
    public static final class Tv extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int step = SEARCH;

        public Tv(Context ctx, AttributeSet attrs) {
            super(ctx, attrs);
        }

        void show(int step) {
            this.step = step;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float dp = getResources().getDisplayMetrics().density, in = 24 * dp, w = getWidth() - in, h = getHeight() - in;
            paint.setStrokeCap(Paint.Cap.ROUND);
            float[] x = {in, w, w, in}, y = {in, in, h, h};
            for (int i = 0; i < 4; i++) {
                paint.setStrokeWidth((step == CHECK ? 10 : 3) * dp);
                paint.setColor(step == CHECK ? 0xFF000000 | SIDES[i] : 0x80FFFFFF);
                canvas.drawLine(x[i], y[i], x[(i + 1) % 4], y[(i + 1) % 4], paint);
            }
            if (step < 0 || step > 3) return;
            paint.setColor(0x40FFFFFF);
            canvas.drawCircle(x[step], y[step], 22 * dp, paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(x[step], y[step], 11 * dp, paint);
        }
    }
}
