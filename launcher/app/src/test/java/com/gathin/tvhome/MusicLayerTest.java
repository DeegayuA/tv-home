package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "Picture and music": the messages for a music effect of the controller that lies over the live picture. As WLED 16 wants
 *  and gives them. */
public class MusicLayerTest {
    private static final String OVER = "{\"id\":1,\"start\":0,\"stop\":10,\"grp\":1,\"spc\":0,\"of\":7,\"on\":true,\"bri\":255,\"frz\":false,"
            + "\"rev\":false,\"mi\":true,\"bm\":14,\"col\":[\"999999\",\"000000\",\"999999\"],\"fx\":156,\"sx\":128,\"ix\":128,\"c1\":128,"
            + "\"c2\":128,\"c3\":16,\"o1\":false,\"o2\":false,\"o3\":false,\"pal\":2}";
    private static final String STATE = "{\"on\":true,\"bri\":128,\"AudioReactive\":{\"on\":true},\"mainseg\":0,\"seg\":[{\"id\":0,"
            + "\"start\":0,\"stop\":10,\"len\":10,\"grp\":1,\"spc\":0,\"of\":3,\"on\":true,\"frz\":false,\"bri\":255,\"fx\":106,\"sel\":true,"
            + "\"rev\":true,\"mi\":false,\"bm\":0}]}";
    private static final String CONFIG = "{\"rev\":[1,0],\"nw\":{\"espnow\":true,\"linked_remote\":[\"a1b2c3d4e5f6\"],\"ins\":[]},"
            + "\"hw\":{\"led\":{\"total\":10,\"fps\":60,\"rgbwm\":255,\"ins\":[{\"start\":0,\"len\":10,\"rgbwm\":0}]}},"
            + "\"light\":{\"scale-bri\":100,\"gc\":{\"bri\":1,\"col\":2.8,\"val\":2.8},\"tr\":{\"dur\":7}},"
            + "\"if\":{\"live\":{\"en\":true,\"mso\":false,\"no-gc\":true}}}";

    @Test public void theEffectLiesOverThePicture() {
        assertEquals(OVER, Lights.layer(10, 7, 153, Effects.usual(156, "Rate of fall,Sensitivity;!,!;!;1v;ix=128,m12=2,si=0", 0)));
        String picture = Lights.message(false, 40, "picture", new int[]{0xFF5A00, 0xE01060, 0x3020D0});
        String look = picture.substring(picture.indexOf("\"seg\"")), own = "\"seg\":[{\"id\":0,\"start\":0,\"stop\":10,\"grp\":1,\"spc\":0,"
                + "\"of\":0,\"on\":true,\"bri\":255,\"rev\":false,\"mi\":false,\"col\":[\"FF5A00\",\"E01060\",\"3020D0\"],\"fx\":15,\"sx\":3,\"ix\":4,\"pal\":4}";
        assertEquals(own + "," + OVER + "]}", Lights.layered(look, 10, OVER));
        assertEquals("the picture alone", own + "]}", Lights.layered(look, 10, null));
    }

    /** A controller that has started anew has forgotten the setting. One with a PIN may keep it. */
    @Test public void theControllerSaysWhereTheLiveColoursGo() {
        assertTrue(Lights.alone("{\"live\":true,\"liveseg\":0,\"lm\":\"UDP\"}"));
        assertFalse(Lights.alone("{\"live\":true,\"liveseg\":-1,\"lm\":\"UDP\"}"));
        assertFalse("an old WLED", Lights.alone("{\"live\":true,\"lm\":\"UDP\"}"));
    }

    /** Dark lights whose controller has started after the last look have lost their power: nobody has switched them off. */
    @Test public void theControllerSaysHowLongItHasBeenRunning() {
        assertEquals(7_000L, Lights.uptime("{\"ver\":\"16.0.1\",\"uptime\":7,\"time\":\"2026-12-28, 23:15:00\"}"));
        assertEquals("fifty days", 4_320_000_000L, Lights.uptime("{\"uptime\":4320000}"));
        assertTrue("one that does not say it has always been running", Lights.uptime("{\"live\":true}") > 1L << 60);
    }

    @Test public void itGoesAndThePictureGetsItsPlaceBack() {
        assertEquals("{\"tt\":0,\"bs\":0,\"udpn\":{\"nn\":true},\"seg\":[{\"id\":0,\"frz\":false,\"start\":0,\"stop\":10,\"len\":10,\"grp\":1,"
                + "\"spc\":0,\"of\":3,\"rev\":true},{\"id\":1,\"stop\":0}]}", Lights.flat(STATE));
        assertEquals("{\"tt\":0,\"bs\":0,\"udpn\":{\"nn\":true},\"seg\":[{\"id\":0,\"frz\":false},{\"id\":1,\"stop\":0}]}", Lights.flat("{}"));
    }

    @Test public void theMusicHasRoomAboveThePicture() {
        int[][] normal = {{40, 40, 153}, {80, 55, 114}, {100, 55, 114}, {10, 10, 170}}, wide = {{40, 37, 113}, {100, 37, 113}, {20, 20, 170}};
        for (int[] one : normal) {
            assertEquals(one[1], Lights.room(one[0], false));
            assertEquals(one[2], Lights.grey(one[1], false));
        }
        for (int[] one : wide) {
            assertEquals(one[1], Lights.room(one[0], true));
            assertEquals(one[2], Lights.grey(one[1], true));
        }
        for (int percent = 1; percent <= 100; percent++) {
            for (boolean strong : new boolean[]{false, true}) {
                int base = Lights.room(percent, strong);
                double brightest = 255.0 * base * (strong ? 1.5 : 1) / 100, times = 255.0 / (255 - Lights.grey(base, strong));   // "dodge"
                assertTrue(percent + " %: " + times, times > 1.79 && times < 3.01);
                assertTrue(percent + " % turns white", brightest * times < 255.01);
            }
        }
    }

    @Test public void theControllerKeepsItsOwnSettings() {
        String own = "\"hw\":{\"led\":{\"fps\":60,\"rgbwm\":255}},\"light\":{\"gc\":{\"bri\":1,\"col\":2.8,\"val\":2.8}},";
        assertEquals("{\"pin\":\"\",\"nw\":{\"linked_remote\":[\"a1b2c3d4e5f6\"]}," + own + "\"if\":{\"live\":{\"mso\":true}},\"sv\":false}",
                Lights.mainOnly(CONFIG, true));
        assertEquals("the way back, and no remotes", "{" + own + "\"if\":{\"live\":{\"mso\":false}},\"sv\":false}",
                Lights.mainOnly(CONFIG.replace("\"linked_remote\":[\"a1b2c3d4e5f6\"],", ""), false));
        assertNull("not without them", Lights.mainOnly("{\"hw\":{\"led\":{\"fps\":60}}}", true));
        assertNull("no answer", Lights.mainOnly(null, true));
    }

    @Test public void onlyWhereItWorks() {
        assertTrue(Lights.canLayer(STATE));
        assertFalse("before WLED 16", Lights.canLayer(STATE.replace(",\"bm\":0", "")));
        assertFalse("its microphone is off", Lights.canLayer(STATE.replace("{\"on\":true}", "{\"on\":false}")));
        assertFalse("somebody has a second segment", Lights.canLayer(STATE.replace("]}", ",{\"id\":1,\"bm\":0}]}")));
        assertTrue("the second one is ours", Lights.canLayer(STATE.replace("]}", "," + OVER + "]}")));
        assertFalse("and there is a third", Lights.canLayer(STATE.replace("]}", "," + OVER + ",{\"id\":2,\"bm\":0}]}")));
    }
}
