package com.gathin.tvhome;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * What a camera knows about the TV that it looks at: which of its pixels see which place of the screen, and how the light
 * that it measures there becomes the colour on the screen. It learns that by itself (Lesson): the TV shows stripes, first
 * wide and then narrow ones, so that every pixel of the camera sees its own row of black and white, and then ten colours in
 * every place. So it does not matter where the camera stands, how it is turned, or how much its lens bends the picture.
 *
 * A webcam makes its picture darker or brighter as it likes, and no app on a TV can stop it. So a small grey mark stays at the
 * edge of the screen: how bright the camera sees that one tells how bright all the rest is.
 *
 * Plain Java without Android: EyeTest plays the camera.
 */
final class Eye {
    /** The screen in places. As fine as the lights need it: Strip has 20 beside each other and 12 above each other. */
    static final int WIDE = 32, HIGH = 18, PLACES = WIDE * HIGH;
    /** So many pixels of the camera are read for one place. */
    private static final int MOST = 40;
    /** The mark, as parts of its place: from the left, from the top, how wide and how high. First its black ground, which keeps
     *  the light of what is beside it away, and then its two squares and their greys. In a bright scene the camera is dark and
     *  the first square counts. In a dark one the camera sees that as white, and the second counts. */
    static final float[] GROUND = {0, 0.2f, 1, 0.6f};
    static final float[][] SQUARES = {{0.1f, 0.3f, 0.35f, 0.4f}, {0.55f, 0.3f, 0.35f, 0.4f}};
    static final int[] GREYS = {0x737373, 0x262626};
    /** Out of 255: a square that is brighter than this may be too bright for the camera, and what is brighter than this is. */
    private static final int BRIGHT = 217, BURNT = 250;
    /** What the places show in turn: black, white, the six colours, and two greys. */
    static final int[] COLOURS = {0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0x00FFFF, 0xFF00FF, 0xFFFF00, 0x808080, 0x404040};
    private static final int VERSION = 1;

    /** The light of a number from 0 to 255: the 2.2 of screens and cameras. */
    static final float[] LIGHT = new float[256];

    static {
        for (int i = 0; i < 256; i++) LIGHT[i] = (float) Math.pow(i / 255.0, 2.2);
    }

    /** One picture of a camera. */
    interface Picture {
        int wide();

        int high();

        /** 0xRRGGBB */
        int at(int x, int y);
    }

    /** The size of the camera's pictures, and for each place the pixels that see it, as y * wide + x. None: the camera does not see it. */
    int wide, high;
    int[][] pixels = new int[PLACES][0];
    /** Where the mark is, and which pixels see its two squares. */
    int mark;
    int[][] squares = {{}, {}};
    /** The light of the squares while it learnt, in three parts. */
    final float[][] was = new float[2][3];
    /** For each place what black gives, how much more white gives, and the curve of the screen from there. */
    final float[][] black = new float[PLACES][3], white = new float[PLACES][3];
    final float[] curve = new float[PLACES];
    /** From the three filters of the camera to the three colours of the screen. */
    final float[][] mix = new float[3][3];
    /** The camera is as late as this. */
    int late;

    // ---- every picture ----------------------------------------------------------------------------

    /**
     * The picture on the screen, as LightColors.screen wants it: 96 x 54 pixels, three by three for each place.
     *
     * @return null when the mark is not where it was: the camera was moved, somebody stands before it, or the TV is dark
     */
    int[] look(Picture picture) {
        if (picture.wide() != wide || picture.high() != high) return null;
        float[] by = by(picture);
        if (by == null) return null;
        int[] place = new int[PLACES];
        boolean blind = false;
        for (int p = 0; p < PLACES; p++) {
            if (pixels[p].length == 0) blind = true;
            else place[p] = colour(p, light(picture, pixels[p]), by);
        }
        int[] out = new int[96 * 54];
        for (int i = 0; i < out.length; i++) {
            int p = i / 96 / 3 * WIDE + i % 96 / 3;
            out[i] = blind && pixels[p].length == 0 ? place[nearest(p)] : place[p];
        }
        return out;
    }

