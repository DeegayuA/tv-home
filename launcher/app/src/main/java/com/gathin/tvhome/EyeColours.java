package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * The colours of what no app may look at: HDMI, a console, and the films of other apps. A camera looks at the screen (EyeFeed),
 * and what it has learnt about that (Eye, on the page EyeActivity) makes the picture on the screen out of its pictures. Each of
 * them is looked at and forgotten at once. The camera is only open while the lights show such a picture.
 *
 * All methods are for the main thread. The camera has one of its own.
 */
final class EyeColours {
    private static final String ON_KEY = "eye_on", ADDRESS_KEY = "eye_address", FILE = "eye";
    /** Without its mark the camera cannot tell colours. Somebody who walks past takes it away for a moment: the last colours
     *  stay. After this time the lights do without the camera until it finds the mark again. */
    private static final long LOST_MS = 8_000L, CHECK_MS = 2_000L;

    /** What was learnt, once it was read from the file. */
    private static Eye known;

    private final Context ctx;
    private final Consumer<int[]> lights;
    private final Runnable changed, check = this::check;
    private final Handler main;
    private final WindowManager windows;
    private EyeFeed feed;
    private Mark mark;
    private boolean sees;
    /** When the camera gave its last picture and when it saw its mark last (uptime; 0: not yet), and the newest colours that the
     *  lights do not have yet. */
    private volatile long came, saw;
    /** Not every picture of the camera counts when somebody has chosen fewer (Lights.LOOKS_KEY). */
    private volatile long every, next;
    private final AtomicReference<int[]> newest = new AtomicReference<>();

    /** @param ctx only the helper for the buttons may lay the mark over other apps
     *  @param lights  gets the colours of LightColors.screen(), and null when the camera does not see them any more
     *  @param changed runs when sees() has changed by itself */
    EyeColours(AccessibilityService ctx, Consumer<int[]> lights, Runnable changed) {
        this.ctx = ctx;
        this.lights = lights;
        this.changed = changed;
        main = new Handler(ctx.getMainLooper());
        windows = ctx.getSystemService(WindowManager.class);
    }

    /** The camera delivers the colours of the screen: nobody else has to look for them. */
    boolean sees() {
        return sees;
    }

    /** @param wanted the lights show the picture of what is on the TV now, and this app does not know it itself */
    void show(boolean wanted) {
        Eye eye = wanted && on(ctx) ? known(ctx) : null;
        if ((eye != null) == (feed != null)) return;
        if (eye == null) {
            stop();
            return;
        }
        newest.set(null);
        came = 0;
        every = Lights.of(ctx).lookEvery(0);
        feed = new EyeFeed(ctx, address(ctx), (picture, time) -> look(eye, picture, time));
        Lights.of(ctx).camera(true);
        main.postDelayed(check, CHECK_MS);
    }

    /** Lays the mark over the app in front, or takes it away: it is there only while pictures come. */
    private void mark(boolean wanted) {
        if (wanted == (mark != null)) return;
        if (!wanted) {
            windows.removeView(mark);
            mark = null;
            return;
        }
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        Rect at = mark(known, size.x, size.y);
        WindowManager.LayoutParams place = new WindowManager.LayoutParams(at.width(), at.height(), at.left, at.top,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE);
        place.gravity = Gravity.TOP | Gravity.LEFT;
        place.setTitle("TV Home camera mark");
        Mark now = new Mark(ctx);
        try {
            windows.addView(now, place);
            mark = now;
        } catch (RuntimeException refused) {   // the helper is just being switched off
            Log.w("EyeColours", "no mark on the screen, so no colours from the camera: " + refused);
        }
    }

    private void stop() {
        main.removeCallbacks(check);
        feed.close();
        feed = null;
        mark(false);
        if (sees) lights.accept(null);
        sees = false;
        Lights.of(ctx).camera(false);
    }

    /** On the camera's thread. */
    private void look(Eye eye, Eye.Picture picture, long time) {
        boolean first = came == 0;
        came = time;
        if (first) main.post(check);   // for the mark
        if (time < next) return;
        next = time + every;
        int[] pixels = eye.look(picture);
        if (pixels == null) return;
        saw = time;
        if (newest.getAndSet(LightColors.screen(pixels)) == null) main.post(this::tell);
    }

