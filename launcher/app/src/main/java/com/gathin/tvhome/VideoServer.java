package com.gathin.tvhome;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets a phone or a computer in the home network send films to the TV: a very small web server for a single page
 * (res/raw/videos.html). It runs only while the TV shows its address, and only who can see the TV knows the code in it.
 *
 *   GET    /4821/                            the page
 *   GET    /4821/list                        {"free":123,"new":"keep","files":[{"name":"Film.mkv","size":123,"date":123,
 *                                            "rule":"7","goes":123}]}, newest first; goes is 0 for a film that stays
 *   PUT    /4821/file?name=Film.mkv          the film itself
 *   DELETE /4821/file?name=Film.mkv          with its subtitles
 *   POST   /4821/name?name=Film.mkv&to=Name  a new name, which keeps the ending; the subtitles get it too
 *   POST   /4821/rule?name=Film.mkv&to=7     what becomes of it (FilmRules.ALL); an empty name: of films still to come
 *
 * The answer to the last four is the new list. Any other answer is one sentence for the person in front of the page.
 */
final class VideoServer {
    private static final int PORT = 8080, AT_ONCE = 4, WRONG_CODES = 20;
    /** A phone that falls asleep while it asks, or while it sends a film, frees its place after this time. */
    private static final int ASKING_MS = 5_000, SENDING_MS = 30_000;
    /** "Film.part.mkv" until it has arrived. Not at the end: Android's folder Movies takes only what ends like a video. */
    private static final String PART = ".part";

    /** The method, the code, what is wanted, the name, and what to do with it. Never goes back (*+), so no request can
     *  keep the TV busy. */
    private static final Pattern REQUEST = Pattern.compile(
            "([A-Z]+) /([^/?\\s]*+)/?+([^?\\s]*+)(?:\\?name=([^&\\s]*+)(?:&to=([^&\\s]*+))?+)?+\\S*+ HTTP/1\\.[01]\r\n");
    /** The TV shows an address of numbers. A name here means that a website has pointed its own name at the TV, to get
     *  into the home through the browser of a visitor (DNS rebinding). */
    private static final Pattern HOST = Pattern.compile(
            "(?:localhost|\\d{1,3}(?:\\.\\d{1,3}){3}|\\[[0-9a-f:.]+\\])(?::\\d+)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern FILM = Pattern.compile(
            "([^.\\p{Cc}][^\\p{Cc}]*)(\\.(?:mkv|mp4|m4v|mov|ts|m2ts|webm|avi|srt))", Pattern.CASE_INSENSITIVE);

    /** The page may load nothing from elsewhere, and no other website may show it inside itself. */
    private static final String HEADERS = "Connection: close\r\nCache-Control: no-store\r\n"
            + "X-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'none'; connect-src 'self'; "
            + "script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; "
            + "form-action 'none'; frame-ancestors 'none'\r\n\r\n";
    private static final String WRONG_ADDRESS =
            "This is not the address that the TV shows now. Please open the whole address, with the four numbers at the end.";

    /** No success. The message is the sentence for the page. */
    private static final class Refused extends IOException {
        final String status;

        Refused(String status, String sentence) {
            super(sentence);
            this.status = status;
        }
    }

    private final File dir;
    private final long keepFree;
    private final byte[] page;
    private final Runnable changed;
    private final FilmRules rules;
    private final String code = String.valueOf(1000 + new SecureRandom().nextInt(9000));
    private final AtomicInteger wrong = new AtomicInteger();
    /** Bytes of films on their way that are not on the disk yet. */
    private final AtomicLong coming = new AtomicLong();
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private volatile ServerSocket server;
    private volatile boolean stopped;

    /**
     * @param dir      a folder of its own: unfinished files in it are deleted
     * @param keepFree bytes that films never use, so that the TV itself keeps running well
     * @param changed  a film has arrived, was renamed or was deleted; runs on a thread of this server
     * @param rules    what becomes of the films
     */
    VideoServer(File dir, long keepFree, byte[] page, Runnable changed, FilmRules rules) {
        this.dir = dir;
        this.keepFree = keepFree;
        this.page = page;
        this.changed = changed;
        this.rules = rules;
    }

    /** Not on the main thread, because it uses the disk. */
    void start() throws IOException {
        dir.mkdirs();
        File[] left = dir.listFiles((d, name) -> unfinished(name));   // the TV lost its power during a film
        if (left != null) for (File f : left) f.delete();
        try {
            server = new ServerSocket(PORT);
        } catch (IOException taken) {
            server = new ServerSocket(0);
        }
        if (stopped) close(server);   // the screen was left before this was ready
        for (int i = 0; i < AT_ONCE; i++) new Thread(this::work, "videos").start();
    }

