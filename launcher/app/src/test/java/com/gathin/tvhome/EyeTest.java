package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** The camera that looks at the TV, played by a made-up webcam that makes its picture brighter and darker as it likes. */
public class EyeTest {
    private static final int WIDE = 640, HIGH = 360;
    /** 30 pictures a second, and each shows the TV as it was five pictures ago. */
    private static final int STEP_MS = 33, LATE = 5;
    /** The pictures of the lesson in which nobody walks past. */
    private static final int NEVER = -1;

    /** What the TV shows: from the place (0 to 1 from the left and from the top) to 0xRRGGBB. */
    private interface Screen {
        int at(double u, double v);
    }

    private static final Screen PATCHES = (u, v) -> rgb(0.55 + 0.4 * Math.sin(9 * u + 1),
            0.55 + 0.4 * Math.sin(7 * v + 4 * u), 0.55 + 0.4 * Math.cos(8 * u - 5 * v));
    private static final Screen LAMP = (u, v) -> u > 0.75 && u < 0.95 && v > 0.55 && v < 0.85 ? 0xFFA040 : 0x080808;
    private static final Screen WHITE = (u, v) -> 0xFFFFFF;

    /** A webcam before the TV, a little from the side. */
    private static final class Camera implements Eye.Picture {
        /** Its three filters are not the colours of the screen: each sees some of the others. */
        private static final double[][] FILTERS = {{0.78, 0.17, 0.05}, {0.12, 0.76, 0.12}, {0.04, 0.22, 0.74}};
        /** From light (its root, which is finer where it is dark) to the numbers of a picture. */
        private static final double[] CODE = new double[4096];

        static {
            for (int i = 0; i < CODE.length; i++) CODE[i] = 255 * Math.pow(i / 4095.0, 2 / 2.2);
        }

        /** Where on the screen each pixel looks. Outside 0 to 1: at the wall. */
        private final double[] u = new double[WIDE * HIGH], v = new double[WIDE * HIGH];
        private final double room, noise;
        private double gain = 1;
        private final double[] balance = {1, 1, 1};
        /** The average light of the picture: some of it lies over all of the lens. */
        private double[] mean = new double[3];
        private Screen screen;
        private boolean hidden;
        private long number;

        /**
         * @param zoom  the picture is so many times as wide as the TV. Less than 0: it hangs upside down
         * @param shift it looks past the TV by so many screens
         * @param room  the light of the room, where the white of the screen has 1
         * @param noise out of 255
         */
        Camera(double zoom, double shift, double room, double noise) {
            this.room = room;
            this.noise = noise;
            for (int i = 0; i < u.length; i++) {
                double x = (i % WIDE + 0.5) / WIDE - 0.5, y = (i / WIDE + 0.5) / HIGH - 0.5, far = 1 + 0.2 * x - 0.15 * y;
                u[i] = 0.5 + shift + zoom * (x + 0.1 * y) / far;
                v[i] = 0.5 + zoom * (y - 0.05 * x) / far;
            }
        }

        /** Takes the next picture. Its exposure and its white follow what it sees, but slowly.
         *  @param covered somebody stands before the left half */
        void take(Screen now, boolean covered) {
            screen = now;
            hidden = covered;
            number++;
            double[][] some = new double[80 * 45][3];
            double[] sum = new double[3];
            for (int i = 0; i < some.length; i++) {
                add(i % 80 * 8 + 4, i / 80 * 8 + 4, some[i]);
                for (int k = 0; k < 3; k++) sum[k] += some[i][k] / some.length;
            }
            mean = sum;
            double bright = 0;
            double[] each = new double[3];
            for (double[] light : some) {
                for (int k = 0; k < 3; k++) {
                    double part = seen(light, k);
                    bright += code(part) / 255 / 3 / some.length;
                    each[k] += part / some.length;
                }
            }
            double all = (each[0] + each[1] + each[2]) / 3 + 1e-4;
            gain = Math.min(60, gain * Math.sqrt(limit(Math.pow(0.42 / Math.max(bright, 0.02), 2.2), 0.5, 2)));
            for (int k = 0; k < 3; k++) balance[k] *= limit(Math.pow(all / (each[k] + 1e-4), 0.25), 0.9, 1.1);
            double green = balance[1];
            for (int k = 0; k < 3; k++) balance[k] = limit(balance[k] / green, 0.6, 1.7);
        }

        @Override public int wide() {
            return WIDE;
        }

        @Override public int high() {
            return HIGH;
        }

