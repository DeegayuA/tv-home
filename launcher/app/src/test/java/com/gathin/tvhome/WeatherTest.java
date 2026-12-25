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
}
