package com.gathin.tvhome;

import android.graphics.Bitmap;

import java.util.Arrays;

/**
 * Three colours for the lights behind the TV: the main colour in the left, middle and right third of a picture. Not
 * the average, which is grey or brown for almost every picture, but its strongest group of similar hues. LEDs show a
 * pale colour as white, so these three come out fuller than they are in the picture. The colours along the edges do not.
 */
final class LightColors {
    private static final int WIDTH = 96, HEIGHT = 54;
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

    /** {left, middle, right} as 0xRRGGBB, and then the colours around its edges. Takes a few milliseconds: not for the main thread. */
    static int[] of(Bitmap picture) {
        return all(pixels(picture), WIDTH);
    }

    /** The same for a picture of the whole screen: what is black at its edge is black there, and not a bar of a film. */
    static int[] screen(Bitmap picture) {
        return screen(pixels(picture));
    }

    /** And for its 96 x 54 pixels (Eye). */
    static int[] screen(int[] pixels) {
        return all(pixels, edges(pixels, WIDTH, false), WIDTH);
    }

    private static int[] pixels(Bitmap picture) {
        Bitmap tiny = Bitmap.createScaledBitmap(picture, WIDTH, HEIGHT, true);
        int[] pixels = new int[WIDTH * HEIGHT];
        tiny.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
        return pixels;
    }

    // ---- plain functions (LightColorsTest) --------------------------------------------------------

    /** The three colours, and after them the ones along the edges for a strip whose place is known (Strip). Where the
     *  picture is black, those are black too. */
    static int[] all(int[] pixels, int width) {
        return all(pixels, edges(pixels, width, true), width);
    }

    private static int[] all(int[] pixels, int[] around, int width) {
        int[] three = rich(pixels, width), out = Arrays.copyOf(three, 3 + around.length);
        System.arraycopy(around, 0, out, 3, around.length);
        return out;
    }

    /** What the picture shows along its edges, clockwise from the top left corner. Only the outer tenth of its height, and
     *  as much at the sides: what is farther in has no wall next to it. A fifth where a film has bars above and below.
     *  @param film black bars do not count */
    static int[] edges(int[] pixels, int width, boolean film) {
        int height = pixels.length / width, left = width, top = height, right = 0, bottom = 0, start = 0, bar = height;
        for (int i = 0; i < pixels.length; i++) {
            int x = i % width, y = i / width;
            if (x == 0) start = width;
            if ((pixels[i] >> 16 & 255) + (pixels[i] >> 8 & 255) + (pixels[i] & 255) < 60) continue;
            left = Math.min(left, x);
            right = Math.max(right, x + 1);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y + 1);
            start = Math.min(start, x);
            // The film begins with the first line that shows something from side to side: a subtitle, a logo or a title
            // in a bar is not that wide.
            if (x + 1 - start >= width * 3 / 4) bar = Math.min(bar, Math.min(y, height - 1 - y));
        }
        boolean wide = right - left >= width * 3 / 4, high = bottom - top >= height * 3 / 4;
        if (!wide) {   // between bars a film is as wide as the screen: this is something bright in the dark, and it keeps its place
            top = 0;
            bottom = height;
        }
        if (!high) {
            left = 0;
            right = width;
        }
        left = Math.min(left, width - right);   // bars are as wide on both sides: else one side of the scene is dark
        right = width - left;
        top = Math.min(top, height - bottom);
        if (top > 0 && bar <= height / 5) top = bar;   // what stands in a bar does not make it smaller
        bottom = height - top;
        if (!film || right - left < width / 2 || bottom - top < height / 2) {   // or a dark scene, not a film with bars
            left = top = 0;
            right = width;
            bottom = height;
        }
        // The first line of the film is half bar. And behind a bar the wall is farther from the film: more of it counts.
        int part = top > 0 ? 5 : 10;
        if (top > 0) {
            top++;
            bottom--;
        }
        if (left > 0) {
            left++;
            right--;
        }
        float w = right - left, h = bottom - top;
        int[] out = new int[Strip.AROUND];
        for (int i = 0; i < Strip.WIDE; i++) {
            float x = left + w * i / Strip.WIDE, next = left + w * (i + 1) / Strip.WIDE;
            out[i] = average(pixels, width, x, top, next, top + h / part);
            out[2 * Strip.WIDE + Strip.HIGH - 1 - i] = average(pixels, width, x, bottom - h / part, next, bottom);
        }
        for (int i = 0; i < Strip.HIGH; i++) {
            float y = top + h * i / Strip.HIGH, next = top + h * (i + 1) / Strip.HIGH;
            out[Strip.WIDE + i] = average(pixels, width, right - w / 16, y, right, next);
            out[Strip.AROUND - 1 - i] = average(pixels, width, left, y, left + w / 16, next);
        }
        return out;
    }

    /** The average light of a piece of the picture, as it is on the screen. Light, not
     *  the numbers of the pixels: a lamp in the dark is as bright on the wall as it is on the screen. */
    private static int average(int[] pixels, int width, float left, float top, float right, float bottom) {
        int height = pixels.length / width;
        int x0 = Math.min(width - 1, (int) left), x1 = Math.max(x0 + 1, Math.min(width, Math.round(right)));
        int y0 = Math.min(height - 1, (int) top), y1 = Math.max(y0 + 1, Math.min(height, Math.round(bottom)));
        float[] sum = new float[3];
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                for (int k = 0; k < 3; k++) {
                    int part = pixels[y * width + x] >> 16 - 8 * k & 255;
                    sum[k] += part * part;   // near enough to the 2.2 of a screen, see Strip.leds
                }
            }
        }
        int count = (x1 - x0) * (y1 - y0), out = 0;
        for (int k = 0; k < 3; k++) sum[k] = (float) Math.sqrt(sum[k] / count);
        for (float s : sum) out = out << 8 | Math.min(255, Math.round(s));
        return out;
    }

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
