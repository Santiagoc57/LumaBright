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
                SharedPreferences p = app.getSharedPreferences("robot", Context.MODE_PRIVATE);
                String token = p.getString("token", null), ip = p.getString("ip", null);
                Network wifi = wifi(app);
                if (Miio.validToken(token) && ip != null && wifi != null) {
                    if (Miio.binder == null) Miio.binder = s -> wifi.bindSocket(s);
                    note(app, new Robot(new Miio(ip, token)).status());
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

    static JSONObject read(Context c) {
        try { String s = c.getSharedPreferences("bateria", Context.MODE_PRIVATE).getString("t", null); return s == null ? new JSONObject() : new JSONObject(s); }
        catch (Exception e) { return new JSONObject(); }
    }
}
