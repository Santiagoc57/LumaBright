package com.lumacontrol.android;

import android.content.*;
import android.provider.Settings;

/** Restarts Luma after reboot if the user enabled autostart and left control active. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        // Also after installing an update: Android stops the service then, which left auto brightness off.
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        SharedPreferences p = c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE);
        if (p.getBoolean("autostart", false) && p.getBoolean("enabled", false) && Settings.System.canWrite(c)) {
            try { c.startForegroundService(new Intent(c, BrightnessService.class)); } catch (RuntimeException ignored) {}
        }
    }
}
