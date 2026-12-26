package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * One of the effects that the controller has built in, with all its settings, for one of the choices on the page Lights or
 * for a single app. The strip shows every change at once, and the drawn TV shows what the strip shows: the controller
 * tells the colours of its LEDs.
 */
public class EffectsActivity extends Activity {
    private static final String KEY = "key", TITLE = "title", APP = "app";
    private static final long REST_MS = 180L;
    /** An app of its own: as the others (null), or one of these. */
    private static final LightsActivity.Look[] LOOKS = {null, LightsActivity.Look.EFFECT, LightsActivity.Look.SOUND,
            LightsActivity.Look.CALM, LightsActivity.Look.WHITE, LightsActivity.Look.OFF};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tell = this::tell;
    private Lights lights;
    private SharedPreferences settings;
    private String key;
    private boolean app;
    private ViewGroup rows;
    private TextView hint;
    private Wall wall;
    /** null until the controller has answered. */
    private String[] names, about, palettes;
    private List<Integer> all;
    private int[] now;

    /** @param key the choice this effect belongs to: one of Lights, or Lights.APP and the package. */
    static Intent intent(Context ctx, String key, CharSequence title) {
        return new Intent(ctx, EffectsActivity.class).putExtra(KEY, key).putExtra(TITLE, title.toString())
                .putExtra(APP, key.startsWith(Lights.APP));
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_effects);
        lights = Lights.of(this);
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        key = getIntent().getStringExtra(KEY);
        app = getIntent().getBooleanExtra(APP, false);
        now = Effects.values(settings.getString(key + Lights.EFFECT_KEY, null));
        this.<TextView>findViewById(R.id.effectsTitle).setText(getIntent().getStringExtra(TITLE));
        rows = findViewById(R.id.effectsRows);
        hint = findViewById(R.id.effectsHint);
        wall = findViewById(R.id.effectsWall);
        build(0);
        lights.effects(answer -> {
            if (isDestroyed()) return;
            try {
                if (answer == null) throw new JSONException("no answer");
                names = list(answer[0]);
                about = list(answer[1]);
                palettes = list(answer[2]);
                all = Effects.all(names, about);
                hint.setText(R.string.effects_hint);
                build(0);
            } catch (JSONException e) {
                hint.setText(R.string.lightspage_none);
            }
        });
    }

    private static String[] list(String json) throws JSONException {
        JSONArray from = new JSONArray(json);
        String[] out = new String[from.length()];
        for (int i = 0; i < out.length; i++) out[i] = from.getString(i);
        return out;
    }

    @Override
    protected void onResume() {
        super.onResume();
        tell();
        wall.start(lights.address(), lights.around());
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tell);
        wall.stop();
        lights.preview(null, null);
        lights.home(null);
        super.onPause();
    }

    private LightsActivity.Look look() {
        if (!app) return LightsActivity.Look.EFFECT;
        String chosen = settings.getString(key, null);
        for (LightsActivity.Look one : LOOKS) if (one != null && one.key.equals(chosen)) return one;
        return null;
    }

    private void tell() {
        LightsActivity.Look look = look();
        lights.preview(look == null ? null : look.key, null);
        lights.app(look == null ? Lights.FILMS : key, getPackageName());
    }

    private void save() {
        settings.edit().putString(key + Lights.EFFECT_KEY, Effects.text(now)).apply();
        if (names != null && now[Effects.ID] < names.length) {
            settings.edit().putString(key + Lights.EFFECT_NAME_KEY, names[now[Effects.ID]]).apply();
        }
        handler.removeCallbacks(tell);
        handler.postDelayed(tell, REST_MS);
    }

    // ---- the rows ---------------------------------------------------------------------------------

    /** All rows that the chosen effect has. @param focus the row that gets the focus */
    private void build(int focus) {
        rows.removeAllViews();
        LightsActivity.Look look = look();
        if (app) {
            int at = java.util.Arrays.asList(LOOKS).indexOf(look);
            row(getString(R.string.effects_look), look == null ? getString(R.string.effects_same) : getString(look.title), by -> {
                LightsActivity.Look next = LOOKS[Math.floorMod(at + by, LOOKS.length)];
                if (next == null) settings.edit().remove(key).apply();
                else settings.edit().putString(key, next.key).apply();
                save();
                build(0);
            }, null);
        }
        if (names != null && look == LightsActivity.Look.EFFECT) effect();
        View to = rows.getChildAt(Math.min(focus, rows.getChildCount() - 1));
        if (to != null) to.requestFocus();
    }

    private void effect() {
        int id = now[Effects.ID], first = rows.getChildCount();
        String says = id < about.length ? about[id] : "";
        int at = Math.max(0, all.indexOf(id));
        row(getString(R.string.effects_effect), name(all.get(at)), by -> {
            use(all.get(Math.floorMod(at + by, all.size())));
            build(first);
        }, () -> {
            String[] list = new String[all.size()];
            for (int i = 0; i < list.length; i++) list[i] = name(all.get(i));
            choose(R.string.effects_effect, list, at, i -> use(all.get(i)), first);
        });
        String[] controls = Effects.controls(says);
        int[] usual = {0, R.string.effects_speed, R.string.effects_strength, R.string.effects_more, R.string.effects_more,
                R.string.effects_more, R.string.effects_switch, R.string.effects_switch, R.string.effects_switch};
        for (int i = 1; i < controls.length; i++) {
            if (controls[i] == null) continue;
            int place = i, most = Effects.most(i), step = most == 1 ? 1 : Math.max(1, most / 20);
            String title = controls[i].isEmpty() ? getString(usual[i]) : controls[i];
            value(title, () -> most == 1 ? getString(now[place] == 1 ? R.string.effects_on : R.string.off)
                    : getString(R.string.lightspage_percent, Math.round(now[place] * 100f / most)), by -> now[place] = most == 1
                    ? 1 - now[place] : Math.max(0, Math.min(most, now[place] + by * step)));
        }
        if (Effects.palette(says)) {
            int place = rows.getChildCount();
            row(getString(R.string.effects_palette), palettes[Math.min(now[Effects.PALETTE], palettes.length - 1)], by -> {
                now[Effects.PALETTE] = Math.floorMod(now[Effects.PALETTE] + by, palettes.length);
                save();
                build(place);
            }, () -> choose(R.string.effects_palette, palettes, now[Effects.PALETTE], i -> now[Effects.PALETTE] = i, place));
        }
        value(getString(R.string.effects_colours), () -> getString(LightsActivity.GAMES[now[Effects.COLOURS]]),
                by -> now[Effects.COLOURS] = Math.floorMod(now[Effects.COLOURS] + by, LightsActivity.GAMES.length));
        value(getString(R.string.effects_mirror), () -> getString(now[Effects.MIRROR] == 1 ? R.string.effects_on : R.string.off),
                by -> now[Effects.MIRROR] = 1 - now[Effects.MIRROR]);
        row(getString(R.string.effects_usual), "", by -> { }, () -> {
            use(now[Effects.ID]);
            build(first);
        });
    }

    private String name(int id) {
        return names[id] + (id < about.length && Effects.hears(about[id]) ? "  \u266a" : "");
    }

    private void use(int id) {
        now = Effects.usual(id, id < about.length ? about[id] : "", now[Effects.COLOURS]);
        save();
    }

    /** A row whose other rows stay as they are when it changes. */
    private void value(String title, java.util.function.Supplier<String> says, IntConsumer change) {
        View[] mine = new View[1];
        mine[0] = row(title, says.get(), by -> {
            change.accept(by);
            save();
            ViewGroup view = (ViewGroup) mine[0];
            ((TextView) view.getChildAt(1)).setText(says.get());
        }, null);
    }

    /** @param change gets -1 or 1 for the arrows, @param open runs for OK; null: OK is the right arrow */
    private View row(String title, String value, IntConsumer change, Runnable open) {
        ViewGroup view = (ViewGroup) getLayoutInflater().inflate(R.layout.row_effect, rows, false);
        ((TextView) view.getChildAt(0)).setText(title);
        ((TextView) view.getChildAt(1)).setText(value);
        view.setOnClickListener(v -> {
            if (open != null) open.run();
            else change.accept(1);
        });
        view.setOnKeyListener((v, code, event) -> {
            if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) change.accept(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            return true;
        });
        rows.addView(view);
        return view;
    }

    /** A list to choose from. The strip shows the one that is marked; Back brings the one before again. */
    private void choose(int title, String[] list, int at, IntConsumer use, int row) {
        int[] before = now.clone();
        boolean[] taken = new boolean[1];
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(list, at, (d, i) -> {
                    taken[0] = true;
                    use.accept(i);
                    d.dismiss();
                }).create();
        dialog.setOnDismissListener(d -> {
            if (!taken[0]) now = before;
            if (isFinishing()) return;
            save();
            build(row);
        });
        dialog.show();
        dialog.getListView().setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int i, long id) {
                use.accept(i);
                save();
            }

            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
    }

    // ---- the preview ------------------------------------------------------------------------------

    /** A TV and the LEDs around it, with the colours that the controller says they have now: its "live view", about
     *  twenty times a second. */
    public static final class Wall extends View {
        private static final int TIMEOUT_MS = 4_000, MOST = 4 * 1024;
        private static final byte[] ASK = "{\"lv\":true}".getBytes(StandardCharsets.UTF_8);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private volatile Socket line;
        private volatile boolean wanted;
        private byte[] leds = {};
        private float[] places;
        private float peak = 1;

        public Wall(Context ctx, AttributeSet attrs) {
            super(ctx, attrs);
        }

        void start(String address, float[] places) {
            this.places = places;
            if (address == null || wanted) return;
            wanted = true;
            new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                try (Socket mine = new Socket()) {
                    line = mine;
                    listen(mine, address);
                } catch (IOException gone) {   // the TV is drawn without lights
                }
            }, "live view").start();
        }

        void stop() {
            wanted = false;
            Socket mine = line;
            line = null;
            if (mine != null) new Thread(() -> {
                try {
                    mine.close();
                } catch (IOException closed) {   // it is
                }
            }).start();
        }

        /** The small part of WebSocket that this needs. */
        private void listen(Socket mine, String address) throws IOException {
            mine.connect(new InetSocketAddress(address, 80), TIMEOUT_MS);
            mine.setSoTimeout(TIMEOUT_MS);
            mine.getOutputStream().write(("GET /ws HTTP/1.1\r\nHost: " + address + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(mine.getInputStream()));
            for (int end = 0; end < 4; ) {   // the empty line after the head
                int c = in.readUnsignedByte();
                end = c == (end % 2 == 0 ? '\r' : '\n') ? end + 1 : c == '\r' ? 1 : 0;
            }
            byte[] ask = new byte[6 + ASK.length];   // a mask of zeros: the text stays as it is
            ask[0] = (byte) 0x81;
            ask[1] = (byte) (0x80 | ASK.length);
            System.arraycopy(ASK, 0, ask, 6, ASK.length);
            mine.getOutputStream().write(ask);
            while (wanted) {
                int kind = in.readUnsignedByte() & 15, length = in.readUnsignedByte() & 127;
                if (length == 126) length = in.readUnsignedShort();
                else if (length == 127) throw new IOException("too long");
                byte[] data = new byte[length];
                in.readFully(data);
                if (kind == 8) return;
                if (kind != 2 || length < 5 || length > MOST || data[0] != 'L') continue;
                post(() -> {
                    leds = data;
                    invalidate();
                });
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float dp = getResources().getDisplayMetrics().density, edge = 44 * dp;
            float w = getWidth() - 2 * edge, h = getHeight() - 2 * edge;
            int head = leds.length > 1 && leds[1] == 2 ? 4 : 2, count = (leds.length - head) / 3, most = 1;
            for (int i = head; i < leds.length; i++) most = Math.max(most, leds[i] & 255);
            peak = Math.max(most, peak * 0.98f);   // how bright they are is not the question here, only the colours
            for (int round = 0; round < 2; round++) {
                for (int i = 0; i < count; i++) {
                    int c = 0;
                    for (int k = 0; k < 3; k++) c = c << 8 | Math.min(255, Math.round(255 * (float) Math.pow((leds[head + 3 * i + k] & 255) / peak, 0.6)));
                    float at = places == null ? (float) i * Strip.AROUND / count : places[(int) ((long) i * places.length / count)], x, y;
                    if (at < Strip.WIDE) {
                        x = at / Strip.WIDE;
                        y = 0;
                    } else if (at < Strip.WIDE + Strip.HIGH) {
                        x = 1;
                        y = (at - Strip.WIDE) / Strip.HIGH;
                    } else if (at < 2 * Strip.WIDE + Strip.HIGH) {
                        x = 1 - (at - Strip.WIDE - Strip.HIGH) / Strip.WIDE;
                        y = 1;
                    } else {
                        x = 0;
                        y = 1 - (at - 2 * Strip.WIDE - Strip.HIGH) / Strip.HIGH;
                    }
                    paint.setColor((round == 0 ? 0x18000000 : 0xFF000000) | c);
                    canvas.drawCircle(edge + x * w, edge + y * h, (round == 0 ? 30 : 3) * dp, paint);
                }
            }
            paint.setColor(0xFF08090B);
            canvas.drawRoundRect(edge + 7 * dp, edge + 7 * dp, edge + w - 7 * dp, edge + h - 7 * dp, 6 * dp, 6 * dp, paint);
        }
    }
}
