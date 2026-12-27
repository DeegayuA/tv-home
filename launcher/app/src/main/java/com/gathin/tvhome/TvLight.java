package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.time.LocalTime;

/**
 * How bright the TV's own picture is (the slider "Brightness" in its picture settings). TCL's TVs have a library for
 * it that every app may use (com.tcl.tv.display); on any other TV nothing here does anything.
 *
 * These TVs cannot measure the light in the room, so the time stands in for it: one brightness by day, one in the
 * evening, one late at night. Each of them is what somebody has chosen at that time of the day.
 */
final class TvLight {
    /** The TV changes its brightness by the time of the day. */
    static final String BY_TIME_KEY = "tv_light_by_time";
    private static final String PART_KEY = "tv_light_part", LEVEL_KEY = "tv_light_level_";
    static final int DAY = 0, EVENING = 1, NIGHT = 2;
    /** Until somebody chooses another one. */
    private static final int[] FIRST = {80, 45, 25};
    private static final LocalTime LATE = LocalTime.of(22, 30);
    private static final long STEP_MS = 100L;

    private static boolean failed, noRange;
    private static String range;
    /** The TV is asked once a second at most: the lights want to know it with every change of the picture. */
    private static final long FRESH_MS = 900L;
    private static long nowAt = -FRESH_MS, hdrAt = -FRESH_MS;
    private static int lastNow = -1;
    private static boolean lastHdr;
    /** On the way to the brightness of another part of the day: what the TV has now is nobody's choice. */
    private static volatile boolean gliding;

    private TvLight() {
    }

    /** 0 to 100, or -1 when this TV does not say it. A short call to a service of the TV. */
    static synchronized int now() {
        if (failed) return -1;
        if (SystemClock.elapsedRealtime() - nowAt < FRESH_MS) return lastNow;
        try {
            Class<?> type = Class.forName("com.tcl.tv.pq.TvBacklightManager");
            int now = (Integer) type.getMethod("getBacklight").invoke(type.getMethod("getInstance").invoke(null));
            nowAt = SystemClock.elapsedRealtime();
            return lastNow = now < 0 || now > 100 ? -1 : now;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError otherTv) {
            Log.i("TvLight", "no brightness from this TV: " + otherTv);
            failed = true;
            return -1;
        }
    }

    /** The picture on the TV has HDR now, whatever kind of it. false also on a TV that does not say it. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static synchronized boolean hdr() {
        if (noRange) return false;
        if (SystemClock.elapsedRealtime() - hdrAt < FRESH_MS) return lastHdr;
        try {
            String all = "com.tcl.tv.display.TvDisplayManager";
            Class<?> type = Class.forName(all);
            Class info = Class.forName(all + "$EnSignalInfoType");
            int now = (Integer) type.getMethod("getSignalInfo", info).invoke(type.getMethod("getInstance").invoke(null),
                    Enum.valueOf(info, "EN_SIGNAL_INFO_DYNAMIC_RANGE"));
            Object[] kinds = Class.forName(all + "$EnHdrType").getEnumConstants();
            String name = now < 0 || now >= kinds.length ? "" : ((Enum<?>) kinds[now]).name();
            if (!name.equals(range)) Log.i("TvLight", "picture: " + now + " " + name);
            range = name;
            hdrAt = SystemClock.elapsedRealtime();
            return lastHdr = hdr(name);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError otherTv) {
            Log.i("TvLight", "this TV does not say whether a picture has HDR: " + otherTv);
            noRange = true;
            return false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(int level, boolean keep) {
        try {
            Class<?> type = Class.forName("com.tcl.tv.pq.TvBacklightManager");
            Class apply = Class.forName("com.tcl.tv.pq.EnApplyType"), act = Class.forName("com.tcl.tv.pq.EnTclActType");
            type.getMethod("setBacklight", apply, int.class, act).invoke(type.getMethod("getInstance").invoke(null),
                    Enum.valueOf(apply, "EN_APPLY_ALL_PICMODE"), level,
                    Enum.valueOf(act, keep ? "EN_TCL_ACT_EXEC_SAVE" : "EN_TCL_ACT_EXEC"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError otherTv) {
            Log.i("TvLight", "the brightness stays: " + otherTv);
        }
    }

    /** On: what the TV has now is right for this time of the day. */
    static void byTime(SharedPreferences settings, boolean on) {
        SharedPreferences.Editor edit = settings.edit().putBoolean(BY_TIME_KEY, on);
        int part = part(LocalTime.now()), now = now();
        if (on) edit.putInt(PART_KEY, part);
        if (on && now >= 0) edit.putInt(LEVEL_KEY + part, now);
        edit.apply();
    }

