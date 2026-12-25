package com.gathin.tvhome;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * All episodes of one teledrama, for EpisodesActivity. A programme is a playlist of its channel, the newest episode
 * first and a hundred to a page; a search in the channel finds the playlist, and where there is none, the episodes
 * themselves. What was found stays in files/episodes (one file per programme): the page shows it at once, also without
 * the internet, and only what is new or still missing is asked for. Files and network, so not for the main thread.
 */
class Episodes {
    /** Programmes that are remembered: the ones that were looked at last. */
    private static final int PROGRAMMES = 30;
    private static final int MAX_BYTES = 3 * 1024 * 1024;

    /** What YouTube's own web page asks (see Shelf); its mobile page answers a search in a channel. */
    private static final String ADDRESS = "https://www.youtube.com/youtubei/v1/browse?prettyPrint=false";
    private static final String QUESTION = "{\"context\":{\"client\":{\"clientName\":\"%s\","
            + "\"clientVersion\":\"2.20261201.00.00\",\"hl\":\"en\"}},%s}";

    private static final Pattern ID = Pattern.compile("[\\w\\-]{11}");
    /** How a part of an answer begins that describes one video or one playlist. */
    private static final Pattern PART = Pattern.compile("\"(?:lockupViewModel|compactVideoRenderer|compactPlaylistRenderer)\":");
    private static final Pattern VIDEO = Pattern.compile("/vi/([\\w\\-]{11})/"),
            PAGE_TITLE = Pattern.compile("\"lockupMetadataViewModel\":\\{\"title\":\\{\"content\":" + Shelf.STRING),
            FOUND_TITLE = Pattern.compile("\"title\":\\{\"runs\":\\[\\{\"text\":" + Shelf.STRING),
            LIST = Pattern.compile("\"playlistId\":\"(PL[\\w\\-]+)\""),
            COUNT = Pattern.compile("\"videoCountText\":\\{\"runs\":\\[\\{\"text\":\"([\\d,]{1,9})"),
            AGE = Pattern.compile("\"(\\d{1,4}) (second|minute|hour|day|week|month|year)s? ago\"");

    /** The letters of Sinhala, Tamil and their neighbours: "Jahuta (ජහුටා)" names the programme in both scripts. */
    private static final Pattern LOCAL = Pattern.compile("[\\u0900-\\u0DFF\\u200B-\\u200D]+"), NOT_LOCAL = Pattern.compile("[^\\u0900-\\u0DFF\\u200B-\\u200D]+");
    /** What is left over when a part of a title was taken out: empty brackets, and blanks and dashes at the ends. */
    private static final Pattern EMPTY = Pattern.compile("[(\\[]\\s*[)\\]]"), BLANKS = Pattern.compile("\\s+"),
            ENDS = Pattern.compile("^[\\s\\-\u2013\u2014|.,:(]+|[\\s\\-\u2013\u2014|.,:(]+$"), NO_LETTERS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern SEASON = Pattern.compile("\\bseason\\s*0*(\\d{1,3})", Pattern.CASE_INSENSITIVE);
    /** Words beside a programme's name that do not belong to it. */
    private static final Pattern BESIDE = Pattern.compile("\\b(?:tele\\s?dramas?|season\\s*\\d+|episodes?|full|all)\\b");
    /** What is no episode, although it is called like the programme. */
    private static final Pattern CUT = Pattern.compile("\\b(?:promos?|teasers?|trailers?|previews?|scenes?|best|songs?|theme|music"
            + "|highlights?|shorts|clips?|recaps?|bloopers?|making|interviews?|coming soon)\\b", Pattern.CASE_INSENSITIVE);

    /** One episode. */
    static final class Episode {
        final String id, title;
        final LocalDate day;
        /** False when the title names no day and YouTube only says "3 months ago": then the page shows just the month. */
        final boolean exact;
        /** "319", or "97 & 98"; empty when the title has none. */
        final String number;
        private final int order;
        /** It was opened from the page before. */
        volatile boolean opened;

        Episode(String id, String title, LocalDate day, boolean exact) {
            this.id = id;
            this.title = title;
            this.day = day;
            this.exact = exact;
            Matcher m = EpisodeDate.NUMBER.matcher(title);
            boolean has = m.find();
            order = has ? Integer.parseInt(m.group(1)) : 0;
            number = !has ? "" : m.group(2) == null ? m.group(1) : m.group(1) + " & " + m.group(2);
        }

        /** What the title says about an episode without a number, "The first part"; the programme's name if nothing. */
        String words() {
            String[] parts = title.split("\\|");
            for (int i = 1; i < Math.max(2, parts.length - 1) && i < parts.length; i++) {   // the last part is the channel
                String words = tidy(SEASON.matcher(EpisodeDate.DAY.matcher(parts[i]).replaceAll(" ")).replaceAll(" "));
                if (!words.isEmpty()) return words;
            }
            return name(title);
        }

