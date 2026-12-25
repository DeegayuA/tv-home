package com.gathin.tvhome;

import android.graphics.Bitmap;

/**
 * Three colours for the lights behind the TV: the main colour in the left, middle and right third of a picture. Not
 * the average, which is grey or brown for almost every picture, but its strongest group of similar hues. LEDs show a
 * pale colour as white, so the colours come out fuller than they are in the picture.
 */
final class LightColors {
    private static final int WIDTH = 48, HEIGHT = 27;
    /** Hues are counted in groups of 15 degrees. */
    private static final int GROUPS = 24;
    /** The hue of a lamp, for pictures without any colour. */
    private static final float WARM = 28;
    /** Less colour than this in a third is noise or a small logo's edge. */
    private static final float FAINT = 0.01f;
    /** Closer hues than this look like one colour on the wall. */
    private static final float ALIKE = 14;

    private LightColors() {
    }

    /** {left, middle, right} as 0xRRGGBB. Takes a few milliseconds: not for the main thread. */
    static int[] of(Bitmap picture) {
        Bitmap tiny = Bitmap.createScaledBitmap(picture, WIDTH, HEIGHT, true);
        int[] pixels = new int[WIDTH * HEIGHT];
        tiny.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        return rich(pixels, WIDTH);
    }

    // ---- plain functions (LightColorsTest) --------------------------------------------------------

    /** The three colours for a picture's pixels, row by row. */
    static int[] rich(int[] pixels, int width) {
        float[][] thirds = {third(pixels, width, 0), third(pixels, width, 1), third(pixels, width, 2)};
        float[] strongest = thirds[1];
        for (float[] t : thirds) if (t[2] > strongest[2]) strongest = t;
        boolean none = strongest[2] < FAINT, alike = true;
        float[] hue = new float[3], full = new float[3];
        for (int i = 0; i < 3; i++) {
            float[] from = thirds[i][2] < FAINT ? strongest : thirds[i];   // a grey third joins the others
            hue[i] = none ? WARM : from[0];
            full[i] = none ? 0.5f : from[1];
        }
        for (float h : hue) alike &= Math.abs((h - hue[1] + 540) % 360 - 180) < ALIKE;
        if (alike) {   // one colour three times would stand still
            hue[0] = hue[1] - ALIKE;
            hue[2] = hue[1] - ALIKE / 2;
        }
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            out[i] = colour(hue[i], 0.7f + 0.3f * full[i], Math.min(1, 0.45f + 0.6f * thirds[i][3]));
        }
        return out;
    }

    /** One third's {hue, saturation, how much colour there is, how bright it is}. */
    private static float[] third(int[] pixels, int width, int which) {
        float[][] groups = new float[GROUPS][4];
        int from = which * width / 3, to = (which + 1) * width / 3, count = 0;
        float light = 0;
        for (int i = 0; i < pixels.length; i++) {
            if (i % width < from || i % width >= to) continue;
            float r = (pixels[i] >> 16 & 255) / 255f, g = (pixels[i] >> 8 & 255) / 255f, b = (pixels[i] & 255) / 255f;
            float[] hsv = hsv(r, g, b);
            count++;
            light += hsv[2];
            if (hsv[1] < 0.25f || hsv[2] < 0.15f) continue;   // white, grey and black carry no hue
            float weight = hsv[1] * hsv[2];
            float[] group = groups[(int) (hsv[0] / 360 * GROUPS) % GROUPS];
            group[0] += r * weight;
            group[1] += g * weight;
            group[2] += b * weight;
            group[3] += weight;
        }
        float[] best = new float[4];
        for (int i = 0; i < GROUPS; i++) {   // with its neighbours, as a hue may lie on the border of two groups
            float[] sum = new float[4];
            for (int near = GROUPS - 1; near <= GROUPS + 1; near++) {
                for (int k = 0; k < 4; k++) sum[k] += groups[(i + near) % GROUPS][k];
            }
            if (sum[3] > best[3]) best = sum;
        }
        float[] main = hsv(best[0], best[1], best[2]);
        return new float[]{main[0], main[1], best[3] / Math.max(1, count), light / Math.max(1, count)};
    }

    /** android.graphics.Color does the same, but not in a unit test. */
    private static float[] hsv(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b)), range = max - Math.min(r, Math.min(g, b));
        if (range == 0) return new float[]{0, 0, max};
        float hue = max == r ? (g - b) / range : max == g ? 2 + (b - r) / range : 4 + (r - g) / range;
        return new float[]{(hue * 60 + 360) % 360, range / max, max};
    }

    private static int colour(float hue, float saturation, float brightness) {
        int out = 0;
        for (int offset : new int[]{5, 3, 1}) {   // red, green, blue
            float k = (offset + (hue + 360) / 60) % 6;
            float part = brightness * (1 - saturation * Math.max(0, Math.min(1, Math.min(k, 4 - k))));
            out = out << 8 | Math.round(part * 255);
        }
        return out;
    }
}
