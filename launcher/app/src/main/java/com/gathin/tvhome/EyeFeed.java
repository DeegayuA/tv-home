package com.gathin.tvhome;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Range;
import android.util.Size;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The pictures of a camera: the one in the TV's USB socket, or one in the home network. */
final class EyeFeed {
    /** Gets every picture, on the feed's own thread. The picture is only good until this returns.
     *  time: SystemClock.uptimeMillis(). */
    interface Watcher {
        void see(Eye.Picture picture, long time);
    }

    /** Why there are no pictures. NOTHING: they come, or it is too early to say. */
    enum Trouble { NOTHING, NO_CAMERA, NOT_ALLOWED, NO_ANSWER }

    private static final int AGAIN_MS = 3_000, SILENT_MS = 5_000;
    /** An address that gives a single picture is asked again after so long: not as often as it can answer. */
    private static final int ONCE_MS = 40;
    /** More pixels than this only cost time: the lights need few. */
    private static final int WIDEST = 1280, MOST = WIDEST * 720;

    private final Context ctx;
    private final String address;
    private final Watcher watcher;
    private volatile Trouble trouble = Trouble.NOTHING;
    /** At 0 the feed is closed. */
    private final CountDownLatch end = new CountDownLatch(1);
    /** Of the USB camera; null for one in the network. */
    private final Handler hand;

    /** Starts at once, and tries again by itself every few seconds until close().
     *  @param address of a camera in the network; "" for the camera at the TV's USB socket */
    EyeFeed(Context ctx, String address, Watcher watcher) {
        this.ctx = ctx.getApplicationContext();
        this.address = address;
        this.watcher = watcher;
        if (address.isEmpty()) {
            HandlerThread thread = new HandlerThread("EyeFeed");
            thread.start();
            hand = new Handler(thread.getLooper());
            hand.post(tries);
        } else {
            hand = null;
            new Thread(this::network, "EyeFeed").start();
        }
    }

    Trouble trouble() {
        return trouble;
    }

    /** For the main thread. No see() begins after it; one that runs may end. */
    void close() {
        end.countDown();
        if (hand != null) {
            hand.post(this::shut);
            // Not at once: a camera that is just being opened still comes to this thread, to be closed there.
            hand.postDelayed(hand.getLooper()::quitSafely, 10_000);
            return;
        }
        HttpURLConnection open = connection;
        if (open != null) new Thread(open::disconnect, "EyeFeed end").start();   // it may use the network: not on the main thread
    }

    private boolean closed() {
        return end.getCount() == 0;
    }

    // ---- the USB camera: everything on the thread of hand -------------------------------------------

    private interface Work {
        void run() throws CameraAccessException;
    }

    private final Runnable tries = () -> guard(this::open);
    private final Runnable silent = () -> again(Trouble.NO_ANSWER);
    private final Planes planes = new Planes();
    /** The last try to open it. An answer to an older one no longer counts. */
    private Opening opening;
    private CameraDevice device;
    private ImageReader reader;
    private Range<Integer> rate;

    /** A camera can be pulled out at any moment, and then every call to it can fail. */
    private void guard(Work work) {
        try {
            work.run();
        } catch (CameraAccessException | SecurityException | IllegalStateException | IllegalArgumentException e) {
            again(Trouble.NO_ANSWER);
        }
    }

    private void again(Trouble why) {
        shut();
        if (closed()) return;
        trouble = why;
        hand.postDelayed(tries, AGAIN_MS);
    }

    private void shut() {
        hand.removeCallbacks(tries);
        hand.removeCallbacks(silent);
        opening = null;
        if (device != null) device.close();
        device = null;
        if (reader != null) reader.close();
        reader = null;
    }

