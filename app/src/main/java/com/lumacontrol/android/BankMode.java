package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.provider.Settings;
import android.widget.Toast;

/**
 * «Modo banco»: really switches Luma Panel's accessibility off (banking apps refuse to run next to a service that can read the screen)
 * for ten minutes, with a countdown in a notification to come back sooner or stay longer. Only ever by the user's tap; nothing reacts to the bank app itself.
 */
public class BankMode extends BroadcastReceiver {
    private static final String OFF = "com.lumacontrol.android.BANK_OFF", MORE = "com.lumacontrol.android.BANK_MORE", TIME = "com.lumacontrol.android.BANK_TIME", CH = "bank3";
    private static final int NOTE = 61;
    static final long REST = 10 * 60_000L;
    private static SharedPreferences p(Context c) { return c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE); }
    static boolean active(Context c) { return p(c).getBoolean("bankMode", false); }

    static void on(PanelService s) {
        p(s).edit().putBoolean("bankMode", true).putLong("bankUntil", System.currentTimeMillis() + REST).apply();
        wait(s); note(s);
        Toast.makeText(s, "Modo banco: Luma Panel apagado 10 minutos", Toast.LENGTH_SHORT).show();
        s.disableSelf();
    }
    private static long until(Context c) { return p(c).getLong("bankUntil", 0); }
    static boolean alone(Context c) { return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED; }
    private static PendingIntent pi(Context c, String action, int id) { return PendingIntent.getBroadcast(c, id, new Intent(c, BankMode.class).setAction(action), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); }
    /** Two clocks: the handler is exact while Luma is running, the alarm also works if Android closed it or the phone sleeps. */
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable soon;
    private static void wait(Context ctx) {
        Context c = ctx.getApplicationContext(); long at = until(c);
        c.getSystemService(AlarmManager.class).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, TIME, 63));
        if (soon != null) MAIN.removeCallbacks(soon);
        MAIN.postDelayed(soon = () -> timeUp(c), Math.max(0, at - System.currentTimeMillis()) + 200);
    }
    /** The ten minutes are over: back on by itself, or (without the adb permission, which Android asks for) a notification to do it with a tap. */
    static void timeUp(Context c) {
        if (!active(c) || System.currentTimeMillis() < until(c)) return;
        if (alone(c)) off(c); else note(c);
    }
    /** After a restart or an update: the clocks and the notification are gone. */
    static void resume(Context c) {
        if (!active(c)) return;
        if (System.currentTimeMillis() >= until(c)) timeUp(c); else { wait(c); note(c); Context app = c.getApplicationContext(); MAIN.postDelayed(() -> { if (active(app)) note(app); }, 5000); } // again: right after an update Android sweeps the app's notifications
    }
    /** Switches the panel on again; without the adb permission it opens Android's screen instead. */
    static void off(Context c) {
        try {
            if (!alone(c)) throw new SecurityException();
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
        p(c).edit().remove("bankMode").remove("bankUntil").apply();
        if (soon != null) MAIN.removeCallbacks(soon); soon = null; c.getSystemService(AlarmManager.class).cancel(pi(c, TIME, 63));
        c.getSystemService(NotificationManager.class).cancel(NOTE);
    }
    static void note(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.deleteNotificationChannel("bank"); nm.deleteNotificationChannel("bank2"); // it was silent, and Android hid the countdown at the bottom
        NotificationChannel ch = new NotificationChannel(CH, "Modo banco", NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null); ch.enableVibration(false); nm.createNotificationChannel(ch);
        PendingIntent back = alone(c) ? pi(c, OFF, 61) // from a receiver Android 12+ wouldn't open the settings screen
            : PendingIntent.getActivity(c, 64, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        long at = until(c); boolean over = System.currentTimeMillis() >= at;
        Notification.Builder b = new Notification.Builder(c, CH).setSmallIcon(R.drawable.qs_bank).setOngoing(true).setOnlyAlertOnce(true).setGroup("bank").setContentIntent(back)
            .setContentTitle(over ? "Luma Panel sigue apagado" : "Modo banco activo")
            .setContentText(over ? "Ya pasaron los 10 minutos. Toca para activarlo." : alone(c) ? "Luma Panel vuelve solo al terminar el tiempo." : "Al terminar el tiempo te aviso para activarlo.")
            .addAction(new Notification.Action.Builder((Icon) null, over ? "Activar" : "Volver ya", back).build());
        if (!over) b.setWhen(at).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).addAction(new Notification.Action.Builder((Icon) null, "10 min más", pi(c, MORE, 62)).build());
        nm.notify(NOTE, b.build());
    }
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        if (OFF.equals(a)) off(c);
        else if (TIME.equals(a)) timeUp(c);
        else if (MORE.equals(a) && active(c)) { p(c).edit().putLong("bankUntil", Math.max(until(c), System.currentTimeMillis()) + REST).apply(); wait(c); note(c); }
    }
}
