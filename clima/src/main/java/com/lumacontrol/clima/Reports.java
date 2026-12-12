package com.lumacontrol.clima;

import android.app.*;
import android.content.*;
import org.json.*;
import java.util.*;

/** Morning (6:30) and evening (7:30 p. m.) weather reports as a short notification. */
public class Reports extends BroadcastReceiver {
    static final String AM = "com.lumacontrol.clima.REPORT_AM", PM = "com.lumacontrol.clima.REPORT_PM";
    static void schedule(Context c) {
        set(c, AM, 70, 6, 30, Weather.prefs(c).getBoolean("repAm", true));
        set(c, PM, 71, 19, 30, Weather.prefs(c).getBoolean("repPm", true));
    }
    private static void set(Context c, String act, int code, int h, int m, boolean on) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, code, new Intent(act).setClass(c, Reports.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi); if (!on) return;
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0);
        if (k.getTimeInMillis() <= System.currentTimeMillis() + 30_000) k.add(Calendar.DAY_OF_YEAR, 1);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi);
    }
    @Override public void onReceive(Context c, Intent i) {
        boolean morning = AM.equals(i.getAction());
        PendingResult pr = goAsync(); Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                if (Weather.hasLocation(app)) {
                    try {
                        String json = Weather.download(Weather.url(Weather.lat(app), Weather.lon(app)));
                        new JSONObject(json).getJSONObject("hourly");
                        Weather.prefs(app).edit().putString("json", json).putLong("time", System.currentTimeMillis()).apply();
                    } catch (Exception ignored) {}
                    JSONObject j = Weather.cached(app);
                    if (j != null) post(app, morning, j);
                }
            } catch (Exception ignored) {}
            finally { schedule(app); pr.finish(); }
        }).start();
    }
    static void post(Context c, boolean morning, JSONObject j) throws JSONException {
        JSONObject d = j.getJSONObject("daily"), h = j.getJSONObject("hourly");
        int di = Weather.todayIndex(j) + (morning ? 0 : 1);
        if (di >= d.getJSONArray("time").length()) return;
        int code = d.getJSONArray("weather_code").optInt(di);
        long hi = Math.round(d.getJSONArray("temperature_2m_max").getDouble(di)), lo = Math.round(d.getJSONArray("temperature_2m_min").getDouble(di));
        int rainP = d.getJSONArray("precipitation_probability_max").optInt(di);
        double uv = d.getJSONArray("uv_index_max").optDouble(di, 0);
        String day = d.getJSONArray("time").getString(di);
        // First hour of that day with ≥50% rain chance (from now on, for the morning report).
        String rainAt = null;
        JSONArray ht = h.getJSONArray("time"), hp = h.getJSONArray("precipitation_probability");
        int from = morning ? Weather.nowIndex(j) : 0;
        for (int k = from; k < ht.length(); k++) {
            String t = ht.getString(k); if (!t.startsWith(day)) continue;
            int hr = Integer.parseInt(t.substring(11, 13));
            if (hr >= 6 && hr <= 22 && hp.optInt(k) >= 50) { rainAt = hr == 12 ? "12 m." : (hr % 12) + (hr < 12 ? " a. m." : " p. m."); break; }
        }
        StringBuilder b = new StringBuilder();
        b.append(Weather.text(code)).append(", ↑").append(hi).append("° ↓").append(lo).append("°. ");
        if (rainAt != null) b.append("Lluvia probable desde las ").append(rainAt).append(" (").append(rainP).append("%): lleva sombrilla. ");
        else if (rainP >= 30) b.append("Posible lluvia (").append(rainP).append("%). ");
        else b.append("Sin lluvia a la vista. ");
        if (uv >= 8) b.append("UV muy alto (").append(Math.round(uv)).append("): protector solar.");
        else if (uv >= 6) b.append("UV alto: usa protector.");
        if (lo <= 12) b.append(" Mínima de ").append(lo).append("°: abrígate.");
        String city = Weather.city(c);
        String title = Weather.emoji(code, true) + (morning ? " Buenos días · hoy" : " Mañana") + (city == null ? "" : " en " + city);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("report", "Reporte de la mañana y la noche", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(c, 72, new Intent(c, WeatherActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String s = b.toString().trim();
        try {
            nm.notify(morning ? 70 : 71, new Notification.Builder(c, "report").setSmallIcon(R.drawable.ic_cloud).setContentTitle(title)
                .setContentText(s).setStyle(new Notification.BigTextStyle().bigText(s)).setContentIntent(open).setAutoCancel(true).setColor(0xff2a8be0).build());
        } catch (SecurityException ignored) {}
    }
}
