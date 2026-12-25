package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class AmbientViewTest {
    private static int part(int colour, int shift) {
        return colour >> shift & 255;
    }

    @Test public void theLightsAreNeverPaleAndNeverJump() {
        for (String scene : AmbientView.SCENES) {
            int[] before = AmbientView.colours(scene, 100);
            for (double t = 100; t < 400; t += 4) {   // as often as the lights get them
                int[] now = AmbientView.colours(scene, t);
                assertEquals(3, now.length);
                for (int i = 0; i < 3; i++) {
                    assertEquals("no alpha", 0, now[i] >>> 24);
                    int r = part(now[i], 16), g = part(now[i], 8), b = part(now[i], 0);
                    int most = Math.max(r, Math.max(g, b)), least = Math.min(r, Math.min(g, b));
                    assertTrue(scene + " is pale after " + t, least < most * 0.6);
                    for (int shift = 0; shift <= 16; shift += 8) {
                        assertTrue(scene + " jumps after " + t, Math.abs(part(now[i], shift) - part(before[i], shift)) < 50);
                    }
                }
                before = now;
            }
        }
    }

    @Test public void theColoursWanderFromRightToLeft() {
        int[] first = AmbientView.colours("rain", 0), next = AmbientView.colours("rain", 24);
        assertArrayEquals(new int[]{first[1], first[2]}, new int[]{next[0], next[1]});
        assertNotEquals(first[0], first[2]);
        assertArrayEquals("an unknown scene is the first one", first, AmbientView.colours("nonsense", 0));
    }

    @Test public void everySceneIsComplete() {
        assertEquals(AmbientView.SCENES.length, AmbientView.SHADERS.length);
        for (String[] scene : AmbientView.SHADERS) {
            assertEquals(4, scene.length);
            for (int i = 0; i < 4; i++) {
                assertEquals(i > 0, scene[i].contains("void main()"));
                // Some graphics chips refuse a text with any other character, even in a comment.
                assertTrue(scene[i].chars().allMatch(c -> c == '\n' || c >= ' ' && c <= '~'));
            }
        }
    }

    @Test public void leftAndRightGoThroughAllScenes() {
        assertArrayEquals(AmbientView.SCENES, Arrays.copyOf(LofiDream.SCENES, AmbientView.SCENES.length));
        int count = LofiDream.SCENES.length;
        assertEquals(LofiDream.ALL, LofiDream.SCENES[LofiDream.next(0, -1, count)]);
        assertEquals(0, LofiDream.next(count - 1, 1, count));
        assertEquals(2, LofiDream.next(1, 1, count));
        assertEquals(count, LofiDream.SCENE_NAMES.length);
        assertEquals(LofiDream.SOUNDS.length, LofiDream.SOUND_NAMES.length);
    }
}
