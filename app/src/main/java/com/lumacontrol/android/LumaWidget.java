package com.lumacontrol.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.provider.Settings;
import android.widget.RemoteViews;

/** Home screen widget: live brightness bar, darker/brighter and start/stop. */
public class LumaWidget extends AppWidgetProvider {
    private static final String TOGGLE = "com.lumacontrol.android.W_TOGGLE", STEP = "com.lumacontrol.android.W_STEP";
    private static final int WIDGET_STEP = 10;

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { update(c); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (TOGGLE.equals(a)) {
            boolean on = !BrightnessService.running;
            if (on && !Settings.System.canWrite(c)) { openApp(c); return; }
            try { BrightnessService.setEnabled(c, on); } catch (RuntimeException e) { openApp(c); }
        } else if (STEP.equals(a)) {
            BrightnessService.nudge(c, i.getIntExtra("d", 1) * WIDGET_STEP);
            if (!BrightnessService.running && Settings.System.canWrite(c)) {
                try { BrightnessService.setEnabled(c, true); } catch (RuntimeException ignored) {}
            }
        } else return;
        update(c);
    }

    private static void openApp(Context c) {
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private static PendingIntent pi(Context c, int code, Intent i) {
        return PendingIntent.getBroadcast(c, code, i.setClass(c, LumaWidget.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Redraws every placed widget. Safe to call often. */
    public static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, LumaWidget.class));
        if (ids.length == 0) return;
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        boolean on = BrightnessService.running;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        int pct = Curve.toPercent(Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128));
        v.setTextViewText(R.id.w_percent, pct + "%");
        v.setProgressBar(R.id.w_bar, 100, pct, false);
        boolean fixed = p.getInt("mode", 0) == 1;
        float lux = BrightnessService.lux;
        String status;
        if (!on) status = "○ Apagado";
        else if (fixed) status = "● Fijo";
        else {
            int bias = p.getInt("bias", 0);
            status = "● " + (Float.isNaN(lux) ? "Auto" : Math.round(lux) + " lux") + (bias != 0 ? " " + (bias > 0 ? "+" : "") + bias : "");
        }
        v.setTextViewText(R.id.w_status, status);
        v.setInt(R.id.w_toggle, "setBackgroundResource", on ? R.drawable.widget_btn_on : R.drawable.widget_btn);
        v.setInt(R.id.w_toggle, "setColorFilter", on ? 0xff0e2a1a : 0xffffffff);
        v.setOnClickPendingIntent(R.id.w_toggle, pi(c, 20, new Intent(TOGGLE)));
        v.setOnClickPendingIntent(R.id.w_down, pi(c, 22, new Intent(STEP).putExtra("d", -1)));
        v.setOnClickPendingIntent(R.id.w_up, pi(c, 23, new Intent(STEP).putExtra("d", 1)));
        v.setOnClickPendingIntent(R.id.w_info, PendingIntent.getActivity(c, 21, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }
}
