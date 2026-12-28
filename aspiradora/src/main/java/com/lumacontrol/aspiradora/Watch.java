package com.lumacontrol.aspiradora;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/**
 * While the robot cleans, keeps an eye on it with the app closed: draws the map, notices the end and any trouble.
 * Stops by itself when the robot is back home (or after a minute without answers).
 */
public class Watch extends Service {
    private static volatile boolean running;
    private volatile boolean stop;

    public static void start(Context c) {
        if (running) return;
        try { c.startForegroundService(new Intent(c, Watch.class)); } catch (Exception ignored) { } // not allowed from some background moments
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (running) return START_NOT_STICKY;
        running = true; stop = false;
        Home.channels(this);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) startForeground(1, card("Vigilando la limpieza"), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            else startForeground(1, card("Vigilando la limpieza"));
        } catch (Exception e) { running = false; stopSelf(); return START_NOT_STICKY; }
        new Thread(this::loop).start();
        return START_NOT_STICKY;
    }

    private void loop() {
        int fails = 0, homeCount = 0, n = 0; android.graphics.Bitmap pic = null;
        long started = System.currentTimeMillis();
        while (!stop) {
            Robot r = Home.robot(this);
            if (r == null) break;
            try {
                Robot.Status s = r.status(); fails = 0;
                Home.observe(this, r, s);
                boolean run = s.cleaning() || s.returning() || s.paused();
                homeCount = run ? 0 : homeCount + 1;
                if (homeCount >= 3 && !Jobs.active(this) && !Scan.active(this) && !Home.idleWaiting(this) && System.currentTimeMillis() - started > 20000) break;
                String t = Robot.stateText(s) + (s.area > 0 ? " · " + s.area + " m²" : "") + " · " + s.battery + " %";
                if (n++ % 5 == 0) { pic = MapView.snapshot(this, 720, 400); Widget.paint(this); }
                Notification.Builder b = builder(t);
                if (pic != null) b.setLargeIcon(pic).setStyle(new Notification.BigPictureStyle().bigPicture(pic).bigLargeIcon((android.graphics.drawable.Icon) null));
                getSystemService(android.app.NotificationManager.class).notify(1, b.build());
            } catch (Exception e) { if (++fails >= 20) break; }
            try { Thread.sleep(3000); } catch (InterruptedException e) { break; }
        }
        running = false;
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
    }

    private Notification card(String text) { return builder(text).build(); }
    private Notification.Builder builder(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent home = PendingIntent.getActivity(this, 5, new Intent(this, Act.class).setAction("home"), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "vigila").setSmallIcon(R.drawable.ic_stat).setContentTitle("Luma Aspiradora").setContentText(text)
            .setColor(Ui.SAGE).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null, "A la base", home).build());
    }

    @Override public void onDestroy() { stop = true; running = false; super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