    private int[] told;

    private void tell() {
        int[] colours = newest.getAndSet(null);
        if (feed == null || colours == null) return;
        boolean news = !sees;
        sees = true;
        // A camera sees a little noise in every picture: that is no change.
        if (news || told == null || TubeColours.differ(told, colours)) {
            told = colours;
            lights.accept(colours);
        }
        if (news) changed.run();
    }

    private void check() {
        main.removeCallbacks(check);
        if (feed == null) return;
        main.postDelayed(check, CHECK_MS);
        long now = SystemClock.uptimeMillis();
        mark(came != 0 && now - came < LOST_MS);
        if (!sees || now - saw < LOST_MS) return;
        sees = false;
        lights.accept(null);
        changed.run();
    }

    // ---- what was learnt, and the choices ---------------------------------------------------------

    /** It has learnt the screen, and somebody wants it. */
    static boolean on(Context ctx) {
        return choices(ctx).getBoolean(ON_KEY, false);
    }

    static void on(Context ctx, boolean on) {
        choices(ctx).edit().putBoolean(ON_KEY, on).apply();
    }

    /** Of a camera in the network; "" for the one in the TV's USB socket. */
    static String address(Context ctx) {
        return choices(ctx).getString(ADDRESS_KEY, "");
    }

    static void address(Context ctx, String address) {
        choices(ctx).edit().putString(ADDRESS_KEY, address).apply();
    }

    /** null: nothing was learnt yet. */
    static Eye known(Context ctx) {
        if (known != null) return known;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(new File(ctx.getFilesDir(), FILE))))) {
            known = Eye.load(in);
        } catch (IOException none) {
        }
        return known;
    }

    /** From now on the lights follow the camera, also where they had only the sound until now. */
    static void learnt(Context ctx, Eye eye) {
        known = eye;
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(new File(ctx.getFilesDir(), FILE))))) {
            eye.save(out);
        } catch (IOException full) {   // then it is gone after the next start, and the page says so
            Log.w("EyeColours", "what the camera has learnt cannot be kept: " + full);
        }
        SharedPreferences.Editor edit = choices(ctx).edit().putBoolean(ON_KEY, true);
        if (!on(ctx)) for (String source : new String[]{Lights.TV, Lights.GAMES, Lights.FILMS}) {
            if ("sound".equals(choices(ctx).getString(source, null))) edit.remove(source);   // with a camera it is a choice
        }
        edit.apply();
    }

    private static SharedPreferences choices(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }

    // ---- the mark ---------------------------------------------------------------------------------

    /** Where the mark lies on a screen of this size: the black ground in its place (Eye.GROUND). */
    static Rect mark(Eye eye, int wide, int high) {
        int x = eye.mark % Eye.WIDE, y = eye.mark / Eye.WIDE;
        float w = (float) wide / Eye.WIDE, h = (float) high / Eye.HIGH;
        return new Rect(Math.round((x + Eye.GROUND[0]) * w), Math.round((y + Eye.GROUND[1]) * h),
                Math.round((x + Eye.GROUND[0] + Eye.GROUND[2]) * w), Math.round((y + Eye.GROUND[1] + Eye.GROUND[3]) * h));
    }

    /** The small grey mark by which the camera knows how bright its picture is. It fills the ground from mark(). */
    static final class Mark extends View {
        private final Paint paint = new Paint();

        Mark(Context ctx) {
            super(ctx);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(0xFF000000);
            float w = getWidth() / Eye.GROUND[2], h = getHeight() / Eye.GROUND[3];   // of the whole place
            for (int s = 0; s < Eye.SQUARES.length; s++) {
                float[] square = Eye.SQUARES[s];
                float left = (square[0] - Eye.GROUND[0]) * w, top = (square[1] - Eye.GROUND[1]) * h;
                paint.setColor(0xFF000000 | Eye.GREYS[s]);
                canvas.drawRect(Math.round(left), Math.round(top), Math.round(left + square[2] * w), Math.round(top + square[3] * h), paint);
            }
        }
    }
}
