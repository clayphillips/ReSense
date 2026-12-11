package com.cleanframe.firetv;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Live weather for the home screen, from Open-Meteo (free, no account or key).
 *
 * Location, in order: a place the owner set (see README), the TV's own location service if
 * it has a fix and the permission was granted, then an estimate from the internet connection.
 * The location is remembered for a day; the weather refreshes every 15 minutes.
 */
final class Weather {
    interface Listener {
        void onWeather(String line);
    }

    private static final String TAG = "CleanFrameWeather";
    static final long REFRESH_MS = 15 * 60000L;
    private static final long LOCATION_MAX_AGE = 24 * 3600000L;

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;

    Weather(Context c, Listener l) {
        context = c.getApplicationContext();
        listener = l;
    }

    /** The last result, shown at once while a fresh one loads. */
    String cached() {
        return Ui.prefs(context).getString("wxLine", "");
    }

    void refresh() {
        if (running) return;
        running = true;
        new Thread(new Runnable() {
            @Override public void run() {
                String[] r = null;
                try {
                    double[] ll = location();
                    if (ll != null) r = fetch(ll[0], ll[1]);
                } catch (Exception e) {
                    Log.w(TAG, "weather unavailable: " + e);
                }
                running = false;
                if (r == null) return;
                String line = r[0];
                Ui.prefs(context).edit().putString("wxLine", line).putLong("wxAt", System.currentTimeMillis())
                        .putInt("wxCode", Integer.parseInt(r[1])).putBoolean("wxDay", "1".equals(r[2])).apply();
                final String out = line;
                main.post(new Runnable() {
                    @Override public void run() { listener.onWeather(out); }
                });
            }
        }, "weather").start();
    }

    /** Set a place by name ("Austin, TX", "10001"), or "auto" to go back to automatic. */
    static void setPlace(final Context c, final String place, final Runnable done) {
        new Thread(new Runnable() {
            @Override public void run() {
                SharedPreferences.Editor e = Ui.prefs(c).edit();
                if (place == null || place.trim().isEmpty() || place.trim().equalsIgnoreCase("auto")) {
                    e.remove("wxFixed").remove("wxLat").remove("wxLon").remove("wxLocAt").remove("wxLine").apply();
                    Log.i(TAG, "location: automatic");
                } else {
                    try {
                        JSONObject j = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name="
                                + URLEncoder.encode(place.trim(), "UTF-8"));
                        JSONArray r = j.optJSONArray("results");
                        if (r != null && r.length() > 0) {
                            JSONObject p = r.getJSONObject(0);
                            e.putBoolean("wxFixed", true)
                                    .putFloat("wxLat", (float) p.getDouble("latitude"))
                                    .putFloat("wxLon", (float) p.getDouble("longitude"))
                                    .putString("wxPlace", p.optString("name"))
                                    .remove("wxLine").apply();
                            Log.i(TAG, "location set to " + p.optString("name") + ", " + p.optString("admin1"));
                        } else {
                            Log.w(TAG, "no place found for " + place);
                        }
                    } catch (Exception ex) {
                        Log.w(TAG, "place lookup failed: " + ex);
                    }
                }
                if (done != null) new Handler(Looper.getMainLooper()).post(done);
            }
        }, "weather-place").start();
    }

    private double[] location() throws Exception {
        SharedPreferences p = Ui.prefs(context);
        boolean fixed = p.getBoolean("wxFixed", false);
        long at = p.getLong("wxLocAt", 0);
        if (p.contains("wxLat") && (fixed || System.currentTimeMillis() - at < LOCATION_MAX_AGE)) {
            return new double[]{p.getFloat("wxLat", 0), p.getFloat("wxLon", 0)};
        }
        double[] ll = deviceLocation();
        String source = "device";
        if (ll == null) {
            ll = ipLocation();
            source = "internet connection";
        }
        if (ll != null) {
            p.edit().putFloat("wxLat", (float) ll[0]).putFloat("wxLon", (float) ll[1])
                    .putLong("wxLocAt", System.currentTimeMillis()).apply();
            Log.i(TAG, "location from " + source);
        } else if (p.contains("wxLat")) {
            return new double[]{p.getFloat("wxLat", 0), p.getFloat("wxLon", 0)};
        }
        return ll;
    }

    private double[] deviceLocation() {
        if (context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String provider : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best == null ? null : new double[]{best.getLatitude(), best.getLongitude()};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Approximate city from the public IP address. Two providers, in case one is down. */
    private static double[] ipLocation() {
        try {
            JSONObject j = get("https://ipapi.co/json/");
            if (j.has("latitude")) return new double[]{j.getDouble("latitude"), j.getDouble("longitude")};
        } catch (Exception e) {
            Log.w(TAG, "ipapi.co failed: " + e);
        }
        try {
            JSONObject j = get("https://ipwho.is/");
            if (j.optBoolean("success", false)) return new double[]{j.getDouble("latitude"), j.getDouble("longitude")};
        } catch (Exception e) {
            Log.w(TAG, "ipwho.is failed: " + e);
        }
        return null;
    }

    /** {line, WMO code, 1 if daytime}. */
    private static String[] fetch(double lat, double lon) throws Exception {
        boolean fahrenheit = "US".equals(Locale.getDefault().getCountry()) || Locale.getDefault().getCountry().isEmpty();
        String url = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.3f&longitude=%.3f"
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min&forecast_days=1&timezone=auto%s",
                lat, lon, fahrenheit ? "&temperature_unit=fahrenheit" : "");
        JSONObject j = get(url);
        JSONObject cur = j.getJSONObject("current");
        int temp = (int) Math.round(cur.getDouble("temperature_2m"));
        int code = cur.optInt("weather_code", -1);
        int isDay = cur.optInt("is_day", 1);
        String sky = describe(code, isDay == 1);
        String line = temp + "°  " + sky;
        JSONObject daily = j.optJSONObject("daily");
        if (daily != null) {
            JSONArray hi = daily.optJSONArray("temperature_2m_max");
            JSONArray lo = daily.optJSONArray("temperature_2m_min");
            if (hi != null && lo != null && hi.length() > 0 && lo.length() > 0) {
                line += "   H " + Math.round(hi.getDouble(0)) + "°  L " + Math.round(lo.getDouble(0)) + "°";
            }
        }
        return new String[]{line, String.valueOf(code), String.valueOf(isDay)};
    }

    /** WMO weather codes, as Open-Meteo reports them. */
    static String describe(int code, boolean day) {
        switch (code) {
            case 0: return day ? "Sunny" : "Clear";
            case 1: return day ? "Mostly sunny" : "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Cloudy";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing drizzle";
            case 61: case 63: return "Rain";
            case 65: return "Heavy rain";
            case 66: case 67: return "Freezing rain";
            case 71: case 73: return "Snow";
            case 75: return "Heavy snow";
            case 77: return "Snow grains";
            case 80: case 81: return "Showers";
            case 82: return "Heavy showers";
            case 85: case 86: return "Snow showers";
            case 95: return "Thunderstorms";
            case 96: case 99: return "Thunderstorms, hail";
            default: return "";
        }
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", "CleanFrame-FireTV/0.1");
        c.setRequestProperty("Accept", "application/json");
        try {
            if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode() + " from " + new URL(url).getHost());
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String s;
            while ((s = r.readLine()) != null) sb.append(s);
            r.close();
            return new JSONObject(sb.toString());
        } finally {
            c.disconnect();
        }
    }
}
