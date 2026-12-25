package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * "Match the colours": the TV and the LEDs show the same test colour, and the arrows make the red, green and blue of the
 * LEDs weaker or stronger until the wall looks like the screen. No app may change the picture of the TV itself: for that
 * the last test shows bars and greys, to look at while the picture menu of the TV is open.
 */
public final class MatchActivity extends Activity {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }

    /** White comes first: it needs all three parts. -1: the bars. */
    static final int[] TESTS = {0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0xFFC000, 0xE8B090, -1};
    private static final int[] NAMES = {R.string.match_white, R.string.match_red, R.string.match_green, R.string.match_blue,
            R.string.match_yellow, R.string.match_skin, R.string.match_bars};
    private static final int[] BARS = {0xFFFFFF, 0xFFFF00, 0x00FFFF, 0x00FF00, 0xFF00FF, 0xFF0000, 0x0000FF};
    /** The upper part of the bars; below it are the greys. */
    private static final float BARS_HIGH = 0.7f;
    private static final int GREYS = 11;
    /** The rows after the first are the parts of an LED. */
    private static final int[] ROWS = {R.id.matchTest, R.id.matchRed, R.id.matchGreen, R.id.matchBlue, R.id.matchReset};

    private Lights lights;
    private SharedPreferences settings;
    private int test;
    private Picture picture;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_match);
        lights = Lights.of(this);
        settings = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        picture = findViewById(R.id.matchPicture);
        findViewById(R.id.matchTest).setOnClickListener(v -> change(0, 1));
        findViewById(R.id.matchReset).setOnClickListener(v -> save(Strip.EVEN));
        findViewById(R.id.matchTest).requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        show();
    }

    @Override
    protected void onStop() {
        lights.setUp(null);
        super.onStop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        int by = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
        if (by == 0) return super.dispatchKeyEvent(event);
        if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
        for (int row = 0; row < 4; row++) {
            if (findViewById(ROWS[row]).isFocused() && (row > 0 || event.getRepeatCount() == 0)) change(row, by);
        }
        return true;
    }

    private void change(int row, int by) {
        if (row == 0) {
            test = Math.floorMod(test + by, TESTS.length);
            show();
            return;
        }
        int[] even = Strip.even.clone();
        even[row - 1] = Math.max(10, Math.min(100, even[row - 1] + by));
        save(even);
    }

    private void save(int[] even) {
        String text = even[0] + "," + even[1] + "," + even[2];
        settings.edit().putString(Lights.EVEN_KEY, text).apply();
        Strip.even = Strip.even(text);
        show();
    }

    private void show() {
        value(0).setText(NAMES[test]);
        for (int k = 0; k < 3; k++) value(k + 1).setText(getString(R.string.lightspage_percent, Strip.even[k]));
        this.<TextView>findViewById(R.id.matchAbout).setText(TESTS[test] < 0 ? R.string.match_bars_about : R.string.match_about);
        picture.show(TESTS[test]);
        lights.match(around(TESTS[test]));
    }

    private TextView value(int row) {
        return (TextView) ((ViewGroup) findViewById(ROWS[row])).getChildAt(1);
    }

    /** What the picture shows at this place (0 to 1, from the top left). */
    static int colour(int test, float x, float y) {
        if (test >= 0) return test;
        if (y < BARS_HIGH) return BARS[Math.min(BARS.length - 1, (int) (x * BARS.length))];
        return 0x010101 * (255 * Math.min(GREYS - 1, (int) (x * GREYS)) / (GREYS - 1));
    }

    /** The colours along the edges of that picture, as Strip.leds wants them. */
    static int[] around(int test) {
        int[] out = new int[Strip.AROUND];
        for (int i = 0; i < Strip.WIDE; i++) {
            float x = (i + 0.5f) / Strip.WIDE;
            out[i] = colour(test, x, 0);
            out[2 * Strip.WIDE + Strip.HIGH - 1 - i] = colour(test, x, 1);
        }
        for (int i = 0; i < Strip.HIGH; i++) {
            float y = (i + 0.5f) / Strip.HIGH;
            out[Strip.WIDE + i] = colour(test, 1, y);
            out[Strip.AROUND - 1 - i] = colour(test, 0, y);
        }
        return out;
    }

    /** The test colour, or the bars, on the whole screen. */
    public static final class Picture extends View {
        private final Paint paint = new Paint();
        private int test = TESTS[0];

        public Picture(Context ctx, AttributeSet attrs) {
            super(ctx, attrs);
        }

        void show(int test) {
            this.test = test;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (test >= 0) {
                canvas.drawColor(0xFF000000 | test);
                return;
            }
            float w = getWidth(), h = getHeight();
            row(canvas, BARS.length, 0, BARS_HIGH, w, h);
            row(canvas, GREYS, BARS_HIGH, 1, w, h);
        }

        private void row(Canvas canvas, int count, float top, float bottom, float w, float h) {
            for (int i = 0; i < count; i++) {
                paint.setColor(0xFF000000 | colour(test, (i + 0.5f) / count, top));
                canvas.drawRect(i * w / count, top * h, (i + 1) * w / count, bottom * h, paint);
            }
        }
    }
}
