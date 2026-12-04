package com.lumacontrol.clima;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.os.*;
import android.provider.AlarmClock;
import android.view.View;
import android.widget.RemoteViews;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Clock + next alarm + weather widget. Weather refreshes every 4 h or on tap. */
public class ClockWidget extends AppWidgetProvider {
    static final String REFRESH = "com.lumacontrol.clima.REFRESH", REDRAW = "com.lumacontrol.clima.REDRAW";
    private static volatile boolean loading = false;

    @Override public void onEnabled(Context c) { schedule(c, true); }
    @Override public void onDisabled(Context c) { schedule(c, false); }
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        schedule(c, true);
        if (Weather.hasPermission(c) && (Weather.cached(c) == null || Weather.age(c) > Weather.PERIOD)) refreshAsync(c);
        else update(c);
    }
    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (REFRESH.equals(a)) refreshAsync(c);
        else if (REDRAW.equals(a) || AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(a) || Intent.ACTION_LOCALE_CHANGED.equals(a)) update(c);
    }

    private void refreshAsync(Context c) {
        if (!Weather.hasPermission(c) || loading) { update(c); return; }
        loading = true; update(c);
        PendingResult pr = goAsync();
        Handler h = new Handler(Looper.getMainLooper());
        boolean[] done = {false};
        Runnable fin = () -> { if (done[0]) return; done[0] = true; loading = false; update(c); pr.finish(); };
        h.postDelayed(fin, 9000);
        Weather.refresh(c, ok -> fin.run());
    }

    static void schedule(Context c, boolean on) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 40, new Intent(REFRESH).setClass(c, ClockWidget.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent tick = PendingIntent.getBroadcast(c, 44, new Intent(REDRAW).setClass(c, ClockWidget.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi); am.cancel(tick);
        if (on) {
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + Weather.PERIOD, Weather.PERIOD, pi);
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_HALF_HOUR, AlarmManager.INTERVAL_HALF_HOUR, tick);
        }
    }

    private static PendingIntent activity(Context c, int code, Intent i) {
        return PendingIntent.getActivity(c, code, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Redraws every placed clock widget. */
    public static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, ClockWidget.class));
        if (ids.length == 0) return;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_clock);

        AlarmManager.AlarmClockInfo next = c.getSystemService(AlarmManager.class).getNextAlarmClock();
        if (next == null) v.setTextViewText(R.id.c_alarm, "⏰ Sin alarma");
        else {
            boolean h24 = android.text.format.DateFormat.is24HourFormat(c);
            long t = next.getTriggerTime();
            boolean soon = t - System.currentTimeMillis() < 20 * 3600_000L;
            v.setTextViewText(R.id.c_alarm, "⏰ " + new SimpleDateFormat((soon ? "" : "EEE ") + (h24 ? "HH:mm" : "h:mm a"), Locale.getDefault()).format(new Date(t)));
        }
        PendingIntent alarms = activity(c, 41, new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        v.setOnClickPendingIntent(R.id.c_alarm, alarms);
        v.setOnClickPendingIntent(R.id.c_timebox, alarms);

        PendingIntent forecast = activity(c, 42, new Intent(c, WeatherActivity.class));
        v.setOnClickPendingIntent(R.id.c_wxbox, forecast);
        v.setOnClickPendingIntent(R.id.c_desc, forecast);
        v.setOnClickPendingIntent(R.id.c_hint, forecast);
        boolean perm = Weather.hasPermission(c);
        v.setOnClickPendingIntent(R.id.c_refresh, perm
            ? PendingIntent.getBroadcast(c, 43, new Intent(REFRESH).setClass(c, ClockWidget.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
            : forecast);

        String city = Weather.city(c);
        v.setTextViewText(R.id.c_city, city == null ? "" : city);
        v.setViewVisibility(R.id.c_city, city == null ? View.GONE : View.VISIBLE);
        JSONObject j = Weather.cached(c);
        String hint = "";
        if (j == null) {
            v.setTextViewText(R.id.c_icon, "🌡️");
            v.setTextViewText(R.id.c_temp, "—");
            v.setTextViewText(R.id.c_desc, !perm ? "Toca para activar el clima" : loading ? "Cargando clima…" : "Toca ⟳ para cargar el clima");
        } else {
            try {
                JSONObject h = j.getJSONObject("hourly"), d = j.getJSONObject("daily");
                int k = Weather.nowIndex(j), di = Weather.todayIndex(j);
                int code = h.getJSONArray("weather_code").optInt(k, 0);
                boolean day = h.getJSONArray("is_day").optInt(k, 1) == 1;
                v.setTextViewText(R.id.c_icon, Weather.emoji(code, day));
                v.setTextViewText(R.id.c_temp, Math.round(h.getJSONArray("temperature_2m").getDouble(k)) + "°");
                v.setTextViewText(R.id.c_desc, loading ? "Actualizando…" : Weather.text(code) + "  ↑" + Math.round(d.getJSONArray("temperature_2m_max").getDouble(di)) + "°  ↓" + Math.round(d.getJSONArray("temperature_2m_min").getDouble(di)) + "°");
                String rain = Weather.rainHint(j);
                if (rain != null) hint = rain;
                else {
                    String now = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).format(new Date());
                    String set = d.getJSONArray("sunset").getString(di), rise = d.getJSONArray("sunrise").getString(Math.min(di + 1, d.getJSONArray("sunrise").length() - 1));
                    String riseToday = d.getJSONArray("sunrise").getString(di);
                    if (now.compareTo(riseToday) < 0) hint = "🌅 " + riseToday.substring(11);
                    else if (now.compareTo(set) < 0) hint = "🌇 " + set.substring(11);
                    else hint = "🌅 " + rise.substring(11);
                }
            } catch (JSONException e) { v.setTextViewText(R.id.c_desc, "Toca ⟳ para actualizar"); }
        }
        v.setTextViewText(R.id.c_hint, hint);
        m.updateAppWidget(ids, v);
    }
}
