package com.lumacontrol.aspiradora;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

/** «Llegar a casa»: Android tells us when a Wi-Fi comes up (even with the app closed). If it's home and the robot is cleaning, offer to send it back. */
public class Arrive extends BroadcastReceiver {
    static void watch(Context c) {
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            PendingIntent pi = PendingIntent.getBroadcast(c, 30, new Intent(c, Arrive.class), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            cm.registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), pi);
        } catch (Exception ignored) { }
    }

    @Override public void onReceive(Context c, Intent i) {
        Context app = c.getApplicationContext();
        PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                Thread.sleep(4000); // let the Wi-Fi settle
                SharedPreferences p = Home.prefs(app);
                Robot r = Home.robot(app); Miio lm = r == null ? null : r.local();
                if (lm == null) return;
                lm.attempts = 3;
                Robot.Status s = new Robot(lm).status(); // only the home Wi-Fi answers here
                long now = System.currentTimeMillis();
                boolean wasAway = now - p.getLong("homeSeen", now) > 20 * 60000 || p.getLong("homeSeen", 0) == 0;
                p.edit().putLong("homeSeen", now).apply();
                Home.observe(app, r, s);
                if (wasAway && (s.cleaning() || s.paused()) && p.getBoolean("askOnArrive", true) && now - p.getLong("arriveAsked", 0) > 30 * 60000) {
                    p.edit().putLong("arriveAsked", now).apply();
                    Home.channels(app);
                    PendingIntent home = PendingIntent.getActivity(app, 31, new Intent(app, Act.class).setAction("home"), PendingIntent.FLAG_IMMUTABLE);
                    PendingIntent open = PendingIntent.getActivity(app, 32, new Intent(app, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
                    app.getSystemService(NotificationManager.class).notify(6, new Notification.Builder(app, "avisos").setSmallIcon(R.drawable.ic_stat).setColor(Ui.SAGE)
                        .setContentTitle("Bienvenido a casa").setContentText("La aspiradora sigue limpiando (" + s.area + " m²). ¿La mando a la base?")
                        .setContentIntent(open).setAutoCancel(true).addAction(new Notification.Action.Builder(null, "A la base", home).build()).build());
                }
            } catch (Exception ignored) {
            } finally { pr.finish(); }
        }).start();
    }
}