        /** The lens is not sharp: a pixel sees something of its neighbours. The noise is another one in each picture, but
         *  the same when a pixel is asked for twice. */
        @Override public int at(int x, int y) {
            double[] light = new double[3];
            add(x, y, light);
            add(x - 1, y, light);
            add(x + 1, y, light);
            add(x, y - 1, light);
            add(x, y + 1, light);
            for (int k = 0; k < 3; k++) light[k] /= 5;
            long hash = (number * 1_000_003 + y * WIDE + x) * 0x9E3779B97F4A7C15L;
            hash = (hash ^ hash >>> 29) * 0xBF58476D1CE4E5B9L;
            hash ^= hash >>> 32;
            int out = 0;
            for (int k = 0; k < 3; k++) {
                long wave = (hash >> 8 * k & 255) + (hash >> 24 + 8 * k & 255) - 255;   // a spread of 104
                out = out << 8 | (int) limit(Math.floor(code(seen(light, k)) + wave * noise / 104 + 0.5), 0, 255);
            }
            return out;
        }

        /** The light that comes to this pixel, in the three colours of the screen. */
        private void add(int x, int y, double[] to) {
            x = Math.max(0, Math.min(WIDE - 1, x));
            int i = Math.max(0, Math.min(HIGH - 1, y)) * WIDE + x;
            boolean cover = hidden && x < WIDE / 2, on = u[i] >= 0 && u[i] < 1 && v[i] >= 0 && v[i] < 1;
            int colour = on && !cover ? screen.at(u[i], v[i]) : 0;
            for (int k = 0; k < 3; k++) {
                to[k] += cover ? 0.1 : room + (on ? 0.002 + 0.998 * Eye.LIGHT[colour >> 16 - 8 * k & 255] : 0);
            }
        }

        /** What one of the three filters makes of that light. More than 1 is too bright for it. */
        private double seen(double[] light, int filter) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += FILTERS[filter][k] * (light[k] + 0.04 * mean[k]);
            return Math.min(1, sum * gain * balance[filter]);
        }