    @SuppressLint("MissingPermission")   // looked at before the camera is opened
    private void open() throws CameraAccessException {
        if (closed()) return;
        CameraManager manager = ctx.getSystemService(CameraManager.class);
        String id = null;
        for (String one : manager.getCameraIdList()) {
            Integer facing = manager.getCameraCharacteristics(one).get(CameraCharacteristics.LENS_FACING);
            boolean usb = facing != null && facing == CameraCharacteristics.LENS_FACING_EXTERNAL;
            if (id == null && plugged() || usb) id = one;
            if (usb) break;
        }
        if (id == null) {
            again(Trouble.NO_CAMERA);
            return;
        }
        // Only now: where no camera is plugged in, nobody has to be asked for a permission.
        if (ctx.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            again(Trouble.NOT_ALLOWED);
            return;
        }
        CameraCharacteristics about = manager.getCameraCharacteristics(id);
        StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size[] sizes = map == null ? null : map.getOutputSizes(ImageFormat.YUV_420_888);
        if (sizes == null || sizes.length == 0) throw new IllegalStateException("no sizes");
        int[][] all = new int[sizes.length][];
        for (int i = 0; i < all.length; i++) all[i] = new int[]{sizes[i].getWidth(), sizes[i].getHeight()};
        int[] size = size(all);
        rate = null;
        Range<Integer>[] rates = about.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (rates != null) for (Range<Integer> one : rates) {
            int more = rate == null ? 1 : one.getUpper().compareTo(rate.getUpper());
            if (more > 0 || more == 0 && one.getLower().compareTo(rate.getLower()) > 0) rate = one;
        }
        reader = ImageReader.newInstance(size[0], size[1], ImageFormat.YUV_420_888, 2);
        reader.setOnImageAvailableListener(this::arrived, hand);
        opening = new Opening();
        manager.openCamera(id, opening, hand);
        hand.postDelayed(silent, SILENT_MS);
    }

    /** A webcam is in a USB socket. Not every TV calls it an external camera, but without one the only camera is the TV's own:
     *  that one looks into the room and never at the screen, so it stays closed. */
    private boolean plugged() {
        UsbManager sockets = ctx.getSystemService(UsbManager.class);
        if (sockets == null) return false;
        for (UsbDevice one : sockets.getDeviceList().values()) {
            for (int i = 0; i < one.getInterfaceCount(); i++) {
                if (one.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_VIDEO) return true;
            }
        }
        return false;
    }

    private final class Opening extends CameraDevice.StateCallback {
        @Override
        public void onOpened(CameraDevice opened) {
            if (closed() || this != opening) {
                opened.close();
                return;
            }
            device = opened;
            guard(EyeFeed.this::start);
        }

        @Override
        public void onDisconnected(CameraDevice gone) {
            gone.close();
            if (this == opening) again(Trouble.NO_ANSWER);
        }

        @Override
        public void onError(CameraDevice broken, int error) {
            onDisconnected(broken);
        }
    }

