package com.lumacontrol.clima;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Coarse location + Open-Meteo forecast, cached in prefs. No API key, no account. */
public final class Weather {
    static final String PREF = "weather";
    public static final long PERIOD = 4 * 60 * 60 * 1000L;
    public interface Done { void run(boolean ok); }
    interface LocCb { void got(Location l); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
    public static boolean hasPermission(Context c) { return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED; }
    public static JSONObject cached(Context c) {
        String s = prefs(c).getString("json", null);
        try { return s == null ? null : new JSONObject(s); } catch (JSONException e) { return null; }
    }
    public static long age(Context c) { return System.currentTimeMillis() - prefs(c).getLong("time", 0); }
    public static boolean hasLocation(Context c) { return prefs(c).contains("lat"); }
    public static double lat(Context c) { return prefs(c).getFloat("lat", 0); }
    public static double lon(Context c) { return prefs(c).getFloat("lon", 0); }
    public static String city(Context c) { return prefs(c).getString("city", null); }

    /** Locates (coarse), downloads and caches; callback runs on the main thread. */
    public static void refresh(Context c, Done done) {
        Context app = c.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        locate(app, loc -> new Thread(() -> {
            SharedPreferences p = prefs(app);
            boolean ok = false;
            if (loc != null) p.edit().putFloat("lat", (float) loc.getLatitude()).putFloat("lon", (float) loc.getLongitude()).apply();
            if (p.contains("lat")) {
                double lat = p.getFloat("lat", 0), lon = p.getFloat("lon", 0);
                if (loc != null && Geocoder.isPresent()) {
                    try {
                        List<Address> a = new Geocoder(app, Locale.getDefault()).getFromLocation(lat, lon, 1);
                        if (a != null && !a.isEmpty()) {
                            String n = a.get(0).getLocality();
                            if (n == null) n = a.get(0).getSubAdminArea();
                            if (n != null) p.edit().putString("city", n).apply();
                        }
                    } catch (Exception ignored) {}
                }
                try {
                    String json = sanitize(download(url(lat, lon)));
                    p.edit().putString("json", json).putLong("time", System.currentTimeMillis()).apply();
                    ok = true;
                } catch (Exception ignored) {}
            }
            boolean r = ok;
            main.post(() -> { ClockWidget.update(app); RainAlert.ongoing(app); if (done != null) done.run(r); });
        }).start());
    }

    @SuppressWarnings("MissingPermission")
    static void locate(Context c, LocCb cb) {
        if (!hasPermission(c)) { cb.got(null); return; }
        LocationManager lm = c.getSystemService(LocationManager.class);
        Location best = null;
        try {
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
        } catch (SecurityException ignored) {}
        if (best != null && System.currentTimeMillis() - best.getTime() < 6 * 3600_000L) { cb.got(best); return; }
        final Location fallback = best;
        if (Build.VERSION.SDK_INT >= 30 && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            try {
                lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, c.getMainExecutor(), l -> cb.got(l != null ? l : fallback));
                return;
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        cb.got(fallback);
    }

    /** Coordinates are rounded to ~1 km before leaving the phone. */
    static String url(double lat, double lon) {
        return String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
            + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,is_day,precipitation,cloud_cover,soil_temperature_0cm,wind_gusts_10m"
            + "&hourly=temperature_2m,precipitation_probability,weather_code,is_day,uv_index,soil_temperature_0cm"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,uv_index_max"
            + "&timezone=auto&forecast_days=7", lat, lon);
    }

    /**
     * The models over the Andes often report drizzle (51–55) or light rain with no rain at all and a low chance.
     * Rain codes are kept only if it is actually raining now or the hour's chance is meaningful; otherwise → cloudy.
     */
    static String sanitize(String json) throws JSONException {
        JSONObject j = new JSONObject(json);
        JSONObject h = j.getJSONObject("hourly");
        JSONArray hc = h.getJSONArray("weather_code"), hp = h.optJSONArray("precipitation_probability");
        for (int i = 0; i < hc.length(); i++) {
            int c = hc.optInt(i), pr = hp == null ? 100 : hp.optInt(i, 100);
            if (fakeRain(c, pr, Double.NaN)) hc.put(i, 2);
        }
        JSONObject cur = j.optJSONObject("current");
        if (cur != null) {
            int k = nowIndex(j), pr = hp == null ? 100 : hp.optInt(k, 100);
            int c = cur.optInt("weather_code");
            if (fakeRain(c, pr, cur.optDouble("precipitation", Double.NaN))) cur.put("weather_code", cur.optInt("relative_humidity_2m", 70) < 60 ? 1 : 2);
        }
        return j.toString();
    }
    static boolean fakeRain(int code, int chance, double mmNow) {
        boolean drizzle = code >= 51 && code <= 57, light = code == 61 || code == 80;
        if (!drizzle && !light) return false;
        if (!Double.isNaN(mmNow) && mmNow >= 0.1) return false;   // it is raining
        return chance < (drizzle ? 40 : 30);
    }
    static String download(String u) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(8000); con.setReadTimeout(8000);
        try (InputStream in = con.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally { con.disconnect(); }
    }

