package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.os.AsyncTask;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.TimeZone;

/**
 * The weather beside the clock: "25° Colombo". From Open-Meteo, which needs no account and no key. It only gets the name
 * of a town: the one chosen in the settings, or until then the city that the TV's time zone is named after.
 */
final class Weather {
    /** In the settings. Missing: the city of the time zone. Empty: no weather. */
    static final String PLACE_KEY = "weather_place";
    private static final String TOWN = "https://geocoding-api.open-meteo.com/v1/search?count=10&name=";
    private static final String NOW = "https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code,is_day"
            + "&latitude=%s&longitude=%s&temperature_unit=%s";
    private static final long NEW_MS = 30 * 60_000L, OLD_MS = 3 * 60 * 60_000L, AGAIN_MS = 2 * 60_000L;

    /** When it was last asked for, and for which place. */
    private static long askedAt;
    private static String asked;

    private Weather() {
    }

    /** The name of the town, or "" for no weather. */
    static String place(Context context) {
        String chosen = context.getSharedPreferences(Config.SETTINGS_NAME, Context.MODE_PRIVATE).getString(PLACE_KEY, null);
        return chosen != null ? chosen : city(TimeZone.getDefault().getID());
    }

    /** Shows what is known, and asks for newer weather when that is old. Home calls it every minute. */
    static void show(TextView view) {
        Context context = view.getContext().getApplicationContext();
        String place = place(context);
        SharedPreferences known = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        long age = System.currentTimeMillis() - known.getLong("at", 0);
        boolean here = !place.isEmpty() && place.equals(known.getString("place", null)) && age >= 0;
        String text = here && age < OLD_MS ? known.getString("text", "") : "";
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        if (!text.isEmpty() && !text.contentEquals(view.getText())) view.setText(text);
        int picture = picture(known.getInt("code", 0), known.getBoolean("day", true));
        if (!text.isEmpty() && !Integer.valueOf(picture).equals(view.getTag())) {
            view.setTag(picture);
            Drawable icon = context.getDrawable(picture);
            int size = Math.round(view.getTextSize() * 1.25f);
            icon.setBounds(0, 0, size, size);
            view.setCompoundDrawables(icon, null, null, null);
        }

        long now = SystemClock.elapsedRealtime();
        if (place.isEmpty() || here && age < NEW_MS || place.equals(asked) && now - askedAt < AGAIN_MS) return;
        asked = place;
        askedAt = now;
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            try {
                JSONObject found = ask(place);
                SharedPreferences.Editor to = known.edit().putString("place", place).putLong("at", System.currentTimeMillis());
                if (found == null) {   // there is no such town: not again every two minutes
                    to.putString("text", "");
                } else {
                    to.putString("text", degrees(found.getDouble("temperature_2m")) + " " + found.getString("town"))
                            .putInt("code", found.getInt("weather_code")).putBoolean("day", found.getInt("is_day") == 1);
                }
                to.apply();
                view.post(() -> show(view));
            } catch (IOException | JSONException e) {   // no network: the next minutes try again
            }
        });
    }

    /** The sky outside now. Not known: a clear one, by the clock. */
    static float[] sky(Context context) {
        SharedPreferences known = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        long age = System.currentTimeMillis() - known.getLong("at", 0);
        if (age >= 0 && age < OLD_MS && !known.getString("text", "").isEmpty()) {
            return sky(known.getInt("code", 0), known.getBoolean("day", true));
        }
        int hour = LocalTime.now().getHour();
        return sky(0, hour >= 6 && hour < 18);
    }

    private static JSONObject ask(String place) throws IOException, JSONException {
        JSONArray towns = get(TOWN + URLEncoder.encode(place, "UTF-8")).optJSONArray("results");
        if (towns == null || towns.length() == 0) {   // "Galle Sri Lanka": the service wants the town alone, or a comma
            int last = place.trim().lastIndexOf(' ');
            return last < 0 ? null : ask(place.trim().substring(0, last));
        }
        JSONObject town = towns.getJSONObject(0);
        String zone = TimeZone.getDefault().getID();
        for (int i = 0; i < towns.length(); i++) {   // many towns share a name: the one where this TV stands
            if (zone.equals(towns.getJSONObject(i).optString("timezone"))) {
                town = towns.getJSONObject(i);
                break;
            }
        }
        String unit = "US".equals(Shelf.country()) ? "fahrenheit" : "celsius";
        return get(String.format(NOW, town.getDouble("latitude"), town.getDouble("longitude"), unit))
                .getJSONObject("current").put("town", town.getString("name"));
    }

    private static JSONObject get(String address) throws IOException, JSONException {
        return new JSONObject(new String(Episodes.get(address, null), StandardCharsets.UTF_8));
    }

    // ---- plain functions (WeatherTest) ------------------------------------------------------------

    /** "Asia/Colombo": "Colombo". "" for a zone that is not named after a city. */
    static String city(String zone) {
        if (!zone.contains("/") || zone.startsWith("Etc/")) return "";
        return zone.substring(zone.lastIndexOf('/') + 1).replace('_', ' ');
    }

    /** What the screen saver draws: clouds, rain, snow, thunder, day, fog, each from 0 to 1. */
    static float[] sky(int code, boolean day) {
        float light = day ? 1 : 0;
        if (code >= 95) return new float[]{1, 1, 0, 1, light, 0};
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return new float[]{0.9f, 0, 1, 0, light, 0.2f};
        if (code >= 51) return new float[]{0.95f, code <= 57 ? 0.4f : code == 61 || code == 80 ? 0.7f : 1, 0, 0, light, 0};
        if (code >= 45) return new float[]{0.7f, 0, 0, 0, light, 1};
        return new float[]{new float[]{0, 0.3f, 0.5f, 0.85f}[Math.max(0, Math.min(3, code))], 0, 0, 0, light, 0};
    }

    static String degrees(double warm) {
        return Math.round(warm) + "\u00b0";
    }

    /** @param code the number of the World Meteorological Organization for the weather */
    static int picture(int code, boolean day) {
        if (code <= 1) return day ? R.drawable.lights_sun : R.drawable.lights_moon;
        if (code <= 3) return R.drawable.weather_cloud;
        if (code <= 48) return R.drawable.weather_fog;
        if (code >= 95) return R.drawable.weather_storm;
        return code >= 71 && code <= 77 || code == 85 || code == 86 ? R.drawable.weather_snow : R.drawable.weather_rain;
    }
}
