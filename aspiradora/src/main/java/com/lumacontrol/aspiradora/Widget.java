package com.lumacontrol.aspiradora;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** Home-screen card: battery, state, and Clean / Home buttons. */
public class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { paint(c); }

    static void paint(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, Widget.class));
        if (ids.length == 0) return;
        android.content.SharedPreferences p = Home.prefs(c);
        boolean run = p.getBoolean("lastRun", false);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        int b = p.getInt("lastBattery", -1);
        v.setTextViewText(R.id.w_batt, b < 0 ? "—" : b + " %");
        v.setTextViewText(R.id.w_state, p.getString("lastText", "Toca para abrir"));
        v.setTextViewText(R.id.w_go, run ? "Pausar" : "Limpiar");
        android.graphics.Bitmap map = MapView.snapshot(c, 560, 300);
        if (map != null) { v.setImageViewBitmap(R.id.w_map, map); v.setViewVisibility(R.id.w_map, android.view.View.VISIBLE); }
        else v.setViewVisibility(R.id.w_map, android.view.View.GONE);
        v.setOnClickPendingIntent(R.id.w_go, act(c, "toggle", 1));
        v.setOnClickPendingIntent(R.id.w_home, act(c, "home", 2));
        v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, v);
    }

    static PendingIntent act(Context c, String a, int rq) {
        return PendingIntent.getActivity(c, 100 + rq, new Intent(c, Act.class).setAction(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
    }
}
