package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class HouseActivityTest {
    @Test public void whatSomebodyTypesBecomesAnAddress() {
        assertEquals("http://192.0.2.7:8123", HouseActivity.address(" 192.0.2.7 "));
        assertEquals("http://homeassistant.local:8123/lovelace/tv", HouseActivity.address("homeassistant.local/lovelace/tv"));
        assertEquals("http://homeassistant:80", HouseActivity.address("homeassistant:80"));
        assertEquals("https://house.example.org", HouseActivity.address("house.example.org"));
        assertEquals("https://House.example.org/x", HouseActivity.address("https://House.example.org/x"));
        assertEquals("", HouseActivity.address("file:///sdcard"));
        assertEquals("", HouseActivity.address("  "));
    }

    @Test public void aWebsiteDoesNotGetThePortOfHomeAssistant() {
        assertEquals("https://example.org", HouseActivity.address("example.org", ""));
        assertEquals("http://192.0.2.7", HouseActivity.address("192.0.2.7", ""));
        assertEquals("http://nas/films", HouseActivity.address("nas/films", ""));
        assertEquals("http://nas:8080", HouseActivity.address("nas:8080", ""));
        assertEquals("http://nas.lan", HouseActivity.address("nas.lan", ""));
        assertEquals("http://fritz.box/films", HouseActivity.address("fritz.box/films", ""));
        assertEquals("https://lan.example.org", HouseActivity.address("lan.example.org", ""));
    }
}