    /** For good, and also in the middle of a film; what has arrived of it is deleted. Does not wait for anything. */
    void stop() {
        stopped = true;
        close(server);
        for (Socket socket : open) close(socket);
    }

    int port() {
        return server.getLocalPort();
    }

    String code() {
        return code;
    }

    private static void close(Closeable c) {
        try {
            if (c != null) c.close();
        } catch (IOException ignored) {   // closed is closed
        }
    }

    /** Four threads do this side by side, one connection each, one request per connection. */
    private void work() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                open.add(socket);
                try {
                    if (!server.isClosed()) serve(socket);   // or stop() may have missed this one
                } finally {
                    open.remove(socket);
                }
            } catch (IOException | RuntimeException e) {
                // The phone is gone or the server was stopped. Android also comes here when another thread took the call.
            }
            if (wrong.get() >= WRONG_CODES) close(server);   // somebody is trying them all; films on their way go on
        }
    }

    private void serve(Socket socket) throws IOException {
        socket.setSoTimeout(ASKING_MS);
        InputStream in = new BufferedInputStream(socket.getInputStream());
        String head = null, status = "200 OK", type = "text/plain", sentence = "";
        byte[] body = null;
        try {
            head = head(in);
            body = act(head, in, socket);
            type = body == page ? "text/html" : "application/json";
        } catch (Refused e) {
            status = e.status;
            sentence = e.getMessage();
        } catch (IllegalArgumentException e) {   // a length that is no number, a name with a broken %
            status = "400 Bad Request";
            sentence = "The TV did not understand the browser. Please open the address again.";
        } catch (IOException e) {
            if (head == null) throw e;   // browsers open connections in advance and may never ask anything
            status = "500 Internal Server Error";
            sentence = "The TV could not do this. Please try again.";
        }
        if (body == null) {
            // Without the page, for example in a tab from yesterday: the sentence alone, large enough for a phone.
            if (head != null && head.contains("text/html")) {
                type = "text/html";
                sentence = "<meta name=viewport content=width=device-width><body style='margin:2rem;background:#101419;"
                        + "color:#f2f5f7;font:1.25rem/1.5 system-ui'>" + sentence;
            }
            body = sentence.getBytes(StandardCharsets.UTF_8);
        }
        OutputStream out = socket.getOutputStream();
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + body.length
                + "\r\n" + HEADERS).getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        // A phone that is refused is still sending. Closing now would destroy the answer on its way: listen for a moment.
        socket.shutdownOutput();
        socket.setSoTimeout(1_000);
        byte[] rest = new byte[16 * 1024];
        for (long end = System.nanoTime() + 2_000_000_000L; System.nanoTime() < end && in.read(rest) >= 0; ) { }
    }

    /** Everything up to the empty line. */
    private static String head(InputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        while (head.indexOf("\r\n\r\n", head.length() - 4) < 0) {
            int c = in.read();
            if (c < 0) throw new EOFException();
            // Browsers that try https first send binary data. Refused at once, they go on with http without a pause.
            if (c < ' ' && "\r\n\t".indexOf(c) < 0 || head.length() > 8_000) throw new IllegalArgumentException();
            head.append((char) c);
        }
        return head.toString();
    }

    private static String header(String head, String name) {
        Matcher m = Pattern.compile("(?i)\r\n" + name + ":([^\r\n]*)").matcher(head);
        return m.find() ? m.group(1).trim() : null;
    }

    /** Does what is asked and returns the page or the list. */
    private byte[] act(String head, InputStream in, Socket socket) throws IOException {
        Matcher request = REQUEST.matcher(head);
        if (!request.lookingAt()) throw new IllegalArgumentException();
        String host = header(head, "Host"), origin = header(head, "Origin");
        if (host == null || !HOST.matcher(host).matches() || origin != null && !origin.equals("http://" + host)) {
            throw new Refused("403 Forbidden", WRONG_ADDRESS);
        }
        if (!request.group(2).equals(code)) {
            // Phones ask every website for its icon (/favicon.ico) by themselves: that is nobody trying codes.
            if (request.group(2).matches("[0-9]{4}")) wrong.incrementAndGet();
            throw new Refused("403 Forbidden", WRONG_ADDRESS);
        }
        String name = request.group(4) == null ? "" : URLDecoder.decode(request.group(4), "UTF-8");
        String to = request.group(5) == null ? null : URLDecoder.decode(request.group(5), "UTF-8");
        switch (request.group(1) + " " + request.group(3)) {
            case "GET ":
                return page;
            case "GET list":
                break;
            case "PUT file":
                socket.setSoTimeout(SENDING_MS);
                receive(name, header(head, "Content-Length"), in);
                break;
            case "DELETE file":
                delete(name);
                break;
            case "POST name":
                rename(name, to);
                break;
            case "POST rule":
                rule(name, to);
                break;
            default:
                throw new Refused("404 Not Found", WRONG_ADDRESS);
        }
        return list();
    }

    // ---- films -------------------------------------------------------------------------------------

    private void receive(String sent, String length, InputStream in) throws IOException {
        if (length == null) throw new Refused("411 Length Required", "This browser cannot send films. Please try another one.");
        long size = Long.parseLong(length);
        if (size <= 0) throw new Refused("400 Bad Request", "This file is empty.");
        File film = announce(sent, size), part = part(film);
        try {
            copy(in, part, size);
            synchronized (this) {   // rename() may be looking which names are taken
                move(part, film);
                rules.arrived(film.getName(), System.currentTimeMillis());
            }
        } catch (IOException | RuntimeException e) {
            part.delete();
            throw e;
        }
        changed.run();
    }

    /** The file for a film, made under its unfinished name, or a refusal before the first byte. One at a time, or two
     *  phones could both be promised the last free space. */
    private synchronized File announce(String sent, long size) throws IOException {
        String name = fileName(sent, 1);
        if (name == null) {
            throw new Refused("415 Unsupported Media Type", "This is not a film or a subtitle. The TV takes mkv, mp4, m4v, mov, "
                    + "ts, m2ts, webm, avi and srt files.");
        }
        if (size > free()) {
            throw new Refused("507 Insufficient Storage", "There is not enough space on the TV for this file. Delete something first.");
        }
        for (int n = 2; ; n++) {
            File film = new File(dir, name);
            if (part(film).createNewFile()) {   // else another phone is sending a film of this name
                if (!film.exists()) {   // asked second: a film that is just finished has its name by now
                    coming.addAndGet(size);
                    return film;
                }
                part(film).delete();
            }
            name = fileName(sent, n);
        }
    }

    private static File part(File film) {
        return new File(film.getPath().replaceFirst("\\.[^.]*$", PART + "$0"));
    }

    private static boolean unfinished(String name) {
        return name.matches("(?s).*\\.part\\.[^.]*");
    }

    private void copy(InputStream in, File part, long size) throws IOException {
        long left = size;
        try (FileOutputStream out = new FileOutputStream(part)) {
            byte[] buffer = new byte[256 * 1024];
            while (left > 0) {
                int n = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (n < 0) throw new EOFException();
                out.write(buffer, 0, n);
                left -= n;
                coming.addAndGet(-n);
            }
            out.getFD().sync();   // or a power cut leaves half a film under the final name
        } finally {
            coming.addAndGet(-left);
        }
    }

    private static void move(File from, File to) throws IOException {
        if (!from.renameTo(to)) throw new IOException("Cannot rename " + from);
    }

    /** Only a file of the list: the name never becomes a path. */
    private File find(String name) throws Refused {
        for (File f : files()) if (f.getName().equals(name)) return f;
        throw new Refused("404 Not Found", "This file is not on the TV any more.");
    }

    /** The subtitles in the list that belong to this film. */
    private List<String> subtitles(String film) {
        List<String> names = FilmRules.with(film, Arrays.stream(files()).map(File::getName).toArray(String[]::new));
        names.remove(film);
        return names;
    }

    private synchronized void delete(String name) throws IOException {
        File film = find(name);
        List<String> subtitles = subtitles(name);
        if (!film.delete()) throw new IOException("Cannot delete " + film);
        for (String s : subtitles) new File(dir, s).delete();
        rules.gone(name);
        changed.run();
    }

    private synchronized void rule(String name, String rule) throws IOException {
        if (!FilmRules.ALL.contains(rule)) throw new IllegalArgumentException();
        if (!name.equals(FilmRules.NEW)) find(name);
        if (FilmRules.subtitles(name)) throw new Refused("400 Bad Request", "Subtitles stay as long as their film does.");
        rules.set(name, rule, System.currentTimeMillis());
    }

    private synchronized void rename(String name, String wish) throws IOException {
        if (wish == null) throw new IllegalArgumentException();
        find(name);
        int dot = name.lastIndexOf('.');
        String end = name.substring(dot);
        if (wish.regionMatches(true, wish.length() - end.length(), end, 0, end.length())) {   // somebody typed it as well
            wish = wish.substring(0, wish.length() - end.length());
        }
        String to = fileName(wish.replaceAll("[/\\\\]", "_") + end, 1);   // "9/11" is a name here, not a path
        if (to == null) throw new Refused("400 Bad Request", "Please type a name.");
        if (to.equals(name)) return;

        Map<String, String> moves = new LinkedHashMap<>();
        moves.put(name, to);
        String base = to.substring(0, to.length() - end.length());
        for (String s : subtitles(name)) moves.put(s, base + s.substring(dot));
        for (Map.Entry<String, String> m : moves.entrySet()) {
            if (taken(m.getValue(), m.getKey())) {
                throw new Refused("409 Conflict", "There is already a file with this name on the TV. Please type another one.");
            }
        }
        move(name, to);
        rules.renamed(name, to);
        moves.remove(name);
        try {
            for (Map.Entry<String, String> m : moves.entrySet()) move(m.getKey(), m.getValue());
        } catch (IOException ignored) {   // the film has its name; subtitles that kept theirs are still in the list
        }
        changed.run();
    }

    /** Whether another file has this name or will have it when it has arrived. Android's shared folders do not tell
     *  capitals from small letters. @param own the file that gets the name now */
    private boolean taken(String target, String own) {
        String part = part(new File(dir, target)).getName();
        String[] names = dir.list();
        if (names != null) for (String n : names) {
            if (!n.equals(own) && (n.equalsIgnoreCase(target) || n.equalsIgnoreCase(part))) return true;
        }
        return false;
    }

    private void move(String name, String to) throws IOException {
        File from = new File(dir, name), film = new File(dir, to);
        if (name.equalsIgnoreCase(to)) {
            // For Android both are the same file, and it does nothing. So by way of a name that nobody has; a real one,
            // because an unfinished file would be deleted at the next start if the TV lost its power just now.
            String between = to;
            for (int n = 2; between.equalsIgnoreCase(to) || taken(between, name); n++) between = fileName(to, n);
            File step = new File(dir, between);
            move(from, step);
            try {
                move(step, film);
            } catch (IOException e) {
                step.renameTo(from);
                throw e;
            }
        } else {
            move(from, film);
        }
    }

    private File[] files() {
        File[] files = dir.listFiles(f -> f.isFile() && FILM.matcher(f.getName()).matches() && !unfinished(f.getName()));
        if (files == null) return new File[0];   // the folder is gone
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    private byte[] list() {
        StringBuilder json = new StringBuilder("{\"free\":").append(free()).append(",\"new\":\"")
                .append(rules.rule(FilmRules.NEW)).append("\",\"files\":[");
        String comma = "";
        for (File f : files()) {
            json.append(comma).append("{\"name\":\"").append(f.getName().replace("\\", "\\\\").replace("\"", "\\\""))
                    .append("\",\"size\":").append(f.length()).append(",\"date\":").append(f.lastModified())
                    .append(",\"rule\":\"").append(rules.rule(f.getName())).append("\",\"goes\":")
                    .append(rules.goes(f.getName())).append('}');
            comma = ",";
        }
        return json.append("]}").toString().getBytes(StandardCharsets.UTF_8);
    }

    /** What still fits when everything that is on its way has arrived. */
    private long free() {
        return Math.max(0, dir.getUsableSpace() - keepFree - coming.get());
    }

    /**
     * The name of a sent file in the folder, or null when it is no film and no subtitle. A phone may send anything, so
     * only the last part of a path counts, without a dot in front (hidden) and without the characters that Android
     * refuses in shared folders.
     *
     * @param n from 2 on: the name is taken, so "Film (2).mkv"
     */
    static String fileName(String sent, int n) {
        String name = sent.substring(Math.max(sent.lastIndexOf('/'), sent.lastIndexOf('\\')) + 1)
                .replaceAll("[\\p{Cc}\"*:<>?|]", "_").replaceFirst("^[. ]+", "").trim();
        Matcher m = FILM.matcher(name);
        if (!m.matches()) return null;
        String base = m.group(1).trim(), end = (n > 1 ? " (" + n + ")" : "") + m.group(2);
        // A file name has room for 255 bytes, ".part" included, and a letter of many Asian scripts takes three of them.
        while (base.length() + end.length() > 120 || (base + end).getBytes(StandardCharsets.UTF_8).length > 255 - PART.length()) {
            base = base.substring(0, base.offsetByCodePoints(base.length(), -1));
        }
        while (base.endsWith(PART)) base = base.substring(0, base.length() - PART.length());   // or it looks unfinished
        return base + end;
    }
}
