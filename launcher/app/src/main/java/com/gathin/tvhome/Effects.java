package com.gathin.tvhome;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The effects that a WLED controller has built in, and what each of them can be told. The controller describes them
 * itself, one line for each: https://kno.wled.ge/interfaces/json-api/#effect-metadata
 */
final class Effects {
    /** The places in the list of numbers that is kept for an effect. SLIDERS are 0 to 255 (the last one to 31), SWITCHES 0
     *  or 1. COLOURS: Lights.GAMES_COLOURS, 0 is the picture on Home. */
    static final int ID = 0, SLIDERS = 1, SWITCHES = 6, PALETTE = 9, MIRROR = 10, COLOURS = 11;
    private static final String[] NAMES = {"fx", "sx", "ix", "c1", "c2", "c3", "o1", "o2", "o3", "pal"};
    /** Until somebody chooses: "Rainbow". */
    private static final int[] FIRST = {9, 128, 128, 128, 128, 16, 0, 0, 0, 0, 1, 0};

    private Effects() {
    }

    static int most(int place) {
        return place == SWITCHES - 1 ? 31 : place < SWITCHES ? 255 : 1;
    }

    static int[] values(String saved) {
        String[] parts = saved == null ? new String[0] : saved.split(",");
        if (parts.length != FIRST.length) return FIRST.clone();
        try {
            return Arrays.stream(parts).mapToInt(Integer::parseInt).toArray();
        } catch (NumberFormatException broken) {
            return FIRST.clone();
        }
    }

    static String text(int[] values) {
        StringBuilder out = new StringBuilder();
        for (int v : values) out.append(out.length() == 0 ? "" : ",").append(v);
        return out.toString();
    }

    /** For the controller. */
    static String json(int[] values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            out.append(i == 0 ? "\"" : ",\"").append(NAMES[i]).append("\":");
            if (i >= SWITCHES && i < PALETTE) out.append(values[i] == 1);
            else out.append(values[i]);
        }
        return out.toString();
    }

    /** The effect as its maker wants it to look. The colours stay. */
    static int[] usual(int id, String about, int colours) {
        int[] out = FIRST.clone();
        out[ID] = id;
        out[COLOURS] = colours;
        for (String one : part(about, 4).split(",")) {
            int is = one.indexOf('=');
            int place = is < 0 ? -1 : Arrays.asList(NAMES).indexOf(one.substring(0, is).trim());
            if (place < 1) continue;
            try {
                out[place] = Integer.parseInt(one.substring(is + 1).trim());
            } catch (NumberFormatException unknown) {   // it stays as it is
            }
        }
        return out;
    }

    /** What the controller calls its sliders and switches, by place; null: this effect does not use it, "": no name. */
    static String[] controls(String about) {
        String[] out = new String[PALETTE];
        if (about.isEmpty()) {   // it says nothing: speed and strength, as in the controller's own app
            out[1] = out[2] = "";
            return out;
        }
        String[] names = part(about, 0).split(",");
        for (int i = 0; i < names.length && i + 1 < PALETTE; i++) {
            String name = names[i].trim();
            if (!name.isEmpty()) out[i + 1] = name.equals("!") ? "" : name;
        }
        return out;
    }

    static boolean palette(String about) {
        return about.isEmpty() || !part(about, 2).trim().isEmpty() && !part(about, 2).trim().matches("\\d.*");
    }

    /** A strip can show it: not one that is only for a panel of LEDs, and not an empty place in the list. */
    static boolean strip(String name, String about) {
        String kind = part(about, 3);
        return !name.equals("RSVD") && !name.equals("-") && (!kind.contains("2") || kind.contains("1") || kind.contains("0"));
    }

    /** It moves with the sound that the controller hears. */
    static boolean hears(String about) {
        return part(about, 3).matches(".*[vf].*");
    }

    /** The numbers of all effects for a strip, by name. */
    static List<Integer> all(String[] names, String[] about) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) if (strip(names[i], i < about.length ? about[i] : "")) out.add(i);
        out.sort((a, b) -> names[a].toLowerCase(Locale.ROOT).compareTo(names[b].toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Sliders; colours; palette; kind; first values. */
    private static String part(String about, int at) {
        String[] parts = about.split(";", -1);
        return at < parts.length ? parts[at] : "";
    }
}