    /** Index of the current device hour in the hourly arrays (data may be hours old). */
    static int nowIndex(JSONObject j) {
        String now = new SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).format(new Date());
        try {
            JSONArray t = j.getJSONObject("hourly").getJSONArray("time");
            for (int i = 0; i < t.length(); i++) if (t.getString(i).substring(0, 13).compareTo(now) >= 0) return i;
        } catch (JSONException ignored) {}
        return 0;
    }
    static int todayIndex(JSONObject j) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        try {
            JSONArray t = j.getJSONObject("daily").getJSONArray("time");
            for (int i = 0; i < t.length(); i++) if (t.getString(i).equals(today)) return i;
        } catch (JSONException ignored) {}
        return 0;
    }

    /** First hour in the next 12 with ≥50% rain chance, or null. */
    static String rainHint(JSONObject j) {
        try {
            JSONObject h = j.getJSONObject("hourly");
            JSONArray t = h.getJSONArray("time"), pp = h.getJSONArray("precipitation_probability");
            int k = nowIndex(j);
            for (int n = 0; n < 12 && k + n < t.length(); n++) {
                int p = pp.optInt(k + n, 0);
                if (p >= 50) return "☂ Lluvia " + (n == 0 ? "ahora" : "~" + t.getString(k + n).substring(11, 16)) + " · " + p + "%";
            }
        } catch (JSONException ignored) {}
        return null;
    }

    /** One short tip for the widget, most important first; null when nothing worth saying. */
    static String shortTip(JSONObject j) {
        String rain = rainHint(j);
        if (rain != null) return rain.replaceAll(" · \\d+%$", "");
        try {
            JSONObject d = j.getJSONObject("daily"); int di = todayIndex(j);
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            double uv = d.getJSONArray("uv_index_max").optDouble(di, 0);
            double lo = d.getJSONArray("temperature_2m_min").getDouble(di), hi = d.getJSONArray("temperature_2m_max").getDouble(di);
            if (uv >= 6 && hour >= 7 && hour < 16) return "🧴 UV alto, usa protector";
            if (hi >= 30 && hour < 18) return "💧 Calor, hidrátate";
            if (lo <= 10) return "🧥 Abrígate";
            JSONArray p = d.getJSONArray("precipitation_probability_max");
            if (hour >= 18 && di + 1 < p.length() && p.optInt(di + 1) >= 60) return "☔ Mañana lloverá";
        } catch (JSONException ignored) {}
        return null;
    }

    public static String emoji(int code, boolean day) {
        if (code == 0) return day ? "☀️" : "🌙";
        if (code <= 2) return day ? "🌤️" : "☁️";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 57) return "🌦️";
        if (code >= 61 && code <= 67 || code >= 80 && code <= 82) return "🌧️";
        if (code >= 71 && code <= 77 || code == 85 || code == 86) return "❄️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }

    public static String text(int code) {
        switch (code) {
            case 0: return "Despejado";
            case 1: return "Mayormente despejado";
            case 2: return "Parcialmente nublado";
            case 3: return "Nublado";
            case 45: case 48: return "Niebla";
            case 51: case 53: case 55: return "Llovizna";
            case 56: case 57: return "Llovizna helada";
            case 61: return "Lluvia débil";
            case 63: return "Lluvia";
            case 65: return "Lluvia fuerte";
            case 66: case 67: return "Lluvia helada";
            case 71: case 73: case 75: return "Nieve";
            case 77: return "Granizo fino";
            case 80: case 81: case 82: return "Chubascos";
            case 85: case 86: return "Chubascos de nieve";
            case 95: return "Tormenta";
            case 96: case 99: return "Tormenta con granizo";
            default: return "—";
        }
    }
}
