package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HeroNameTest {
    @Test public void longNamesGetSmallerLettersAndThenASecondLine() {
        assertEquals("fits", 40, MainActivity.nameSize(800, 800), 0);
        assertEquals("a little smaller, still one line", 31.36, MainActivity.nameSize(1000, 800), 0.01);
        assertEquals("two lines", 25, MainActivity.nameSize(1600, 800), 0);
    }

    @Test public void theShelfGetsSmallerBeforeItReachesTheClock() {
        assertEquals("room enough", 1, MainActivity.heroScale(300, 280), 0);
        assertEquals("as high as the room", 0.75, MainActivity.heroScale(210, 280), 0.001);
        assertEquals("still to be read", 0.5, MainActivity.heroScale(-20, 280), 0);
    }
}
