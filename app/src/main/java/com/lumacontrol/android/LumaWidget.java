package com.lumacontrol.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.provider.Settings;
import android.widget.RemoteViews;

/** Home screen widget: live brightness, start/stop and one-tap profiles. */
public class LumaWidget extends AppWidgetProvider {
    private static final String TOGGLE = "com.lumacontrol.android.W_TOGGLE", PROFILE = "com.lumacontrol.android.W_PROFILE";
    /** min, max, bias — same values as the app's quick profiles. */
    static final int[][] PROFILES = {{5, 25, -4}, {8, 65, 0}, {15, 100, 5}};
    private static final int[] IDS = {R.id.w_night, R.id.w_indoor, R.id.w_outdoor};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { update(c); }

    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        String a = i.getAction();
        if (TOGGLE.equals(a)) {
            boolean on = !BrightnessService.running;
            if (on && !Settings.System.canWrite(c)) { openApp(c); return; }
            try { BrightnessService.setEnabled(c, on); } catch (RuntimeException e) { openApp(c); }
        } else if (PROFILE.equals(a)) {
            int p = i.getIntExtra("p", 1);
            if (p < 0 || p >= PROFILES.length) return;
            c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE).edit()
                .putInt("min", PROFILES[p][0]).putInt("max", PROFILES[p][1]).putInt("bias", PROFILES[p][2]).putInt("mode", 0).apply();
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

    static int activeProfile(SharedPreferences p) {
        for (int k = 0; k < PROFILES.length; k++)
            if (p.getInt("min", 8) == PROFILES[k][0] && p.getInt("max", 78) == PROFILES[k][1] && p.getInt("bias", 0) == PROFILES[k][2]) return k;
        return -1;
    }

    /** Redraws every placed widget. Safe to call often. */
    public static void update(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, LumaWidget.class));
        if (ids.length == 0) return;
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        boolean on = BrightnessService.running;
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        int sys = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        v.setTextViewText(R.id.w_percent, Curve.toPercent(sys) + "%");
        String mode = p.getInt("mode", 0) == 1 ? "Fijo" : "Auto";
        float lux = BrightnessService.lux;
        v.setTextViewText(R.id.w_status, on ? "● Activo · " + mode + (Float.isNaN(lux) || mode.equals("Fijo") ? "" : " · " + Math.round(lux) + " lux") : "○ Desactivado");
        v.setTextViewText(R.id.w_toggle, on ? "Detener" : "Activar");
        v.setInt(R.id.w_toggle, "setBackgroundResource", on ? R.drawable.widget_btn : R.drawable.widget_btn_on);
        v.setTextColor(R.id.w_toggle, on ? 0xffffffff : 0xff0e2a1a);
        v.setOnClickPendingIntent(R.id.w_toggle, pi(c, 20, new Intent(TOGGLE)));
        v.setOnClickPendingIntent(R.id.w_percent, PendingIntent.getActivity(c, 21, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        int act = p.getInt("mode", 0) == 0 ? activeProfile(p) : -1;
        for (int k = 0; k < IDS.length; k++) {
            v.setOnClickPendingIntent(IDS[k], pi(c, 30 + k, new Intent(PROFILE).putExtra("p", k)));
            v.setInt(IDS[k], "setBackgroundResource", k == act ? R.drawable.widget_btn_on : R.drawable.widget_btn);
            v.setTextColor(IDS[k], k == act ? 0xff0e2a1a : 0xffffffff);
        }
        m.updateAppWidget(ids, v);
    }
}
