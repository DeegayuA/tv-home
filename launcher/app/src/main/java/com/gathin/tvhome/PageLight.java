package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.PixelCopy;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The lights behind a page of this app that shows a picture of its own, a film or a website. A website's picture can be
 * looked at, unlike that of another app: a small copy as often as "Colour samples" says, and the lights get its colours.
 *
 * A film's picture is never copied. It comes from the TV's decoder, and on a TV with an Amlogic chip (TCL C645) the first
 * copies of it stopped all drawing of this app: every page stayed black until the app was started again. Such a copy
 * showed nothing but black there, too. The page of the film reads the file instead (FilmColours).
 *
 * All methods are for the main thread and return at once.
 */
final class PageLight {
    private static final int WIDTH = 96, HEIGHT = 54;   // as LightColors
    /** Between two looks, and when the lights do not want the picture. */
    private static final long WATCH_MS = 20L, REST_MS = 1_000L;

    /** A film of this app is in front. Nobody here looks at its picture, but a camera can (Watching). */
    static boolean filmInFront;

    private final Activity page;
    private final boolean film;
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

    /** @param film  the page shows a film: nobody looks at its picture
     *  @param blind runs when the lights want a picture and nobody looks, because it is a film or because this TV does
     *               not give the picture away: from then on nobody looks until start() */
    PageLight(Activity page, boolean film, Runnable blind) {
        this.page = page;
        this.film = film;
        this.blind = blind;
        lights = Lights.of(page);
    }

    /** The page is in front. */
    void start() {
        on = true;
        told = null;
        filmInFront = film;
        lights.page(Lights.OWN);
        look();
    }

    /** Something else comes. */
    void stop() {
        on = false;
        filmInFront = false;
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
        if (film) {
            blind.run();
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
                    int[] colours = LightColors.screen(seen);
                    seen.recycle();
                    main.post(() -> tell(colours, began));
                });
            }
        };
        try {
            PixelCopy.request(page.getWindow(), seen, copied, main);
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
