package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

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

    /** Not for a panel, not with colours of its own (Waterfall too), and not one that adds up its light until it is white. */
    @Test public void whatCanLieOverAPicture() {
        Map<String, String> music = Effects.music(
                new String[]{"Waterfall", "Funky Plank", "Fire", "Gravcenter", "Freqwave", "PS Sonic Boom", "Plasmoid"},
                new String[]{WATERFALL, PLANK, FIRE, "Rate of fall,Sensitivity;!,!;!;1v;ix=128,m12=2,si=0",
                        "Speed,Sound effect,Low bin,High bin,Pre-amp;;;01f;m12=2,si=0", "!,!,Color,Position,Bin,Mod,Filter,Blur;,!;!;1f;c2=63,c3=0,o2=1",
                        "Phase,# of pixels;!,!;!;01v;sx=128,ix=128,m12=0,si=0"});
        assertEquals(Arrays.asList("Gravcenter"), new ArrayList<>(music.values()));
        assertEquals("as its maker wants it", "Gravcenter", music.get("3,128,128,128,128,16,0,0,0,0,1,0"));
    }

    @Test public void theChoiceIsKept() {
        String one = Effects.text(Effects.usual(156, "", 0)), two = Effects.text(Effects.usual(140, WATERFALL, 0)), three = Effects.text(Effects.usual(129, "", 0));
        List<String> all = Arrays.asList(one, two, three);
        assertEquals("nobody has chosen", all, Effects.chosen(all, null));
        assertEquals(Arrays.asList(one, three), Effects.chosen(all, Effects.saved(Arrays.asList(three, one))));
        assertEquals(Arrays.asList(two), Effects.chosen(all, Effects.saved(Arrays.asList(two))));
        assertNull("nothing means all", Effects.saved(new ArrayList<>()));
        assertEquals("another controller does not have them", Arrays.asList(two), Effects.chosen(Arrays.asList(two), Effects.saved(Arrays.asList(one, three))));
    }

    @Test public void everySongGetsAnotherEffect() {
        List<String> all = Arrays.asList("a", "b", "c");
        Random random = new Random(1);
        Set<String> seen = new HashSet<>();
        String last = null;
        for (int i = 0; i < 100; i++) {
            String next = Effects.next(all, last, random);
            assertNotEquals(last, next);
            seen.add(next);
            last = next;
        }
        assertEquals(new HashSet<>(all), seen);
        assertEquals("only one is chosen", "a", Effects.next(Arrays.asList("a"), "a", random));
    }

    @Test public void theMessageHoldsTheEffect() {
        String message = Lights.message(true, 100, "effect", new int[]{0x102000, 0, 0x000010}, Effects.json(Effects.usual(66, FIRE, 0)));
        assertTrue(message, message.contains("\"col\":[\"7FFF00\",\"000000\",\"0000FF\"],\"fx\":66,"));
    }
}
