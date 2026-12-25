package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.display.DisplayManager;
import android.net.ConnectivityManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Display;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * The lights behind the TV: LEDs on a WLED controller in the same Wi-Fi. A TV cannot look at the film it plays (copy
 * protection, HDMI), so Home sends the colours it knows: of its own picture, of the tile that was opened, or of a
 * YouTube video (TubeColours). The controller works out the movement, so a film costs the TV nothing: one small message
 * when something changes, and no timer. Nothing is written to the controller's memory; after a power cut it starts as
 * it always did.
 *
 * All methods are for the main thread and return at once. One background thread talks to the controller.
 */
final class Lights {
    static final String ON_KEY = "lights_on", BRIGHTNESS_KEY = "lights_brightness", WATCHING_KEY = "lights_watching";
    /** Learned by itself: the controller, and how its lights were before. */
    private static final String ADDRESS_KEY = "lights_address", NAME_KEY = "lights_name", BEFORE_KEY = "lights_before";
    /** The lights are dark because of this app, so the next picture lights them. When somebody else switched them off,
     *  a picture leaves them off. Kept in the settings, as the TV may end this app in standby. */
    private static final String DARK_KEY = "lights_dark";
    /** A picture sends its colours after this time: walking along the tiles is one message, not ten. */
    private static final long PICTURE_MS = 600L;
    private static final long PAUSE_MS = 2_000L, SEARCH_MS = 8_000L, SEARCH_AGAIN_MS = 60_000L;
    private static final int TIMEOUT_MS = 3_000, WIFI_SECONDS = 30, MAX_BYTES = 64 * 1024;
    /** In place of a message: put the lights back as they were. */
    private static final String BACK = "back";

    private static Lights instance;

