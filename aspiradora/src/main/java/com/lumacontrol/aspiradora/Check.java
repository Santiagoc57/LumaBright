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

/** Every ~15 min, over the home Wi-Fi or the Xiaomi cloud, sees to a robot left out of its dock and notes the battery so cycles and wear are counted with the app closed. */
public class Check extends BroadcastReceiver {
    public static void schedule(Context c) {
        Arrive.watch(c);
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
                if (r != null) leaving(app, r);
                if (r != null && (wifi(app) != null || Cloud.of(app).ready())) { // on mobile data, through the Xiaomi cloud
                    Robot.Status s = r.status();
                    Home.observe(app, r, s);
                    if (s.cleaning() || s.returning()) Watch.start(app);
                }
            } catch (Throwable ignored) { }
            pr.finish();
        }).start();
    }

    /**
     * «Me voy de casa»: if a quarter of an hour ago the robot answered on the Wi-Fi and now it doesn't (or there's no Wi-Fi),
     * we probably left. Through the cloud, if it's resting at home with enough battery, offer to clean. Once per leaving.
     */
    static void leaving(Context c, Robot r) {
        SharedPreferences p = Home.prefs(c);
        long now = System.currentTimeMillis();
        Miio lm = r.local();
        boolean home = false;
        if (lm != null && wifi(c) != null) try { lm.attempts = 2; lm.call("get_prop", new org.json.JSONArray().put("run_state")); home = true; } catch (Exception ignored) { }
        if (home) { p.edit().putLong("homeSeen", now).apply(); return; }
        long seen = p.getLong("homeSeen", 0);
        if (seen == 0 || now - seen > 45 * 60000 || !p.getBoolean("askOnLeave", true) || !Cloud.of(c).ready()) return;
        p.edit().putLong("homeSeen", 0).apply(); // ask only once per leaving
        try {
            Robot.Status s = new Robot(Cloud.of(c)).status();
            if (!(s.docked() || s.state == 1) || s.battery < 40) return;
            Home.channels(c);
            android.app.PendingIntent go = android.app.PendingIntent.getActivity(c, 21, new Intent(c, Act.class).setAction("start"), android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.PendingIntent open = android.app.PendingIntent.getActivity(c, 22, new Intent(c, MainActivity.class), android.app.PendingIntent.FLAG_IMMUTABLE);
            c.getSystemService(android.app.NotificationManager.class).notify(6, new android.app.Notification.Builder(c, "avisos")
                .setSmallIcon(R.drawable.ic_stat).setColor(Ui.SAGE).setContentTitle("¿Saliste de casa?")
                .setContentText("La aspiradora está en la base con " + s.battery + " %. ¿La pongo a limpiar?")
                .setContentIntent(open).setAutoCancel(true)
                .addAction(new android.app.Notification.Action.Builder(null, "Limpiar ahora", go).build()).build());
        } catch (Exception ignored) { }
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
