package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import java.util.*;

/** Every night at 9 p.m.: "N fotos nuevas de WhatsApp por revisar". */
public class Daily extends BroadcastReceiver {
    static final String ACT = "com.lumacontrol.filtro.DAILY";
    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(ACT).setClass(c, Daily.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        if (!Media.prefs(c).getBoolean("daily", true)) return;
        Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 21); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
        if (k.getTimeInMillis() < System.currentTimeMillis()) k.add(Calendar.DAY_OF_YEAR, 1);
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), AlarmManager.INTERVAL_DAY, pi);
    }
    @Override public void onReceive(Context c, Intent i) {
        if (!ACT.equals(i.getAction())) { schedule(c); return; }
        PendingResult pr = goAsync(); Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                long since = Media.prefs(app).getLong("lastNotify", System.currentTimeMillis() - 86400_000L);
                int n = 0; for (Media.Item it : Media.pending(app, false)) if (it.date > since) n++;
                Media.prefs(app).edit().putLong("lastNotify", System.currentTimeMillis()).apply();
                long lw = Media.prefs(app).getLong("lastWeek", 0);
                if (Media.prefs(app).getBoolean("weekly", true) && System.currentTimeMillis() - lw > 6L * 86400_000 + 12 * 3600_000L) { // once a week: «esta semana entraron…»
                    Media.prefs(app).edit().putLong("lastWeek", System.currentTimeMillis()).apply();
                    if (lw > 0) { Auto.notifyWeek(app, app.getSystemService(NotificationManager.class)); return; } }
                if (n < 3) return;
                NotificationManager nm = app.getSystemService(NotificationManager.class);
                nm.createNotificationChannel(new NotificationChannel("daily", "Recordatorio diario", NotificationManager.IMPORTANCE_DEFAULT));
                PendingIntent open = PendingIntent.getActivity(app, 2, new Intent(app, GridActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
                nm.notify(1, new Notification.Builder(app, "daily").setSmallIcon(R.drawable.ic_filtro)
                    .setContentTitle(n + " fotos nuevas de WhatsApp").setContentText("Toca para que la IA las separe: guardar o basura")
                    .setContentIntent(open).setAutoCancel(true).build());
            } catch (Exception ignored) {} finally { pr.finish(); }
        }).start();
    }
}
