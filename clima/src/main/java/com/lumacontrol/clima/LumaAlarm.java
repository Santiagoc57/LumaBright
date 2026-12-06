package com.lumacontrol.clima;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import java.util.Calendar;
import java.util.Locale;

/**
 * Luma's own alarm: wakes you with a YouTube video (embedded player) whose volume rises little by little.
 * Prefs (Luma Clima's): alarmOn, alarmH, alarmM, alarmDays ("1111100" = Mon..Sun),
 * alarmUrl, alarmStart / alarmVol (% of the media volume at the start / end), alarmFadeSec (≤ 60 s to reach the end), alarmSnooze (time).
 */
final class LumaAlarm {
    static final String DEFAULT_URL = "https://www.youtube.com/watch?v=WjnfTmtyCx4";
    private static final int RING = 501, SHOW = 502;
    private LumaAlarm() {}

    static SharedPreferences prefs(Context c) { return Weather.prefs(c); }

    /** Next time the repeating alarm should ring, or -1 when it's off or has no days. */
    static long next(Context c) {
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("alarmOn", false)) return -1;
        String days = p.getString("alarmDays", "1111100");
        if (!days.contains("1")) return -1;
        Calendar now = Calendar.getInstance(), t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, p.getInt("alarmH", 6)); t.set(Calendar.MINUTE, p.getInt("alarmM", 0));
        t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < 8; i++) {
            int idx = (t.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Monday = 0
            if (t.after(now) && idx < days.length() && days.charAt(idx) == '1') return t.getTimeInMillis();
            t.add(Calendar.DAY_OF_MONTH, 1);
        }
        return -1;
    }

    /** (Re)schedules the next ring: a snooze if one is pending and earlier, else the repeating alarm. */
    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent ring = ringIntent(c);
        am.cancel(ring); cancelLegacy(c);
        long t = next(c);
        long snooze = prefs(c).getLong("alarmSnooze", 0);
        if (snooze > System.currentTimeMillis() && (t < 0 || snooze < t)) t = snooze;
        if (t < 0) return;
        PendingIntent show = PendingIntent.getActivity(c, SHOW, new Intent(c, AlarmSetupActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        try { am.setAlarmClock(new AlarmManager.AlarmClockInfo(t, show), ring); } catch (SecurityException ignored) {}
    }

    static void snooze(Context c, int minutes) {
        prefs(c).edit().putLong("alarmSnooze", System.currentTimeMillis() + minutes * 60_000L).apply();
        schedule(c);
    }

    static PendingIntent ringIntent(Context c) {
        // A broadcast (not the screen itself): AlarmFire posts the full-screen alarm notification, which Android allows while locked.
        return PendingIntent.getBroadcast(c, RING, new Intent(c, AlarmFire.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    /** The old activity-based alarm (before AlarmFire): cancel it so it can't double-fire. */
    static void cancelLegacy(Context c) {
        Intent i = new Intent(c, AlarmRingActivity.class);
        PendingIntent pi = PendingIntent.getActivity(c, RING, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_NO_CREATE);
        if (pi != null) { c.getSystemService(AlarmManager.class).cancel(pi); pi.cancel(); }
    }

    /** Video id from watch?v=, youtu.be/, shorts/ or a bare id. */
    static String videoId(String url) {
        if (url == null) return null;
        url = url.trim();
        if (url.matches("[A-Za-z0-9_-]{11}")) return url;
        try {
            Uri u = Uri.parse(url);
            String v = u.getQueryParameter("v");
            if (v != null && v.length() >= 11) return v.substring(0, 11);
            String host = String.valueOf(u.getHost()).toLowerCase(Locale.ROOT);
            java.util.List<String> seg = u.getPathSegments();
            if (host.endsWith("youtu.be") && !seg.isEmpty()) return seg.get(0);
            int k = seg.indexOf("shorts"); if (k < 0) k = seg.indexOf("embed"); if (k < 0) k = seg.indexOf("live");
            if (k >= 0 && k + 1 < seg.size()) return seg.get(k + 1);
        } catch (Exception ignored) {}
        return null;
    }

    static String describe(Context c) {
        long t = next(c);
        long s = prefs(c).getLong("alarmSnooze", 0);
        if (s > System.currentTimeMillis() && (t < 0 || s < t)) t = s;
        if (t < 0) return "Sin alarma programada";
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(t);
        String[] d = {"dom", "lun", "mar", "mié", "jue", "vie", "sáb"};
        return "Próxima: " + d[k.get(Calendar.DAY_OF_WEEK) - 1] + " " + String.format(Locale.US, "%02d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }
}
