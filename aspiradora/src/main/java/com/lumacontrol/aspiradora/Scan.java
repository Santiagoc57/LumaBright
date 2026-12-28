package com.lumacontrol.aspiradora;

import android.content.Context;
import org.json.JSONObject;

/**
 * Going round the house to draw its map. This model has no known order for mapping without cleaning, so it goes only along
 * the walls and at its quietest. At the end it says whether the robot really kept the map.
 */
final class Scan {
    private Scan() { }
    static final int NOTHING = 0, LOOK = 1, STOPPED = 2, NEVER = 3;
    static final int SAVED = 0, SAME = 1, UNSAVED = 2;

    static boolean active(Context c) { return Home.prefs(c).contains("scan"); }
    private static JSONObject of(Context c) { try { return new JSONObject(Home.prefs(c).getString("scan", "")); } catch (Exception e) { return null; } }

    static void start(Context c, Robot r) throws Exception {
        synchronized (Home.class) {
            Home.beforePart(c, r); // it isn't a cleaning of the whole house
            Robot.Status s = r.status(); Plan p = Plan.cached(c);
            Home.prefs(c).edit().putString("scan", new JSONObject().put("t", System.currentTimeMillis()).put("mop", s.mopMode).put("suction", s.suction)
                .put("id", p == null ? -1 : p.id).put("m2", p == null ? 0 : floor(p)).toString()).apply();
            try { send(r); } catch (Exception e) { cancel(c, r); throw e; }
        }
    }
    static void send(Robot r) throws Exception { r.mopMode(0); r.suction(0); r.start(2); }

    /** What to do now; keeps its notes in q. */
    static int step(JSONObject q, Robot.Status s, long now) throws Exception {
        if (s.cleaning() || s.returning()) { q.put("moved", true).remove("end"); q.remove("still"); return NOTHING; }
        if (!q.optBoolean("moved")) return now - q.optLong("t") > 3 * 60000 ? NEVER : NOTHING;
        String k = s.docked() ? "end" : "still"; if (!q.has(k)) q.put(k, now);
        return now - q.getLong(k) < (s.docked() ? 45000 : 10 * 60000) ? NOTHING : s.docked() ? LOOK : STOPPED;
    }
    static double floor(Plan p) { int n = 0; for (int i = 0; p.pixels != null && i < p.pixels.length; i++) if (p.pixels[i] != 0) n++; return n * 0.0025; }
    static int verdict(long id, double m2, Plan p) { return p.id == Maps.NEW ? UNSAVED : p.id != id || floor(p) > m2 * 1.15 ? SAVED : SAME; }

    static void observe(Context c, Robot r, Robot.Status s) {
        JSONObject q = of(c); if (q == null) return;
        try {
            long now = System.currentTimeMillis(); int what = step(q, s, now); String say = null;
            Home.prefs(c).edit().putString("scan", q.toString()).apply();
            if (what == NEVER) say = "No llegó a salir de la base.";
            else if (what == STOPPED) say = "Se quedó parada antes de terminar, así que el mapa no se guarda. Llévala a la base y empieza de nuevo.";
            else if (what == LOOK) try {
                int v = verdict(q.optLong("id"), q.optDouble("m2"), Plan.download(c));
                say = v == SAVED ? "La aspiradora guardó el mapa nuevo." : v == SAME ? "Terminó, pero el mapa es el mismo de antes: no encontró sitios nuevos. Mira que las puertas estén abiertas."
                    : "Recorrió la casa, pero la aspiradora no guardó el mapa.";
            } catch (Exception e) { if (now - q.getLong("end") > 5 * 60000) say = "Terminó, pero no pude bajar el mapa para comprobarlo."; }
            if (say == null) return;
            cancel(c, r); Home.notify(c, 13, "Escaneo de la casa", say, false);
        } catch (Exception ignored) { }
    }
    /** Over, or something else comes instead: power and mode go back to how they were. */
    static void cancel(Context c, Robot r) {
        JSONObject q = of(c); if (q == null) return;
        Home.prefs(c).edit().remove("scan").apply();
        try { r.suction(q.optInt("suction", 1)); r.mopMode(q.optInt("mop")); if (r.status().edge == 2) r.edge(false); } catch (Exception ignored) { }
    }
}
