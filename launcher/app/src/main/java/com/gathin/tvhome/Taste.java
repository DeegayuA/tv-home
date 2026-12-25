package com.gathin.tvhome;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Learns on the TV itself what is watched here, and puts that first. Nothing leaves the TV.
 *
 * A logistic regression that learns while it is used: every series, channel and title word has a weight, and so has
 * every series and channel together with the time of the day. A video that is opened raises the weights of its parts,
 * one that is passed over with the arrow key lowers them a little. Habits fade: a weight halves in HALF_LIFE days.
 * It also counts which YouTube channels are watched, for their newest videos. Not for the main thread: it reads and
 * writes a file.
 */
final class Taste {
    private static final double RATE = 0.4, START = -1.5, HALF_LIFE = 60;
    /** How much passing a video over says, compared with opening it. */
    private static final double PASSED = 0.15;
    /** From here on a video is called "For you": one evening with a series is enough for its next episode. */
    static final double LIKED = 0.5;
    private static final double AHEAD = 0.25;
    private static final int MOST = 2000;
    private static final String CHANNEL = "channel ";
    private static final Pattern NO_LETTERS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");

    private static Taste instance;

    private static final class Weight {
        double value;
        long day;
    }

    private final File file;
    private final Map<String, Weight> weights = new HashMap<>();
    /** Videos that were opened: they go to the end, so that the next episode stands in front. */
    private final Set<String> seen = new LinkedHashSet<>();

    static synchronized Taste of(Context ctx) {
        if (instance == null) instance = new Taste(new File(ctx.getFilesDir(), "taste"));
        return instance;
    }

    Taste(File file) {
        this.file = file;
        try {
            for (String line : Files.readAllLines(file.toPath())) {
                String[] f = line.split("\t", 3);
                if (f.length == 1) seen.add(f[0]);
                if (f.length < 3) continue;
                Weight w = new Weight();
                w.value = Double.parseDouble(f[0]);
                w.day = Long.parseLong(f[1]);
                weights.put(f[2], w);
            }
        } catch (IOException | NumberFormatException ignored) {   // nothing learned yet
        }
    }

    /** How likely this video is opened now, from 0 to 1. */
    synchronized double like(Shelf.Item item, LocalDateTime now) {
        double sum = START;
        for (String part : parts(item, now)) sum += value(weights.get(part), now);
        return 1 / (1 + Math.exp(-sum));
    }

    synchronized void learn(Shelf.Item item, LocalDateTime now, boolean opened) {
        double step = opened ? RATE * (1 - like(item, now)) : -RATE * PASSED * like(item, now);
        for (String part : parts(item, now)) {
            Weight w = weights.computeIfAbsent(part, p -> new Weight());
            w.value = value(w, now) + step;
            w.day = now.toLocalDate().toEpochDay();
        }
        if (opened && !item.id.isEmpty()) {
            seen.remove(item.id);
            seen.add(item.id);
        }
        save(now);
    }

    /** A video of this YouTube channel ("UC...") was watched here for some minutes. */
    synchronized void watched(String channel, LocalDateTime now) {
        Weight w = weights.computeIfAbsent(CHANNEL + channel, c -> new Weight());
        w.value = value(w, now) + 1;
        w.day = now.toLocalDate().toEpochDay();
        save(now);
    }

    /** The channels that are watched most, at most so many. */
    synchronized List<String> channels(int most, LocalDateTime now) {
        List<String> out = new ArrayList<>();
        for (String part : weights.keySet()) if (part.startsWith(CHANNEL)) out.add(part);
        out.sort((a, b) -> Double.compare(value(weights.get(b), now), value(weights.get(a), now)));
        out.replaceAll(part -> part.substring(CHANNEL.length()));
        return out.size() > most ? new ArrayList<>(out.subList(0, most)) : out;
    }

    /** Begins again, as on the first day. */
    synchronized void forget() {
        weights.clear();
        seen.clear();
        file.delete();
    }

    private void save(LocalDateTime now) {
        if (weights.size() > MOST) {
            List<Map.Entry<String, Weight>> weakest = new ArrayList<>(weights.entrySet());
            weakest.sort((a, b) -> Double.compare(Math.abs(value(a.getValue(), now)), Math.abs(value(b.getValue(), now))));
            for (int i = 0; i < MOST / 4; i++) weights.remove(weakest.get(i).getKey());
        }
        while (seen.size() > MOST / 4) seen.remove(seen.iterator().next());   // the oldest one
        StringBuilder out = new StringBuilder();
        for (String id : seen) out.append(id).append('\n');
        weights.forEach((part, w) -> out.append(w.value).append('\t').append(w.day).append('\t').append(part).append('\n'));
        try {
            Shelf.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {   // it learns again
        }
    }

    /**
     * Liked ones first, opened ones last; where nothing is known the order stays as it is (newest first).
     *
     * @param chosen from the lists that are made for this TV or its country: another video must be liked clearly
     *               better to stand before one of these
     */
    synchronized List<Shelf.Item> order(List<Shelf.Item> items, Set<Shelf.Item> chosen, LocalDateTime now) {
        Map<Shelf.Item, Double> rank = new HashMap<>();
        for (Shelf.Item i : items) rank.put(i, seen.contains(i.id) ? -1 : like(i, now) + (chosen.contains(i) ? AHEAD : 0));
        List<Shelf.Item> out = new ArrayList<>(items);
        out.sort((a, b) -> Double.compare(rank.get(b), rank.get(a)));
        return out;
    }

    synchronized boolean liked(Shelf.Item item, LocalDateTime now) {
        return !seen.contains(item.id) && like(item, now) >= LIKED;
    }

    private static double value(Weight w, LocalDateTime now) {
        return w == null ? 0 : w.value * Math.pow(0.5, Math.max(0, now.toLocalDate().toEpochDay() - w.day) / HALF_LIFE);
    }

    /** What the video is made of, for the weights. */
    private static Set<String> parts(Shelf.Item item, LocalDateTime now) {
        String name = item.name.toLowerCase(Locale.ROOT), channel = item.channel.toLowerCase(Locale.ROOT);
        String when = "@" + (now.getHour() + 1) / 6;   // night, morning, afternoon, evening (from 17:00)
        Set<String> out = new HashSet<>();
        out.add("name " + name);
        out.add("name " + name + when);
        if (!channel.isEmpty()) {
            out.add("from " + channel);
            out.add("from " + channel + when);
        }
        for (String word : NO_LETTERS.split(name)) if (word.length() > 3) out.add("word " + word);
        // Short words in a description say nothing ("with", "their", "after").
        for (String word : NO_LETTERS.split(item.about.toLowerCase(Locale.ROOT))) if (word.length() > 5) out.add("about " + word);
        return out;
    }
}