    /** How much more light each of the three parts gave while it learnt than now, by the mark. */
    private float[] by(Picture picture) {
        float[][] now = {light(picture, squares[0]), light(picture, squares[1])};
        // The first square is always the brighter one. Else that is not the mark. Nor is black: that is the lid of the lens.
        if (sum(now[0]) < 3 * LIGHT[8] || sum(now[0]) < 1.1f * sum(now[1]) && sum(now[1]) < 3 * LIGHT[BRIGHT]) return null;
        int use = Math.max(now[0][0], Math.max(now[0][1], now[0][2])) < LIGHT[BRIGHT] ? 0 : 1;
        float[] by = new float[3];
        for (int k = 0; k < 3; k++) by[k] = was[use][k] / Math.max(1e-4f, now[use][k]);
        return by;
    }

    private int colour(int p, float[] seen, float[] by) {
        float[] part = new float[3];
        for (int k = 0; k < 3; k++) {
            part[k] = (seen[k] * by[k] - black[p][k]) / white[p][k];
            // Too bright for the camera: it is at least as bright as that and at most white, so most likely between them.
            if (seen[k] > LIGHT[BURNT] && part[k] < 1) part[k] = (part[k] + 1) / 2;
        }
        int out = 0;
        for (int k = 0; k < 3; k++) {
            float light = part[0] * mix[k][0] + part[1] * mix[k][1] + part[2] * mix[k][2];
            out = out << 8 | Math.round(255 * (float) Math.pow(Math.max(0, Math.min(1, light)), 1 / curve[p]));
        }
        return out;
    }

    private int nearest(int p) {
        int best = p, least = Integer.MAX_VALUE;
        for (int q = 0; q < PLACES; q++) {
            int x = q % WIDE - p % WIDE, y = q / WIDE - p / WIDE;
            if (pixels[q].length > 0 && x * x + y * y < least) {
                least = x * x + y * y;
                best = q;
            }
        }
        return best;
    }

    private static float sum(float[] light) {
        return light[0] + light[1] + light[2];
    }

    /** The average light of these pixels, in three parts. */
    static float[] light(Picture picture, int[] pixels) {
        float[] sum = new float[3];
        int wide = picture.wide();
        for (int i : pixels) {
            int c = picture.at(i % wide, i / wide);
            sum[0] += LIGHT[c >> 16 & 255];
            sum[1] += LIGHT[c >> 8 & 255];
            sum[2] += LIGHT[c & 255];
        }
        for (int k = 0; k < 3; k++) sum[k] /= Math.max(1, pixels.length);
        return sum;
    }

    // ---- what it does not see ---------------------------------------------------------------------

    /** How many of the places along the edges the camera sees, in percent: the lights need those. */
    int seesEdges() {
        int sees = 0, all = 0;
        for (int p = 0; p < PLACES; p++) {
            if (!edge(p)) continue;
            all++;
            if (pixels[p].length > 0) sees++;
        }
        return 100 * sees / all;
    }

    static boolean edge(int p) {
        return p % WIDE == 0 || p % WIDE == WIDE - 1 || p / WIDE == 0 || p / WIDE == HIGH - 1;
    }

    // ---- kept for the next start ------------------------------------------------------------------

    void save(DataOutputStream out) throws IOException {
        out.writeInt(VERSION);
        out.writeInt(wide);
        out.writeInt(high);
        out.writeInt(late);
        out.writeInt(mark);
        for (int[] some : squares) write(out, some);
        for (int[] some : pixels) write(out, some);
        for (float[][] table : new float[][][]{was, black, white, mix, {curve}}) {
            for (float[] row : table) for (float f : row) out.writeFloat(f);
        }
    }

    /** null: it is from another version, or damaged. */
    static Eye load(DataInputStream in) throws IOException {
        if (in.readInt() != VERSION) return null;
        Eye eye = new Eye();
        eye.wide = in.readInt();
        eye.high = in.readInt();
        eye.late = in.readInt();
        eye.mark = in.readInt();
        for (int i = 0; i < 2; i++) eye.squares[i] = read(in, eye.wide * eye.high);
        for (int i = 0; i < PLACES; i++) eye.pixels[i] = read(in, eye.wide * eye.high);
        for (float[][] table : new float[][][]{eye.was, eye.black, eye.white, eye.mix, {eye.curve}}) {
            for (float[] row : table) for (int i = 0; i < row.length; i++) row[i] = in.readFloat();
        }
        return eye;
    }

