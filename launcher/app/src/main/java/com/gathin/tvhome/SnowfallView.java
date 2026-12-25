package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * A transparent full-screen overlay for the winter skins: snow for Christmas that falls until the view is removed
 * (soft flakes drifting down at a steady pace, the bigger ones drawn as six-armed crystals), or a burst of confetti
 * for the first Home of a New Year's day (small gold, silver and coloured strips that fall faster, spin and flip).
 * Pieces fade in at the top and out over the last part of their fall. Confetti finishes within the given duration,
 * then the callback runs on the main thread. The view takes no focus, clicks or accessibility, and allocates nothing
 * per frame.
 */
public final class SnowfallView extends View {

    private static final int[] CONFETTI = {0xFFFFC53D, 0xFFE8EEF7, 0xFFFF4D6D, 0xFF4DA3FF, 0xFF3DDC6A, 0xFFFFE28A};
    private static final double TAU = 2 * Math.PI;

    private final float density;
    private final boolean confetti;
    private final Random rnd = new Random();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arm = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int count;
    private float[] xFrac = new float[0], delay = new float[0], life = new float[0], drop = new float[0],
            size = new float[0], swayAmp = new float[0], swayFreq = new float[0], swayPhase = new float[0],
            rot0 = new float[0], spin = new float[0];
    private int[] color = new int[0];

    private boolean playing, endless;
    private long start, duration;
    private Runnable onDone;
    private final Runnable finish = this::finish;

    /** {@code confetti} plays New Year's confetti instead of snow. */
    public SnowfallView(Context context, boolean confetti) {
        super(context);
        this.confetti = confetti;
        density = context.getResources().getDisplayMetrics().density;
        setFocusable(false);
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setWillNotDraw(false);
        arm.setStyle(Paint.Style.STROKE);
        arm.setStrokeCap(Paint.Cap.ROUND);
        arm.setColor(0xFFFFFFFF);
    }

    /** Plays {@code pieces} flakes or strips over {@code durationMs}, then runs {@code done} on the main thread. */
    public void play(int pieces, long durationMs, Runnable done) {
        if (playing) {
            removeCallbacks(finish);
            finish();
        }
        int n = Math.max(0, pieces);
        ensureCapacity(n);
        count = n;
        duration = Math.max(1, durationMs);
        onDone = done;
        for (int i = 0; i < n; i++) {
            xFrac[i] = (i + rnd.nextFloat()) / n;
            delay[i] = rnd.nextFloat() * (confetti ? 0.25f : 0.4f);
            life[i] = 0.55f + rnd.nextFloat() * (1f - delay[i] - 0.55f);
            drop[i] = 0.75f + rnd.nextFloat() * 0.35f;
            size[i] = confetti ? 5f + rnd.nextFloat() * 4f : 2.5f + rnd.nextFloat() * rnd.nextFloat() * 6f;
            swayAmp[i] = (confetti ? 8f : 14f) + rnd.nextFloat() * 18f;
            swayFreq[i] = 0.3f + rnd.nextFloat() * 0.5f;
            swayPhase[i] = rnd.nextFloat() * (float) TAU;
            rot0[i] = rnd.nextFloat() * 360f;
            spin[i] = (30f + rnd.nextFloat() * (confetti ? 300f : 60f)) * (rnd.nextBoolean() ? 1f : -1f);
            color[i] = CONFETTI[rnd.nextInt(CONFETTI.length)];
        }
        playing = true;
        start = SystemClock.uptimeMillis();
        postDelayed(finish, duration);
        postInvalidateOnAnimation();
    }

    /** Snow until the view is removed; every flake takes about {@code fallMs} from the top to the bottom. */
    void snow(int pieces, long fallMs) {
        play(pieces, fallMs, null);
        removeCallbacks(finish);
        endless = true;
        for (int i = 0; i < count; i++) {
            delay[i] = rnd.nextFloat();   // spread over a whole fall, so that it never comes in waves
            life[i] = 0.8f + rnd.nextFloat() * 0.6f;
        }
    }

    private void finish() {
        if (!playing) return;
        playing = false;
        invalidate();
        Runnable done = onDone;
        onDone = null;
        if (done != null) done.run();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (playing) {
            removeCallbacks(finish);
            finish();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!playing) return;
        long now = SystemClock.uptimeMillis();
        float elapsed = (now - start) / (float) duration;
        float secs = (now - start) / 1000f;
        float w = getWidth(), h = getHeight();
        for (int i = 0; i < count; i++) {
            float p = (elapsed - delay[i]) / life[i];
            if (p <= 0f || p >= 1f && !endless) continue;
            int round = (int) p;
            p -= round;
            float r = size[i] * density;
            // snow falls at a steady pace; confetti gathers speed
            float fall = confetti ? (p + p * p) * 0.5f : p;
            float y = -r * 2f + (h * drop[i] + r * 2f) * fall;
            double sway = TAU * swayFreq[i] * secs + swayPhase[i];
            float x = (xFrac[i] + round * 0.618f) % 1f * w +   // somewhere else each time
                     swayAmp[i] * density * (float) Math.sin(sway);
            int a = p < 0.08f ? (int) (255 * p / 0.08f) : p > 0.75f ? (int) (255 * (1f - (p - 0.75f) / 0.25f)) : 255;
            float angle = rot0[i] + spin[i] * secs;
            if (confetti) {
                float flip = (float) Math.cos(TAU * 1.3 * secs + swayPhase[i]);
                fill.setColor(color[i]);
                fill.setAlpha(a);
                c.save();
                c.translate(x, y);
                c.rotate(angle);
                c.scale(Math.max(0.12f, Math.abs(flip)), 1f);
                c.drawRect(-r * 0.3f, -r * 0.7f, r * 0.3f, r * 0.7f, fill);
                c.restore();
            } else {
                fill.setColor(0xFFFFFFFF);
                fill.setAlpha(a * 7 / 8);
                c.drawCircle(x, y, r * 0.42f, fill);
                if (size[i] > 5f) {
                    // a bigger flake shows its six arms, turning slowly
                    arm.setStrokeWidth(Math.max(1f, r * 0.12f));
                    arm.setAlpha(a * 3 / 4);
                    c.save();
                    c.translate(x, y);
                    c.rotate(angle);
                    for (int k = 0; k < 3; k++) {
                        c.drawLine(-r, 0f, r, 0f, arm);
                        c.rotate(60f);
                    }
                    c.restore();
                }
            }
        }
        postInvalidateOnAnimation();
    }

    private void ensureCapacity(int n) {
        if (xFrac.length >= n) return;
        xFrac = new float[n];
        delay = new float[n];
        life = new float[n];
        drop = new float[n];
        size = new float[n];
        swayAmp = new float[n];
        swayFreq = new float[n];
        swayPhase = new float[n];
        rot0 = new float[n];
        spin = new float[n];
        color = new int[n];
    }
}
