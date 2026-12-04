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
        LumaAlarm.schedule(c); // alarms are forgotten on reboot
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        if (p.getBoolean("autostart", false) && p.getBoolean("enabled", false) && Settings.System.canWrite(c)) {
            try { c.startForegroundService(new Intent(c, BrightnessService.class)); } catch (RuntimeException ignored) {}
        }
        if (update) rebindPanel(c, goAsync());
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