    private static void write(DataOutputStream out, int[] some) throws IOException {
        out.writeInt(some.length);
        for (int i : some) out.writeInt(i);
    }

    private static int[] read(DataInputStream in, int limit) throws IOException {
        int count = in.readInt();
        if (count < 0 || count > limit) throw new IOException("damaged");
        int[] some = new int[count];
        for (int i = 0; i < count; i++) {
            some[i] = in.readInt();
            if (some[i] < 0 || some[i] >= limit) throw new IOException("damaged");
        }
        return some;
    }

    // ---- the lesson -------------------------------------------------------------------------------

    /**
     * What the TV shows while the camera learns, one picture after the other, and what the camera makes of it. Whoever runs
     * it draws colour() for every place, over them the mark when marks() says so, and gives all pictures of the camera to
     * see(). That one is for the camera's thread. Another one may draw: it asks for now once for each of its pictures.
     */
    static final class Lesson {
        /** The chessboard, in which the exposure settles; the same turned over three times, which tells how late the camera
         *  is; five kinds of stripes from side to side and five from top to bottom, each also turned over; the board twice
         *  with the squares of the mark black and white; ten coloured pictures; and a black one. */
        private static final int SETTLE = 0, STRIPES = 4, MARK = STRIPES + 20, COLOUR = MARK + 2, DARK = COLOUR + COLOURS.length,
                END = DARK + 1;
        /** The exposure needs this time after a picture of another brightness. */
        private static final long SETTLE_MS = 2_000;
        /** A camera that is later than this is of no use for lights. */
        private static final long LATEST_MS = 2_000;
        /** One picture of the camera may come later than the ones that were measured: this much, and a quarter of its delay. */
        private static final long SPARE_MS = 60;
        /** A pixel that sees less difference than this between black and white (out of 255) does not see the screen. */
        private static final int FAINT = 15;
        /** See off(): in a good lesson it is 4 to 9, and 50 to 100 when the camera or somebody has moved. */
        private static final int WRONG = 25;

        /** Which picture the TV shows, and since when. */
        volatile int now;
        private long since = -1;
        /** What went wrong, or null: "blind", the camera sees no change on the TV within LATEST_MS; "small", it sees too few of
         *  the places, or too little of the mark; "moved", what it saw does not fit together: it was moved meanwhile, or
         *  somebody walked past. */
        volatile String failed;
        final Eye eye = new Eye();
        /** Of the turned boards: the picture of the camera at the moment of the change, in a coarse grid, the differences to
         *  it since then, and when they came. */
        private int[] before;
        private final int[] much = new int[256];
        private final long[] when = new long[256];
        private int seen;
        /** For each pixel its row of black and white, the brightness in the picture before this one, and the smallest difference. */
        private int[] code;
        private short[] last;
        private byte[] sure;
        private final float[][][] shown = new float[COLOURS.length][PLACES][];

        /** 0 to 100, for the one who waits. It is on no picture: the camera would see it. */
        int percent() {
            return 100 * now / END;
        }

        boolean done() {
            return now >= END;
        }

        /** The mark is on the screen, over its place (eye.mark): first its black GROUND, and then its SQUARES. */
        static boolean marks(int now) {
            return now >= MARK;
        }

        /** What this place shows, 0xRRGGBB. */
        static int colour(int now, int x, int y) {
            if (now >= DARK) return 0;
            if (now >= COLOUR) return COLOURS[kind(now - COLOUR, x, y)];
            if (now >= MARK || now < STRIPES) return ((x + y + (now < STRIPES ? now : 0)) & 1) == 0 ? 0xFFFFFF : 0;
            int stripe = (now - STRIPES) / 2, at = stripe < 5 ? x : y, bit = 4 - stripe % 5;
            boolean on = ((at ^ at >> 1) >> bit & 1) == 1;   // Gray's code: from one place to the next only one picture changes
            return on == ((now - STRIPES) % 2 == 0) ? 0xFFFFFF : 0;
        }

