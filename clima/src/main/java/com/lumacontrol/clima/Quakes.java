package com.lumacontrol.clima;

import android.app.*;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;

/** Notable earthquakes near you (USGS feed): small ones only if very close, big ones farther away. */
class Quakes {
    static void check(Context c) {
        if (!Weather.prefs(c).getBoolean("quakeAlert", true) || !Weather.hasLocation(c)) return;
        try {
            JSONArray f = new JSONObject(Weather.download("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/2.5_day.geojson")).getJSONArray("features");
            double lat = Weather.lat(c), lon = Weather.lon(c); long now = System.currentTimeMillis();
            SharedPreferences p = Weather.prefs(c);
            Set<String> seen = new HashSet<>(p.getStringSet("quakesSeen", Collections.emptySet()));
            for (int i = 0; i < f.length(); i++) {
                JSONObject q = f.getJSONObject(i), pr = q.getJSONObject("properties");
                JSONArray co = q.getJSONObject("geometry").getJSONArray("coordinates");
                double mag = pr.optDouble("mag", 0); long t = pr.optLong("time"); String id = q.optString("id");
                if (now - t > 3 * 3600_000L || seen.contains(id)) continue;
                double km = dist(lat, lon, co.getDouble(1), co.getDouble(0));
                if (!((km <= 150 && mag >= 3.5) || (km <= 500 && mag >= 5) || (km <= 1500 && mag >= 6.5))) continue;
                seen.add(id);
                String place = pr.optString("place", "").replaceAll("^\\d+ km [NSEW]+ of ", "cerca de ");
                notify(c, id, String.format(Locale.getDefault(), "🌎 Sismo de %.1f a %d km", mag, Math.round(km)),
                    place + " · hace " + Math.max(1, (now - t) / 60000) + " min · profundidad " + Math.round(co.optDouble(2)) + " km", pr.optString("url"));
            }
            if (seen.size() > 60) seen.clear();
            p.edit().putStringSet("quakesSeen", seen).apply();
        } catch (Exception ignored) {}
    }
    static double dist(double a1, double o1, double a2, double o2) {
        double r = 6371, da = Math.toRadians(a2 - a1), dO = Math.toRadians(o2 - o1);
        double h = Math.sin(da / 2) * Math.sin(da / 2) + Math.cos(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2)) * Math.sin(dO / 2) * Math.sin(dO / 2);
        return 2 * r * Math.asin(Math.sqrt(h));
    }
    private static void notify(Context c, String id, String title, String text, String url) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("quake", "Sismos cercanos", NotificationManager.IMPORTANCE_HIGH));
        Intent i = url.isEmpty() ? new Intent(c, RadarActivity.class) : new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        PendingIntent open = PendingIntent.getActivity(c, id.hashCode(), i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        try {
            nm.notify(id.hashCode(), new Notification.Builder(c, "quake").setSmallIcon(R.drawable.ic_cloud).setContentTitle(title).setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).setColor(0xffd85a30).build());
        } catch (SecurityException ignored) {}
    }
}