    /** Once a minute while the TV is on. In another part of the day the brightness glides to the one for it.
     *  @param plain Home is in front. A film with HDR has a brightness of its own, which says nothing about the room. */
    static void look(Context ctx, boolean plain) {
        SharedPreferences settings = ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE);
        if (!settings.getBoolean(BY_TIME_KEY, false)) return;
        int part = part(LocalTime.now()), before = settings.getInt(PART_KEY, part), now = now();
        if (now < 0) return;
        if (part == before) {
            if (plain && !gliding && now != settings.getInt(LEVEL_KEY + part, -1)) settings.edit().putInt(LEVEL_KEY + part, now).apply();
            return;
        }
        int level = level(part, settings.getInt(LEVEL_KEY + part, -1), settings.getInt(LEVEL_KEY + before, -1));
        settings.edit().putInt(PART_KEY, part).putInt(LEVEL_KEY + part, level).apply();
        gliding = true;
        new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            for (int at = now; at != level; at += Integer.signum(level - at)) {
                set(at, false);
                SystemClock.sleep(STEP_MS);
            }
            set(level, true);
            SystemClock.sleep(FRESH_MS);   // now() may still give a value from the way
            gliding = false;
        }, "tv light").start();
    }

    /**
     * For the screen saver: the TV has a brightness of its own for pictures with HDR, mostly the brightest there is, and
     * a video that jumps to it at night is no calm picture. The TV is told the usual one again, and does not save it: a
     * film with HDR keeps its own.
     */
    static final class Steady {
        private int level = -1, last = -1, bright = -1;

        /** Every few seconds, and first of all while the picture is a usual one. */
        void look() {
            boolean hdr = hdr();
            int now = now(), wanted = step(hdr, now);
            if (wanted < 0) return;
            Log.i("TvLight", "HDR in the screen saver: " + now + ", back to " + wanted);
            set(wanted, false);
        }

        /** The brightness to set, or -1. Only the TV's own jump is taken back, not what somebody chooses by hand. */
        int step(boolean hdr, int now) {
            if (now < 0) return -1;
            if (!hdr) {
                // The one from the last time: this one may already be that of a picture with HDR that just begins.
                level = level < 0 || last < 0 ? level < 0 ? now : level : last;
                last = now;
                bright = -1;
                return -1;
            }
            last = -1;
            if (level < 0 || now == level) return -1;
            if (bright < 0) bright = now;
            return now == bright ? level : -1;
        }
    }

    // ---- plain functions (TvLightTest) ------------------------------------------------------------

    static boolean hdr(String kind) {
        return kind.matches(".*(HDR10|HLG|DOLBY|PRIMIUM).*");
    }

    static int part(LocalTime now) {
        return !Lights.evening(now) ? DAY : now.isBefore(LATE) && now.getHour() > 12 ? EVENING : NIGHT;
    }

    /** @param own what was chosen for this part of the day, @param before for the one that ends now; -1: nothing yet.
     *  The first night is never brighter than the evening before it, and the first day never darker than the night. */
    static int level(int part, int own, int before) {
        if (own >= 0) return own;
        if (before < 0) return FIRST[part];
        return part == DAY ? Math.max(FIRST[part], before) : Math.min(FIRST[part], before);
    }

    /** The lights' brightness when it follows the TV's: so many times its number, from 0 to 100. A TV at 0 still shows a
     *  picture, so it counts as 1. */
    static int percent(int chosen, int tv, float times) {
        return tv < 0 ? chosen : Math.min(100, Math.round(Math.max(1, tv) * times));
    }
}
