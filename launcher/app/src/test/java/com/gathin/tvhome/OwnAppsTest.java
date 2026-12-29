package com.gathin.tvhome;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which of the apps that came with a TV a button may open (Config.forPeople). */
public class OwnAppsTest {
    @Test
    public void noButtonLeadsIntoAFactoryMenuOrTheFirstSetUp() {
        for (String app : new String[]{"com.hisense.uifac/com.hisense.uifac.FacRootMenu", "com.dfm/com.dfm.MainActivity",
                "com.haier.tv.provision/com.haier.tv.provision.DefaultActivity",
                "com.android.tv.settings/com.android.tv.settings.system.FallbackHome",
                "com.google.android.tungsten.setupwraith/com.google.android.tungsten.setupwraith.MainActivity"}) {
            assertFalse(app, Config.forPeople(app));
        }
    }

    @Test
    public void theHomesAndTelevisionAppsOfTheMakersStay() {
        for (String app : new String[]{"com.cvte.tv.launcher.space/com.cvte.tv.launcher.MainActivity",
                "com.google.android.tvlauncher/com.google.android.tvlauncher.MainActivity", "com.tcl.tv/com.tcl.player.TVActivity",
                "com.mediatek.wwtv.tvcenter/com.mediatek.wwtv.tvcenter.nav.TurnkeyUiMainActivity"}) {
            assertTrue(app, Config.forPeople(app));
        }
    }

    @Test
    public void aSettingsAppIsNoHome() {
        assertTrue(Config.settingsApp("com.kgzn.setting"));
        assertTrue(Config.settingsApp("com.android.tv.settings"));
        for (String home : new String[]{"com.kgzn.mslauncher", "com.cvte.tv.launcher.space", "com.zeasn.oriontv.open.launcher"}) {
            assertFalse(home, Config.settingsApp(home));
        }
    }
}
