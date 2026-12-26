package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A tile for every HDMI socket in use, under the name its owner gave it: here, in the TV's own settings, or else the
 * TV's word for the socket. Nothing is set up by hand, so this works on every Android TV. It also keeps the names the
 * owner gave to other tiles.
 */
final class HdmiTiles {
    /** What config.xml (dock_apps, shelf_feeds) calls a socket with normal television, and one with a game console. */
    static final String TELEVISION = "tv", GAMES = "ps5";
    private static final String NAME = "name:", SEEN = "hdmi_seen";
    private static final Pattern NUMBER = Pattern.compile("(\\d+)(?!.*\\d)"),
            STREAMING = Pattern.compile("\\b(apple|android|google|fire|mi|smart)[ -]?tv\\b|chromecast|roku|stick"),
            CONSOLE = Pattern.compile("\\bps ?\\d?\\b|playstation|xbox|nintendo|switch|\\bwii|steam|\\bgam(e|es|ing)\\b|console"),
            SET_TOP_BOX = Pattern.compile("\\btv\\b|television|\\bstb\\b|\\bbox\\b|dialog|\\bpeo\\b|dish|cable|satellite|decoder|tuner|antenna");

    static final class Socket {
        /** "hdmi1": stays the same whatever its name is. */
        final String key;
        /** What Android calls it. */
        final String id;
        final String name;
        /** TELEVISION, GAMES, or the key when it is neither. */
        final String place;

        Socket(String key, String id, String name, String place) {
            this.key = key;
            this.id = id;
            this.name = name;
            this.place = place;
        }

        @Override public String toString() { return key + "=" + name; }
    }

    private HdmiTiles() { }

    /**
     * The sockets to show: every one with a name, and every one something was ever connected to. A TV that tells neither
     * shows all of them.
     *
     * @param sources config.xml input_sources, where "-" leaves an input out
     */
    static List<Socket> find(Context ctx, List<String> sources) {
        List<Socket> used = new ArrayList<>(), all = new ArrayList<>();
        TvInputManager tv = ctx.getSystemService(TvInputManager.class);
        if (tv == null) return used;
        SharedPreferences choices = choices(ctx);
        Set<String> seen = new HashSet<>(choices.getStringSet(SEEN, Collections.emptySet())), removed = LibraryApps.loadRemoved(ctx);
        Set<String> places = new HashSet<>(), busy = new HashSet<>();
        int known = seen.size();
        try {
            List<TvInputInfo> inputs = tv.getTvInputList();
            for (TvInputInfo i : inputs) if (i.getParentId() != null) busy.add(i.getParentId());   // it says what it is (CEC)
            for (TvInputInfo i : inputs) {
                Integer source = InputSources.mapped(sources, i.getId());
                if (i.getType() != TvInputInfo.TYPE_HDMI || !i.isPassthroughInput() || i.getParentId() != null || i.isHidden(ctx)
                        || source != null && source < 0) continue;
                String label = String.valueOf(i.loadLabel(ctx)), key = key(label, i.getId());
                if (removed.contains(key)) continue;
                String given = InputNames.tidy(i.loadCustomLabel(ctx));
                String name = name(ctx, key, given != null ? given : label), place = kind(name);
                if (place.isEmpty() || !places.add(place)) place = key;   // only one of a kind stands in the first row
                Socket socket = new Socket(key, i.getId(), name, place);
                if (busy.contains(i.getId()) || tv.getInputState(i.getId()) == TvInputManager.INPUT_STATE_CONNECTED) seen.add(key);
                all.add(socket);
                if (seen.contains(key) || !name.equals(label)) used.add(socket);
            }
        } catch (RuntimeException e) {   // the TV's input service is still starting, or is not what it says
            Log.w("TvHome", "No inputs", e);
        }
        if (seen.size() > known) choices.edit().putStringSet(SEEN, seen).apply();
        return used.isEmpty() ? all : used;
    }

    /** A console is on, not only plugged in: any of them, also one without a tile. */
    static boolean consoleOn(Context ctx) {
        TvInputManager tv = ctx.getSystemService(TvInputManager.class);
        if (tv == null) return false;
        try {
            for (TvInputInfo i : tv.getTvInputList()) {   // the sockets, and what says by itself what it is (CEC)
                // An AV socket always says that something is there.
                if (i.getType() != TvInputInfo.TYPE_HDMI || tv.getInputState(i.getId()) != TvInputManager.INPUT_STATE_CONNECTED) continue;
                String label = String.valueOf(i.loadLabel(ctx)), given = InputNames.tidy(i.loadCustomLabel(ctx));
                String says = given != null ? given : label;
                // The number in "PlayStation 4" is not that of a socket.
                if (kind(i.getParentId() != null ? says : name(ctx, key(label, i.getId()), says)).equals(GAMES)) return true;
            }
        } catch (RuntimeException e) {   // as in find()
            Log.w("TvHome", "No inputs", e);
        }
        return false;
    }

    /** The tile of a USB stick, and the apps that can show what is on it: the TV's own first. */
    static final String USB = "usb", USB_KEY = USB + "/page";
    private static final String[] USB_APPS = {"com.tcl.ui_mediaCenter", "org.videolan.vlc", "org.xbmc.kodi"};

    /** What opens a stick that is plugged in now, or null: no stick, or nothing on this TV can show it. */
    static Intent usb(Context ctx) {
        StorageManager storage = ctx.getSystemService(StorageManager.class);
        boolean stick = false;
        for (StorageVolume v : storage.getStorageVolumes()) {
            stick |= v.isRemovable() && Environment.MEDIA_MOUNTED.equals(v.getState());
        }
        if (!stick) return null;
        for (String app : USB_APPS) {
            Intent open = ctx.getPackageManager().getLeanbackLaunchIntentForPackage(app);
            if (open != null) return open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return null;
    }

    /** Which tiles there are: another text means that Home is out of date. */
    static String state(List<Socket> sockets, boolean stick) {
        return sockets + (stick ? USB : "");
    }

    /** The owner's name for a tile, or the one it has anyway. */
    static String name(Context ctx, String key, String otherwise) {
        return choices(ctx).getString(NAME + key, otherwise);
    }

    /** An empty name gives the tile its old one back. */
    static void rename(Context ctx, String key, String name) {
        String clean = name.replaceAll("\\s+", " ").trim();
        if (clean.isEmpty()) choices(ctx).edit().remove(NAME + key).apply();
        else choices(ctx).edit().putString(NAME + key, clean).apply();
    }

    private static SharedPreferences choices(Context ctx) {
        return ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
    }

    // ---- plain functions (HdmiTilesTest) -----------------------------------------------------------

    /** "hdmi1" for "HDMI 1"; from the id when the TV's word for it has no number. */
    static String key(String label, String id) {
        Matcher number = NUMBER.matcher(label);
        if (!number.find() && !(number = NUMBER.matcher(id)).find()) return "hdmi";
        return "hdmi" + number.group(1);
    }

    /** What hangs on a socket with this name: TELEVISION, GAMES or "". An "Apple TV" is neither. */
    static String kind(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return STREAMING.matcher(n).find() ? "" : CONSOLE.matcher(n).find() ? GAMES : SET_TOP_BOX.matcher(n).find() ? TELEVISION : "";
    }

    /** The bundled picture for a tile with this name, or null: then it shows its name on a plain card. */
    static String banner(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.equals("tv") ? "banner_tv" : n.matches("ps ?5( pro)?|playstation ?5( pro)?") ? "banner_ps5" : null;
    }
}