        private String line() {
            return String.join("\t", id, (exact ? "" : "~") + day, opened ? "opened" : "", title) + "\n";
        }

        /** The other way round; null for a damaged line. */
        private static Episode of(String line) {
            String[] f = line.split("\t", 4);
            if (f.length < 4 || !ID.matcher(f[0]).matches() || f[3].isEmpty()) return null;
            try {
                Episode e = new Episode(f[0], f[3], LocalDate.parse(f[1].replace("~", "")), !f[1].startsWith("~"));
                e.opened = !f[2].isEmpty();
                return e;
            } catch (DateTimeParseException damaged) {
                return null;
            }
        }
    }

    private final File file;
    private final String channel, title, name;
    private final Map<String, Episode> known = new LinkedHashMap<>();
    /** What was known before this visit: a page that holds one of these has reached the known part of the list. */
    private final Set<String> before;
    private final String wanted;
    private String playlist = "", older;
    /** Every page of the playlist was read once, so nothing is missing below what is known. */
    private boolean whole;
    private boolean wasWhole, done;
    private int searches;
    /** The list holds the episode that Home has shown. */
    private boolean listed;

    /**
     * Reads what is known already.
     *
     * @param from    an episode of the programme, as Home shows it
     * @param channel the channel it comes from ("UC..."), or empty: then there is nowhere to ask
     */
    Episodes(File dir, Shelf.Item from, String channel) {
        this.channel = channel.replaceAll("[^\\w\\-]", "");
        title = from.title;
        name = name(title);
        wanted = from.id;
        String key = key(latin(name));
        file = new File(dir, this.channel + "-" + (key.isEmpty() ? Integer.toHexString(key(name).hashCode()) : key) + ".tsv");
        try {
            List<String> lines = Files.readAllLines(file.toPath());
            String[] first = lines.isEmpty() ? new String[0] : lines.get(0).split("\t");
            if (first.length > 0 && LIST.matcher("\"playlistId\":\"" + first[0] + "\"").matches()) playlist = first[0];
            wasWhole = whole = !playlist.isEmpty() && first.length > 1;
            for (String line : lines) {
                Episode e = Episode.of(line);
                if (e != null) known.put(e.id, e);
            }
        } catch (IOException | RuntimeException none) {   // the first visit, or a broken file: it is all found again
        }
        before = new HashSet<>(known.keySet());
        listed = before.contains(wanted);
        LocalDate day = EpisodeDate.of(from);
        if (day != null && fits(title, name) && ID.matcher(wanted).matches()) add(new Episode(wanted, title, day, true));
    }

    /** Asks one more question. False, without a question, when all that YouTube has is known. */
    boolean next() throws IOException {
        if (done || channel.isEmpty()) return false;
        if (playlist.isEmpty()) {
            search();
        } else {
            page();
            // Home has an episode that the list has not: perhaps the channel has begun a new list for a new season.
            if (done && searches == 0 && !listed) search();
        }
        return true;
    }

    /** Looks for the programme's playlist, and takes the episodes that turn up beside it. */
    private void search() throws IOException {
        String latin = latin(name), query = (latin.isEmpty() ? name : latin).replaceAll("[\"\\\\]", " ");
        String answer = ask("MWEB", "\"browseId\":\"" + channel + "\",\"params\":\"EgZzZWFyY2jyBgQKAloA\",\"query\":\"" + query + "\"");
        for (Episode e : read(answer, name, LocalDateTime.now())) add(e);
        String list = playlist(answer, title);
        searches++;
        if (list.isEmpty()) {
            // The answers differ a little from one time to the next, and in some the playlist is missing: ask once more.
            done = !playlist.isEmpty() || searches > 1;
        } else if (list.equals(playlist)) {
            done = true;
        } else {
            playlist = list;
            older = null;
            wasWhole = whole = done = false;
        }
    }

    /** Reads the newest page of the playlist, and with the next call the one after it. */
    private void page() throws IOException {
        String answer = ask("WEB", older == null ? "\"browseId\":\"VL" + playlist + "\"" : "\"continuation\":\"" + older + "\"");
        if (older == null && !answer.contains("\"lockupViewModel\":")) {   // the channel took the list away
            playlist = "";
            whole = false;
            done = searches > 0;
            return;
        }
        List<Episode> page = read(answer, name, LocalDateTime.now());
        boolean met = false;
        for (Episode e : page) {
            met |= before.contains(e.id);
            listed |= e.id.equals(wanted);
            add(e);
        }
        // A list with the oldest episode in front (rare) has its news on the last page, so it is always read to its end.
        if (!page.isEmpty() && page.get(0).day.isBefore(page.get(page.size() - 1).day)) met = false;
        older = older(answer, playlist);
        done = whole = older == null || wasWhole && met;
    }

