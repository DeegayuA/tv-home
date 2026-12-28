package com.gathin.tvhome;

import android.os.Process;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Every LED of the strip behind the TV in its own colour: the one at the edge of the picture right in front of it. For
 * that the set-up (StripActivity) asks which LED sits at which corner of the TV.
 *
 * A soft movement runs through the colours (Move). They go to the controller as small packets (WLED's "realtime" over
 * UDP), up to 60 a second while anything moves and one a second while it does not. When none comes for a moment, the controller goes back to its own effect by itself.
 */
final class Strip {
    /** The colours around a picture (LightColors.edges), clockwise from its top left corner: so many along the top and
     *  the bottom, and along the left and the right. */
    static final int WIDE = 20, HIGH = 12, AROUND = 2 * (WIDE + HIGH);
    private static final int PORT = 21324, SECONDS = 3, MOST = 489;
    private static final long FADE_MS = 500L, CUT_MS = 200L, OFTEN_MS = 400L, CALM_MS = 900L, LEAST_MS = 60L, STILL_MS = 1_000L, TURN_MS = 40_000L, BETWEEN_MS = 3_000L, WATCH_MS = 3_000L,
            BETTER_MS = 60_000L, QUICK_TURN_MS = 6_000L;
    private static final float BEAT_MS = 800;
    /** So many times a second. By itself it begins with the first. */
    static final int[] SPEEDS = {60, 30, 20, 15, 10};
    /** The three parts of an LED are not equally strong: so white looks white on the wall. In per cent, from a film of a
     *  TV and the wall around it through one camera; every strip and wall differs a little, and MatchActivity changes them. */
    static final int[] EVEN = {100, 76, 60};
    static volatile int[] even = EVEN;
    /** How long the lights take from one colour to the next, by the choice in the settings, in ms. 0: Strip decides. */
    static final int[] SOFT = {0, 30, 600, 1_800};
    static volatile int soft;

    /** What moves. The colour of an LED stays the one of the picture; only sparks are lighter. */
    enum Move { AUTO, WAVES, RUN, FLOW, SPARKLE, STILL }

    /** A controller in the network, with the name it gives itself and its number of LEDs. */
    static final class Box {
        final String service, name, address;
        final int count;

        Box(String service, String name, String address, int count) {
            this.service = service;
            this.name = name;
            this.address = address;
            this.count = Math.max(1, count);
        }

        /** The same controller: with a new address, or found in another way. */
        boolean same(Box other) {
            return other.service.equals(service) || other.address.equals(address);
        }
    }

    /** More strips, which show the same colours as the one behind the TV. */
    volatile List<Box> others = Collections.emptyList();
    /** The page Lights shows what "by turns" means: every movement for some seconds only. */
    volatile boolean quick;
    /** The colours move with the sound of the TV (Beat) instead of by themselves. */
    volatile boolean music;
    private Move move = Move.STILL;
    private int speed;
    private Thread sender;
    private String address;
    /** Red, green and blue of every LED where the change begins. Not rounded: with 30 pictures a second one step of a soft
     *  change is less than 1, and the lights would never arrive. */
    private float[] from;
    private int[] to;
    private long since;
    private long fade;
    /** Packets go out. ending: the last colours stay until close(), so that somebody can dim them first. */
    private boolean open, ending;
    /** The light as a whole comes and goes softly (glow): from this part of it to that one. */
    private float dimFrom, dimTo;
    private long dimSince, dimMs = 1;

    /** The LEDs turn into these colours (0xRRGGBB, one each). fade: a new scene quickly, a small change softly; else at
     *  once. */
    synchronized void show(String address, int[] leds, boolean fade, Move move, int speed) {
        this.move = move;
        this.speed = speed;
        long now = System.nanoTime() / 1_000_000L;
        boolean dark = !open || dim(now) == 0;   // nobody sees the colours before these
        ending = false;
        from = fade && !dark && to != null && to.length == leds.length ? exact(now) : between(new float[3 * leds.length], leds, 1);
        to = leds;
        this.fade = !fade ? 1 : soft > 0 ? soft : fade(whole(from), leds, now - since);
        if (fade && now - dimSince < 2 * dimMs) this.fade = Math.max(this.fade, CALM_MS);   // while they come up
        since = now;
        this.address = address;
        if (sender == null) {
            sender = new Thread(this::send, "strip");
            sender.start();
        }
        notifyAll();
    }

