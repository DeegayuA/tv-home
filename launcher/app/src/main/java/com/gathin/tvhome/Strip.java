package com.gathin.tvhome;

import android.os.Process;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Arrays;

/**
 * Every LED of the strip behind the TV in its own colour: the one at the edge of the picture right in front of it. For
 * that the set-up (StripActivity) asks which LED sits at which corner of the TV.
 *
 * The colours go to the controller as small packets (WLED's "realtime" over UDP), 25 a second while they change and one
 * a second while they do not. When none comes for a moment, the controller goes back to its own effect by itself.
 */
final class Strip {
    /** The colours around a picture (LightColors.edges), clockwise from its top left corner: so many along the top and
     *  the bottom, and along the left and the right. */
    static final int WIDE = 20, HIGH = 12, AROUND = 2 * (WIDE + HIGH);
    private static final int PORT = 21324, SECONDS = 3, MOST = 489;
    private static final long FRAME_MS = 40L, FADE_MS = 1_000L, STILL_MS = 1_000L;
    /** The three parts of an LED are not equally strong: so white looks white on the wall. */
    private static final float[] EVEN = {1f, 0.96f, 0.79f};

    private Thread sender;
    private String address;
    private int[] from, to;
    private long since;
    private long fade;

    /** The LEDs turn into these colours (0xRRGGBB, one each). fade: within a second, else at once. */
    synchronized void show(String address, int[] leds, boolean fade) {
        long now = System.nanoTime() / 1_000_000L;
        from = fade && to != null && to.length == leds.length ? at(now) : leds;
        to = leds;
        since = now;
        this.fade = fade ? FADE_MS : 1;
        this.address = address;
        if (sender == null) {
            sender = new Thread(this::send, "strip");
            sender.start();
        }
        notifyAll();
    }

    /** The controller's own effect again. */
    synchronized void stop() {
        to = null;
        notifyAll();
    }

    private int[] at(long now) {
        float part = Math.min(1f, (now - since) / (float) fade);
        int[] out = new int[to.length];
        for (int i = 0; i < out.length; i++) out[i] = mix(from[i], to[i], part);
        return out;
    }

    private void send() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        try (DatagramSocket line = new DatagramSocket()) {
            while (true) {
                int[] leds;
                String address;
                boolean moves;
                synchronized (this) {
                    address = this.address;
                    if (to == null) {
                        sender = null;
                        packet(line, address, new byte[]{4, 0});   // no longer waits for the next one
                        return;
                    }
                    long now = System.nanoTime() / 1_000_000L;
                    leds = at(now);
                    moves = now - since < fade;
                }
                for (int first = 0; first < leds.length; first += MOST) packet(line, address, bytes(leds, first));
                synchronized (this) {
                    if (to != null) wait(moves ? FRAME_MS : STILL_MS);
                }
            }
        } catch (IOException | InterruptedException | RuntimeException ended) {
            synchronized (this) {
                sender = null;
            }
        }
    }

    private static void packet(DatagramSocket line, String address, byte[] bytes) {
        try {
            line.send(new DatagramPacket(bytes, bytes.length, InetAddress.getByName(address), PORT));
        } catch (IOException noWifi) {   // the next one may arrive
        }
    }

    // ---- plain functions (StripTest) --------------------------------------------------------------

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
                out[Math.floorMod(corners[i] + step * k, count)] = marks[i] + (marks[i + 1] - marks[i]) * (k + 0.5f) / length;
            }
        }
        return out;
    }

    /** The colour of every LED, ready for the strip. percent: how bright. */
    static int[] leds(float[] places, int[] around, int percent) {
        int[] out = new int[places.length];
        for (int i = 0; i < out.length; i++) {
            float at = places[i] - 0.5f + around.length;   // the first colour is the middle of its piece of the edge
            int left = (int) at;
            int c = mix(around[left % around.length], around[(left + 1) % around.length], at - left);
            for (int k = 0; k < 3; k++) {
                double part = Math.pow((c >> 16 - 8 * k & 255) / 255.0, 2.2) * EVEN[k] * percent / 100;
                out[i] = out[i] << 8 | (int) Math.round(part * 255);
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

    /** "12,80,170,240", or null. */
    static int[] corners(String text) {
        try {
            return text == null ? null : Arrays.stream(text.split(",")).mapToInt(Integer::parseInt).toArray();
        } catch (NumberFormatException broken) {
            return null;
        }
    }
}
