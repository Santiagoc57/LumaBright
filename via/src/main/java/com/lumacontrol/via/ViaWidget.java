package com.lumacontrol.via;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import java.util.Locale;

/** Home widget: speed, next camera and its distance while driving; a start button otherwise. */
public class ViaWidget extends AppWidgetProvider {
    private static long lastPush;
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { push(c, true); }
    static void push(Context c, boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastPush < 3000) return;
        lastPush = now;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        int[] ids = m.getAppWidgetIds(new ComponentName(c, ViaWidget.class));
        if (ids.length == 0) return;
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget);
        boolean on = DriveService.running;
        Cams.Cam n = DriveService.liveNext;
        rv.setTextViewText(R.id.w_speed, on ? String.valueOf(Math.round(DriveService.liveKmh)) : "–");
        rv.setTextViewText(R.id.w_unit, on ? "km/h" : "Toca para empezar");
        rv.setTextViewText(R.id.w_limit, on && n != null ? String.valueOf(DriveService.liveLimit) : "");
        rv.setViewVisibility(R.id.w_limit, on && n != null ? android.view.View.VISIBLE : android.view.View.GONE);
        rv.setTextViewText(R.id.w_place, !on ? "Luma Vía" : n == null ? "Sin cámaras adelante" : (n.place == null || n.place.isEmpty() ? n.name : n.place));
        rv.setTextViewText(R.id.w_dist, on && n != null ? String.format(Locale.getDefault(), "%d m · %s", Math.round(DriveService.liveNextD / 10f) * 10, n.kindLabel()) : on ? String.format(Locale.getDefault(), "%.1f km de viaje", DriveService.liveKm) : "Cámaras de Medellín y el área");
        Intent i = on ? new Intent(c, MainActivity.class) : new Intent(c, DriveService.class);
        rv.setOnClickPendingIntent(R.id.w_root, on ? PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE)
            : PendingIntent.getForegroundService(c, 9, i, PendingIntent.FLAG_IMMUTABLE));
        m.updateAppWidget(ids, rv);
    }
}
