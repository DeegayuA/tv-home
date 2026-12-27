package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class EyeFeedTest {
    /** A small picture inside the EXIF part, FF 00 and FF D0 in the data, and a second part as progressive pictures have it. */
    private static final byte[] JPEG = bytes(0xFF, 0xD8,
            0xFF, 0xE1, 0, 12, 0xFF, 0xD8, 0xFF, 0xDB, 0, 2, 0xFF, 0xD9, 1, 2,
            0xFF, 0xFF, 0xDB, 0, 4, 5, 6,
            0xFF, 0xDA, 0, 3, 7, 1, 0xFF, 0, 2, 0xFF, 0xD0, 3,
            0xFF, 0xC4, 0, 4, 0xFF, 0xD9,
            0xFF, 0xDA, 0, 3, 7, 4, 5,
            0xFF, 0xD9);
    private static final byte[] OTHER = bytes(0xFF, 0xD8, 0xFF, 0xDA, 0, 2, 9, 0xFF, 0xD9);

    private static byte[] bytes(int... all) {
        byte[] out = new byte[all.length];
        for (int i = 0; i < all.length; i++) out[i] = (byte) all[i];
        return out;
    }

    private static byte[] join(byte[]... all) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] one : all) out.write(one, 0, one.length);
        return out.toByteArray();
    }

    private static byte[] part(byte[] jpeg) {
        String head = "\r\n--some mark\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length + "\r\n\r\n";
        return join(head.getBytes(StandardCharsets.US_ASCII), jpeg);
    }

    /** Gives at most so many bytes for one read, as a network does. */
    private static EyeFeed.Jpegs jpegs(byte[] all, int most) {
        InputStream in = new ByteArrayInputStream(all) {
            @Override
            public synchronized int read(byte[] to, int from, int count) {
                return super.read(to, from, Math.min(count, most));
            }
        };
        return new EyeFeed.Jpegs(in);
    }

    private static void next(byte[] wanted, EyeFeed.Jpegs jpegs) throws IOException {
        assertTrue(jpegs.next());
        assertArrayEquals(wanted, Arrays.copyOf(jpegs.picture, jpegs.length));
    }

    @Test
    public void takesWholePicturesOutOfAStream() throws IOException {
        for (int most : new int[]{1, 3, 7, 100_000}) {
            EyeFeed.Jpegs jpegs = jpegs(join(part(JPEG), part(OTHER), part(JPEG)), most);
            next(JPEG, jpegs);
            assertEquals(part(OTHER).length + part(JPEG).length, jpegs.waiting());
            next(OTHER, jpegs);
            next(JPEG, jpegs);
            assertEquals(0, jpegs.waiting());
            assertFalse(jpegs.next());
        }
    }

    @Test
    public void takesASinglePicture() throws IOException {
        EyeFeed.Jpegs jpegs = jpegs(JPEG, 10);
        next(JPEG, jpegs);
        assertFalse(jpegs.next());
    }

    @Test
    public void aCutOffPictureDoesNotCount() throws IOException {
        assertFalse(jpegs(Arrays.copyOf(JPEG, JPEG.length - 1), 10).next());
        assertFalse(jpegs(new byte[0], 10).next());
        // Zeros where a marker has to be: the next whole one counts.
        next(OTHER, jpegs(join(bytes(0xFF, 0xD8, 0xFF, 0xDB, 0, 2, 0, 0, 0), OTHER), 10));
    }

    @Test
    public void aLongPictureStaysWhole() throws IOException {
        byte[] data = new byte[700_000];
        Arrays.fill(data, (byte) 0x55);
        byte[] big = join(bytes(0xFF, 0xD8, 0xFF, 0xDA, 0, 2), data, bytes(0xFF, 0xD9));
        EyeFeed.Jpegs jpegs = jpegs(join(big, OTHER), 8192);
        next(big, jpegs);
        next(OTHER, jpegs);
    }

    @Test(expected = IOException.class)
    public void aPictureWithoutAnEndIsGivenUp() throws IOException {
        jpegs(join(bytes(0xFF, 0xD8, 0xFF, 0xDA, 0, 2), new byte[9 << 20]), 65_536).next();
    }

    @Test
    public void choosesTheSize() {
        int[] hd = {1280, 720}, vga = {640, 480}, full = {1920, 1080}, square = {960, 960};
        assertArrayEquals(hd, EyeFeed.size(new int[][]{full, vga, hd}));
        assertArrayEquals(hd, EyeFeed.size(new int[][]{square, hd, vga}));
        assertArrayEquals(hd, EyeFeed.size(new int[][]{hd, square, vga}));
        assertArrayEquals(vga, EyeFeed.size(new int[][]{full, vga}));
        assertArrayEquals(full, EyeFeed.size(new int[][]{{3840, 2160}, full, {2560, 1440}}));
    }

    @Test
    public void makesColours() {
        near(0xFFFFFF, EyeFeed.colour(255, 128, 128));
        near(0x000000, EyeFeed.colour(0, 128, 128));
        near(0xFF0000, EyeFeed.colour(76, 85, 255));
        near(0x00FF00, EyeFeed.colour(150, 44, 21));
        near(0x0000FF, EyeFeed.colour(29, 255, 107));
    }

    private static void near(int wanted, int colour) {
        assertEquals(0, colour >>> 24);
        for (int shift = 0; shift <= 16; shift += 8) assertEquals(wanted >> shift & 255, colour >> shift & 255, 2);
    }

    @Test
    public void completesAnAddress() {
        assertEquals("http://192.0.2.5:8080/video", EyeFeed.address(" 192.0.2.5:8080 "));
        assertEquals("http://192.0.2.5:8080/video", EyeFeed.address("192.0.2.5:8080/"));
        assertEquals("https://192.0.2.5/video", EyeFeed.address("HTTPS://192.0.2.5"));
        assertEquals("http://name:word@192.0.2.5/live.mjpg", EyeFeed.address("http://name:word@192.0.2.5/live.mjpg"));
        assertEquals("http://192.0.2.5:8080/?action=stream", EyeFeed.address("192.0.2.5:8080/?action=stream"));   // mjpg-streamer
        assertEquals("http://192.0.2.5/a?b=http://c", EyeFeed.address("192.0.2.5/a?b=http://c"));
    }

    @Test
    public void refusesWhatIsNoAddress() {
        for (String typed : new String[]{"", "  ", "http://", "/video", "192.0.2.5 8080", "a\tb", "rtsp://192.0.2.5/live"}) {
            assertEquals("", EyeFeed.address(typed));
        }
    }
}
