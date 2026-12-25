package com.gathin.tvhome;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class VideoServerTest {
    private static final String PAGE = "<!doctype html><p>The page</p>";

    @Rule public final TemporaryFolder home = new TemporaryFolder();
    /** Not in "home": nothing may appear there. */
    @Rule public final TemporaryFolder notes = new TemporaryFolder();
    private final AtomicInteger changes = new AtomicInteger();
    private File dir;
    private FilmRules rules;
    private VideoServer server;

    @Before public void start() throws IOException {
        dir = new File(home.getRoot(), "films");
        rules = new FilmRules(new File(notes.getRoot(), "rules"));
        start(0);
    }

    private void start(long keepFree) throws IOException {
        server = new VideoServer(dir, keepFree, PAGE.getBytes(StandardCharsets.UTF_8), changes::incrementAndGet, rules);
        server.start();
    }

    @After public void stop() {
        server.stop();
    }

    private Socket open() throws IOException {
        Socket socket = new Socket("127.0.0.1", server.port());
        socket.setSoTimeout(10_000);
        return socket;
    }

    private static byte[] film(int size) {
        byte[] film = new byte[size];
        new Random(size).nextBytes(film);
        return film;
    }

    /** Sends exactly this and returns the whole answer. */
    private String ask(String request, byte[] body) throws IOException {
        try (Socket socket = open()) {
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.write(body);
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream answer = new ByteArrayOutputStream();
            for (int c; (c = in.read()) >= 0; ) answer.write(c);
            return new String(answer.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String ask(String method, String path, byte[] body) throws IOException {
        return ask(method + " " + path + " HTTP/1.1\r\nHost: 127.0.0.1:" + server.port() + "\r\nContent-Length: " + body.length
                + "\r\n\r\n", body);
    }

    private String get(String path) throws IOException {
        return ask("GET", path, new byte[0]);
    }

    private String put(String name, byte[] film) throws IOException {
        return ask("PUT", "/" + server.code() + "/file?name=" + name, film);
    }

    private String post(String what, String name, String to) throws IOException {
        return ask("POST", "/" + server.code() + "/" + what + "?name=" + name + "&to=" + to, new byte[0]);
    }

    private void there(String... names) throws IOException {
        for (String name : names) Files.write(new File(dir, name).toPath(), name.getBytes(StandardCharsets.UTF_8));
    }

    private static void says(String status, String answer) {
        assertTrue(answer, answer.startsWith("HTTP/1.1 " + status + " "));
    }

    private void holds(String... names) {
        String[] there = dir.list();
        Arrays.sort(there);
        assertEquals(Arrays.toString(names), Arrays.toString(there));
        assertArrayEquals("outside the folder", new String[]{"films"}, home.getRoot().list());
    }

    @Test public void thePage() throws IOException {
        assertTrue(server.code(), server.code().matches("[1-9][0-9]{3}"));
        String answer = get("/" + server.code() + "/");
        says("200", answer);
        assertTrue(answer, answer.endsWith("\r\n\r\n" + PAGE));
        assertTrue(answer, answer.contains("Content-Type: text/html") && answer.contains("Content-Security-Policy: default-src 'none'"));
        assertTrue(get("/" + server.code()).endsWith(PAGE));   // typed without the last stroke
        says("404", get("/" + server.code() + "/other"));
        says("404", ask("POST", "/" + server.code() + "/list", new byte[0]));
    }

    @Test public void aFilmArrivesAndIsDeleted() throws IOException {
        byte[] film = film(3_000_000);
        String answer = put("A%20%26%20B%20(2024).MKV", film);
        says("200", answer);
        assertTrue(answer, answer.contains("{\"name\":\"A & B (2024).MKV\",\"size\":3000000,\"date\":"));
        assertArrayEquals(film, Files.readAllBytes(new File(dir, "A & B (2024).MKV").toPath()));
        put("A%20%26%20B%20(2024).MKV", film(10));   // the name is taken
        holds("A & B (2024) (2).MKV", "A & B (2024).MKV");
        assertEquals(2, changes.get());

        says("200", ask("DELETE", "/" + server.code() + "/file?name=A%20%26%20B%20(2024).MKV", new byte[0]));
        holds("A & B (2024) (2).MKV");
        assertEquals(3, changes.get());
        says("404", ask("DELETE", "/" + server.code() + "/file?name=A%20%26%20B%20(2024).MKV", new byte[0]));
        assertEquals(3, changes.get());
    }

    @Test public void onlyFilmsAreListedAndDeleted() throws IOException {
        for (String name : new String[]{"old \"cut\".mp4", "photo.jpg", ".hidden.mp4", "film.mkv.txt", "half.part.mkv"}) {
            Files.write(new File(dir, name).toPath(), new byte[1]);
        }
        new File(home.getRoot(), "films/folder.mkv").mkdir();
        Files.write(new File(home.getRoot(), "above.mkv").toPath(), new byte[1]);
        String list = get("/" + server.code() + "/list");
        assertTrue(list, list.contains("{\"free\":") && list.contains("\"new\":\"keep\",\"files\":[{\"name\":\"old \\\"cut\\\".mp4\",\"size\":1,\"date\":"));
        assertEquals(list, 1, list.split("\"name\"").length - 1);
        for (String name : new String[]{"photo.jpg", ".hidden.mp4", "half.part.mkv", "folder.mkv", "../above.mkv", "%2e%2e%2fabove.mkv", ""}) {
            says("404", ask("DELETE", "/" + server.code() + "/file?name=" + name, new byte[0]));
        }
        assertEquals(6, dir.list().length);
        assertTrue(new File(home.getRoot(), "above.mkv").exists());
        assertEquals(0, changes.get());
    }

    @Test public void nothingEverLandsOutsideTheFolder() throws IOException {
        for (String name : new String[]{"../a.mkv", "%2e%2e%2fa.mkv", "/etc/a.mkv", "..%5C..%5Ca.mkv", "C:%5Ca.mkv", "a.mkv%2F..%2F..%2Fa.mkv"}) {
            says("200", put(name, film(10)));
        }
        says("200", put("%252e%252e%252fb.mkv", film(10)));   // encoded twice: an odd name, but only a name
        for (String name : new String[]{"..", "%2e%2e", "../..", "a.mkv/..", "a.mkv%00.txt", "a.apk", ".mkv", "", "%00"}) {
            says("415", put(name, film(10)));
        }
        says("400", put("%zz.mkv", film(10)));
        holds("%2e%2e%2fb.mkv", "a (2).mkv", "a (3).mkv", "a (4).mkv", "a (5).mkv", "a (6).mkv", "a.mkv");
        for (String path : new String[]{"/../list", "//list", "/%2e%2e/", "/list/../../films/a.mkv", "/file"}) {
            says("404", get("/" + server.code() + path));
        }
    }

    @Test public void names() {
        assertEquals("Film.mkv", VideoServer.fileName("Film.mkv", 1));
        assertEquals("Film (2).mkv", VideoServer.fileName("Film.mkv", 2));
        assertEquals("Film_ Part 2_.Mp4", VideoServer.fileName(" ..Film: Part 2? .Mp4 ", 1));
        assertEquals("_.srt", VideoServer.fileName("\u0000.srt", 1));
        assertNull(VideoServer.fileName("Film.mkv.part", 1));
        assertNull(VideoServer.fileName("mkv", 1));
        assertNull(VideoServer.fileName("Film.ass", 1));   // Android's folder Movies refuses these two
        assertNull(VideoServer.fileName("Film.vtt", 1));
        String long300 = new String(new char[300]).replace("\0", "x");
        String shortened = VideoServer.fileName(long300 + ".webm", 12);
        assertEquals(120, shortened.length());
        assertTrue(shortened, shortened.endsWith("x (12).webm"));
        // Never the name of an unfinished film, which would be deleted at the next start.
        assertEquals("Film (3).mkv", VideoServer.fileName("Film.part.part.mkv", 3));
        assertEquals(long300.substring(189) + ".mkv", VideoServer.fileName(long300.substring(189) + ".part" + long300 + ".mkv", 1));
        // Letters of three bytes and signs of four: the name has to fit into 255 bytes, and no sign is cut in half.
        for (String letter : new String[]{"\u0d9a", "\ud83c\udfac"}) {
            String name = VideoServer.fileName(new String(new char[300]).replace("\0", letter) + ".mkv", 1);
            assertTrue(name, name.matches("(" + letter + "){50,}\\.mkv"));
            assertTrue((name + ".part").getBytes(StandardCharsets.UTF_8).length <= 255);
        }
    }

    @Test public void aNewNameKeepsTheEndingAndTakesTheSubtitlesAlong() throws IOException {
        there("a.MKV", "a.srt", "a.en.srt", "a.2.mkv", "a.2.srt");
        rules.set("a.MKV", "7", 1_000);
        long goes = rules.goes("a.MKV");
        String answer = post("name", "a.MKV", "New%20name%20%26%20more");
        says("200", answer);
        assertTrue(answer, answer.contains("{\"name\":\"New name & more.MKV\",\"size\":5,")
                && answer.contains("\"rule\":\"7\",\"goes\":" + goes + "}"));
        holds("New name & more.MKV", "New name & more.en.srt", "New name & more.srt", "a.2.mkv", "a.2.srt");
        assertEquals("7", rules.rule("New name & more.MKV"));
        assertEquals(FilmRules.KEEP, rules.rule("a.MKV"));
        assertEquals(1, changes.get());

        says("200", post("name", "a.2.mkv", "b.MKV"));   // with an ending all the same
        holds("New name & more.MKV", "New name & more.en.srt", "New name & more.srt", "b.mkv", "b.srt");
        says("200", post("name", "b.mkv", "b"));   // nothing to do
        assertEquals(2, changes.get());
        says("200", post("name", "b.srt", "c"));   // subtitles alone
        holds("New name & more.MKV", "New name & more.en.srt", "New name & more.srt", "b.mkv", "c.srt");
    }

    @Test public void onlyTheCapitalsChange() throws IOException {
        there("the film.mkv", "the film.srt");
        rules.set("the film.mkv", FilmRules.SAVER, 1_000);
        says("200", post("name", "the%20film.mkv", "The%20Film"));
        holds("The Film.mkv", "The Film.srt");
        assertEquals("the film.mkv", new String(Files.readAllBytes(new File(dir, "The Film.mkv").toPath()), StandardCharsets.UTF_8));
        assertEquals(FilmRules.SAVER, rules.rule("The Film.mkv"));
    }

    @Test public void aNewNameNeverTakesThePlaceOfAnotherFile() throws IOException {
        there("a.mkv", "a.srt", "b.mkv", "c.srt", "d.part.mkv", "e.mkv", "e.srt", "e.en.srt");
        String[] all = dir.list();
        Arrays.sort(all);
        // A film, the same in capitals, subtitles, a film that is still arriving, and one's own other subtitles.
        for (String[] try1 : new String[][]{{"a.mkv", "b"}, {"a.mkv", "B"}, {"a.mkv", "c"}, {"a.mkv", "d"}, {"e.mkv", "e.en"}}) {
            String answer = post("name", try1[0], try1[1]);
            says("409", answer);
            assertTrue(answer, answer.endsWith("There is already a file with this name on the TV. Please type another one."));
        }
        holds(all);
        for (String name : all) {
            assertEquals(name, new String(Files.readAllBytes(new File(dir, name).toPath()), StandardCharsets.UTF_8));
        }
        assertEquals(0, changes.get());
    }

    @Test public void newNamesAreSafeToo() throws IOException {
        there("a.mkv", "photo.jpg");
        for (String empty : new String[]{"", "%20", "..", ".mkv"}) says("400", post("name", "a.mkv", empty));
        says("400", post("name", "a.mkv", "%zz"));
        says("400", ask("POST", "/" + server.code() + "/name?name=a.mkv", new byte[0]));
        for (String name : new String[]{"photo.jpg", "gone.mkv", "../films/a.mkv", ""}) says("404", post("name", name, "b"));
        holds("a.mkv", "photo.jpg");
        says("200", post("name", "a.mkv", "..%2F..%5Cb%00.part"));
        holds("_.._b_.mkv", "photo.jpg");
        says("200", post("name", "_.._b_.mkv", "9%2F11"));
        holds("9_11.mkv", "photo.jpg");
        says("404", ask("GET", "/" + server.code() + "/name?name=9_11.mkv&to=b", new byte[0]));
        says("403", ask("POST /" + server.code() + "/name?name=9_11.mkv&to=b HTTP/1.1\r\nHost: 127.0.0.1:" + server.port()
                + "\r\nOrigin: http://evil.example\r\n\r\n", new byte[0]));
        holds("9_11.mkv", "photo.jpg");
    }

    @Test public void whatBecomesOfAFilm() throws IOException {
        there("a.mkv", "a.srt");
        long before = System.currentTimeMillis();
        String answer = post("rule", "a.mkv", "7");
        says("200", answer);
        assertEquals("7", rules.rule("a.mkv"));
        assertTrue(rules.goes("a.mkv") >= before + 7 * 24 * 3_600_000L);
        assertTrue(answer, answer.contains("\"rule\":\"7\",\"goes\":" + rules.goes("a.mkv") + "}"));
        assertTrue(answer, answer.contains("\"rule\":\"keep\",\"goes\":0}"));   // the subtitles
        for (String wrong : new String[]{"8", "", "KEEP", "%zz"}) says("400", post("rule", "a.mkv", wrong));
        says("400", ask("POST", "/" + server.code() + "/rule?name=a.mkv", new byte[0]));
        says("400", ask("POST", "/" + server.code() + "/rule?to=30", new byte[0]));   // forgotten is not empty
        says("400", post("rule", "a.srt", "7"));
        says("404", post("rule", "gone.mkv", "7"));
        assertEquals("7", rules.rule("a.mkv"));
        assertEquals(FilmRules.KEEP, rules.rule(FilmRules.NEW));

        answer = post("rule", "", "30");
        says("200", answer);
        assertTrue(answer, answer.contains("\"new\":\"30\""));
        says("200", put("b.mkv", film(10)));
        says("200", put("b.srt", film(10)));
        assertEquals("30", rules.rule("b.mkv"));
        assertEquals("7", rules.rule("a.mkv"));
        assertEquals("subtitles go with their film", 0, rules.goes("b.srt"));
    }

    @Test public void subtitlesGoWithTheirFilm() throws IOException {
        there("a.mkv", "a.srt", "a.en.srt", "a.2.mkv", "a.2.srt", "ab.srt");
        rules.set("a.mkv", "7", 1_000);
        says("200", ask("DELETE", "/" + server.code() + "/file?name=a.mkv", new byte[0]));
        holds("a.2.mkv", "a.2.srt", "ab.srt");
        assertEquals(FilmRules.KEEP, rules.rule("a.mkv"));
        says("200", ask("DELETE", "/" + server.code() + "/file?name=a.2.srt", new byte[0]));
        holds("a.2.mkv", "ab.srt");
    }

    @Test(timeout = 20_000) public void noQuestionKeepsTheTvBusy() throws IOException {
        String many = new String(new char[1_800]).replace("\0", "&to=");
        says("400", ask("POST /" + server.code() + "/name?name=" + many + " \r\n\r\n", new byte[0]));
        says("400", ask("POST /" + server.code() + "/name?name=a" + many + "\r\n\r\n", new byte[0]));
    }

    @Test public void refusedBeforeTheFirstByte() throws IOException {
        String put = "PUT /" + server.code() + "/file?name=a.mkv HTTP/1.1\r\nHost: localhost:" + server.port() + "\r\n";
        says("411", ask(put + "Transfer-Encoding: chunked\r\n\r\n", new byte[0]));
        says("400", ask(put + "Content-Length: 0\r\n\r\n", new byte[0]));
        says("400", ask(put + "Content-Length: -5\r\n\r\n", new byte[0]));
        says("400", ask(put + "Content-Length: many\r\n\r\n", new byte[0]));
        String full = ask(put + "Content-Length: " + Long.MAX_VALUE + "\r\n\r\n", new byte[0]);
        says("507", full);
        assertTrue(full, full.endsWith("There is not enough space on the TV for this file. Delete something first."));
        server.stop();
        start(1L << 60);   // everything is kept free
        says("507", put("a.mkv", film(1)));
        assertTrue(get("/" + server.code() + "/list").endsWith("{\"free\":0,\"new\":\"keep\",\"files\":[]}"));
        holds();
        assertEquals(0, changes.get());
    }

    @Test public void strangers() throws IOException {
        String get = "GET /" + server.code() + "/list HTTP/1.1\r\n", here = "127.0.0.1:" + server.port();
        for (String host : new String[]{"evil.example", "evil.example:" + server.port(), "127.0.0.1.evil.example", "", "1.2.3"}) {
            says("403", ask(get + "Host: " + host + "\r\n\r\n", new byte[0]));
        }
        says("403", ask(get + "\r\n", new byte[0]));
        says("403", ask(get + "Host: evil.example\r\nX: \u0085Host: " + here + "\r\n\r\n", new byte[0]));
        for (String origin : new String[]{"http://evil.example", "null", "https://" + here, "http://127.0.0.1:1"}) {
            says("403", ask(get + "Host: " + here + "\r\nOrigin: " + origin + "\r\n\r\n", new byte[0]));
        }
        says("200", ask(get + "host:" + here + "\r\nORIGIN: http://" + here + " \r\n\r\n", new byte[0]));
        says("200", ask(get + "Host: [::1]:" + server.port() + "\r\n\r\n", new byte[0]));
        says("400", ask("\u0016\u0003\u0001 https", new byte[0]));
        says("400", ask("GET / HTTP/2\r\n\r\n", new byte[0]));
    }

    @Test public void twentyWrongCodesEndIt() throws IOException {
        for (String icon : new String[]{"/favicon.ico", "/apple-touch-icon.png", "/"}) {
            for (int i = 0; i < 10; i++) says("403", get(icon));
        }
        String wrong = server.code().equals("1234") ? "4321" : "1234";
        for (int i = 0; i < 20; i++) {
            if (i < 19) says("200", get("/" + server.code() + "/list"));
            says("403", get("/" + wrong + "/list"));
        }
        for (int i = 0; ; i++) {   // the last answer is out a moment before the door closes
            try {
                get("/" + server.code() + "/list");
                assertTrue("still answers", i < 100);
                Thread.sleep(20);
            } catch (IOException expected) {
                break;
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        assertEquals(0, changes.get());
    }

    @Test public void aBrokenUploadLeavesNothing() throws Exception {
        for (boolean byTheTv : new boolean[]{false, true}) {
            Socket socket = open();
            socket.getOutputStream().write(("PUT /" + server.code() + "/file?name=a.mkv HTTP/1.1\r\nHost: localhost\r\n"
                    + "Content-Length: 5000000\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            socket.getOutputStream().write(film(2_000_000));
            for (int i = 0; dir.list().length == 0 && i < 500; i++) Thread.sleep(10);
            holds("a.part.mkv");
            if (byTheTv) server.stop();
            else socket.close();
            for (int i = 0; dir.list().length > 0 && i < 500; i++) Thread.sleep(10);
            holds();
        }
        assertEquals(0, changes.get());
        Files.write(new File(dir, "b.part.mkv").toPath(), new byte[1]);   // the TV lost its power
        Files.write(new File(dir, "c.part1.mkv").toPath(), new byte[1]);
        start(0);
        holds("c.part1.mkv");
        server.stop();
        server.start();   // the screen was left before the start was ready
        try {
            get("/" + server.code() + "/");
            fail("answers after stop()");
        } catch (IOException expected) {
        }
    }

    @Test public void theLastFreeSpaceIsPromisedOnce() throws Exception {
        long free = Long.parseLong(get("/" + server.code() + "/list").replaceFirst("(?s).*\"free\":(\\d+).*", "$1"));
        String put = "PUT /" + server.code() + "/file?name=a.mkv HTTP/1.1\r\nHost: localhost\r\nContent-Length: " + free / 4 * 3 + "\r\n\r\n";
        try (Socket first = open()) {
            first.getOutputStream().write(put.getBytes(StandardCharsets.ISO_8859_1));
            for (int i = 0; dir.list().length == 0 && i < 500; i++) Thread.sleep(10);
            holds("a.part.mkv");
            says("507", ask(put, new byte[0]));
        }
        for (int i = 0; dir.list().length > 0 && i < 500; i++) Thread.sleep(10);
        try (Socket again = open()) {
            again.getOutputStream().write(put.getBytes(StandardCharsets.ISO_8859_1));
            for (int i = 0; dir.list().length == 0 && i < 500; i++) Thread.sleep(10);
            holds("a.part.mkv");   // the first one has given its space back
        }
    }

    @Test public void twoPhonesWithTheSameName() throws Exception {
        byte[][] films = {film(4_000_001), film(4_000_002)};
        FutureTask<String> other = new FutureTask<>(() -> put("a.mkv", films[1]));
        new Thread(other).start();
        says("200", put("a.mkv", films[0]));
        says("200", other.get());
        holds("a (2).mkv", "a.mkv");
        byte[] first = Files.readAllBytes(new File(dir, "a.mkv").toPath()), second = Files.readAllBytes(new File(dir, "a (2).mkv").toPath());
        assertTrue(Arrays.equals(first, films[0]) && Arrays.equals(second, films[1])
                || Arrays.equals(first, films[1]) && Arrays.equals(second, films[0]));
    }
}