        /** Which of the COLOURS: in each of the ten pictures another one, and none twice near each other, so that the camera
         *  sees the same brightness all the time. */
        private static int kind(int picture, int x, int y) {
            return (x * 3 + y * 7 + picture) % COLOURS.length;
        }

        /** The colour of this square of the mark. */
        static int mark(int now, int square) {
            if (now < COLOUR) return (now - MARK) == square ? 0xFFFFFF : 0;
            return GREYS[square];
        }

        /**
         * A picture of the camera. Only right after a picture has changed on the TV it may be left out.
         *
         * @param time when it was taken or came, in ms
         * @return the TV has to show the next picture (now) at once. After the last one done() says yes
         */
        boolean see(Picture picture, long time) {
            if (done() || failed != null) return false;
            if (since < 0) {
                since = time;
                eye.wide = picture.wide();
                eye.high = picture.high();
            }
            if (picture.wide() != eye.wide || picture.high() != eye.high) return false;
            if (now == SETTLE) return time - since >= SETTLE_MS && next(picture, time);
            if (now < STRIPES) return turned(picture, time);
            if (time - since < eye.late * 5 / 4 + SPARE_MS + (now == DARK ? SETTLE_MS : 0)) return false;
            if (now < MARK) stripe(picture);
            else if (now < COLOUR) square(picture);
            else colours(picture);
            return failed == null && next(picture, time);
        }

        /** The TV shows the next picture only from this time on, when what see() calculates takes a while. */
        void begins(long time) {
            since = time;
        }

        private boolean next(Picture picture, long time) {
            now++;
            since = time;
            seen = 0;
            if (now < STRIPES) before = coarse(picture);
            return true;
        }

        /** How late the camera is: after a board was turned over, until nine tenths of the change have come. */
        private boolean turned(Picture picture, long time) {
            int[] is = coarse(picture);
            int sum = 0;
            for (int i = 0; i < is.length; i++) sum += Math.abs(is[i] - before[i]);
            if (seen < much.length) {
                much[seen] = sum / is.length;
                when[seen++] = time - since;
            }
            // Long enough: nothing has changed any more for as long as the change needed.
            int most = 0, at = 0;
            for (int i = 0; i < seen; i++) most = Math.max(most, much[i]);
            while (at < seen && much[at] * 10 < most * 9) at++;
            boolean changed = most >= 3 && at < seen;
            if (time - since < LATEST_MS && (!changed || time - since < 2 * when[at] + 300)) return false;
            if (!changed) {
                failed = "blind";
                return false;
            }
            eye.late = Math.max(eye.late, (int) when[at]);
            return next(picture, time);
        }

        /** The brightness of some thousand pixels. */
        private static int[] coarse(Picture picture) {
            int[] out = new int[80 * 45];
            for (int i = 0; i < out.length; i++) {
                out[i] = grey(picture.at((i % 80 * 2 + 1) * picture.wide() / 160, (i / 80 * 2 + 1) * picture.high() / 90));
            }
            return out;
        }

        private static int grey(int colour) {
            return ((colour >> 16 & 255) + (colour >> 8 & 255) + (colour & 255)) / 3;
        }

        private void stripe(Picture picture) {
            int count = eye.wide * eye.high, at = now - STRIPES;
            if (at == 0) {
                code = new int[count];
                last = new short[count];
                sure = new byte[count];
                Arrays.fill(sure, Byte.MAX_VALUE);
            }
            for (int i = 0; i < count; i++) {
                int is = grey(picture.at(i % eye.wide, i / eye.wide));
                if (at % 2 == 1) {
                    code[i] = code[i] << 1 | (last[i] > is ? 1 : 0);
                    sure[i] = (byte) Math.min(sure[i], Math.abs(last[i] - is));
                }
                last[i] = (short) is;
            }
            if (now == MARK - 1) places();
        }

