package com.lumacontrol.clima;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.*;
import java.util.Locale;

/**
 * Every ~30 min: checks Open-Meteo's 15-minute precipitation for the saved (rounded) location.
 * Stores a one-line nowcast for Luma Panel and notifies when rain is about to start.
 */
public class RainAlert extends BroadcastReceiver {
    static final String CHECK = "com.lumacontrol.clima.RAIN_CHECK", CHANNEL = "rain";

    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 60, new Intent(CHECK).setClass(c, RainAlert.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 60_000, AlarmManager.INTERVAL_HALF_HOUR, pi);
    }
    static boolean enabled(Context c) { return Weather.prefs(c).getBoolean("rainAlert", true); }

    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_TIME_CHANGED.equals(i.getAction()) || Intent.ACTION_TIMEZONE_CHANGED.equals(i.getAction())) { LumaAlarm.schedule(c); return; }
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            schedule(c); ClockWidget.schedule(c, true); Reports.schedule(c);
            LumaAlarm.schedule(c); // the YouTube alarm is forgotten on reboot
        }
        if (!Weather.hasLocation(c)) return;
        PendingResult pr = goAsync();
        Context app = c.getApplicationContext();
        new Thread(() -> { try { check(app); } finally { pr.finish(); } }).start();
    }

    /** Blocking; call off the main thread. */
    static void check(Context c) {
        try {
            String u = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&minutely_15=precipitation&past_minutely_15=1&forecast_minutely_15=9&hourly=weather_code&forecast_hours=3&timezone=auto&timeformat=unixtime",
                Weather.lat(c), Weather.lon(c));
            JSONObject all = new JSONObject(Weather.download(u));
            JSONObject m = all.getJSONObject("minutely_15");
            JSONArray t = m.getJSONArray("time"), p = m.getJSONArray("precipitation");
            long now = System.currentTimeMillis();
            int i = 0;
            for (int k = 0; k < t.length(); k++) if (t.getLong(k) * 1000 <= now) i = k;
            String s; int startMin = -1;
            if (p.optDouble(i, 0) >= 0.1) {
                int end = -1; double max = 0;
                for (int k = i; k < t.length(); k++) { if (p.optDouble(k, 0) < 0.1) { end = k; break; } max = Math.max(max, p.optDouble(k, 0)); }
                s = "🌧 Lluvia " + intensity(max) + " ahora" + (end < 0 ? "" : " · para en ~" + mins(t.getLong(end) * 1000 - now) + " min");
            } else {
                int start = -1;
                for (int k = i + 1; k < t.length(); k++) if (p.optDouble(k, 0) >= 0.1) { start = k; break; }
                if (start < 0) s = "Sin lluvia en 2 h";
                else {
                    double max = 0; for (int k = start; k < t.length() && p.optDouble(k, 0) >= 0.1; k++) max = Math.max(max, p.optDouble(k, 0));
                    startMin = mins(t.getLong(start) * 1000 - now);
                    s = "🌦 Lluvia " + intensity(max) + " en ~" + startMin + " min";
                }
            }
            SharedPreferences pr = Weather.prefs(c);
            pr.edit().putString("nowcast", s).putLong("nowcastTime", now).apply();
            // Radius: dry here, but raining within ~10 km → which way it is.
            if (startMin < 0 && p.optDouble(i, 0) < 0.1 && enabled(c) && pr.getBoolean("rainRadius", true) && now - pr.getLong("lastRainAlert", 0) > 3 * 3600_000L) {
                String near = nearby(c, 10);
                if (near != null) { notify(c, near); pr.edit().putLong("lastRainAlert", now).apply(); }
            }
            if (startMin > 0 && startMin <= 45 && enabled(c) && now - pr.getLong("lastRainAlert", 0) > 3 * 3600_000L) {
                notify(c, s);
                pr.edit().putLong("lastRainAlert", now).apply();
            }
            // Strong storm: thunder in the next 3 h, or ≥2.5 mm in 15 min (≈10 mm/h) in the next 2 h. Only these, never drizzle.
            String storm = null;
            try {
                JSONObject hh = all.getJSONObject("hourly"); JSONArray ht = hh.getJSONArray("time"), hc = hh.getJSONArray("weather_code");
                for (int k = 0; k < hc.length(); k++) if (hc.optInt(k) >= 95 && ht.getLong(k) * 1000 > now - 3600_000L) {
                    long at = Math.max(now, ht.getLong(k) * 1000);
                    storm = "⛈ Tormenta eléctrica " + (at - now < 20 * 60_000L ? "ahora" : "hacia las " + new java.text.SimpleDateFormat("h:mm a", Locale.getDefault()).format(new java.util.Date(at)));
                    break;
                }
            } catch (Exception ignored) {}
            if (storm == null) for (int k = i; k < t.length(); k++) if (p.optDouble(k, 0) >= 2.5) {
                long at = t.getLong(k) * 1000;
                storm = "🌊 Aguacero fuerte " + (at - now < 15 * 60_000L ? "ahora" : "en ~" + mins(at - now) + " min");
                break;
            }
            if (storm != null && Weather.prefs(c).getBoolean("stormAlert", true) && now - pr.getLong("lastStorm", 0) > 3 * 3600_000L) {
                stormNotify(c, storm);
                pr.edit().putLong("lastStorm", now).apply();
            }
            ongoing(c);
        } catch (Exception ignored) {}
        Quakes.check(c);
    }
    /** Rain now at 8 points on a ring of {@code km} around you → "Lluvia moderada a ~10 km al norte". */
    static String nearby(Context c, int km) {
        try {
            double lat = Weather.lat(c), lon = Weather.lon(c);
            String[] dirs = {"norte", "nororiente", "oriente", "suroriente", "sur", "suroccidente", "occidente", "noroccidente"};
            StringBuilder la = new StringBuilder(), lo = new StringBuilder();
            for (int k = 0; k < 8; k++) {
                double a = Math.toRadians(k * 45);
                if (k > 0) { la.append(','); lo.append(','); }
                la.append(String.format(Locale.US, "%.3f", lat + km / 111.0 * Math.cos(a)));
                lo.append(String.format(Locale.US, "%.3f", lon + km / (111.0 * Math.cos(Math.toRadians(lat))) * Math.sin(a)));
            }
            JSONArray r = new JSONArray(Weather.download("https://api.open-meteo.com/v1/forecast?latitude=" + la + "&longitude=" + lo
                + "&minutely_15=precipitation&past_minutely_15=1&forecast_minutely_15=1&timezone=auto&timeformat=unixtime"));
            int best = -1; double max = 0; long now = System.currentTimeMillis();
            for (int k = 0; k < r.length(); k++) {
                JSONObject m = r.getJSONObject(k).getJSONObject("minutely_15"); JSONArray t = m.getJSONArray("time"), p = m.getJSONArray("precipitation");
                int i = 0; for (int x = 0; x < t.length(); x++) if (t.getLong(x) * 1000 <= now) i = x;
                double v = p.optDouble(i, 0); if (v >= 0.3 && v > max) { max = v; best = k; }
            }
            return best < 0 ? null : "🌦 Lluvia " + intensity(max) + " a ~" + km + " km al " + dirs[best] + ". Puede llegar pronto.";
        } catch (Exception e) { return null; }
    }
    static String intensity(double mm) { return mm < 0.5 ? "débil" : mm < 2 ? "moderada" : "fuerte"; }
    static int mins(long ms) { return (int) Math.max(5, Math.round(ms / 60000.0 / 5) * 5); }

    static void stormNotify(Context c, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel("storm", "Tormentas y aguaceros", NotificationManager.IMPORTANCE_HIGH);
        nm.createNotificationChannel(ch);
        PendingIntent open = PendingIntent.getActivity(c, 63, new Intent(c, RadarActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            nm.notify(63, new Notification.Builder(c, "storm").setSmallIcon(R.drawable.ic_cloud)
                .setContentTitle(text).setContentText("Busca techo y desconecta lo que no uses. Toca para ver el radar.")
                .setContentIntent(open).setAutoCancel(true).setCategory(Notification.CATEGORY_EVENT).setColor(0xffe0a52a).build());
        } catch (SecurityException ignored) {}
    }

    static boolean ongoingOn(Context c) { return Weather.prefs(c).getBoolean("ongoing", true); }
    /** Always-there notification: temperature now + rain in the next 2 h. Silent, sits at the bottom of the shade. */
    static void ongoing(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!ongoingOn(c)) { nm.cancel(62); return; }
        JSONObject j = Weather.cached(c);
        String title = "Clima", body = Weather.prefs(c).getString("nowcast", "");
        int icon = R.drawable.ic_cloud;
        try {
            if (j != null) {
                int k = Weather.nowIndex(j); JSONObject h = j.getJSONObject("hourly");
                int code = h.getJSONArray("weather_code").optInt(k); boolean day = h.getJSONArray("is_day").optInt(k, 1) == 1;
                JSONObject d = j.getJSONObject("daily"); int di = Weather.todayIndex(j);
                String city = Weather.city(c);
                title = Weather.emoji(code, day) + " " + Math.round(h.getJSONArray("temperature_2m").getDouble(k)) + "° · " + Weather.text(code)
                    + (city == null ? "" : " · " + city);
                String hl = "↑" + Math.round(d.getJSONArray("temperature_2m_max").getDouble(di)) + "° ↓" + Math.round(d.getJSONArray("temperature_2m_min").getDouble(di)) + "°";
                body = body.isEmpty() ? hl : body + " · " + hl;
            }
        } catch (Exception ignored) {}
        nm.createNotificationChannel(new NotificationChannel("now", "Clima en la barra (fijo)", NotificationManager.IMPORTANCE_MIN));
        PendingIntent open = PendingIntent.getActivity(c, 62, new Intent(c, WeatherActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            nm.notify(62, new Notification.Builder(c, "now").setSmallIcon(icon).setContentTitle(title).setContentText(body)
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setColor(0xff2a8be0).build());
        } catch (SecurityException ignored) {}
    }

    static void notify(Context c, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Aviso de lluvia", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 61, new Intent(c, RadarActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try {
            nm.notify(60, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_cloud)
                .setContentTitle("Va a llover pronto").setContentText(text.replaceFirst("^\\S+ ", "")).setContentIntent(open).setAutoCancel(true)
                .setColor(0xff2a8be0).build());
        } catch (SecurityException ignored) {}
    }
}
