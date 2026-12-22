package com.lumacontrol.aspiradora;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import org.json.JSONObject;

/** Every ~15 min, while the phone is on the home Wi-Fi, notes the battery so cycles and wear are counted with the app closed. */
public class Check extends BroadcastReceiver {
    public static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 1, new Intent(c, Check.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME, android.os.SystemClock.elapsedRealtime() + AlarmManager.INTERVAL_FIFTEEN_MINUTES,
            AlarmManager.INTERVAL_FIFTEEN_MINUTES, pi);
    }

    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) { schedule(c); return; }
        PendingResult pr = goAsync();
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Robot r = Home.robot(app);
                if (r != null && wifi(app) != null) {
                    Robot.Status s = r.status();
                    Home.observe(app, r, s);
                    if (s.cleaning() || s.returning()) Watch.start(app);
                }
            } catch (Throwable ignored) { }
            pr.finish();
        }).start();
    }

    static Network wifi(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities nc = cm.getNetworkCapabilities(n);
            if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return n;
        }
        return null;
    }

    /** Feeds one status into the battery notebook. */
    static synchronized void note(Context c, Robot.Status s) {
        SharedPreferences p = c.getSharedPreferences("bateria", Context.MODE_PRIVATE);
        try {
            String old = p.getString("t", null);
            JSONObject o = Tracker.observe(old == null ? null : new JSONObject(old), System.currentTimeMillis(), s.battery, s.state, s.area, s.minutes);
            p.edit().putString("t", o.toString()).apply();
        } catch (Exception ignored) { }
    }

    /** After each cleaning: worn parts (once per part) and, every 20 h of cleaning, the sensors and wheels. */
    static void maintenance(Context c, Robot r, Robot.Status s) {
        SharedPreferences p = Home.prefs(c);
        int mins = p.getInt("sensorMin", 0) + Math.max(0, s.minutes);
        if (mins >= 20 * 60) { Home.notify(c, 4, "Toca un repaso", "Limpia con un paño seco los sensores de abajo, las ruedas y los contactos de carga.", false); mins = 0; }
        p.edit().putInt("sensorMin", mins).apply();
        try {
            int[] used = r.consumables();
            java.util.Set<String> told = new java.util.HashSet<>(p.getStringSet("partsTold", new java.util.HashSet<>()));
            for (int i = 0; i < 4; i++) {
                int left = Robot.LIFE[i] - used[i];
                if (left < Robot.LIFE[i] / 10 && told.add(String.valueOf(i)))
                    Home.notify(c, 10 + i, "Hay que cambiar: " + Robot.PARTS[i].toLowerCase(), "Le quedan unas " + Math.max(0, left) + " h. Cuando la cambies, toca «Nueva» en Cuidado.", false);
                if (left >= Robot.LIFE[i] / 2) told.remove(String.valueOf(i));
            }
            p.edit().putStringSet("partsTold", told).apply();
        } catch (Exception ignored) { }
    }

    static JSONObject read(Context c) {
        try { String s = c.getSharedPreferences("bateria", Context.MODE_PRIVATE).getString("t", null); return s == null ? new JSONObject() : new JSONObject(s); }
        catch (Exception e) { return new JSONObject(); }
    }
}
