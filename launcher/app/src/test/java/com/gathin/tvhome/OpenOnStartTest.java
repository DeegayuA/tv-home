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
        // SELF: another page of this app, such as the lights, or YouTube's app that TubeActivity has just opened
        for (String back : new String[]{"", SELF, stock, tv, YOUTUBE}) assertTrue(back, OpenOnStart.toHome(back, YOUTUBE, tv, SELF, stock));
        for (String back : new String[]{"", stock, tv}) assertTrue(back, OpenOnStart.toHome(back, "", tv, SELF, stock));   // after a restart
        for (String before : new String[]{YOUTUBE, null, ""}) assertFalse(OpenOnStart.toHome(netflix, before, tv, SELF, stock));   // the remote's button
        for (String none : new String[]{"", SELF}) assertFalse(OpenOnStart.toHome(none, null, tv, SELF, stock));   // Home was there, and what somebody opens has no window yet
        assertTrue(OpenOnStart.toHome(tv, null, tv, SELF, stock));   // the TV puts its last socket over Home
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
