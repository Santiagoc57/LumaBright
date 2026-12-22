package com.lumacontrol.aspiradora;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Network;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** What the screen, the watcher, the tile, the widget and the schedules share: the robot, zones, walls, history and notices. */
public final class Home {
    private Home() { }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("robot", Context.MODE_PRIVATE); }

    /** The robot, talking over the Wi-Fi even if the phone's internet is on 4G. Null if not set up or not on Wi-Fi. */
    static Robot robot(Context c) {
        SharedPreferences p = prefs(c);
        String token = p.getString("token", null), ip = p.getString("ip", null);
        Cloud cloud = Cloud.of(c);
        boolean local = Miio.validToken(token) && ip != null;
        if (!local && !cloud.ready()) return null;
        if (Miio.binder == null) Miio.binder = s -> { Network n = Check.wifi(c.getApplicationContext()); if (n != null) n.bindSocket(s); };
        return new Robot(new Robot.Auto(c.getApplicationContext(), local ? new Miio(ip, token) : null, cloud));
    }

    // ───────────── run bookkeeping (one place, whoever is polling) ─────────────

    private static int prevState = -1;
    private static long savedAt;

    /** Feed every status here. Returns true if the map got new points. */
    static synchronized boolean observe(Context c, Robot r, Robot.Status s) {
        Check.note(c, s);
        Trail t = Trail.of(c);
        boolean run = s.cleaning() || s.returning() || s.paused();
        boolean wasRun = prevState == 3 || prevState == 6 || prevState == 7 || prevState == 4 || prevState == 2;
        if (s.cleaning() && !wasRun && !t.running()) t.newRun();
        boolean moved = false;
        if (run) try { moved = t.add(r.positions()); } catch (Exception ignored) { }
        if ((moved && System.currentTimeMillis() - savedAt > 30000) || (wasRun && !run)) { t.save(); savedAt = System.currentTimeMillis(); }
        if (wasRun && !run) finished(c, r, s, t);
        prefs(c).edit().putString("lastText", Robot.stateText(s)).putInt("lastBattery", s.battery).putBoolean("lastRun", s.cleaning()).apply();
        if (s.state != prevState) {
            Widget.paint(c);
            try { android.service.quicksettings.TileService.requestListeningState(c, new android.content.ComponentName(c, QuickTile.class)); } catch (Exception ignored) { }
        }
        if (s.error > 0 && s.error < 2000 && s.error != prefs(c).getInt("lastErr", 0)) {
            String e = Robot.errorText(s.error);
            notify(c, 2, "La aspiradora necesita ayuda", e != null ? e : "Error " + s.error, true);
        }
        prefs(c).edit().putInt("lastErr", s.error > 0 && s.error < 2000 ? s.error : 0).apply();
        prevState = s.state;
        return moved;
    }

    private static void finished(Context c, Robot r, Robot.Status s, Trail t) {
        t.endRun();
        if (s.area < 1 && t.path.size() < 5) return;
        try {
            JSONObject run = new JSONObject().put("t", System.currentTimeMillis()).put("area", s.area).put("min", s.minutes);
            JSONArray p = new JSONArray(); int step = Math.max(1, t.path.size() / 400);
            for (int i = 0; i < t.path.size(); i += step) p.put(Math.round(t.path.get(i)[0] * 100)).put(Math.round(t.path.get(i)[1] * 100));
            run.put("path", p);
            JSONArray h = history(c); h.put(run); while (h.length() > 60) h.remove(0);
            prefs(c).edit().putString("history", h.toString()).apply();
        } catch (Exception ignored) { }
        String what = s.area > 0 ? s.area + " m² en " + s.minutes + " min" : "Volvió a la base";
        notify(c, 3, "Terminó de limpiar", what + (s.box == 1 || s.box == 3 ? ". Buen momento para vaciar el depósito." : ""), false);
        Check.maintenance(c, r, s);
    }

    static JSONArray history(Context c) {
        try { return new JSONArray(prefs(c).getString("history", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    // ───────────── saved zones ─────────────
    // {id, name, a,b,c,d, times, suction (-1 = as is), mop (-1 = as is)}

    static JSONArray zones(Context c) { try { return new JSONArray(prefs(c).getString("zones", "[]")); } catch (Exception e) { return new JSONArray(); } }
    static void saveZones(Context c, JSONArray z) { prefs(c).edit().putString("zones", z.toString()).apply(); }
    static JSONObject zone(Context c, long id) {
        JSONArray z = zones(c); for (int i = 0; i < z.length(); i++) if (z.optJSONObject(i).optLong("id") == id) return z.optJSONObject(i); return null;
    }

    /** Applies the zone's own power and mode, then cleans it. */
    static void cleanZone(Robot r, JSONObject z) throws Exception {
        if (z.optInt("mop", -1) >= 0) r.mopMode(z.optInt("mop"));
        if (z.optInt("suction", -1) >= 0) r.suction(z.optInt("suction"));
        r.zone(z.getDouble("a"), z.getDouble("b"), z.getDouble("c"), z.getDouble("d"), Math.max(1, z.optInt("times", 1)));
    }

    // ───────────── no-go zones and walls ─────────────
    // {kind: 2 wall (x1,y1,x2,y2) | 3 no-go (a,b,c,d rectangle)}

    static JSONArray walls(Context c) { try { return new JSONArray(prefs(c).getString("walls", "[]")); } catch (Exception e) { return new JSONArray(); } }
    static void sendWalls(Context c, Robot r, JSONArray w) throws Exception {
        List<String> e = new ArrayList<>();
        for (int i = 0; i < w.length(); i++) {
            JSONObject o = w.getJSONObject(i); int k = o.getInt("kind");
            String head = (e.size() + 1) + "_" + k + "_";
            if (k == 2) e.add(head + Robot.f(o.getDouble("x1")) + "_" + Robot.f(o.getDouble("y1")) + "_" + Robot.f(o.getDouble("x2")) + "_" + Robot.f(o.getDouble("y2")));
            else { double a = o.getDouble("a"), b = o.getDouble("b"), cc = o.getDouble("c"), d = o.getDouble("d");
                e.add(head + Robot.f(a) + "_" + Robot.f(d) + "_" + Robot.f(a) + "_" + Robot.f(b) + "_" + Robot.f(cc) + "_" + Robot.f(b) + "_" + Robot.f(cc) + "_" + Robot.f(d)); }
        }
        JSONArray params = new JSONArray().put(e.size()); for (String s : e) params.put(s);
        r.m.call("set_wall", params);
        prefs(c).edit().putString("walls", w.toString()).apply();
    }

    // ───────────── notices ─────────────

    static NotificationManager channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel("vigila") == null) {
            nm.createNotificationChannel(new NotificationChannel("ayuda", "Necesita ayuda", NotificationManager.IMPORTANCE_HIGH));
            nm.createNotificationChannel(new NotificationChannel("avisos", "Avisos de limpieza", NotificationManager.IMPORTANCE_DEFAULT));
            nm.createNotificationChannel(new NotificationChannel("vigila", "Vigilando la limpieza", NotificationManager.IMPORTANCE_MIN));
        }
        return nm;
    }

    static void notify(Context c, int id, String title, String text, boolean urgent) {
        NotificationManager nm = channels(c);
        String ch = urgent ? "ayuda" : "avisos";
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        nm.notify(id, new Notification.Builder(c, ch).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(new Notification.BigTextStyle().bigText(text)).setColor(Ui.SAGE).setContentIntent(open).setAutoCancel(true).build());
    }
}
