package com.gathin.tvhome;

import android.media.audiofx.Visualizer;
import android.util.Log;

/**
 * Lights that keep the colours of the picture and move with the music. It listens to the sound that the TV itself plays
 * (Android's Visualizer: only how loud the low and the high tones are, nothing is recorded), so not to HDMI. Every beat
 * starts in the middle of the strip and runs to both of its ends; the high tones make sparks.
 */
final class Beat {
    /** How long a beat runs, in steps of STEP_MS. */
    private static final int PAST = 24;
    private static final long STEP_MS = 25L;
    private static final float QUIET = 3f;

    private Visualizer ear;
    private byte[] tones;
    /** How strong the low tones were, the newest first, 0 to 1. */
    private final float[] past = new float[PAST];
    private float high;
    private final Range lows = new Range(), highs = new Range();
    private long at;

    /** It may hear nothing at all, on a TV that does not allow it. */
    Beat() {
        try {
            ear = new Visualizer(0);
            ear.setCaptureSize(Math.min(1024, Visualizer.getCaptureSizeRange()[1]));
            tones = new byte[ear.getCaptureSize()];
            ear.setEnabled(true);
        } catch (RuntimeException | UnsatisfiedLinkError no) {
            Log.i("Beat", "this TV does not let the lights hear its sound: " + no);
            close();
        }
    }

    boolean hears() {
        return ear != null;
    }

    void close() {
        if (ear != null) ear.release();
        ear = null;
    }

    int[] show(int[] leds, long now) {
        try {
            if (ear.getFft(tones) == Visualizer.SUCCESS) {
                float low = lows.part(loud(tones, 1, 5));
                high = Math.max(high * 0.8f, highs.part(loud(tones, 40, 200)));
                if (now - at > PAST * STEP_MS) at = now - STEP_MS;
                for (; now - at >= STEP_MS; at += STEP_MS) System.arraycopy(past, 0, past, 1, PAST - 1);
                past[0] = Math.max(low, past[1] * 0.8f);
            }
        } catch (IllegalStateException gone) {
            close();
        }
        return lit(leds, past, Math.max(0, Math.min(1, (now - at) / (float) STEP_MS)), high, now);
    }

    // ---- plain functions (BeatTest) ---------------------------------------------------------------

    /** Where a loudness lies between the quiet and the loud parts of the last seconds: so soft music moves the lights
     *  too. */
    static final class Range {
        private float least, most;

        float part(float loud) {
            most = Math.max(loud, most * 0.997f);
            least = Math.min(loud, least + most * 0.003f);
            return most < QUIET ? 0.5f : (loud - least) / Math.max(QUIET, most - least);
        }
    }

    /** How loud the tones from..to are. (As the Visualizer has them: two numbers for each, and the first two are others.) */
    static float loud(byte[] tones, int from, int to) {
        float sum = 0;
        to = Math.min(to, tones.length / 2);
        for (int i = from; i < to; i++) sum += tones[2 * i] * tones[2 * i] + tones[2 * i + 1] * tones[2 * i + 1];
        return to > from ? (float) Math.sqrt(sum / (to - from)) : 0;
    }

    /** @param gone how much of the next step has passed: the light runs on between two of them, and does not jump. */
    static int[] lit(int[] leds, float[] past, float gone, float high, long ms) {
        int[] out = new int[leds.length];
        for (int i = 0; i < out.length; i++) {
            double away = Math.abs(2.0 * i / out.length - 1);
            float from = Math.max(0, (float) away * (past.length - 1) - gone);
            int near = (int) from, far = Math.min(near + 1, past.length - 1);
            float loud = past[near] + (past[far] - past[near]) * (from - near);
            out[i] = Strip.light(leds[i], 0.25 + 1.05 * loud, i);
            boolean spark = Math.floorMod((i * 31L + ms / 90) * 2654435761L >> 7, 23L) == 0;
            if (spark && high > 0.5f) out[i] = Strip.mix(out[i], Strip.full(leds[i]), high - 0.3f);
        }
        return out;
    }
}
