package com.gathin.tvhome;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.provider.Settings;

/** open_on_start_choice: the app Home opens once after each boot, picked in Launcher settings. */
final class OpenOnStart {
    /** The picked package in Config.SETTINGS_NAME; absent or empty means Off. */
    static final String KEY = "open_on_start";
    /** The boot whose first Home has been handled, shared with boot_to_live_tv. */
    static final String BOOT_PREFS = "boot";
    static final String BOOT_KEY = "live_tv_boot";

    /** Switched on, from standby too: "tv" shows normal television and "home" this launcher. "" or absent: what the TV
     *  brings up by itself. */
    static final String POWER_KEY = "power_on";
    static final String[] POWER = {"", "home", "tv"};
    static final int[] POWER_NAMES = {R.string.power_on_same, R.string.power_on_home, R.string.power_on_tv};
    /** On the intent for Home: go on to normal television. */
    static final String EXTRA_TV = "power_on_tv";

    private OpenOnStart() {
    }

    /** Whether the first Home of this boot opens {@code pkg}: a known boot not handled yet, and an app that is not
     *  the launcher itself (which would only reopen Home). */
    static boolean due(int boot, int handledBoot, String pkg, String self) {
        return boot >= 0 && boot != handledBoot && pkg != null && !pkg.isEmpty() && !pkg.equals(self);
    }

    /** open_on_start_on_wake needs the Open on start row, which is where the app is picked. */
    static boolean onWake(boolean choice, boolean onWake) {
        return choice && onWake;
    }

    static boolean television(Context ctx) {
        return "tv".equals(ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getString(POWER_KEY, ""));
    }

    /** From a home screen, or when the app of last time is just back. A console that woke the TV, or the remote's
     *  Netflix button, has put its own picture up, and that one stays, unless Netflix was also the app of last time.
     *  @param front the app in front, "" when none came up yet
     *  @param before the one when the TV was switched off; null for Home, "" when nobody knows
     *  @param tvApp the one that shows the HDMI sockets: normal television already, or the console */
    static boolean toTelevision(String front, String before, String tvApp, String self, String stockHome) {
        if (front.isEmpty() || front.equals(self) || front.equals(stockHome)) return true;
        return !front.equals(tvApp) && front.equals(before);
    }

    /** Somebody chose Home. Without a choice the TV does what it always did. */
    static boolean home(Context ctx) {
        return "home".equals(ctx.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getString(POWER_KEY, ""));
    }

    /** Home covers what the TV brings back by itself: a socket, the app of last time, or another page of this app. Another
     *  app that somebody opened with a button of the remote stays (Netflix is there 1 s after it woke a TCL C645). Was it
     *  also the app of last time, only the button tells the two apart (HomeKeyService.opensAnApp). Not every remote's
     *  button is heard, and then Home comes. */
    static boolean toHome(String front, String before, String tvApp, String self, String stockHome) {
        if (front.isEmpty() || front.equals(self)) return before != null;   // else what somebody opens over Home has no window yet
        return front.equals(tvApp) || front.equals(stockHome) || front.equals(before);
    }

    static int boot(Context ctx) {
        return Settings.Global.getInt(ctx.getContentResolver(), Settings.Global.BOOT_COUNT, -1);
    }

    /** A pick takes effect from the next boot: the Home that follows the pick stays Home. */
    static void skipThisBoot(Context ctx) {
        ctx.getSharedPreferences(BOOT_PREFS, Context.MODE_PRIVATE).edit().putInt(BOOT_KEY, boot(ctx)).commit();
    }

    /** open_on_start_network_wait: the app opens once the network is validated, or when the wait is over. */
    static boolean opensNow(boolean online, long now, long deadline) {
        return online || now >= deadline;
    }

    /** Android has reached the internet through the active network (ACCESS_NETWORK_STATE). */
    static boolean online(Context ctx) {
        // The application's: one made from an activity would keep that activity (see MainActivity.onCreate).
        ConnectivityManager cm = ctx.getApplicationContext().getSystemService(ConnectivityManager.class);
        Network n = cm != null ? cm.getActiveNetwork() : null;
        NetworkCapabilities caps = n != null ? cm.getNetworkCapabilities(n) : null;
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    /** The app's TV entry point, or its phone one; null when it is uninstalled or disabled, so Home stays. */
    static Intent intent(PackageManager pm, String pkg) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        return i != null ? i : pm.getLaunchIntentForPackage(pkg);
    }
}