    /** Not needed any longer: the last colours stay until close(). */
    synchronized void stop() {
        ending = to != null;
    }

    /** The controller's own effect again, unless show() has come since stop(). */
    synchronized void close() {
        if (!ending) return;
        to = null;
        open = ending = false;
        dimFrom = dimTo = 0;
        notifyAll();
    }

    /** From now on the LEDs show the colours of show(), but dark until glow(). */
    synchronized void open() {
        if (!open) dimFrom = dimTo = 0;
        open = true;
        notifyAll();
    }

    /** The light comes up, or goes down to nothing, in so many ms. */
    synchronized void glow(boolean up, long ms) {
        long now = System.nanoTime() / 1_000_000L;
        dimFrom = dim(now);
        dimTo = up ? 1 : 0;
        dimSince = now;
        dimMs = Math.max(1, ms);
        notifyAll();
    }

    /** Somebody wants the colours of show(). */
    synchronized boolean wanted() {
        return to != null && !ending;
    }

    /** They are on the wall, or on their way there. */
    synchronized boolean shines() {
        return open && dimTo > 0;
    }

    private float dim(long now) {
        return dimFrom + (dimTo - dimFrom) * ease((now - dimSince) / (float) dimMs);
    }

    /** Begins and ends softly. */
    static float ease(float part) {
        float p = Math.max(0, Math.min(1, part));
        return p * p * (3 - 2 * p);
    }

    /** The LEDs at this part of their light, as the eye sees it: half of it is a fifth of the power. */
    static int[] dimmed(int[] leds, float part) {
        if (part >= 1) return leds;
        double power = Math.pow(part, 2.2);
        int[] out = new int[leds.length];
        for (int i = 0; i < out.length; i++) out[i] = light(leds[i], power, i);
        return out;
    }

    private int[] at(long now) {
        return whole(exact(now));
    }

    private float[] exact(long now) {
        return between(from, to, Math.min(1f, (now - since) / (float) fade));
    }

    static float[] between(float[] from, int[] to, float part) {
        float[] out = new float[from.length];
        for (int i = 0; i < out.length; i++) out[i] = from[i] + ((to[i / 3] >> 16 - 8 * (i % 3) & 255) - from[i]) * part;
        return out;
    }

    /** What is added to a value before it is cut to a whole step: another part of a step for every LED, and always the same
     *  for it. Low lights have only a few steps, so LEDs next to each other share out what lies between two of them; and a
     *  picture that hardly changes moves only a few LEDs, one step each. */
    static double limit(int led) {
        return (led * 0.6180339887498949 + 0.5) % 1;
    }

    static int[] whole(float[] exact) {
        int[] out = new int[exact.length / 3];
        for (int i = 0; i < exact.length; i++) out[i / 3] = out[i / 3] << 8 | (int) (exact[i] + limit(i / 3));
        return out;
    }

