package com.lumacontrol.android;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.*;
import android.widget.RemoteViews;
import android.widget.Toast;

/** 1x1 home-screen button that opens Luma Panel. */
public class PanelWidget extends AppWidgetProvider {
    static final String OPEN = "com.lumacontrol.android.OPEN_PANEL";
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_panel);
        PendingIntent pi = PendingIntent.getBroadcast(c, 70, new Intent(OPEN).setClass(c, PanelWidget.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        v.setOnClickPendingIntent(R.id.p_root, pi);
        m.updateAppWidget(ids, v);
    }
    @Override public void onReceive(Context c, Intent i) {
        super.onReceive(c, i);
        if (!OPEN.equals(i.getAction())) return;
        PanelService s = PanelService.instance;
        if (s != null) s.show(false);
        else {
            Toast.makeText(c, "Activa Luma Panel en Accesibilidad", Toast.LENGTH_LONG).show();
            c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }
}