        /** Every pixel has its ten numbers: the first five say how far from the left its place is, the others how far from
         *  the top. A pixel among strangers does not count: that is noise, or a reflection. */
        private void places() {
            int count = eye.wide * eye.high;
            int[] place = code;
            for (int i = 0; i < count; i++) {
                int x = plain(code[i] >> 5), y = plain(code[i] & 31);
                place[i] = sure[i] >= FAINT && y < HIGH ? y * WIDE + x : -1;
            }
            int[] all = new int[PLACES], inner = new int[PLACES];
            byte[] kind = sure;   // 0: none, 1: at the border of its place, 2: its neighbours see the same place
            for (int i = 0; i < count; i++) {
                int near = 0, same = 0;
                for (int d = 0; d < 4; d++) {
                    int other = neighbour(i, d, count);
                    if (place[i] < 0 || other < 0 || place[other] < 0) continue;
                    int a = place[i], b = place[other];
                    if (Math.abs(a % WIDE - b % WIDE) <= 1 && Math.abs(a / WIDE - b / WIDE) <= 1) near++;
                    if (a == b) same++;
                }
                kind[i] = (byte) (near < 2 ? 0 : same < 4 ? 1 : 2);
                if (kind[i] > 0) all[place[i]]++;
                if (kind[i] == 2) inner[place[i]]++;
            }
            // Evenly over the place, and only from its inner part where that has some.
            int[] taken = new int[PLACES];
            for (int p = 0; p < PLACES; p++) eye.pixels[p] = new int[Math.min(MOST, inner[p] >= 4 ? inner[p] : all[p])];
            int[] passed = new int[PLACES];
            for (int i = 0; i < count; i++) {
                if (kind[i] == 0) continue;
                int p = place[i], from = inner[p] >= 4 ? inner[p] : all[p];
                if (inner[p] >= 4 && kind[i] < 2) continue;
                if ((long) passed[p]++ * eye.pixels[p].length / from >= taken[p] && taken[p] < eye.pixels[p].length) eye.pixels[p][taken[p]++] = i;
            }
            code = null;
            sure = null;
            // The mark comes where the camera sees it best, and at the edge, where it disturbs least.
            int best = 0;
            for (int p = 0; p < PLACES; p++) if (edge(p) && all[p] > all[best]) best = p;
            eye.mark = best;
            if (eye.seesEdges() < 60 || all[best] < 12) failed = "small";
        }

        private int neighbour(int i, int d, int count) {
            int x = i % eye.wide;
            if (d == 0) return x > 0 ? i - 1 : -1;
            if (d == 1) return x < eye.wide - 1 ? i + 1 : -1;
            return d == 2 ? i - eye.wide : i + eye.wide < count ? i + eye.wide : -1;
        }

        /** From Gray's code back to a number. */
        private static int plain(int gray) {
            return gray ^ gray >> 1 ^ gray >> 2 ^ gray >> 3 ^ gray >> 4;
        }

        /** The first square is white and the second black, and then the other way round: the pixels that see that are theirs. */
        private void square(Picture picture) {
            int count = eye.wide * eye.high, up = 0, down = 0;
            for (int i = 0; i < count; i++) {
                int is = grey(picture.at(i % eye.wide, i / eye.wide));
                last[i] = (short) (now == MARK ? is : last[i] - is);
                up = Math.max(up, now == MARK ? 0 : last[i]);
                down = Math.max(down, now == MARK ? 0 : -last[i]);
            }
            if (now == MARK) return;
            int limit = Math.max(FAINT, Math.min(up, down) * 8 / 10);   // not their borders, where the light of both mixes
            for (int s = 0; s < 2; s++) {
                int[] some = new int[count];
                int found = 0;
                for (int i = 0; i < count; i++) if ((s == 0 ? last[i] : -last[i]) > limit) some[found++] = i;
                eye.squares[s] = Arrays.copyOf(some, found);
            }
            last = null;
            if (eye.squares[0].length < 4 || eye.squares[1].length < 4) failed = "small";
        }

        private void colours(Picture picture) {
            if (now == COLOUR) for (int s = 0; s < 2; s++) System.arraycopy(light(picture, eye.squares[s]), 0, eye.was[s], 0, 3);
            float[] by = eye.by(picture);
            if (by == null) {
                failed = "blind";
                return;
            }
            for (int p = 0; p < PLACES; p++) {
                float[] light = light(picture, eye.pixels[p]);
                for (int k = 0; k < 3; k++) light[k] *= by[k];
                if (now < DARK) shown[kind(now - COLOUR, p % WIDE, p / WIDE)][p] = light;
                else for (int k = 0; k < 3; k++) shown[0][p][k] = Math.min(shown[0][p][k], light[k]);
            }
            if (now == DARK) fit();
        }

