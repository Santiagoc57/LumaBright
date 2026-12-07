package com.lumacontrol.clima;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * The alarm fired. Android 14 may silently block an app from opening a screen by itself while locked, so —
 * like real alarm apps — we post an ALARM notification with a full-screen intent: that is what Android lets
 * turn the screen on and show the ringing screen over the lock screen. We also try opening it directly.
 */
public class AlarmFire extends BroadcastReceiver {
    static final int NOTIF = 77;
    static final String CHANNEL = "alarm";

    @Override public void onReceive(Context c, Intent i) {
        if ("snooze".equals(i.getAction()) || "stop".equals(i.getAction())) {
            if ("snooze".equals(i.getAction())) LumaAlarm.snooze(c, 10);
            c.getSystemService(NotificationManager.class).cancel(NOTIF);
            c.stopService(new Intent(c, AlarmSafety.class));
            c.sendBroadcast(new Intent("com.lumacontrol.clima.ALARM_END").setPackage(c.getPackageName()));
            return;
        }
        Intent ring = new Intent(c, AlarmRingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent full = PendingIntent.getActivity(c, 503, ring, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Alarma", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null); ch.setBypassDnd(true); ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
        Notification n = new Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("⏰ Alarma")
            .setContentText("Buenos días ☀️ — toca para abrir")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .setOngoing(true)
            .addAction(0, "Posponer 10 min", PendingIntent.getBroadcast(c, 504, new Intent(c, AlarmFire.class).setAction("snooze"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(0, "Detener", PendingIntent.getBroadcast(c, 505, new Intent(c, AlarmFire.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .build();
        try { nm.notify(NOTIF, n); } catch (SecurityException ignored) {}
        try { c.startActivity(ring); } catch (Exception ignored) {}
        AlarmSafety.start(c);
    }
}