        private static double code(double light) {
            return CODE[(int) (4095 * Math.sqrt(light))];
        }
    }

    private static double limit(double value, double least, double most) {
        return Math.max(least, Math.min(most, value));
    }

    private static int rgb(double r, double g, double b) {
        return (int) (255 * r) << 16 | (int) (255 * g) << 8 | (int) (255 * b);
    }

    /** The mark over a picture: its black ground, and on it the two squares. */
    private static Screen marked(Screen under, int place, int first, int second) {
        return (u, v) -> {
            double x = u * Eye.WIDE - place % Eye.WIDE, y = v * Eye.HIGH - place / Eye.WIDE;
            if (inside(Eye.SQUARES[0], x, y)) return first;
            if (inside(Eye.SQUARES[1], x, y)) return second;
            return inside(Eye.GROUND, x, y) ? 0 : under.at(u, v);
        };
    }

    private static boolean inside(float[] box, double x, double y) {
        return x >= box[0] && x < box[0] + box[2] && y >= box[1] && y < box[1] + box[3];
    }

    private static Screen marked(Screen under, Eye eye) {
        return marked(under, eye.mark, Eye.GREYS[0], Eye.GREYS[1]);
    }

    /** What the TV shows during the lesson. */
    private static Screen lesson(int now, int mark) {
        Screen places = (u, v) -> Eye.Lesson.colour(now, (int) (u * Eye.WIDE), (int) (v * Eye.HIGH));
        return Eye.Lesson.marks(now) ? marked(places, mark, Eye.Lesson.mark(now, 0), Eye.Lesson.mark(now, 1)) : places;
    }

    /** Plays the whole lesson. From one of its pictures to another one somebody stands before the camera. */
    private static Eye.Lesson learn(Camera camera, int from, int to) {
        Eye.Lesson lesson = new Eye.Lesson();
        ArrayDeque<Screen> late = new ArrayDeque<>();
        for (long time = STEP_MS; time < 60_000 && !lesson.done() && lesson.failed == null; time += STEP_MS) {
            late.add(lesson(lesson.now, lesson.eye.mark));
            if (late.size() > LATE) late.remove();
            camera.take(late.element(), lesson.now >= from && lesson.now <= to);
            lesson.see(camera, time);
        }
        return lesson;
    }

    /** Three seconds, in which the exposure settles. */
    private static void settle(Camera camera, Screen screen) {
        for (int i = 0; i < 90; i++) camera.take(screen, false);
    }

    private static void assertLearnt(Eye.Lesson lesson) {
        assertNull(lesson.failed);
        assertTrue("stopped at " + lesson.now, lesson.done());
        assertTrue("sees " + lesson.eye.seesEdges(), lesson.eye.seesEdges() >= 95);
        assertTrue("late " + lesson.eye.late, lesson.eye.late > 100 && lesson.eye.late < 260);
    }

    /** The colours for the lights are nearly those that the picture itself would give. */
    private static void assertSees(String what, Camera camera, Eye eye, Screen picture) {
        Screen screen = marked(picture, eye);
        settle(camera, screen);
        int[] pixels = eye.look(camera);
        assertNotNull(what, pixels);
        int[] real = new int[96 * 54];
        for (int i = 0; i < real.length; i++) real[i] = screen.at((i % 96 + 0.5) / 96, (i / 96 + 0.5) / 54);
        int[] is = LightColors.screen(pixels), wanted = LightColors.screen(real);
        assertEquals(3 + 64, is.length);
        double off = 0;
        for (int i = 3; i < is.length; i++) {   // the first three are the main colours
            for (int shift = 0; shift <= 16; shift += 8) off += Math.abs((is[i] >> shift & 255) - (wanted[i] >> shift & 255));
        }
        off /= 3 * 64;
        assertTrue(what + " is off by " + off, off < 25);
    }

    private static Camera near;
    private static Eye.Lesson learnt;

    /** Near the TV in a light room. More than one test needs it. */
    @BeforeClass public static void learnOnce() {
        near = new Camera(1.4, 0, 0.05, 3);
        learnt = learn(near, NEVER, NEVER);
    }

    @Test public void learnsTheScreenInALightRoom() {
        assertLearnt(learnt);
        assertSees("patches", near, learnt.eye, PATCHES);
        assertSees("lamp", near, learnt.eye, LAMP);
        assertSees("white", near, learnt.eye, WHITE);
    }

    @Test public void learnsTheScreenInADarkRoom() {
        // Nearer than the other one: a small TV in the dark is too bright for such a camera, and its colours burn out.
        Camera camera = new Camera(1.28, 0, 0.004, 1.5);
        Eye.Lesson lesson = learn(camera, NEVER, NEVER);
        assertLearnt(lesson);
        assertSees("patches", camera, lesson.eye, PATCHES);
        assertSees("lamp", camera, lesson.eye, LAMP);
        assertSees("white", camera, lesson.eye, WHITE);
    }

    @Test public void aCameraMayHangUpsideDown() {
        Camera camera = new Camera(-1.4, 0, 0.05, 3);
        Eye.Lesson lesson = learn(camera, NEVER, NEVER);
        assertLearnt(lesson);
        assertSees("patches", camera, lesson.eye, PATCHES);
    }

    @Test public void aCameraThatLooksAtAWallIsBlind() {
        assertEquals("blind", learn(new Camera(1.4, 3, 0.05, 1.5), NEVER, NEVER).failed);
    }

    @Test public void aTvFarAwayIsTooSmall() {
        assertEquals("small", learn(new Camera(4, 0, 0.05, 3), NEVER, NEVER).failed);
    }

    @Test public void somebodyWhoWalksPastSpoilsTheLesson() {
        assertEquals("moved", learn(new Camera(1.4, 0, 0.05, 3), 28, 34).failed);
    }

    @Test public void whatItLearntIsKeptForTheNextStart() throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        learnt.eye.save(new DataOutputStream(file));
        byte[] bytes = file.toByteArray();
        Eye again = Eye.load(new DataInputStream(new ByteArrayInputStream(bytes)));
        assertNotNull(again);
        settle(near, marked(PATCHES, learnt.eye));
        int[] pixels = learnt.eye.look(near);
        assertNotNull(pixels);
        assertArrayEquals(pixels, again.look(near));
        bytes[3]++;   // the version is the first number
        assertNull(Eye.load(new DataInputStream(new ByteArrayInputStream(bytes))));
    }

    @Test public void withoutTheMarkItSaysNothing() {
        settle(near, WHITE);
        assertNull(learnt.eye.look(near));
    }

    @Test public void aCoveredLensSaysNothing() {
        assertNull(learnt.eye.look(new Eye.Picture() {
            @Override public int wide() {
                return WIDE;
            }

            @Override public int high() {
                return HIGH;
            }

            @Override public int at(int x, int y) {
                return 0;
            }
        }));
    }

    @Test public void aPictureOfAnotherSizeSaysNothing() {
        settle(near, marked(PATCHES, learnt.eye));
        learnt.eye.wide = WIDE / 2;
        int[] pixels = learnt.eye.look(near);
        learnt.eye.wide = WIDE;
        assertNull(pixels);
    }

    /** The ten numbers of a place, from the twenty pictures of the stripes: each is followed by the same turned over. */
    private static int stripes(int x, int y) {
        int out = 0;
        for (int now = 4; now < 24; now += 2) {
            int first = Eye.Lesson.colour(now, x, y);
            assertEquals(0xFFFFFF, first ^ Eye.Lesson.colour(now + 1, x, y));
            out = out << 1 | first & 1;
        }
        return out;
    }

    @Test public void everyPlaceHasItsOwnStripesAndNeighboursDifferInOne() {
        Set<Integer> all = new HashSet<>();
        for (int y = 0; y < Eye.HIGH; y++) {
            for (int x = 0; x < Eye.WIDE; x++) {
                int is = stripes(x, y);
                assertTrue(x + ", " + y, all.add(is));
                if (x > 0) assertEquals(1, Integer.bitCount(is ^ stripes(x - 1, y)));
                if (y > 0) assertEquals(1, Integer.bitCount(is ^ stripes(x, y - 1)));
            }
        }
    }
}
