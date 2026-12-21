package com.lumacontrol.android;

import android.content.*;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/** Restarts Luma after reboot/update if the user left it active; after an update also re-binds Luma Panel. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        // Also after installing an update: Android stops the service then, which left auto brightness off.
        boolean update = Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction());
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && !update) return;
        handAlarmToClima(c); // the YouTube alarm now lives in Luma Clima
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        if (p.getBoolean("autostart", false) && p.getBoolean("enabled", false) && Settings.System.canWrite(c)) {
            try { c.startForegroundService(new Intent(c, BrightnessService.class)); } catch (RuntimeException ignored) {}
        }
        if (BankMode.active(c)) BankMode.note(c); // notifications are lost on restart/update
        if (update) rebindPanel(c, goAsync());
    }

    /** The YouTube alarm moved to Luma Clima: send it the settings once, then cancel Control's own copy. */
    private static void handAlarmToClima(Context c) {
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        if (p.getBoolean("alarmMoved", false) || !p.contains("alarmOn")) return;
        Intent i = new Intent("com.lumacontrol.clima.IMPORT_ALARM").setClassName("com.lumacontrol.clima", "com.lumacontrol.clima.AlarmImport");
        i.putExtra("alarmOn", p.getBoolean("alarmOn", false)).putExtra("alarmH", p.getInt("alarmH", 6)).putExtra("alarmM", p.getInt("alarmM", 0))
         .putExtra("alarmDays", p.getString("alarmDays", "1111100")).putExtra("alarmUrl", p.getString("alarmUrl", "https://www.youtube.com/watch?v=WjnfTmtyCx4"))
         .putExtra("alarmVol", p.getInt("alarmVol", 70)).putExtra("alarmStart", p.getInt("alarmStart", 20)).putExtra("alarmFadeSec", p.getInt("alarmFadeSec", 60));
        try {
            if (c.getPackageManager().getPackageInfo("com.lumacontrol.clima", 0) == null) return;
            c.sendBroadcast(i); // Clima's receiver only accepts senders signed with the Luma key
        } catch (Exception e) { return; } // Clima missing or too old: keep trying on the next update/boot
        // Cancel the alarm Control had scheduled (its activity no longer exists).
        Intent old = new Intent().setClassName(c.getPackageName(), c.getPackageName() + ".AlarmRingActivity");
        android.app.PendingIntent pi = android.app.PendingIntent.getActivity(c, 501, old, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_NO_CREATE);
        if (pi != null) { c.getSystemService(android.app.AlarmManager.class).cancel(pi); pi.cancel(); }
        p.edit().putBoolean("alarmMoved", true).apply();
    }

    /** After an update Android keeps Luma Panel "enabled" but doesn't bind it: switch it off and on again (needs WRITE_SECURE_SETTINGS). */
    private static void rebindPanel(Context c, PendingResult done) {
        String ours = c.getPackageName() + "/" + PanelService.class.getName();
        try {
            if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") != PackageManager.PERMISSION_GRANTED) { done.finish(); return; }
            ContentResolver r = c.getContentResolver();
            String cur = Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (cur == null || !cur.contains(ours)) { done.finish(); return; }
            StringBuilder without = new StringBuilder();
            for (String s : cur.split(":")) if (!s.isEmpty() && !s.equals(ours)) { if (without.length() > 0) without.append(':'); without.append(s); }
            Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without.toString());
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try { Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, cur); } catch (Exception ignored) {}
                done.finish();
            }, 1200);
        } catch (Exception e) { done.finish(); }
    }
}
