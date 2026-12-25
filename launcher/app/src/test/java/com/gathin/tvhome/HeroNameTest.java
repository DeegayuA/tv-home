package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HeroNameTest {
    @Test public void longNamesGetSmallerLettersAndThenASecondLine() {
        assertEquals("fits", 40, MainActivity.nameSize(800, 800), 0);
        assertEquals("a little smaller, still one line", 31.36, MainActivity.nameSize(1000, 800), 0.01);
        assertEquals("two lines", 25, MainActivity.nameSize(1600, 800), 0);
    }
}