    /** What was opened before stays marked, and "2 days ago" of then is more exact than "3 weeks ago" of now. */
    private void add(Episode e) {
        Episode old = known.get(e.id);
        if (old != null && (!e.exact || e.day.equals(old.day) && e.title.equals(old.title))) return;
        e.opened = old != null && old.opened;
        known.put(e.id, e);
    }

    /** All known episodes, the newest first. */
    List<Episode> list() {
        List<Episode> out = new ArrayList<>(known.values());
        out.sort((a, b) -> a.day.equals(b.day) ? Integer.compare(b.order, a.order) : b.day.compareTo(a.day));
        return out;
    }

    /** Somebody opened this episode: it gets its tick, now and at every later visit. */
    void opened(String id) {
        Episode e = known.get(id);
        if (e != null) e.opened = true;
        save();
    }

    void save() {
        StringBuilder out = new StringBuilder(playlist).append(whole ? "\twhole\n" : "\n");
        for (Episode e : list()) out.append(e.line());
        File dir = file.getParentFile();
        dir.mkdirs();
        try {
            Shelf.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException full) {   // it is all found again the next time
        }
        File[] all = dir.listFiles();
        if (all == null || all.length <= PROGRAMMES) return;
        Arrays.sort(all, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < all.length - PROGRAMMES; i++) all[i].delete();
    }

    // ---- network ---------------------------------------------------------------------------------

    /** The answer to one question. EpisodesTest puts its own answers here. */
    String ask(String client, String question) throws IOException {
        return new String(get(ADDRESS, String.format(QUESTION, client, question)), StandardCharsets.UTF_8);
    }

