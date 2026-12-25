package com.lumacontrol.aspiradora;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.util.Calendar;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Schedules kept by the phone: {id, days (bit 0 = Monday … bit 6 = Sunday), h, m, what (see Jobs), suction (-1 = as is), on}.
 * The phone sends the order, so it only works while the phone is on the home Wi-Fi.
 */
public class Sched extends BroadcastReceiver {
    static final String[] DAYS = {"L", "M", "X", "J", "V", "S", "D"};

    static JSONArray all(Context c) { try { return new JSONArray(Home.prefs(c).getString("sched", "[]")); } catch (Exception e) { return new JSONArray(); } }
    static void save(Context c, JSONArray a) { Home.prefs(c).edit().putString("sched", a.toString()).apply(); arm(c); }

    /** Next moment (ms) for days/h/m strictly after now; -1 if no day is chosen. */
    static long next(int days, int h, int m, long now) {
        if ((days & 0x7f) == 0) return -1;
        Calendar k = Calendar.getInstance(); k.setTimeInMillis(now);
        k.set(Calendar.HOUR_OF_DAY, h); k.set(Calendar.MINUTE, m); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        for (int i = 0; i < 8; i++) {
            int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7; // Monday = 0
            if ((days & (1 << dow)) != 0 && k.getTimeInMillis() > now) return k.getTimeInMillis();
            k.add(Calendar.DAY_OF_MONTH, 1);
        }
        return -1;
    }

    /** Sets one alarm, for the earliest schedule. */
    static void arm(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7, new Intent(c, Sched.class).setAction("run"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        long best = -1; JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i); if (!o.optBoolean("on", true)) continue;
            long t = next(o.optInt("days"), o.optInt("h"), o.optInt("m"), System.currentTimeMillis());
            if (t > 0 && (best < 0 || t < best)) best = t;
        }
        if (best < 0) return;
        try {
            if (android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, pi);
        } catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, best, pi); }
    }

    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) { arm(c); Check.schedule(c); return; }
        Context app = c.getApplicationContext();
        PendingResult pr = goAsync();
        // which ones are due now (within 2 minutes)
        JSONArray a = all(app); long now = System.currentTimeMillis();
        java.util.List<JSONObject> due = new java.util.ArrayList<>();
        Calendar k = Calendar.getInstance(); int dow = (k.get(Calendar.DAY_OF_WEEK) + 5) % 7, mins = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        for (int n = 0; n < a.length(); n++) {
            JSONObject o = a.optJSONObject(n);
            if (o.optBoolean("on", true) && (o.optInt("days") & (1 << dow)) != 0 && Math.abs(o.optInt("h") * 60 + o.optInt("m") - mins) <= 2) due.add(o);
        }
        Watch.start(app);
        new Thread(() -> {
            for (JSONObject o : due) {
                String what = what(o).equals("all") ? "toda la casa" : Jobs.label(app, Plan.cached(app), what(o));
                try {
                    Robot r = Home.robot(app);
                    if (r == null || Check.wifi(app) == null) throw new IllegalStateException();
                    Robot.Status s = r.status();
                    if (s.cleaning()) continue;
                    JSONObject step = Jobs.step(what(o)); if (o.optInt("suction", -1) >= 0) step.put("suction", o.optInt("suction"));
                    if (what(o).equals("all") && !step.has("suction")) Jobs.house(app, r); else Jobs.start(app, r, Jobs.one(step));
                    Home.notify(app, 5, "Limpieza programada", "Empezó: " + what + ".", false);
                } catch (Exception e) {
                    Home.notify(app, 5, "No pude empezar la limpieza programada", "Tocaba limpiar " + what + ", pero el teléfono no está en el Wi-Fi de la casa o la aspiradora no contestó.", true);
                }
                break; // one at a time
            }
            arm(app);
            pr.finish();
        }).start();
    }

    /** What it cleans; the older ones only knew the whole house (0) or a zone. */
    static String what(JSONObject o) { return o.has("what") ? o.optString("what") : o.optLong("zone") == 0 ? "all" : "zone:" + o.optLong("zone"); }
    static String label(JSONObject o) {
        StringBuilder d = new StringBuilder(); int days = o.optInt("days");
        if (days == 0x7f) d.append("Todos los días"); else if (days == 0x1f) d.append("Entre semana"); else if (days == 0x60) d.append("Fines de semana");
        else for (int i = 0; i < 7; i++) if ((days & (1 << i)) != 0) d.append(d.length() > 0 ? " " : "").append(DAYS[i]);
        return d.toString();
    }
}
