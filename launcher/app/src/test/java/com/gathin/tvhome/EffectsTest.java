package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** The lines are those of WLED 16. */
public class EffectsTest {
    private static final String FIRE = "Cooling,Spark rate,,2D Blur,Boost;;!;1;pal=35,sx=64,ix=160,m12=1,c2=128",
            WATERFALL = "!,Adjust color,Select bin,Volume (min);!,!;!;01f;c2=0,m12=2,si=0", PLANK = "Scroll speed,,# of bands;;;2f;si=0";

    @Test public void theControllerSaysWhatAnEffectCanBeTold() {
        String[] fire = Effects.controls(FIRE);
        assertEquals("Cooling", fire[1]);
        assertNull(fire[3]);
        assertEquals("Boost", fire[5]);
        assertEquals("the usual name", "", Effects.controls(WATERFALL)[1]);
        assertEquals("", Effects.controls("")[2]);
        assertNull(Effects.controls("")[3]);
        assertTrue(Effects.palette(FIRE));
        assertFalse(Effects.palette("Fade speed,Spawn speed;;;;m12=0"));
    }

    @Test public void itBeginsAsItsMakerWantsIt() {
        int[] fire = Effects.usual(66, FIRE, 2);
        assertEquals("66,64,160,128,128,16,0,0,0,35,1,2", Effects.text(fire));
        assertArrayEquals(fire, Effects.values(Effects.text(fire)));
        assertEquals(9, Effects.values("broken")[Effects.ID]);
        assertEquals("\"fx\":66,\"sx\":64,\"ix\":160,\"c1\":128,\"c2\":128,\"c3\":16,\"o1\":false,\"o2\":false,\"o3\":false,\"pal\":35",
                Effects.json(fire));
    }

    @Test public void onlyWhatAStripCanShow() {
        assertEquals(Arrays.asList(2, 0), Effects.all(new String[]{"Waterfall", "Funky Plank", "Fire", "RSVD"},
                new String[]{WATERFALL, PLANK, FIRE, ""}));
        assertTrue(Effects.hears(WATERFALL));
        assertFalse(Effects.hears(FIRE));
    }

    @Test public void theMessageHoldsTheEffect() {
        String message = Lights.message(true, 100, "effect", new int[]{0x102000, 0, 0x000010}, Effects.json(Effects.usual(66, FIRE, 0)));
        assertTrue(message, message.contains("\"col\":[\"7FFF00\",\"000000\",\"0000FF\"],\"fx\":66,"));
    }
}