    /** @param question sent along (JSON), or null for a plain address */
    static byte[] get(String url, String question) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8_000);
        c.setReadTimeout(10_000);
        if (question != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) {
                out.write(question.getBytes(StandardCharsets.UTF_8));
            }
        }
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(32 * 1024);
            byte[] buffer = new byte[16 * 1024];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("Too large: " + url);
            }
            return out.toByteArray();
        }
    }

    // ---- plain functions (EpisodesTest) -----------------------------------------------------------

    /** The episodes of the programme in an answer, in its order. One without an age is not out yet. */
    static List<Episode> read(String answer, String name, LocalDateTime now) {
        List<Episode> out = new ArrayList<>();
        for (String part : parts(answer)) {
            boolean page = part.startsWith("\"lockup");
            if (!page && !part.startsWith("\"compactVideo")) continue;
            String id = find(VIDEO, part), title = Shelf.plain(find(page ? PAGE_TITLE : FOUND_TITLE, part));
            Matcher age = AGE.matcher(part);
            if (id.isEmpty() || !fits(title, name) || !age.find()) continue;
            ChronoUnit unit = ChronoUnit.valueOf(age.group(2).toUpperCase(Locale.ROOT) + "S");
            LocalDate online = now.minus(Long.parseLong(age.group(1)), unit).toLocalDate(), day = EpisodeDate.of(title, online);
            Episode e = new Episode(id, title, day != null ? day : online, day != null || unit.compareTo(ChronoUnit.DAYS) <= 0);
            if (day != null || !e.number.isEmpty()) out.add(e);   // else it is about the programme and no part of it
        }
        return out;
    }

    /** The channel's own playlist of the programme in the answer to a search, or an empty text. */
    static String playlist(String answer, String title) {
        String best = "", name = name(title), season = find(SEASON, title);
        long most = 0;
        for (String part : parts(answer)) {
            if (!part.startsWith("\"compactPlaylist")) continue;
            String list = Shelf.plain(find(FOUND_TITLE, part)), of = find(SEASON, list), count = find(COUNT, part).replace(",", "");
            if (count.isEmpty() || !fits(list, name)) continue;
            // The same season, or else a list of no season, or else the latest one. Of two such lists the longer one.
            long rank = (of.equals(season) ? 2000 : of.isEmpty() ? 1000 : Integer.parseInt(of)) * 1_000_000_000L + Long.parseLong(count);
            if (rank <= most) continue;
            most = rank;
            best = find(LIST, part);
        }
        return best;
    }

    /** What asks for the next hundred, or null on the last page. Beside it stands a second token that is for something else. */
    static String older(String answer, String playlist) {
        String token = find(Pattern.compile("\"token\":\"([\\w%\\-]+)\"[^\\[\\]]*\\][^\\[\\]\\{\\}]*\"targetId\":\"" + playlist + "\""), answer);
        return token.isEmpty() ? null : token;
    }

    private static List<String> parts(String answer) {
        List<String> out = new ArrayList<>();
        Matcher m = PART.matcher(answer);
        for (int from = -1; ; from = m.start()) {
            boolean more = m.find();
            if (from >= 0) out.add(answer.substring(from, more ? m.start() : answer.length()));
            if (!more) return out;
        }
    }

    private static String find(Pattern pattern, String text) {
        Matcher m = pattern.matcher(text);
        return m.find() ? m.group(1) : "";
    }

    /** Whether a video or a playlist is called like the programme and is no promo, song or short cut. */
    private static boolean fits(String title, String name) {
        String its = name(title), latin = latin(name), a = key(latin(its)), b = key(local(its));
        // One of the two is enough: some titles have the name in one script only, or one letter more in the other.
        return (!a.isEmpty() && a.equals(key(latin)) || !b.isEmpty() && b.equals(key(local(name))))
                && !CUT.matcher(latin.isEmpty() ? title : title.replace(latin, " ")).find();
    }

    /** "Jahuta (ජහුටා)" of "Jahuta (ජහුටා) | Episode 255 | 24th December 2026 | Swarnavahini TV". */
    static String name(String title) {
        String name = title.split("\\|", 2)[0];
        for (Pattern end : new Pattern[]{EpisodeDate.NUMBER, EpisodeDate.DAY}) name = end.split(name, 2)[0];
        return tidy(name);
    }

    /** "Jahuta" of "Jahuta (ජහුටා)"; empty when the name has no Latin letters. */
    static String latin(String name) {
        return tidy(LOCAL.matcher(name).replaceAll(" "));
    }

    /** "ජහුටා" of "Jahuta (ජහුටා)"; empty when the name has no such letters. */
    static String local(String name) {
        return tidy(NOT_LOCAL.matcher(name).replaceAll(" "));
    }

    private static String tidy(String text) {
        return ENDS.matcher(BLANKS.matcher(EMPTY.matcher(text).replaceAll(" ")).replaceAll(" ")).replaceAll("");
    }

    /** The letters and digits alone, so that "Sihineka  Thaniwela" and "SIHINEKA THANIWELA Teledrama" are the same. */
    private static String key(String name) {
        String small = Normalizer.normalize(name, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        return NO_LETTERS.matcher(BESIDE.matcher(small).replaceAll(" ")).replaceAll("");
    }

    // ---- the page --------------------------------------------------------------------------------

    /** What the page shows: the episodes in rows, and every month begins a new row. */
    static final class Page {
        final List<Episode> episodes;
        /** The position of the first episode of each month and of each row. */
        final int[] months, rows;
        private final int columns;

        Page(List<Episode> episodes, int columns) {
            this.episodes = episodes;
            this.columns = columns;
            int[] months = new int[episodes.size()], rows = new int[episodes.size()];
            int m = 0, r = 0;
            YearMonth month = null;
            for (int i = 0; i < episodes.size(); i++) {
                YearMonth its = YearMonth.from(episodes.get(i).day);
                if (!its.equals(month)) months[m++] = i;
                month = its;
                if ((i - months[m - 1]) % columns == 0) rows[r++] = i;
            }
            this.months = Arrays.copyOf(months, m);
            this.rows = Arrays.copyOf(rows, r);
        }

        int month(int position) {
            return at(months, position);
        }

        int row(int position) {
            return at(rows, position);
        }

        /** Which of the parts this position is in. */
        private static int at(int[] starts, int position) {
            int i = Arrays.binarySearch(starts, position);
            return i < 0 ? -i - 2 : i;
        }

        private int end(int[] starts, int i) {
            return i + 1 < starts.length ? starts[i + 1] : episodes.size();
        }

        int episodesIn(int month) {
            return end(months, month) - months[month];
        }

        int column(int position) {
            return position - rows[row(position)];
        }

        /** The last episode of a month also takes the empty places beside it, or the next month would begin there. */
        int span(int position) {
            return position + 1 == end(rows, row(position)) ? columns - column(position) : 1;
        }

        /**
         * Where an arrow key leads: a position, the same one at the edge, or -1 for the months on the left.
         *
         * @param column the one that Up and Down keep to, also past a row that has no episode there
         * @param right  1 for Right, -1 for Left, else 0
         * @param down   1 for Down, -1 for Up, else 0
         */
        int move(int position, int column, int right, int down) {
            int row = row(position), to = position + right;
            if (right != 0) return to < rows[row] ? -1 : Math.min(to, end(rows, row) - 1);
            if (row + down < 0 || row + down >= rows.length) return position;
            return Math.min(rows[row + down] + column, end(rows, row + down) - 1);
        }
    }
}
