package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.SurfaceView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The lights behind a page of this app that shows a picture of its own, a film or a website. Its picture can be looked at,
 * unlike that of another app: a small copy as often as "Colour samples" says, and the lights get its colours.
 *
 * All methods are for the main thread and return at once.
 */
final class PageLight {
    private static final int WIDTH = 96, HEIGHT = 54;   // as LightColors
    /** Between two looks, and when the lights do not want the picture. */
    private static final long WATCH_MS = 20L, REST_MS = 1_000L;

    private final Activity page;
    private final SurfaceView film;
    private final Runnable blind;
    private final Lights lights;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        work.run();
    }, "page light"));
    private boolean on;
    private int[] told;

    /** @param film  where the picture is, or null: the whole page
     *  @param blind runs when this TV does not give the picture away: from then on nobody looks until start() */
    PageLight(Activity page, SurfaceView film, Runnable blind) {
        this.page = page;
        this.film = film;
        this.blind = blind;
        lights = Lights.of(page);
    }

    /** The page is in front. */
    void start() {
        on = true;
        told = null;
        lights.page(Lights.OWN);
        look();
    }

    /** Something else comes. */
    void stop() {
        on = false;
        main.removeCallbacks(look);
        lights.page(null);
    }

    /** For good. */
    void close() {
        if (on) stop();
        worker.shutdown();
    }

    private void look() {
        main.removeCallbacks(look);
        if (!on) return;
        if (!lights.wantsPictures(Lights.OWN)) {
            told = null;   // switched on again, they begin with these colours
            main.postDelayed(look, REST_MS);
            return;
        }
        long began = SystemClock.uptimeMillis();
        Bitmap seen = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        PixelCopy.OnPixelCopyFinishedListener copied = result -> {
            if (!on) return;
            if (result == PixelCopy.ERROR_SOURCE_NO_DATA || result == PixelCopy.ERROR_TIMEOUT) {   // no picture yet
                main.postDelayed(look, REST_MS);
            } else if (result != PixelCopy.SUCCESS) {
                blind.run();
            } else {
                worker.execute(() -> {
                    int[] colours = film == null ? LightColors.screen(seen) : LightColors.of(seen);
                    seen.recycle();
                    main.post(() -> tell(colours, began));
                });
            }
        };
        try {
            if (film == null) PixelCopy.request(page.getWindow(), seen, copied, main);
            else PixelCopy.request(film, seen, copied, main);
        } catch (IllegalArgumentException e) {   // the surface is not there yet, or has just gone
            main.postDelayed(look, REST_MS);
        }
    }

    private void tell(int[] colours, long began) {
        if (!on) return;
        if (told == null || TubeColours.differ(colours, told)) {
            told = colours;
            lights.scene(colours);
        }
        main.postDelayed(look, lights.nextLook(WATCH_MS, began));
    }
}
