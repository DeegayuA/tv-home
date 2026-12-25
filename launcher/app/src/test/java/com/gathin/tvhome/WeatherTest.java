package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class WeatherTest {
    @Test public void theTimeZoneNamesTheCity() {
        assertEquals("Colombo", Weather.city("Asia/Colombo"));
        assertEquals("Buenos Aires", Weather.city("America/Argentina/Buenos_Aires"));
        assertEquals("", Weather.city("Etc/GMT-5"));
        assertEquals("", Weather.city("UTC"));
    }

    @Test public void degreesAreWhole() {
        assertEquals("25\u00b0", Weather.degrees(24.9));
        assertEquals("0\u00b0", Weather.degrees(-0.4));
    }

    @Test public void everyKindHasItsPicture() {
        assertEquals(R.drawable.lights_sun, Weather.picture(0, true));
        assertEquals(R.drawable.lights_moon, Weather.picture(1, false));
        assertEquals(R.drawable.weather_cloud, Weather.picture(3, true));
        assertEquals(R.drawable.weather_fog, Weather.picture(45, true));
        assertEquals(R.drawable.weather_rain, Weather.picture(81, true));
        assertEquals(R.drawable.weather_snow, Weather.picture(85, true));
        assertEquals(R.drawable.weather_storm, Weather.picture(95, true));
    }

    @Test public void theScreenSaverDrawsWhatIsOutside() {
        assertEquals(0, Weather.sky(0, true)[0], 0);     // no cloud
        assertEquals(1, Weather.sky(65, true)[1], 0);    // rain
        assertEquals(1, Weather.sky(73, false)[2], 0);   // snow
        assertEquals(1, Weather.sky(95, true)[3], 0);    // thunder
        assertEquals(0, Weather.sky(3, false)[4], 0);    // night
        assertEquals(1, Weather.sky(45, true)[5], 0);    // fog
        for (int code = 0; code < 100; code++) assertEquals(6, Weather.sky(code, true).length);
    }
}