    @SuppressWarnings("deprecation")   // the new way needs Android 9
    private void start() throws CameraAccessException {
        CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
        request.addTarget(reader.getSurface());
        if (rate != null) request.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, rate);
        CaptureRequest preview = request.build();
        device.createCaptureSession(Collections.singletonList(reader.getSurface()), new CameraCaptureSession.StateCallback() {
            @Override
            public void onConfigured(CameraCaptureSession session) {
                if (session.getDevice() == device) guard(() -> session.setRepeatingRequest(preview, null, hand));
            }

            @Override
            public void onConfigureFailed(CameraCaptureSession session) {
                if (session.getDevice() == device) again(Trouble.NO_ANSWER);
            }
        }, hand);
    }

    private void arrived(ImageReader from) {
        if (closed() || from != reader) return;
        long time = SystemClock.uptimeMillis();
        Image image = from.acquireLatestImage();
        if (image == null) return;
        try {
            planes.of(image);
            trouble = Trouble.NOTHING;
            watcher.see(planes, time);
        } finally {
            image.close();
        }
        hand.removeCallbacks(silent);
        hand.postDelayed(silent, SILENT_MS);
    }

    private abstract static class Sized implements Eye.Picture {
        int wide, high;

        @Override
        public int wide() {
            return wide;
        }

        @Override
        public int high() {
            return high;
        }
    }

    /** The picture as the camera gives it. Only the pixels that somebody asks for become colours. */
    private static final class Planes extends Sized {
        private final ByteBuffer[] data = new ByteBuffer[3];
        private final int[] row = new int[3], step = new int[3];

        void of(Image image) {
            wide = image.getWidth();
            high = image.getHeight();
            Image.Plane[] planes = image.getPlanes();
            for (int i = 0; i < 3; i++) {
                data[i] = planes[i].getBuffer();
                row[i] = planes[i].getRowStride();
                step[i] = planes[i].getPixelStride();
            }
        }

        private int part(int i, int x, int y) {
            return data[i].get(y * row[i] + x * step[i]) & 255;
        }

        @Override
        public int at(int x, int y) {
            return colour(part(0, x, y), part(1, x / 2, y / 2), part(2, x / 2, y / 2));
        }
    }

    // ---- a camera in the network: everything on a thread of its own ---------------------------------

    /** close() ends it from outside, so that nobody waits for a read. */
    private volatile HttpURLConnection connection;
    private final Pixels pixels = new Pixels();
    private Bitmap bitmap;

    private void network() {
        try {
            while (!closed()) {
                boolean some = watch();
                if (!some) trouble = Trouble.NO_ANSWER;
                end.await(some ? ONCE_MS : AGAIN_MS, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException e) {
            // Nobody interrupts this thread.
        }
    }

    /** One connection. true: it gave pictures and ended as it should, as an address with a single picture does. */
    private boolean watch() {
        HttpURLConnection c = null;
        try {
            URL url = new URL(address);
            c = (HttpURLConnection) url.openConnection();
            connection = c;
            c.setConnectTimeout(SILENT_MS);
            c.setReadTimeout(SILENT_MS);
            c.setUseCaches(false);
            c.setRequestProperty("Accept-Encoding", "identity");
            String user = url.getUserInfo();
            if (user != null) {
                byte[] plain = Uri.decode(user).getBytes(StandardCharsets.UTF_8);
                c.setRequestProperty("Authorization", "Basic " + Base64.encodeToString(plain, Base64.NO_WRAP));
            }
            Jpegs jpegs = new Jpegs(stream(c));
            boolean some = false;
            long shown = SystemClock.uptimeMillis();
            while (!closed() && jpegs.next()) {
                long time = SystemClock.uptimeMillis();
                // An old one is left out, but not all of them, should they come faster than they can be read. And not the first
                // one: an address with a single picture has no other.
                if (some && (jpegs.waiting() > jpegs.length || jpegs.behind()) && time - shown < 500) continue;
                if (!pixels(jpegs.picture, jpegs.length)) {
                    if (time - shown > SILENT_MS) return false;
                    continue;
                }
                if (closed()) break;
                some = true;
                shown = time;
                trouble = Trouble.NOTHING;
                watcher.see(pixels, time);
            }
            return some;
        } catch (IOException e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static InputStream stream(HttpURLConnection c) throws IOException {
        try {
            return c.getInputStream();
        } catch (IllegalArgumentException e) {   // a port or a name that cannot be
            throw new IOException(e);
        }
    }

    private boolean pixels(byte[] jpeg, int length) {
        BitmapFactory.Options how = new BitmapFactory.Options();
        how.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(jpeg, 0, length, how);
        if (how.outWidth <= 0) return false;
        how.inJustDecodeBounds = false;
        how.inSampleSize = 1;
        while (how.outWidth / how.inSampleSize > WIDEST) how.inSampleSize *= 2;
        how.inMutable = true;
        how.inBitmap = bitmap;
        try {
            bitmap = BitmapFactory.decodeByteArray(jpeg, 0, length, how);
        } catch (IllegalArgumentException e) {   // the old one does not fit
            how.inBitmap = null;
            bitmap = BitmapFactory.decodeByteArray(jpeg, 0, length, how);
        }
        if (bitmap == null) return false;
        pixels.wide = bitmap.getWidth();
        pixels.high = bitmap.getHeight();
        int count = pixels.wide * pixels.high;
        if (pixels.all.length != count) pixels.all = new int[count];
        bitmap.getPixels(pixels.all, 0, pixels.wide, 0, 0, pixels.wide, pixels.high);
        return true;
    }

    private static final class Pixels extends Sized {
        private int[] all = {};

        @Override
        public int at(int x, int y) {
            return all[y * wide + x] & 0xFFFFFF;
        }
    }

    // ---- plain functions (EyeFeedTest) --------------------------------------------------------------

    /** Takes one JPEG after the other out of a stream, whatever stands between them. */
    static final class Jpegs {
        private static final int LIMIT = 8 << 20;
        private final InputStream in;
        private final byte[] buffer = new byte[64 * 1024];
        private int at, filled;
        /** When next() gives up, and when a read last had to wait for the camera. In ns. */
        private long until, waited = System.nanoTime();
        /** The picture: its first length bytes. The next one overwrites it. */
        byte[] picture = new byte[256 * 1024];
        int length;

        Jpegs(InputStream in) {
            this.in = in;
        }

        /** Reads the next one into picture. false: the stream has ended. */
        boolean next() throws IOException {
            until = System.nanoTime() + SILENT_MS * 1_000_000L;
            try {
                do {
                    for (int three = 0; three != 0xFFD8FF; ) three = (three << 8 | take()) & 0xFFFFFF;
                    picture[0] = picture[2] = (byte) 0xFF;
                    picture[1] = (byte) 0xD8;
                    length = 3;
                } while (!walk());
                return true;
            } catch (EOFException e) {
                return false;
            }
        }

        /** From marker to marker, so that a small picture inside a segment does not count. false: this is no whole JPEG. */
        private boolean walk() throws IOException {
            int marker = marker();
            while (marker != 0xD9) {
                if (marker < 0xC0 || marker >= 0xD0 && marker <= 0xD8) return false;
                int size = keep() << 8 | keep();
                for (int i = 2; i < size; i++) keep();
                int next;
                do {   // after DA comes the picture itself, in which FF 00 and FF D0 to FF D7 are no markers
                    while (keep() != 0xFF) if (marker != 0xDA) return false;
                    next = marker();
                } while (marker == 0xDA && (next == 0 || next >= 0xD0 && next <= 0xD7));
                marker = next;
            }
            return true;
        }

        /** What follows an FF. There may be several of them. */
        private int marker() throws IOException {
            int one = keep();
            while (one == 0xFF) one = keep();
            return one;
        }

        private int keep() throws IOException {
            int one = take();
            if (length == LIMIT) throw new IOException("too long");
            if (length == picture.length) picture = Arrays.copyOf(picture, Math.min(LIMIT, 2 * length));
            picture[length++] = (byte) one;
            return one;
        }

        private int take() throws IOException {
            if (at == filled) fill();
            return buffer[at++] & 255;
        }

        private void fill() throws IOException {
            long start = System.nanoTime();
            int n = in.read(buffer);
            long now = System.nanoTime();
            if (n <= 0) throw new EOFException();
            if (now - until > 0) throw new SocketTimeoutException();
            if (now - start > 3_000_000) waited = now;
            at = 0;
            filled = n;
        }

        /** So many bytes are here already, after this picture. */
        int waiting() throws IOException {
            return filled - at + in.available();
        }

        /** No read had to wait for a while: more and more old pictures lie in the network's own buffers, which available()
         *  does not count. */
        boolean behind() {
            return System.nanoTime() - waited > 150_000_000;
        }
    }

    /** The size to ask the camera for, always the same one of the same sizes, as what was learnt is only right for one. */
    static int[] size(int[][] sizes) {
        int[] best = sizes[0];
        for (int[] one : sizes) {
            int count = one[0] * one[1], most = best[0] * best[1];
            boolean fits = count <= MOST, better;
            if (fits != most <= MOST) better = fits;
            else if (count != most) better = fits == count > most;
            else better = one[0] > best[0];
            if (better) best = one;
        }
        return best;
    }

    /** The colour (0xRRGGBB) of brightness and two differences, each 0 to 255, as in a JPEG. */
    static int colour(int y, int u, int v) {
        u -= 128;
        v -= 128;
        int r = y + (91881 * v + 32768 >> 16);
        int g = y - (22553 * u + 46802 * v + 32768 >> 16);
        int b = y + (116130 * u + 32768 >> 16);
        return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
    }

    private static int clamp(int part) {
        return Math.max(0, Math.min(255, part));
    }

    /** The whole address of what somebody typed, or "" when it is none. */
    static String address(String typed) {
        String all = typed.trim();
        for (int i = 0; i < all.length(); i++) if (Character.isWhitespace(all.charAt(i))) return "";
        if (!all.matches("[A-Za-z][A-Za-z0-9+.-]*://.*")) all = "http://" + all;
        int host = all.indexOf("://") + 3, path = host;
        String scheme = all.substring(0, host).toLowerCase(Locale.ROOT);
        if (!scheme.equals("http://") && !scheme.equals("https://")) return "";
        while (path < all.length() && all.charAt(path) != '/' && all.charAt(path) != '?') path++;
        if (path == host) return "";
        String rest = all.substring(path);
        // The usual apps for old phones (IP Webcam, DroidCam) have their pictures there.
        if (rest.isEmpty() || rest.equals("/")) rest = "/video";
        return scheme + all.substring(host, path) + rest;
    }
}
