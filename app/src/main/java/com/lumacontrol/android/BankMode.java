package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.provider.Settings;
import android.widget.Toast;

/**
 * «Modo banco»: really switches Luma Panel's accessibility off (banking apps refuse to run next to a service that can read the screen)
 * and leaves a notification to switch it on again. Only ever by the user's tap; nothing reacts to the bank app itself.
 */
public class BankMode extends BroadcastReceiver {
    private static final String OFF = "com.lumacontrol.android.BANK_OFF", CH = "bank";
    private static final int NOTE = 61;
    private static SharedPreferences p(Context c) { return c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE); }
    static boolean active(Context c) { return p(c).getBoolean("bankMode", false); }

    static void on(PanelService s) {
        p(s).edit().putBoolean("bankMode", true).apply();
        note(s);
        Toast.makeText(s, "Modo banco: Luma Panel apagado", Toast.LENGTH_SHORT).show();
        s.disableSelf();
    }
    /** Switches the panel on again; without the adb permission it opens Android's screen instead. */
    static void off(Context c) {
        try {
            if (c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
            String ours = c.getPackageName() + "/" + PanelService.class.getName();
            ContentResolver r = c.getContentResolver();
            Settings.Secure.putString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, with(Settings.Secure.getString(r, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), ours));
            Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1);
        } catch (Exception e) {
            Toast.makeText(c, "Activa «Luma Panel» en Accesibilidad", Toast.LENGTH_LONG).show();
            try { c.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
        }
    }
    /** The enabled list with our service added once; every other app's service stays as it was. */
    static String with(String cur, String ours) {
        if (cur == null || cur.isEmpty() || cur.equals("null")) return ours;
        for (String s : cur.split(":")) if (s.equals(ours)) return cur;
        return cur + ":" + ours;
    }
    /** The panel is running again, however it was switched on. */
    static void ended(Context c) {
        if (!active(c)) return;
        p(c).edit().remove("bankMode").apply();
        c.getSystemService(NotificationManager.class).cancel(NOTE);
    }
    static void note(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "Modo banco", NotificationManager.IMPORTANCE_LOW));
        PendingIntent back = PendingIntent.getBroadcast(c, 61, new Intent(c, BankMode.class).setAction(OFF), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTE, new Notification.Builder(c, CH).setSmallIcon(R.drawable.qs_bank).setOngoing(true).setContentTitle("Modo banco activo")
            .setContentText("Luma Panel está apagado. Toca para volver a activarlo.").setContentIntent(back)
            .addAction(new Notification.Action.Builder((Icon) null, "Volver a activar", back).build()).build());
    }
    @Override public void onReceive(Context c, Intent i) { if (OFF.equals(i.getAction())) off(c); }
}
