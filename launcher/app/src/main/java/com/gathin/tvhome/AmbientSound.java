package com.gathin.tvhome;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The sounds of the screen saver Lofi: rain, sea, night or fire, or a quiet piece of music with one of them under it.
 * The files (res/raw, made by tools/sounds/make_sounds.py) fade in and out by themselves, so a sound without an end
 * only needs a second player that starts OVERLAP_MS before the first one is through.
 * For the main thread. Opening and closing a player takes long, so that happens beside it.
 */
final class AmbientSound {
    /** How loud a player is. Below 1, so that nobody has to turn the TV down for it. */
    private static final float LEVEL = 0.6f, UNDER_MUSIC = 0.12f;
    private static final int OVERLAP_MS = 4_000;   // OVERLAP in make_sounds.py
    private static final int CHANGE_MS = 2_000, STOP_MS = 350, STEP_MS = 40;
    /** One thread, so that a player is never closed while it is still being opened. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();

    private final Context app;
    private final AudioManager audio;
    private final AudioAttributes kind;
    private final AudioFocusRequest focus;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable step = this::fadeStep;
    /** What can be heard, by file, together with what is still fading out. */
    private final Map<Integer, Loop> loops = new HashMap<>();
    private boolean hasFocus;
    /** Something else wants to be heard. Silence until the sound is switched off and on again, or until the next time. */
    private boolean silenced;
    private long fadeStart;
    private int fadeMs;

    AmbientSound(Context context) {
        app = context.getApplicationContext();
        audio = app.getSystemService(AudioManager.class);
        kind = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(kind)
                .setOnAudioFocusChangeListener(change -> {
                    if (change > 0) return;
                    silenced = true;
                    leaveFocus();
                    fadeTo(Collections.emptyMap(), STOP_MS);
                }, handler).build();
    }

    /**
     * Fades over to the sound of a scene. What is wanted already just goes on.
     * @param scene "rain", "sea", "lanterns" or "fire"
     * @param sound "off", "nature" (the sound of the scene) or "music" (with the sound of the scene very soft under it)
     */
    void play(String scene, String sound) {
        Map<Integer, Float> wanted = levels(scene, sound);
        if (wanted.isEmpty()) silenced = false;
        else if (!mayPlay()) return;
        fadeTo(wanted, CHANGE_MS);
    }

    /** Fades out quickly and gives everything back. */
    void stop() {
        silenced = false;
        fadeTo(Collections.emptyMap(), STOP_MS);
    }

    /** The files that belong to a choice, and how loud each of them is. */
    static Map<Integer, Float> levels(String scene, String sound) {
        Map<Integer, Float> levels = new HashMap<>();
        boolean music = "music".equals(sound);
        if (!music && !"nature".equals(sound)) return levels;
        if (music) levels.put(R.raw.saver_music, LEVEL);
        levels.put("sea".equals(scene) ? R.raw.saver_sea : "lanterns".equals(scene) ? R.raw.saver_night
                : "fire".equals(scene) ? R.raw.saver_fire : R.raw.saver_rain, music ? UNDER_MUSIC : LEVEL);
        return levels;
    }

    /** What plays already is not disturbed, so this only asks for the loudspeakers when they are free. */
    private boolean mayPlay() {
        if (!hasFocus && !silenced) {
            hasFocus = !audio.isMusicActive() && audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            silenced = !hasFocus;
        }
        return hasFocus;
    }

    private void leaveFocus() {
        if (hasFocus) audio.abandonAudioFocusRequest(focus);
        hasFocus = false;
    }

    private void fadeTo(Map<Integer, Float> wanted, int ms) {
        // A new sound starts at its full level: its file begins softly by itself.
        wanted.forEach((file, level) -> loops.computeIfAbsent(file, id -> new Loop(id, level)));
        loops.forEach((file, loop) -> {
            loop.from = loop.level;
            loop.to = wanted.getOrDefault(file, 0f);
        });
        fadeStart = SystemClock.uptimeMillis();
        fadeMs = ms;
        handler.removeCallbacks(step);
        fadeStep();
    }

    private void fadeStep() {
        if (loops.isEmpty()) return;
        float part = Math.min(1f, (SystemClock.uptimeMillis() - fadeStart) / (float) fadeMs);
        for (Loop loop : loops.values()) loop.setLevel(loop.from + (loop.to - loop.from) * part);
        if (part < 1f) {
            handler.postDelayed(step, STEP_MS);
            return;
        }
        loops.values().removeIf(loop -> {
            if (loop.to == 0f) loop.close();
            return loop.to == 0f;
        });
    }

    /** One sound without an end: two players of the same file take turns. */
    private final class Loop implements Runnable {
        private final MediaPlayer[] players = new MediaPlayer[2];
        private int turn, length;
        private boolean playing, closed;
        private float level, from, to;

        Loop(int file, float level) {
            this.level = level;
            WORKER.execute(() -> open(file));
        }

        private void open(int file) {
            try {
                for (int i = 0; i < players.length; i++) {
                    players[i] = new MediaPlayer();
                    players[i].setAudioAttributes(kind);
                    // Opened once for each: on a shared handle the two would move each other's place in the file.
                    try (AssetFileDescriptor sound = app.getResources().openRawResourceFd(file)) {
                        players[i].setDataSource(sound);
                    }
                    players[i].prepare();
                }
                length = players[0].getDuration();
                handler.post(this);
            } catch (IOException | RuntimeException e) {
                Log.w("TvHome.Sound", "This sound stays silent: " + e);
            }
        }

        /** The next player starts, and in time before its end the other one. */
        @Override
        public void run() {
            if (closed) return;
            playing = true;
            setLevel(level);
            try {
                players[turn].start();
            } catch (IllegalStateException e) {
                return;   // Android's player service has crashed: silence until the next time
            }
            turn = 1 - turn;
            handler.postDelayed(this, Math.max(OVERLAP_MS, length - OVERLAP_MS));
        }

        void setLevel(float value) {
            level = value;
            if (playing) for (MediaPlayer player : players) player.setVolume(value, value);
        }

        void close() {
            closed = true;
            handler.removeCallbacks(this);
            WORKER.execute(() -> {
                for (MediaPlayer player : players) if (player != null) player.release();
                // Not before: our own last sound would count as something else that plays.
                handler.post(() -> {
                    if (loops.isEmpty()) leaveFocus();
                });
            });
        }
    }
}