        /** From what was seen: black and white of each place, one matrix for all, and the curve of each place. */
        private void fit() {
            double[][] square = new double[3][3], right = new double[3][3];
            float[][][] part = new float[COLOURS.length][PLACES][3];
            for (int p = 0; p < PLACES; p++) {
                if (eye.pixels[p].length == 0) continue;
                for (int k = 0; k < 3; k++) {
                    eye.black[p][k] = shown[0][p][k];
                    eye.white[p][k] = Math.max(1e-5f, shown[1][p][k] - shown[0][p][k]);
                }
                for (int c = 1; c < COLOURS.length; c++) {
                    for (int k = 0; k < 3; k++) part[c][p][k] = (shown[c][p][k] - eye.black[p][k]) / eye.white[p][k];
                    if (c >= 8) continue;   // the greys are for the curve
                    for (int i = 0; i < 3; i++) {
                        for (int j = 0; j < 3; j++) {
                            square[i][j] += part[c][p][i] * part[c][p][j];
                            right[i][j] += part[c][p][i] * ((COLOURS[c] >> 16 - 8 * j & 255) / 255.0);
                        }
                    }
                }
            }
            double[][] solved = solve(square, right);
            if (solved == null) {
                failed = "blind";
                return;
            }
            for (int k = 0; k < 3; k++) for (int i = 0; i < 3; i++) eye.mix[k][i] = (float) solved[i][k];
            for (int p = 0; p < PLACES; p++) {
                if (eye.pixels[p].length == 0) continue;
                double half = grey(part[8][p]), quarter = grey(part[9][p]);
                double curve = (Math.log(half) / Math.log(128 / 255.0) + Math.log(quarter) / Math.log(64 / 255.0)) / 2;
                eye.curve[p] = (float) Math.max(0.8, Math.min(3, curve));
            }
            if (off() > WRONG) failed = "moved";
        }

        /** So far off (out of 255) are the colours of the lesson when each place looks at them once more. */
        private float off() {
            float[] same = {1, 1, 1};
            long off = 0, count = 0;
            for (int p = 0; p < PLACES; p++) {
                if (eye.pixels[p].length == 0) continue;
                for (int c = 1; c < COLOURS.length; c++) {
                    int is = eye.colour(p, shown[c][p], same);
                    for (int bits = 0; bits < 24; bits += 8) {
                        off += Math.abs((is >> bits & 255) - (COLOURS[c] >> bits & 255));
                        count++;
                    }
                }
            }
            return (float) off / Math.max(1, count);
        }

        private double grey(float[] part) {
            double sum = 0;
            for (int k = 0; k < 3; k++) sum += part[0] * eye.mix[k][0] + part[1] * eye.mix[k][1] + part[2] * eye.mix[k][2];
            return Math.max(0.001, Math.min(0.99, sum / 3));
        }

        /** a * x = b for three unknowns and three right sides (Gauss with the largest element first). null: there is no answer. */
        static double[][] solve(double[][] a, double[][] b) {
            double[][] m = new double[3][6];
            for (int i = 0; i < 3; i++) {
                System.arraycopy(a[i], 0, m[i], 0, 3);
                System.arraycopy(b[i], 0, m[i], 3, 3);
            }
            for (int i = 0; i < 3; i++) {
                int best = i;
                for (int r = i; r < 3; r++) if (Math.abs(m[r][i]) > Math.abs(m[best][i])) best = r;
                double[] row = m[best];
                m[best] = m[i];
                m[i] = row;
                if (Math.abs(row[i]) < 1e-9) return null;
                for (int r = 0; r < 3; r++) {
                    if (r == i) continue;
                    double f = m[r][i] / m[i][i];
                    for (int c = i; c < 6; c++) m[r][c] -= f * m[i][c];
                }
            }
            double[][] x = new double[3][3];
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) x[i][k] = m[i][3 + k] / m[i][i];
            return x;
        }
    }
}