    private void send() {
        // One step above BACKGROUND. From there on Android lets every wait end up to 40 ms late, to save power: the lights
        // never kept time, took the TV for busy, and went down from 60 pictures a second to 7.
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE);
        Pace pace = new Pace();
        Beat beat = null;
        float share = 0;   // how much of the music is in the lights: it comes and goes softly, too
        long before = 0;
        try (DatagramSocket line = new DatagramSocket()) {
            InetAddress to = null;
            String known = null;
            while (true) {
                int[] leds;
                String address;
                boolean moves;
                long began;
                float dim;
                synchronized (this) {
                    while (!open && this.to != null) wait();
                    began = System.nanoTime() / 1_000_000L;
                    address = this.address;
                    if (this.to == null) {
                        sender = null;
                        packet(line, InetAddress.getByName(address), new byte[]{4, 0});   // no longer waits for the next one
                        for (Box box : others) packet(line, InetAddress.getByName(box.address), new byte[]{4, 0});
                        return;
                    }
                    leds = at(began);
                    dim = dim(began);
                    moves = began - since < fade || began - dimSince < dimMs || move != Move.STILL;
                }
                if (!address.equals(known)) to = InetAddress.getByName(known = address);
                if (music && beat == null) beat = new Beat();
                boolean heard = beat != null && beat.hears();
                float step = Math.min(50, began - before) / BEAT_MS;   // before a picture that stood still is a long time ago
                share = Math.max(0, Math.min(1, share + (music && heard ? step : -step)));
                before = began;
                if (!music && beat != null && share == 0) {
                    beat.close();
                    beat = null;
                    heard = false;
                }
                moves |= heard;
                int[] calm = heard && share == 1 ? leds : moved(leds, move, began, quick ? QUICK_TURN_MS : TURN_MS);
                if (heard) {
                    leds = beat.show(leds, began);
                    for (int i = 0; share < 1 && i < leds.length; i++) leds[i] = mix(calm[i], leds[i], ease(share));
                } else {
                    leds = calm;
                }
                leds = dimmed(leds, dim);
                for (int first = 0; first < leds.length; first += MOST) packet(line, to, bytes(leds, first));
                for (Box box : others) {
                    int[] same = stretched(leds, box.count);
                    InetAddress there = InetAddress.getByName(box.address);
                    for (int first = 0; first < same.length; first += MOST) packet(line, there, bytes(same, first));
                }
                long frame = 1000L / (speed > 0 ? speed : pace.speed(began, moves));
                synchronized (this) {
                    if (this.to != null) wait(moves ? Math.max(1, began + frame - System.nanoTime() / 1_000_000L) : STILL_MS);
                }
            }
        } catch (IOException | InterruptedException | RuntimeException ended) {
            synchronized (this) {
                sender = null;
            }
        } finally {
            if (beat != null) beat.close();
        }
    }

    private static void packet(DatagramSocket line, InetAddress to, byte[] bytes) {
        try {
            line.send(new DatagramPacket(bytes, bytes.length, to, PORT));
        } catch (IOException noWifi) {   // the next one may arrive
        }
    }

    /** The lights have the lowest rank on the TV. When they come late, it is busy, as with a film in 4K: then they go
     *  slower, and after a minute without a delay faster again. */
    static final class Pace {
        private int step, frames;
        private long since = -1, late;

        /** @param now when this frame began, in ms, @param moves false: the next one comes much later */
        int speed(long now, boolean moves) {
            if (since < 0) since = late = now;
            if (!moves) {
                since = -1;
                frames = 0;
                return SPEEDS[step];
            }
            if (frames++ > 0 && now - since >= WATCH_MS) {
                double real = (now - since) / (double) (frames - 1), wanted = 1000.0 / SPEEDS[step];
                if (real > wanted * 1.35 && step < SPEEDS.length - 1) {
                    step++;
                    late = now;
                } else if (real > wanted * 1.35) {
                    late = now;
                } else if (step > 0 && now - late > BETTER_MS) {
                    step--;
                    late = now;
                }
                since = now;
                frames = 1;
            }
            return SPEEDS[step];
        }
    }

    // ---- plain functions (StripTest) --------------------------------------------------------------

    /** These colours with the movement of this moment. AUTO: one after the other, and they melt into each other. */
    static int[] moved(int[] leds, Move move, long ms) {
        return moved(leds, move, ms, TURN_MS);
    }

    private static int[] moved(int[] leds, Move move, long ms, long each) {
        if (move == Move.STILL) return leds;
        if (move != Move.AUTO) return one(leds, move, ms);
        Move[] turns = {Move.WAVES, Move.FLOW, Move.RUN, Move.SPARKLE};
        int turn = (int) (ms / each % turns.length);
        long left = each - ms % each;
        int[] out = one(leds, turns[turn], ms);
        if (left >= BETWEEN_MS) return out;
        int[] next = one(leds, turns[(turn + 1) % turns.length], ms);
        for (int i = 0; i < out.length; i++) out[i] = mix(out[i], next[i], 1 - left / (float) BETWEEN_MS);
        return out;
    }

    private static int[] one(int[] leds, Move move, long ms) {
        int n = leds.length;
        int[] out = new int[n];
        double time = ms % 3_600_000L / 1000.0, round = 2 * Math.PI;
        for (int i = 0; i < n; i++) {
            double at = (double) i / n;
            switch (move) {
                case WAVES:   // three wide waves one way, two the other
                    out[i] = light(leds[i], 0.85 + 0.09 * Math.sin(round * (3 * at - time / 5)) + 0.06 * Math.sin(round * (2 * at + time / 8)), i);
                    break;
                case RUN:   // two lights with soft tails, opposite each other
                    double behind = ((time / 7 - at) % 0.5 + 0.5) % 0.5 * 2;
                    out[i] = light(leds[i], 0.68 + 0.32 * Math.max(Math.pow(1 - behind, 3), Math.pow(Math.max(0, behind * 12 - 11), 2)), i);
                    break;
                case FLOW:   // the colours swing a little along the strip
                    double from = i + n * 0.035 * Math.sin(round * (time / 6 + at)) + n;
                    int left = (int) from;
                    out[i] = light(mix(leds[left % n], leds[(left + 1) % n], (float) (from - left)), 0.92 + 0.08 * Math.sin(round * (time / 4 + 4 * at)), i);
                    break;
                default:   // SPARKLE: now and then an LED flares up and fades
                    double life = time / 1.6 + (i * 7919 % 101) / 101.0;
                    boolean spark = Math.floorMod((i * 31 + (long) life) * 2654435761L >> 7, 14L) == 0;
                    double glow = spark ? Math.pow(Math.sin(Math.PI * (life - Math.floor(life))), 2) : 0;
                    int c = light(leds[i], 0.85, i);
                    out[i] = mix(c, mix(leds[i], full(leds[i]), 0.35f), (float) glow);
            }
        }
        return out;
    }

    /** The same colours on a strip with another number of LEDs. */
    static int[] stretched(int[] leds, int count) {
        int[] out = new int[count];
        for (int i = 0; i < count; i++) out[i] = leds[(int) ((long) i * leds.length / count)];
        return out;
    }

    /** From the settings, "red,green,blue" in per cent. Anything else: the usual ones, and so are the usual ones of before. */
    static int[] even(String saved) {
        String[] parts = saved == null ? new String[0] : saved.split(",");
        if (parts.length != 3 || saved.equals("100,96,79")) return EVEN;
        int[] out = new int[3];
        try {
            for (int k = 0; k < 3; k++) out[k] = Math.max(10, Math.min(100, Integer.parseInt(parts[k].trim())));
        } catch (NumberFormatException broken) {
            return EVEN;
        }
        return out;
    }

    /** Colours to try a setting on (as LightColors.edges): the rainbow around the TV, with dark and bright, pale and full places. */
    static int[] rainbow() {
        int[] out = new int[3 + AROUND];
        for (int i = 0; i < out.length; i++) {
            double at = 2 * Math.PI * (i < 3 ? i / 3.0 : (i - 3) / (double) AROUND), light = i < 3 ? 1 : 0.6 + 0.4 * Math.cos(4 * at), pale = 0.35 - 0.35 * Math.cos(5 * at);
            for (int k = 0; k < 3; k++) {
                double part = Math.max(0, Math.min(1, 0.5 + Math.cos(at - k * 2 * Math.PI / 3)));
                out[i] = out[i] << 8 | (int) Math.round(255 * light * (part + (1 - part) * pale));
            }
        }
        return out;
    }

    /** How long the change from these colours to those takes. */
    static long fade(int[] from, int[] to) {
        long change = 0, light = 1;
        for (int i = 0; i < to.length; i++) {
            for (int bits = 0; bits < 24; bits += 8) {
                int a = from[i] >> bits & 255, b = to[i] >> bits & 255;
                change += Math.abs(a - b);
                light += Math.max(a, b);
            }
        }
        return Math.max(CUT_MS, FADE_MS - (FADE_MS - CUT_MS) * 2 * change / light);   // half of the light is another: a cut
    }

    /** @param since the colours before these. In a video the next ones come at once: then the change has ended when they
     *  do, or the lights would lag behind the picture. */
    static long fade(int[] from, int[] to, long since) {
        long alone = fade(from, to);
        if (alone <= CUT_MS) alone = LEAST_MS;
        return since > OFTEN_MS ? alone : Math.min(alone, Math.max(LEAST_MS, since));
    }

    /** White, as bright as the strongest part of this colour. */
    static int full(int c) {
        int most = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255));
        return most << 16 | most << 8 | most;
    }

    static int light(int c, double part, int led) {
        int out = 0;
        for (int bits = 16; bits >= 0; bits -= 8) out = out << 8 | (int) Math.min(255, (c >> bits & 255) * part + limit(led));
        return out;
    }

    /** Until somebody has set it up: once around the TV, clockwise from the bottom left corner. */
    static int[] usual(int count) {
        return new int[]{count * 18 / 100, count / 2, count * 68 / 100, 0};
    }

    /**
     * Where every LED sits around the picture, 0 to AROUND clockwise from the top left corner; or null when nobody can
     * go round a TV like that. A side without LEDs, or a strip that begins in the middle of one, is no problem.
     *
     * @param corners the LED at the top left, top right, bottom right and bottom left corner
     */
    static float[] places(int count, int[] corners) {
        if (count < 4 || corners.length != 4) return null;
        int round = 0;
        for (int i = 0; i < 4; i++) {
            if (corners[i] < 0 || corners[i] >= count || corners[i] == corners[(i + 1) % 4]) return null;
            round += Math.floorMod(corners[(i + 1) % 4] - corners[i], count);
        }
        if (round != count && round != 3 * count) return null;   // clockwise, or the other way round
        int step = round == count ? 1 : -1;
        float[] out = new float[count];
        int[] marks = {0, WIDE, WIDE + HIGH, 2 * WIDE + HIGH, AROUND};
        for (int i = 0; i < 4; i++) {
            int length = Math.floorMod(step * (corners[(i + 1) % 4] - corners[i]), count);
            for (int k = 0; k < length; k++) {
                out[Math.floorMod(corners[i] + step * k, count)] = marks[i] + (marks[i + 1] - marks[i]) * (float) k / length;
            }
        }
        return out;
    }

    /** The LED nearest to the middle of the bottom of the picture. */
    static int bottom(float[] places) {
        int out = 0;
        float middle = WIDE + HIGH + WIDE / 2f;
        for (int i = 1; i < places.length; i++) if (Math.abs(places[i] - middle) < Math.abs(places[out] - middle)) out = i;
        return out;
    }

    /** The colours around the picture. Of a drawn scene only the left, the middle and the right one are known. */
    static int[] around(int[] colours) {
        if (colours.length == 3 + AROUND) return Arrays.copyOfRange(colours, 3, colours.length);
        int[] out = new int[AROUND];
        for (int i = 0; i < WIDE; i++) {
            float at = 2f * i / (WIDE - 1);
            out[i] = out[2 * WIDE + HIGH - 1 - i] = at < 1 ? mix(colours[0], colours[1], at) : mix(colours[1], colours[2], at - 1);
        }
        for (int i = 0; i < HIGH; i++) {
            out[WIDE + i] = colours[2];
            out[AROUND - 1 - i] = colours[0];
        }
        return out;
    }

    /** Less than this of 255 is off. */
    private static final double BLACK = 0.2;
    /** Black in the small pictures of a video goes up to here (of 2500 the most lay below 8, some at 16), and from twice
     *  as much on a dark colour is one. In between it fades. */
    private static final double DEEP = 12;

    static int[] leds(float[] places, int[] around, int percent) {
        return leds(places, around, percent, false);
    }

    /** The same colours, fuller (more than 1) or paler. The hue stays: where nothing pale is left, they get no fuller. */
    static int[] vivid(int[] colours, float full) {
        int[] out = new int[colours.length];
        for (int i = 0; i < out.length; i++) {
            int r = colours[i] >> 16 & 255, g = colours[i] >> 8 & 255, b = colours[i] & 255;
            float most = Math.max(r, Math.max(g, b)), least = Math.min(r, Math.min(g, b));   // most stays, so nothing gets darker or brighter
            float by = most > least ? Math.min(full, most / (most - least)) : 1;
            for (int part : new int[]{r, g, b}) out[i] = out[i] << 8 | Math.round(most - (most - part) * by);
        }
        return out;
    }

    /** The same colours as in the light of a lamp: with less green, and much less blue. */
    static int[] warm(int[] colours) {
        int[] out = new int[colours.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = colours[i] & 0xFF0000 | (colours[i] >> 8 & 255) * 9 / 10 << 8 | (colours[i] & 255) * 3 / 4;
        }
        return out;
    }

    /** The colour of every LED, ready for the strip. percent: how bright. strong: as HDR shows a picture, so dark parts
     *  of it are darker on the wall, and bright ones shine half as bright again.
     *  A dark colour has only a few steps between it and black. The LEDs next to each other share it out (limit), so the
     *  wall, where they mix, keeps the right colour. */
    static int[] leds(float[] places, int[] around, int percent, boolean strong) {
        int[] out = new int[places.length], even = Strip.even;
        for (int i = 0; i < out.length; i++) {
            float at = places[i] - 0.5f + around.length;   // the first colour is the middle of its piece of the edge
            int before = (int) at;
            int c = mix(around[before % around.length], around[(before + 1) % around.length], at - before);
            double most = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) / 255.0;
            double more = strong ? Math.min(0.4 + 1.1 * most, 100.0 / percent) : 1;
            more *= Math.max(0, Math.min(1, (most * 255 - DEEP) / DEEP));
            // Black stays black, without single dots. The colour as a whole decides: each part on its own would make a
            // dark brown red when the lights are low.
            boolean black = Math.pow(most, 2.2) * percent / 100 * more * 255 < BLACK;
            for (int k = 0; k < 3; k++) {
                double part = Math.pow((c >> 16 - 8 * k & 255) / 255.0, 2.2) * even[k] / 100 * percent / 100 * more;
                out[i] = out[i] << 8 | (black ? 0 : (int) Math.min(255, part * 255 + limit(i)));
            }
        }
        return out;
    }

    static int mix(int a, int b, float part) {
        int out = 0;
        for (int bits = 16; bits >= 0; bits -= 8) {
            int x = a >> bits & 255, y = b >> bits & 255;
            out = out << 8 | Math.round(x + (y - x) * part);
        }
        return out;
    }

    /** Between two colours, as much light all the way: mix() gets darker in the middle between red and blue. */
    static int blend(int a, int b, float part) {
        int out = 0;
        for (int bits = 16; bits >= 0; bits -= 8) {
            int x = a >> bits & 255, y = b >> bits & 255;
            out = out << 8 | (int) Math.round(Math.sqrt(x * x * (1 - part) + y * y * part));
        }
        return out;
    }

    /** Farther than this around the picture, in colours of AROUND, nothing moves from one picture to the next: it is another scene. */
    private static final double FAR = 8;

    /**
     * The colours between two pictures of a video in which something bright has moved, as a ball in the dark: its light
     * goes along the edge, instead of standing still and then jumping. Every bit of light takes the shortest way round.
     *
     * @param from both as LightColors.all()
     * @param part 0 to 1, from the first picture to the second
     * @return null when it is not the same light at another place: more than three times as much of it, another colour,
     *         or too far away
     */
    static int[] slide(int[] from, int[] to, float part) {
        if (from.length != 3 + AROUND || to.length != from.length) return null;
        double[][] a = new double[AROUND][3], b = new double[AROUND][3];
        double[] inA = new double[AROUND], inB = new double[AROUND], sumA = new double[3], sumB = new double[3];
        double allA = 0, allB = 0;
        for (int i = 0; i < AROUND; i++) {
            for (int k = 0; k < 3; k++) {
                int x = from[3 + i] >> 16 - 8 * k & 255, y = to[3 + i] >> 16 - 8 * k & 255;
                inA[i] += a[i][k] = x * x;   // light, see LightColors.average
                inB[i] += b[i][k] = y * y;
                sumA[k] += a[i][k];
                sumB[k] += b[i][k];
            }
            allA += inA[i];
            allB += inB[i];
        }
        if (allA < 5_000 || allB < 5_000 || Math.max(allA, allB) > 3 * Math.min(allA, allB)) return null;
        double other = 0, ahead = 0, way = 0;
        for (int k = 0; k < 3; k++) other += Math.abs(sumA[k] / allA - sumB[k] / allB);
        if (other > 0.2) return null;
        double[] lead = new double[AROUND];
        for (int i = 0; i < AROUND; i++) lead[i] = ahead += inA[i] / allA - inB[i] / allB;
        double[] sorted = lead.clone();
        Arrays.sort(sorted);
        double start = sorted[AROUND / 2];   // where the ring is cut open, so that all ways together are the shortest
        for (double l : lead) way += Math.abs(l - start);
        if (way > FAR) return null;

        int j = 0;
        double skip = ((-start) % 1 + 1) % 1;
        while (j < AROUND - 1 && skip >= inB[j] / allB) skip -= inB[j++] / allB;
        double room = inB[j] / allB - skip;
        double[][] light = new double[AROUND][3];
        for (int i = 0; i < AROUND; i++) {
            double left = inA[i] / allA;
            for (int tries = 0; left > 1e-9 && tries < 2 * AROUND; tries++) {
                if (room <= 1e-9) {
                    j = (j + 1) % AROUND;
                    room = inB[j] / allB;
                    continue;
                }
                double some = Math.min(left, room);
                double at = i + part * (Math.floorMod(j - i + AROUND / 2, AROUND) - AROUND / 2) + AROUND;
                int before = (int) at;
                for (int k = 0; k < 3; k++) {
                    double c = a[i][k] / inA[i] * some * allA * (1 - part) + b[j][k] / inB[j] * some * allB * part;
                    light[before % AROUND][k] += c * (before + 1 - at);
                    light[(before + 1) % AROUND][k] += c * (at - before);
                }
                left -= some;
                room -= some;
            }
        }
        int[] out = new int[from.length];
        for (int i = 0; i < 3; i++) out[i] = mix(from[i], to[i], part);
        for (int i = 0; i < AROUND; i++) {
            for (int k = 0; k < 3; k++) out[3 + i] = out[3 + i] << 8 | (int) Math.min(255, Math.round(Math.sqrt(light[i][k])));
        }
        return out;
    }

    /** One packet (DNRGB): the kind, for how many seconds it counts, the number of its first LED, and the colours. */
    static byte[] bytes(int[] leds, int first) {
        int count = Math.min(MOST, leds.length - first);
        byte[] out = new byte[4 + 3 * count];
        out[0] = 4;
        out[1] = SECONDS;
        out[2] = (byte) (first >> 8);
        out[3] = (byte) first;
        for (int i = 0; i < 3 * count; i++) out[4 + i] = (byte) (leds[first + i / 3] >> 16 - 8 * (i % 3));
        return out;
    }

    /** The address in what somebody typed, also when that is a whole link; or null. */
    static String host(String typed) {
        String host = typed.trim().replaceFirst("^[A-Za-z]+://", "").replaceFirst("[/:?#].*", "");
        return host.isEmpty() ? null : host;
    }

    /** "12,80,170,240", or null. */
    static int[] corners(String text) {
        try {
            return text == null ? null : Arrays.stream(text.split(",")).mapToInt(Integer::parseInt).toArray();
        } catch (NumberFormatException broken) {
            return null;
        }
    }
}
