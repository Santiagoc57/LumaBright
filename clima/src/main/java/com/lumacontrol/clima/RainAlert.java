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
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
            schedule(c); ClockWidget.schedule(c, true);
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
            String u = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&minutely_15=precipitation&past_minutely_15=1&forecast_minutely_15=9&timezone=auto&timeformat=unixtime",
                Weather.lat(c), Weather.lon(c));
            JSONObject m = new JSONObject(Weather.download(u)).getJSONObject("minutely_15");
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
            if (startMin > 0 && startMin <= 45 && enabled(c) && now - pr.getLong("lastRainAlert", 0) > 3 * 3600_000L) {
                notify(c, s);
                pr.edit().putLong("lastRainAlert", now).apply();
            }
        } catch (Exception ignored) {}
    }
    static String intensity(double mm) { return mm < 0.5 ? "débil" : mm < 2 ? "moderada" : "fuerte"; }
    static int mins(long ms) { return (int) Math.max(5, Math.round(ms / 60000.0 / 5) * 5); }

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
