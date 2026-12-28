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
    static Context appContext;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("robot", Context.MODE_PRIVATE); }

    /** The robot, talking over the Wi-Fi even if the phone's internet is on 4G. Null if not set up or not on Wi-Fi. */
    static Robot robot(Context c) {
        appContext = c.getApplicationContext();
        SharedPreferences p = prefs(c);
        String token = p.getString("token", null), ip = p.getString("ip", null);
        Cloud cloud = Cloud.of(c);
        boolean local = Miio.validToken(token) && ip != null;
        if (!local && !cloud.ready()) return null;
        if (Miio.binder == null) Miio.binder = s -> { Network n = Check.wifi(c.getApplicationContext()); if (n != null) n.bindSocket(s); };
        return new Robot(new Robot.Auto(c.getApplicationContext(), local ? new Miio(ip, token) : null, cloud));
    }

    // ───────────── run bookkeeping (one place, whoever is polling) ─────────────

    private static int prevState = -1; private static boolean prevRun;
    private static long savedAt;

    /** Feed every status here. Returns true if the map got new points. */
    static synchronized boolean observe(Context c, Robot r, Robot.Status s) {
        Check.note(c, s);
        Trail t = Trail.of(c); Jobs.observe(c, r, s);
        boolean run = s.cleaning() || s.returning() || s.paused() || Jobs.active(c) && t.running(); // between two rooms it's still the same cleaning
        boolean wasRun = prevRun; prevRun = run;
        if (s.cleaning() && !t.running()) { t.newRun(); prefs(c).edit().remove("addArea").remove("addMin").apply(); }
        boolean moved = false;
        if (run) try { moved = t.add(r.positions()); } catch (Exception ignored) { }
        if ((moved && System.currentTimeMillis() - savedAt > 30000) || (wasRun && !run)) { t.save(); savedAt = System.currentTimeMillis(); }
        if (wasRun && !run) finished(c, r, s, t);
        prefs(c).edit().putInt("lastBattery", s.battery).putBoolean("lastRun", s.cleaning())
            .putString("lastStatus", s.save()).putLong("lastAt", System.currentTimeMillis()).apply();
        if (s.state != prevState) {
            Widget.paint(c);
            try { android.service.quicksettings.TileService.requestListeningState(c, new android.content.ComponentName(c, QuickTile.class)); } catch (Exception ignored) { }
        }
        if (s.error > 0 && s.error < 2000 && s.error != prefs(c).getInt("lastErr", 0) && t.robot != null && s.error != 502) stuck(c, t.robot[0], t.robot[1], s.error);
        lowBattery(c, r, s);
        idle(c, r, s);
        Scan.observe(c, r, s);
        Maps.refresh(c, s);
        bins(c, s);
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
        if (Scan.active(c)) return; // it only went to look: it has its own notice
        int area = s.area + prefs(c).getInt("addArea", 0), min = s.minutes + prefs(c).getInt("addMin", 0); // the rooms before the last one
        prefs(c).edit().remove("addArea").remove("addMin").apply();
        if (area < 1 && t.path.size() < 5) return;
        String missed = "";
        JSONObject done = null;
        try {
            JSONObject run = new JSONObject().put("t", System.currentTimeMillis()).put("area", area).put("min", min).put("part", prefs(c).getBoolean("part", false)).put("map", Maps.tag(c));
            if (Maps.unsaved(c)) Maps.keep(c, run.getLong("t"));
            missed = look(c, run, t);
            JSONArray p = new JSONArray(); int step = Math.max(1, t.path.size() / 400);
            for (int i = 0; i < t.path.size(); i += step) p.put(Math.round(t.path.get(i)[0] * 100)).put(Math.round(t.path.get(i)[1] * 100));
            run.put("path", p);
            JSONArray h = history(c); h.put(run); thin(h);
            prefs(c).edit().putString("history", h.toString()).apply(); done = run;
        } catch (Exception ignored) { }
        String what = (area > 0 ? area + " m² en " + min + " min" : "Volvió a la base") + missed;
        android.graphics.Bitmap pic = null; try { if (done != null) pic = Ticket.draw(c, done); } catch (Exception | OutOfMemoryError ignored) { }
        PendingIntent open = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class).putExtra("run", done == null ? 0 : done.optLong("t")), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        notify(c, 3, "Terminó de limpiar", what + (s.box == 1 || s.box == 3 ? ". Buen momento para vaciar el depósito." : ""), false, open, pic);
        Check.maintenance(c, r, s);
    }

    /** Notes which rooms it cleaned and the pieces it missed; says so in a few words. */
    private static String look(Context c, JSONObject run, Trail t) {
        try {
            Plan p = Plan.cached(c); if (p == null || p.boxes.isEmpty()) return "";
            JSONArray ids = new JSONArray(); for (int id : Rooms.of(p, t.path)) ids.put(id); run.put("rooms", ids);
            if (prefs(c).getBoolean("resumeLater", false)) return ""; // it only went to charge: the rest is coming
            List<Integer> meant = new ArrayList<>();
            if (!run.optBoolean("part")) meant.addAll(p.boxes.keySet());
            else { JSONArray a = new JSONArray(prefs(c).getString("runRooms", "[]")); for (int i = 0; i < a.length(); i++) meant.add(a.getInt(i)); }
            JSONArray g = new JSONArray(); for (double[] q : Rooms.gaps(p, t.path, meant, walls(c), Jobs.furniture(c), t.visits)) g.put(new JSONArray().put(q[0]).put(q[1]).put(q[2]).put(q[3]).put(q[4]));
            if (g.length() == 0) return "";
            run.put("gaps", g); return g.length() == 1 ? ". Quedó un hueco sin pasar: toca para repasarlo" : ". Quedaron " + g.length() + " huecos sin pasar: toca para repasarlos";
        } catch (Exception | OutOfMemoryError e) { return ""; }
    }
    static List<double[]> gaps(JSONObject run) {
        List<double[]> l = new ArrayList<>(); JSONArray g = run.optJSONArray("gaps");
        for (int i = 0; g != null && i < g.length(); i++) { double[] q = new double[5]; for (int k = 0; k < 5; k++) q[k] = g.optJSONArray(i).optDouble(k); l.add(q); }
        return l;
    }
    /** The drawing of the last 60 cleanings is kept; of the older ones, up to about three years, only the numbers. */
    static void thin(JSONArray h) {
        while (h.length() > 1000) h.remove(0);
        for (int i = 0; i < h.length() - 60; i++) { h.optJSONObject(i).remove("path"); h.optJSONObject(i).remove("gaps"); }
    }

    // ───────────── where it gets stuck ─────────────

    static void stuck(Context c, double x, double y, int err) {
        try {
            JSONArray a = stuckList(c); a.put(new JSONObject().put("x", x).put("y", y).put("e", err).put("t", System.currentTimeMillis()));
            while (a.length() > 80) a.remove(0);
            prefs(c).edit().putString(Maps.key(c, "stuck"), a.toString()).apply();
        } catch (Exception ignored) { }
    }
    static JSONArray stuckList(Context c) { try { return new JSONArray(prefs(c).getString(Maps.key(c, "stuck"), "[]")); } catch (Exception e) { return new JSONArray(); } }

    /** Groups stuck points within 70 cm: {x, y, n}. Only places with 2 or more. */
    static List<double[]> hotspots(JSONArray a) {
        List<double[]> g = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i); double x = o.optDouble("x"), y = o.optDouble("y"); boolean joined = false;
            for (double[] h : g) if (Math.hypot(h[0] - x, h[1] - y) < 0.7) { h[0] = (h[0] * h[2] + x) / (h[2] + 1); h[1] = (h[1] * h[2] + y) / (h[2] + 1); h[2]++; joined = true; break; }
            if (!joined) g.add(new double[]{x, y, 1});
        }
        List<double[]> out = new ArrayList<>(); for (double[] h : g) if (h[2] >= 2) out.add(h);
        return out;
    }

    // ───────────── not enough battery: back home, and maybe carry on later ─────────────

    static void lowBattery(Context c, Robot r, Robot.Status s) {
        SharedPreferences p = prefs(c);
        int limit = p.getInt("lowLimit", 15);
        boolean more = p.getBoolean("resumeAfter", true) && (Jobs.of(c) != null || !p.getBoolean("part", false)); // a spot isn't worth going back out for the whole house
        if (limit > 0 && s.cleaning() && s.battery > 0 && s.battery <= limit && !p.getBoolean("lowSent", false)) {
            p.edit().putBoolean("lowSent", true).putBoolean("resumeLater", more).apply();
            if (more) Jobs.hold(c);
            try { if (more) r.home(); else Jobs.home(c, r); } catch (Exception ignored) { }
            notify(c, 7, "No me alcanza la batería", "Quedan " + s.battery + " %, así que vuelvo a la base." + (more ? " Sigo cuando cargue." : ""), false);
        }
        if (s.docked() && p.getBoolean("lowSent", false) && s.battery > limit + 5) p.edit().putBoolean("lowSent", false).apply();
        if (s.docked() && p.getBoolean("resumeLater", false) && s.battery >= 80) {
            boolean held = Jobs.of(c) != null; p.edit().putBoolean("resumeLater", false).apply();
            try { if (held) Jobs.resume(c, r); else { beforeStart(c, r); r.start(s.edge); } notify(c, 7, "Sigo limpiando", "Ya cargué " + s.battery + " %.", false); } catch (Exception ignored) { }
        }
    }

    /** The last known state in words, in the language of now. */
    static String lastText(Context c, String none) { Robot.Status s = lastStatus(c); return s == null ? none : Robot.stateText(s); }
    static Robot.Status lastStatus(Context c) { return Robot.Status.read(prefs(c).getString("lastStatus", "")); }

    // ───────────── still, away from the dock ─────────────

    static final int IDLE_MIN = 10;
    static void idle(Context c, Robot r, Robot.Status s) {
        SharedPreferences p = prefs(c);
        int limit = p.getInt("idleLimit", IDLE_MIN);
        Idle i = Idle.read(p.getString("idle", ""));
        int what = i.step(s, System.currentTimeMillis(), limit);
        if (what == Idle.GO_HOME && lost(c)) notify(c, 9, "Sigue fuera de la base", "Está en un mapa nuevo y no sabe dónde está su base. Llévala tú a cargar.", true);
        else if (what == Idle.GO_HOME) {
            try { Jobs.home(c, r); notify(c, 9, "La mandé a la base", "Llevaba un rato quieta fuera de la base, con " + s.battery + " % de batería.", false); }
            catch (Exception e) { i.notSent(limit); }
        } else if (what == Idle.NOT_BACK) notify(c, 9, "Sigue fuera de la base", "La mandé a cargar y no llegó. Le queda " + s.battery + " %: quizá tengas que llevarla tú.", true);
        p.edit().putString("idle", i.save()).apply();
    }
    /** On a new scan that didn't start from the dock: sent home, it would wander around looking for it. */
    private static boolean lost(Context c) { if (!Maps.unsaved(c)) return false; Plan p = Plan.cached(c); return p != null && p.dock == null; }
    static boolean idleWaiting(Context c) { return prefs(c).getInt("idleLimit", IDLE_MIN) > 0 && Idle.read(prefs(c).getString("idle", "")).waiting(); }

    // ───────────── dust bin and water tank ─────────────
    // m² since the bin was last emptied; mopping minutes since the tank was last filled.
    // Taking the box out and putting it back counts as emptying / filling.

    static final int BIN_M2 = 80, TANK_MIN = 70;
    static void bins(Context c, Robot.Status s) {
        SharedPreferences p = prefs(c); SharedPreferences.Editor e = p.edit();
        int lastBox = p.getInt("lastBox", -1);
        if (lastBox == 0 && s.box != 0) {
            if (s.box == 1 || s.box == 3) e.putInt("binArea", 0).putBoolean("binTold", false);
            if (s.box == 2 || s.box == 3) e.putInt("tankMin", 0).putBoolean("tankTold", false);
        }
        e.putInt("lastBox", s.box);
        // count each finished amount once: area/minutes of the current job are cumulative, so add the difference
        boolean busy = s.cleaning() || s.paused() || s.returning();
        int lastA = p.getInt("jobArea", 0), lastM = p.getInt("jobMin", 0);
        if (busy && s.area >= lastA) { e.putInt("binArea", p.getInt("binArea", 0) + s.area - lastA); if (s.mopMode != 0) e.putInt("tankMin", p.getInt("tankMin", 0) + s.minutes - lastM); }
        e.putInt("jobArea", busy ? s.area : 0).putInt("jobMin", busy ? s.minutes : 0);
        e.apply();
        if (p.getInt("binArea", 0) >= BIN_M2 && !p.getBoolean("binTold", false)) { p.edit().putBoolean("binTold", true).apply(); notify(c, 8, "Vacía el depósito", "Lleva unos " + p.getInt("binArea", 0) + " m² desde la última vez. Si lo sacas y lo vuelves a poner, la cuenta empieza de cero.", false); }
        if (p.getInt("tankMin", 0) >= TANK_MIN && !p.getBoolean("tankTold", false)) { p.edit().putBoolean("tankTold", true).apply(); notify(c, 8, "Rellena el tanque de agua", "Lleva unos " + p.getInt("tankMin", 0) + " min trapeando desde que lo llenaste.", false); }
    }

    // ───────────── night mode ─────────────

    static boolean night(Context c) {
        SharedPreferences p = prefs(c); if (!p.getBoolean("night", false)) return false;
        int from = p.getInt("nightFrom", 21), to = p.getInt("nightTo", 7), h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return from > to ? (h >= from || h < to) : (h >= from && h < to);
    }
    /** Call right before any start: at night, quiet power and low voice; by day, the voice goes back to how it was. */
    static void beforeStart(Context c, Robot r) {
        Scan.cancel(c, r); SharedPreferences p = prefs(c); p.edit().putBoolean("part", false).putBoolean("resumeLater", false).remove("queue").apply(); // whatever was waiting, this comes instead
        try {
            if (night(c)) {
                Robot.Status s = r.status();
                if (!p.contains("dayVolume") && s.volume > 2) p.edit().putInt("dayVolume", s.volume).apply();
                r.suction(0); if (s.volume > 2) r.volume(2);
            } else if (p.contains("dayVolume")) { r.volume(p.getInt("dayVolume", 5)); p.edit().remove("dayVolume").apply(); }
        } catch (Exception ignored) { }
    }

    /** The same for a room, a zone or a spot: the usual time of the whole house says nothing about it. */
    static void beforePart(Context c, Robot r) { beforeStart(c, r); prefs(c).edit().putBoolean("part", true).apply(); }

    static List<double[]> path(JSONObject run) {
        List<double[]> pts = new ArrayList<>(); JSONArray p = run.optJSONArray("path");
        for (int k = 0; p != null && k + 1 < p.length(); k += 2) pts.add(new double[]{p.optInt(k) / 100.0, p.optInt(k + 1) / 100.0, 0});
        return pts;
    }
    static JSONArray history(Context c) {
        try { return new JSONArray(prefs(c).getString("history", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    // ───────────── saved zones ─────────────
    // {id, name, a,b,c,d, times, suction (-1 = as is), mop (-1 = as is)}

    static JSONArray zones(Context c) { try { return new JSONArray(prefs(c).getString(Maps.key(c, "zones"), "[]")); } catch (Exception e) { return new JSONArray(); } }
    static void saveZones(Context c, JSONArray z) { prefs(c).edit().putString(Maps.key(c, "zones"), z.toString()).apply(); }
    static JSONObject zone(Context c, long id) {
        JSONArray z = zones(c); for (int i = 0; i < z.length(); i++) if (z.optJSONObject(i).optLong("id") == id) return z.optJSONObject(i); return null;
    }

    // ───────────── no-go zones and walls ─────────────
    // {kind: 2 wall (x1,y1,x2,y2) | 3 no-go (a,b,c,d rectangle)}

    static JSONArray walls(Context c) { try { return new JSONArray(prefs(c).getString(Maps.key(c, "walls"), "[]")); } catch (Exception e) { return new JSONArray(); } }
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
        prefs(c).edit().putString(Maps.key(c, "walls"), w.toString()).apply();
    }

    // ───────────── notices ─────────────

    static NotificationManager channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        // again each time: their names follow the language
        nm.createNotificationChannel(new NotificationChannel("ayuda", "Necesita ayuda", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel("avisos", "Avisos de limpieza", NotificationManager.IMPORTANCE_DEFAULT));
        nm.createNotificationChannel(new NotificationChannel("vigila", "Vigilando la limpieza", NotificationManager.IMPORTANCE_MIN));
        return nm;
    }

    static void notify(Context c, int id, String title, String text, boolean urgent) {
        notify(c, id, title, text, urgent, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE), null);
    }
    private static void notify(Context c, int id, String title, String text, boolean urgent, PendingIntent open, android.graphics.Bitmap pic) {
        channels(c).notify(id, new Notification.Builder(c, urgent ? "ayuda" : "avisos").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(pic == null ? new Notification.BigTextStyle().bigText(text) : new Notification.BigPictureStyle().bigPicture(pic).setSummaryText(text)).setColor(Ui.SAGE).setContentIntent(open).setAutoCancel(true).build());
    }
}