    private final Context application;
    private final SharedPreferences settings;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor(work -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        work.run();
    }, "lights"));
    private final Runnable picture = () -> show(false);
    /** Home's colours (warm until its first picture), and those of the app that was opened last or null. */
    private int[] home = LightColors.rich(new int[3], 3), app;
    private boolean watching;
    private volatile boolean asleep;
    /** The newest message that is not delivered yet; an older one is forgotten. */
    private final AtomicReference<String> wanted = new AtomicReference<>();
    private volatile long searchedAt = -SEARCH_AGAIN_MS;
    private String sent;   // background thread

    private Lights(Context application) {
        this.application = application;
        settings = application.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }

    static synchronized Lights of(Context ctx) {
        if (instance == null) instance = new Lights(ctx.getApplicationContext());
        return instance;
    }

    boolean on() {
        return settings.getBoolean(ON_KEY, false);
    }

    /** On remembers how the lights are now and shows the colours; off puts the lights back. */
    void setOn(boolean on) {
        settings.edit().putBoolean(ON_KEY, on).apply();
        searchedAt = -SEARCH_AGAIN_MS;   // somebody is looking at the lights
        if (on) show(true);
        else send(BACK);
    }

    /** Another brightness, or another choice for films. */
    void changed() {
        show(false);
    }

    /** Home or the screen saver shows a picture with these colours. null: it still is the last one. */
    void home(int[] colours) {
        if (colours != null) home = colours;
        watching = false;
        main.removeCallbacks(picture);
        if (on()) main.postDelayed(picture, PICTURE_MS);
    }

    /** An app or a TV input was opened. null: the screen saver over it has ended, or the settings show what it will
     *  look like; that alone does not switch the lights on. */
    void app(int[] colours) {
        if (colours != null) app = colours;
        watching = true;
        main.removeCallbacks(picture);
        show(colours != null);
    }

    /** false: the TV goes to standby. true: it is back, and so are the lights. */
    void screen(boolean awake) {
        asleep = !awake;
        main.removeCallbacks(picture);
        if (awake) {
            show(true);
        } else if (on()) {
            settings.edit().putBoolean(DARK_KEY, true).apply();
            send(OFF);
        }
    }

    /** The controller's name and its number of LEDs, or null when none answers. Takes up to 20 seconds then. */
    void status(Consumer<String> done) {
        network.execute(() -> {
            String info = ask("/json/info", null), text = null;
            if (info == null && search()) info = ask("/json/info", null);
            if (info != null) {
                try {
                    JSONObject answer = new JSONObject(info);
                    text = LauncherLocale.wrap(application).getString(R.string.lights_found,
                            answer.getString("name"), answer.getJSONObject("leds").getInt("count"));
                } catch (JSONException ignored) {   // another device has this address now
                }
            }
            String found = text;
            main.post(() -> done.accept(found));
        });
    }

    /** @param light also when somebody switched the lights off by hand. */
    private void show(boolean light) {
        // Some TCL firmware does not tell an app that the screen is on again (see ClockRefresh): look at it.
        asleep = asleep && application.getSystemService(DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY).getState() != Display.STATE_ON;
        if (!on() || asleep) return;
        String look = watching ? settings.getString(WATCHING_KEY, "colours") : "colours";
        if (light && !look.equals("off")) settings.edit().putBoolean(DARK_KEY, true).apply();
        send(message(settings.getBoolean(DARK_KEY, false), settings.getInt(BRIGHTNESS_KEY, 50), look,
                watching && app != null ? app : home));
    }

    private void send(String message) {
        wanted.set(message);
        network.execute(() -> deliver(message));
    }

    // ---- network ----------------------------------------------------------------------------------

    private void deliver(String message) {
        if (!message.equals(wanted.get())) return;   // delivered already, or a newer one waits: no queue for a dead controller
        ConnectivityManager wifi = application.getSystemService(ConnectivityManager.class);
        for (int i = 0; i < WIFI_SECONDS && wifi.getActiveNetwork() == null; i++) SystemClock.sleep(1000L);   // after standby
        if (tell()) return;
        if (settings.contains(ADDRESS_KEY)) {   // it was busy, or the Wi-Fi is not quite there yet
            SystemClock.sleep(PAUSE_MS);
            if (tell()) return;
        }
        if (SystemClock.elapsedRealtime() - searchedAt < SEARCH_AGAIN_MS || search() && tell()) return;
        // Switched off in the settings, and gone: the next search may find a new controller in its place.
        if (BACK.equals(wanted.get())) settings.edit().remove(NAME_KEY).apply();
    }

    /** Delivers the newest message; false when the controller does not answer. */
    private boolean tell() {
        String message = wanted.get(), before = settings.getString(BEFORE_KEY, null);
        boolean back = message.equals(BACK), switches = message.startsWith("{\"on\":");
        String look = message.substring(Math.max(0, message.indexOf("\"seg\"")));   // the same one is not sent twice
        // For a film the lights only go off when they are on: else somebody switched them off, and Home leaves them so.
        boolean filmOff = message.equals(OFF) && !asleep, needed = back ? before != null : switches || !look.equals(sent);
        if (needed && (before == null || filmOff)) {
            String now = ask("/json/state", null);
            if (now == null) return false;
            if (before == null) settings.edit().putString(BEFORE_KEY, now).apply();
            needed = !filmOff || now.startsWith("{\"on\":true");
        }
        if (needed) {
            if (ask("/json/state", back ? asBefore(before) : message) == null) return false;
            sent = look;
            if (switches) settings.edit().putBoolean(DARK_KEY, message.equals(OFF)).apply();
        }
        if (back) settings.edit().remove(BEFORE_KEY).remove(DARK_KEY).apply();
        wanted.compareAndSet(message, null);
        return true;
    }

    /** Looks for a WLED controller in the network and remembers it: always the same one, in a home with several. */
    private boolean search() {
        searchedAt = SystemClock.elapsedRealtime();
        NsdManager nsd = null;
        BlockingQueue<NsdServiceInfo> found = new LinkedBlockingQueue<>(), resolved = new LinkedBlockingQueue<>();
        NsdManager.DiscoveryListener listener = new NsdManager.DiscoveryListener() {
            @Override public void onServiceFound(NsdServiceInfo service) { found.add(service); }
            @Override public void onServiceLost(NsdServiceInfo service) { }
            @Override public void onDiscoveryStarted(String type) { }
            @Override public void onDiscoveryStopped(String type) { }
            @Override public void onStartDiscoveryFailed(String type, int error) { }
            @Override public void onStopDiscoveryFailed(String type, int error) { }
        };
        try {
            nsd = application.getSystemService(NsdManager.class);   // not on the main thread: it connects first
            nsd.discoverServices("_wled._tcp.", NsdManager.PROTOCOL_DNS_SD, listener);
            String known = settings.getString(NAME_KEY, null);
            NsdServiceInfo service;
            do {   // ponytail: a new home takes the first one that answers; a choice when somebody has two
                service = found.poll(SEARCH_MS, TimeUnit.MILLISECONDS);
                if (service == null) return false;
            } while (known != null && !known.equals(service.getServiceName()));
            nsd.resolveService(service, new NsdManager.ResolveListener() {
                @Override public void onServiceResolved(NsdServiceInfo answer) { resolved.add(answer); }
                @Override public void onResolveFailed(NsdServiceInfo answer, int error) { }
            });
            NsdServiceInfo answer = resolved.poll(SEARCH_MS, TimeUnit.MILLISECONDS);
            if (answer == null) return false;
            settings.edit().putString(ADDRESS_KEY, answer.getHost().getHostAddress())
                    .putString(NAME_KEY, service.getServiceName()).apply();
            return true;
        } catch (InterruptedException | RuntimeException e) {   // no such service on this TV
            return false;
        } finally {
            try {
                nsd.stopServiceDiscovery(listener);
            } catch (RuntimeException ignored) {   // it never started
            }
        }
    }

    /**
     * One question (POST with a body, else GET) and the answer, or null. By hand, as Android blocks HttpURLConnection
     * without encryption, which the controller does not have. HTTP/1.0: the answer ends when the line closes.
     */
    private String ask(String path, String body) {
        String address = settings.getString(ADDRESS_KEY, null);
        if (address == null) return null;
        String question = body == null ? "GET " + path + " HTTP/1.0\r\n\r\n"
                : "POST " + path + " HTTP/1.0\r\nContent-Type: application/json\r\nContent-Length: "
                        + body.getBytes(StandardCharsets.UTF_8).length + "\r\n\r\n" + body;
        try (Socket line = new Socket()) {
            line.connect(new InetSocketAddress(address, 80), TIMEOUT_MS);
            line.setSoTimeout(TIMEOUT_MS);
            line.getOutputStream().write(question.getBytes(StandardCharsets.UTF_8));
            InputStream in = line.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; out.size() < MAX_BYTES && (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            String answer = out.toString("UTF-8");
            int head = answer.indexOf("\r\n\r\n");
            return answer.matches("(?s)HTTP/1\\.\\d 200 .*") && head > 0 ? answer.substring(head + 4) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ---- the controller's language (LightColorsTest) ----------------------------------------------

    /** tt: fade for three seconds. nn: do not tell other WLED lamps in the house. */
    private static final String FADE = "\"tt\":30,\"bs\":0,\"udpn\":{\"nn\":true}";
    private static final String OFF = "{\"on\":false," + FADE + "}";
    /** Effect "Running" with a gradient: a soft wave between the middle colour and the two others that takes 44
     *  seconds. No gap, no edge, no change of brightness as a whole; three times the same colour stands still. */
    private static final String FLOW = "\"fx\":15,\"sx\":3,\"ix\":4,\"pal\":4";
    /** Effect "Pixelwave": the controller hears the TV, and the loudness runs along the strip as soft waves. The strip
     *  as a whole hardly changes, so nothing flashes. Above ix 64 loud sounds overflow and flicker. */
    private static final String SOUND = "\"fx\":129,\"sx\":160,\"ix\":64,\"pal\":2";
    /** Neutral on the wall: such LEDs are bluish with all three parts alike. Not full, as white needs the most power.
     *  Every strip differs a little: this is the place to correct it. */
    private static final int WHITE = 0xB2AB8C;

    /**
     * What the controller has to do. on: switch the lights on as well; without it dark lights stay dark. mi: the strip
     * is mirrored, so its two ends always meet in the same colour, wherever its first LED is.
     */
    static String message(boolean on, int percent, String look, int[] colours) {
        if (look.equals("off")) return OFF;
        boolean sound = look.equals("sound");
        int[] c = look.equals("white") ? new int[]{WHITE, WHITE, WHITE}
                : sound ? new int[]{level(colours[0], 255), level(colours[1], 120), colours[2]}   // loud, quiet, not used
                : colours;
        return "{" + (on ? "\"on\":true,\"bri\":255," : "") + FADE + ",\"seg\":{\"id\":0,\"mi\":true,\"bri\":" + percent * 255 / 100
                + String.format(Locale.ROOT, ",\"col\":[\"%06X\",\"%06X\",\"%06X\"],", c[0] & 0xFFFFFF, c[1] & 0xFFFFFF, c[2] & 0xFFFFFF)
                + (sound ? SOUND : FLOW) + "}}";
    }

    /** The colour with its strongest part at top (of 255). */
    private static int level(int colour, int top) {
        int r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255, most = Math.max(1, Math.max(r, Math.max(g, b)));
        return r * top / most << 16 | g * top / most << 8 | b * top / most;
    }

    /** The controller's own answer about its state, as a message that fades back to it. */
    static String asBefore(String state) {
        return state.replaceFirst("\\{", "{\"tt\":30,").replace("\"udpn\":{", "\"udpn\":{\"nn\":true,");
    }
}
