package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpenOnStartTest {
    private static final String SELF = "com.gathin.tvhome";
    private static final String YOUTUBE = "com.google.android.youtube.tv";

    @Test public void firstHomeOfANewBootOpensTheApp() {
        assertTrue(OpenOnStart.due(12, 11, YOUTUBE, SELF));
        assertTrue(OpenOnStart.due(0, -1, YOUTUBE, SELF));
    }

    @Test public void laterHomeOfTheSameBootStaysHome() {
        assertFalse(OpenOnStart.due(12, 12, YOUTUBE, SELF));
    }

    @Test public void unknownBootCountStaysHome() {
        assertFalse(OpenOnStart.due(-1, -1, YOUTUBE, SELF));
    }

    @Test public void offStaysHome() {
        assertFalse(OpenOnStart.due(12, 11, "", SELF));
        assertFalse(OpenOnStart.due(12, 11, null, SELF));
    }

    @Test public void theLauncherItselfIsNeverOpened() {
        assertFalse(OpenOnStart.due(12, 11, SELF, SELF));
    }

    @Test public void televisionUnlessSomebodyChoseSomething() {
        String stock = "com.google.android.apps.tv.launcherx", tv = "com.tcl.tv", netflix = "com.netflix.ninja";
        for (String home : new String[]{"", SELF, stock}) assertTrue(OpenOnStart.toTelevision(home, YOUTUBE, tv, SELF, stock));
        assertTrue(OpenOnStart.toTelevision(YOUTUBE, YOUTUBE, tv, SELF, stock));   // the app of last time is back
        assertFalse(OpenOnStart.toTelevision(netflix, YOUTUBE, tv, SELF, stock));   // the remote's button
        assertFalse(OpenOnStart.toTelevision(netflix, null, tv, SELF, stock));
        assertFalse(OpenOnStart.toTelevision(tv, tv, tv, SELF, stock));   // on already, or the PS5 woke the TV
    }

    @Test public void homeUnlessSomebodyChoseSomething() {
        String stock = "com.google.android.apps.tv.launcherx", tv = "com.tcl.tv", netflix = "com.netflix.ninja";
        for (String back : new String[]{"", stock, tv, YOUTUBE}) assertTrue(back, OpenOnStart.toHome(back, YOUTUBE, tv, stock));
        assertFalse(OpenOnStart.toHome(netflix, YOUTUBE, tv, stock));   // the remote's button
        assertFalse(OpenOnStart.toHome(netflix, null, tv, stock));
        assertTrue(OpenOnStart.toHome(SELF, SELF, tv, stock));     // another page of this app, such as the lights
        assertFalse(OpenOnStart.toHome(SELF, null, tv, stock));    // Home was there, and what somebody opens has no window yet
    }

    @Test public void settingsGoRoundTheirChoices() {
        Integer[] columns = {4, 5, 6, 7};
        assertEquals(4, (int) LauncherSettingsActivity.next(columns, 7, 1));
        assertEquals(7, (int) LauncherSettingsActivity.next(columns, 4, -1));
        assertEquals(5, (int) LauncherSettingsActivity.next(columns, 9, 1));   // from a theme
    }

    @Test public void onlineTheAppOpensAtOnce() {
        assertTrue(OpenOnStart.opensNow(true, 1_000, 60_000));
    }

    @Test public void offlineTheAppWaitsUntilTheEndOfTheWait() {
        assertFalse(OpenOnStart.opensNow(false, 59_999, 60_000));
        assertTrue(OpenOnStart.opensNow(false, 60_000, 60_000));
    }

    @Test
    public void wakeNeedsBothTheRowAndTheSwitch() {
        assertTrue(OpenOnStart.onWake(true, true));
        assertFalse(OpenOnStart.onWake(true, false));
        assertFalse(OpenOnStart.onWake(false, true));
    }
}
