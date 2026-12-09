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
        // Every half-hour redraw also catches a missed 4 h refresh (phone asleep, app restarted…).
        else if (REDRAW.equals(a) && Weather.hasPermission(c) && Weather.age(c) > Weather.PERIOD) refreshAsync(c);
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
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + Weather.PERIOD, Weather.PERIOD, pi);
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
        int vis = next == null ? View.GONE : View.VISIBLE;
        v.setViewVisibility(R.id.c_alarm, vis);
        v.setViewVisibility(R.id.c_alarm_icon, vis);
        if (next != null) {
            boolean h24 = android.text.format.DateFormat.is24HourFormat(c);
            long t = next.getTriggerTime();
            boolean soon = t - System.currentTimeMillis() < 20 * 3600_000L;
            String txt = new SimpleDateFormat((soon ? "" : "EEE ") + (h24 ? "HH:mm" : "h:mm a"), Locale.getDefault()).format(new Date(t));
            v.setTextViewText(R.id.c_alarm, txt.replace(".", ""));
        }
        PendingIntent alarms = activity(c, 41, new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        v.setOnClickPendingIntent(R.id.c_time, alarms);
        v.setOnClickPendingIntent(R.id.c_bottom, activity(c, 43, new Intent(c, AlarmSetupActivity.class))); // the alarm line opens Luma's alarm
        v.setOnClickPendingIntent(R.id.c_wx, activity(c, 42, new Intent(c, WeatherActivity.class)));

        JSONObject j = Weather.cached(c);
        if (j == null) {
            v.setTextViewText(R.id.c_icon, "🌡️");
            v.setTextViewText(R.id.c_temp, "");
            v.setTextViewText(R.id.c_tip, !Weather.hasPermission(c) ? "Toca para activar el clima" : loading ? "Cargando…" : "Toca para cargar el clima");
        } else {
            try {
                JSONObject h = j.getJSONObject("hourly");
                int k = Weather.nowIndex(j);
                int code = h.getJSONArray("weather_code").optInt(k, 0);
                boolean day = h.getJSONArray("is_day").optInt(k, 1) == 1;
                v.setTextViewText(R.id.c_icon, Weather.emoji(code, day));
                v.setTextViewText(R.id.c_temp, Math.round(h.getJSONArray("temperature_2m").getDouble(k)) + "°");
                String tip = Weather.shortTip(j);
                v.setTextViewText(R.id.c_tip, tip == null ? "" : "·  " + tip);
            } catch (JSONException e) { v.setTextViewText(R.id.c_tip, "Toca para actualizar"); }
        }
        m.updateAppWidget(ids, v);
    }
}
