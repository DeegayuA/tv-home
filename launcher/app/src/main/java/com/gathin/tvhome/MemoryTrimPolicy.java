package com.gathin.tvhome;

import android.content.ComponentCallbacks2;

/** Memory that affects the picture is released only when Home is not on screen. */
final class MemoryTrimPolicy {
    private MemoryTrimPolicy() {
    }

    static boolean shouldRelease(int level, boolean homeStarted) {
        if (homeStarted) return false;
        return level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL;
    }

    /**
     * The tiles too. With a key helper on, the process is never among those that Android ends, and YouTube alone makes it
     * send RUNNING_LOW on a TV with 2 GB. All tiles together are about 9 MB, but to load them again Home stood still for
     * a second each time somebody came back (TCL C645). Without a helper that memory may keep the process alive.
     */
    static boolean tilesToo(int level) {
        return level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND;
    }
}
