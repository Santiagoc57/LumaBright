package com.lumacontrol.clima;

import android.content.Context;
import org.json.*;
import java.net.URLEncoder;
import java.util.*;

/** Saved places (name, lat, lon) and one batched Open-Meteo call for all of them, to compare side by side. */
class Places {
    static JSONArray list(Context c) { try { return new JSONArray(Weather.prefs(c).getString("places", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    static void save(Context c, JSONArray a) { Weather.prefs(c).edit().putString("places", a.toString()).remove("placesTime").apply(); }
    static void add(Context c, String name, double lat, double lon) {
        JSONArray a = list(c);
        try { a.put(new JSONObject().put("n", name).put("lat", lat).put("lon", lon)); } catch (JSONException ignored) {}
        save(c, a);
    }
    static void remove(Context c, int i) { JSONArray a = list(c); a.remove(i); save(c, a); }
    /** Search by name (Open-Meteo geocoding). Each result: {n, sub, lat, lon}. Blocking. */
    static List<JSONObject> search(String q) {
        List<JSONObject> out = new ArrayList<>();
        try {
            JSONArray r = new JSONObject(Weather.download("https://geocoding-api.open-meteo.com/v1/search?count=6&language=" + (L.en ? "en" : "es") + "&name=" + URLEncoder.encode(q, "UTF-8"))).optJSONArray("results");
            if (r != null) for (int i = 0; i < r.length(); i++) {
                JSONObject g = r.getJSONObject(i);
                out.add(new JSONObject().put("n", g.optString("name")).put("sub", (g.optString("admin1") + ", " + g.optString("country")).replaceAll("^, ", ""))
                    .put("lat", g.getDouble("latitude")).put("lon", g.getDouble("longitude")));
            }
        } catch (Exception ignored) {}
        return out;
    }
    /** Weather for every place: cached 30 min. Blocking. Returns one object per place (same order) or null. */
    static JSONArray weather(Context c, boolean force) {
        JSONArray pl = list(c); if (pl.length() == 0) return null;
        if (!force && System.currentTimeMillis() - Weather.prefs(c).getLong("placesTime", 0) < 30 * 60_000L)
            try { return new JSONArray(Weather.prefs(c).getString("placesJson", "")); } catch (Exception ignored) {}
        try {
            StringBuilder la = new StringBuilder(), lo = new StringBuilder();
            for (int i = 0; i < pl.length(); i++) { if (i > 0) { la.append(','); lo.append(','); }
                la.append(String.format(Locale.US, "%.2f", pl.getJSONObject(i).getDouble("lat"))); lo.append(String.format(Locale.US, "%.2f", pl.getJSONObject(i).getDouble("lon"))); }
            String raw = Weather.download("https://api.open-meteo.com/v1/forecast?latitude=" + la + "&longitude=" + lo
                + "&current=temperature_2m,weather_code,is_day,precipitation&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,uv_index_max&forecast_days=1&timezone=auto");
            JSONArray out = raw.trim().startsWith("[") ? new JSONArray(raw) : new JSONArray().put(new JSONObject(raw));
            for (int i = 0; i < out.length(); i++) {
                JSONObject cu = out.getJSONObject(i).getJSONObject("current");
                int ch = out.getJSONObject(i).getJSONObject("daily").getJSONArray("precipitation_probability_max").optInt(0, 100);
                if (Weather.fakeRain(cu.optInt("weather_code"), ch, cu.optDouble("precipitation", Double.NaN))) cu.put("weather_code", 2);
            }
            Weather.prefs(c).edit().putString("placesJson", out.toString()).putLong("placesTime", System.currentTimeMillis()).apply();
            return out;
        } catch (Exception e) { return null; }
    }
}
