package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.service.notification.StatusBarNotification;

/** "Recordar después": brings a notification back as a reminder at the chosen time. */
public class ReminderReceiver extends BroadcastReceiver {
    static final String FIRE = "com.lumacontrol.android.REMIND", CHANNEL = "reminder";

    static void schedule(Context c, StatusBarNotification s, long at) {
        Notification n = s.getNotification();
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        Intent i = new Intent(FIRE).setClass(c, ReminderReceiver.class)
            .putExtra("pkg", s.getPackageName())
            .putExtra("title", t == null ? "" : t.toString())
            .putExtra("text", x == null ? "" : x.toString())
            .putExtra("open", n.contentIntent);
        int code = (s.getKey() + at).hashCode();
        PendingIntent pi = PendingIntent.getBroadcast(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }

    @Override public void onReceive(Context c, Intent i) {
        if (!FIRE.equals(i.getAction())) return;
        String pkg = i.getStringExtra("pkg");
        String app = pkg;
        try { PackageManager pm = c.getPackageManager(); app = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); } catch (Exception ignored) {}
        PendingIntent open = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra("open", PendingIntent.class) : i.getParcelableExtra("open");
        if (open == null) {
            Intent li = c.getPackageManager().getLaunchIntentForPackage(pkg);
            if (li != null) open = PendingIntent.getActivity(c, pkg.hashCode(), li, PendingIntent.FLAG_IMMUTABLE);
        }
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Recordatorios", NotificationManager.IMPORTANCE_HIGH));
        String title = i.getStringExtra("title"), text = i.getStringExtra("text");
        Notification.Builder b = new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.qs_history)
            .setContentTitle("⏰ " + (title == null || title.isEmpty() ? app : title))
            .setContentText(app + (text == null || text.isEmpty() ? "" : " · " + text))
            .setStyle(new Notification.BigTextStyle().bigText(app + (text == null || text.isEmpty() ? "" : "\n" + text)))
            .setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER).setColor(0xffa9e7b5);
        if (open != null) b.setContentIntent(open);
        try { nm.notify((int) (System.currentTimeMillis() & 0x7fffffff), b.build()); } catch (SecurityException ignored) {}
    }
}
