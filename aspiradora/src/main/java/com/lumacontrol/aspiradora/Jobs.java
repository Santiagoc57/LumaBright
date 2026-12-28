package com.lumacontrol.aspiradora;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Sends the robot to one or several places, each its own way, and follows it until the last one.
 * A place is written «all», «each» (every room), «due» (the one that has waited longest), «room:12», «zone:ID», «routine:ID» or «rect».
 */
final class Jobs {
    private static SharedPreferences prefs(Context c) { return Home.prefs(c); }
    static Queue of(Context c) { return Queue.read(prefs(c).getString("queue", "")); }
    static boolean active(Context c) { Queue q = of(c); return q != null && q.active(); }
    private static void save(Context c, Queue q) { prefs(c).edit().putString("queue", q.save()).apply(); }
    /** Nothing else after this one; what's already cleaned still counts. */
    static Queue clear(Context c) {
        synchronized (Home.class) {
            Queue q = of(c); if (q == null) return null;
            prefs(c).edit().remove("queue").putInt("addArea", q.sumArea).putInt("addMin", q.sumMin).apply(); return q;
        }
    }
    /** Power, water and the rest as they were before the list. */
    static void restore(Robot r, Queue q) { if (q != null) try { if (q.base[0] == 0) r.water(q.base[2]); set(r, q.base, new int[]{-1, -1, -1, -1}); } catch (Exception ignored) { } }
    /** The list ends first: otherwise it would see the robot going home and send it to the next place. */
    static void home(Context c, Robot r) throws Exception { Queue q = clear(c); r.home(); restore(r, q); }
    /** Changed by hand halfway: it holds for what's left and stays afterwards. `i` as in Queue.base. */
    static void changed(Context c, int i, int v) { synchronized (Home.class) { Queue q = of(c); if (q != null) { q.base[i] = v; save(c, q); } } }
    /** The robot is on a zone, which is paused and stopped in another way than a room. */
    static boolean zone(Context c) { Queue q = of(c); return q != null && q.now().has("rect"); }

    static JSONObject step(String what) { try { return new JSONObject().put("what", what); } catch (Exception e) { return new JSONObject(); } }
    static JSONArray one(JSONObject s) { return new JSONArray().put(s); }
    static JSONObject rect(double a, double b, double c, double d, int times) {
        JSONObject o = step("rect"); try { o.put("rect", new JSONArray().put(a).put(b).put(c).put(d)).put("times", times); } catch (Exception ignored) { } return o;
    }

    static JSONObject opts(Context c, int room) { try { JSONObject o = new JSONObject(prefs(c).getString(Maps.key(c, "roomOpts"), "{}")).optJSONObject(String.valueOf(room)); return o == null ? new JSONObject() : o; } catch (Exception e) { return new JSONObject(); } }
    static void setOpts(Context c, int room, JSONObject v) {
        try { prefs(c).edit().putString(Maps.key(c, "roomOpts"), new JSONObject(prefs(c).getString(Maps.key(c, "roomOpts"), "{}")).put(String.valueOf(room), v).toString()).apply(); } catch (Exception ignored) { }
    }
    /** What «the whole house» means: all in one go, or each room its own way. */
    static boolean eachWay(Context c, Plan p) { return own(c, p) && prefs(c).getBoolean("eachWay", true); }
    static void house(Context c, Robot r) throws Exception { start(c, r, one(step(eachWay(c, Plan.cached(c)) ? "each" : "all"))); }
    private static boolean wood(Context c, Plan p) { if (p != null) for (int id : p.boxes.keySet()) if ("wood".equals(opts(c, id).optString("floor"))) return true; return false; }
    /** Some room is cleaned in a way of its own. */
    static boolean own(Context c, Plan p) { if (p != null) for (int id : p.boxes.keySet()) if (opts(c, id).length() > 0) return true; return false; }

    static JSONArray routines(Context c) { try { return new JSONArray(prefs(c).getString("routines", "[]")); } catch (Exception e) { return new JSONArray(); } }
    static JSONObject routine(Context c, long id) { JSONArray a = routines(c); for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optLong("id") == id) return a.optJSONObject(i); return null; }
    static JSONArray furniture(Context c) { try { return new JSONArray(prefs(c).getString(Maps.key(c, "furniture"), "[]")); } catch (Exception e) { return new JSONArray(); } }

    static long id(String what) { try { return Long.parseLong(what.substring(what.indexOf(':') + 1)); } catch (Exception e) { return 0; } }
    static String label(Context c, Plan p, String what) {
        if (what.equals("all")) return "Toda la casa"; if (what.equals("due")) return "Lo que falta"; if (what.equals("each")) return "Cada cuarto a su manera"; if (what.equals("rect")) return "Una zona";
        if (what.startsWith("room:")) return p == null ? "Cuarto " + (id(what) - 9) : p.name((int) id(what));
        JSONObject o = what.startsWith("zone:") ? Home.zone(c, id(what)) : routine(c, id(what));
        return o == null ? "Ya no existe" : o.optString("name");
    }

    /** Turns places into steps the robot understands. */
    private static void resolve(Context c, Plan p, JSONObject s, JSONArray out, int depth) throws Exception {
        String w = s.optString("what"); JSONObject n = new JSONObject(s.toString());
        if (w.startsWith("routine:")) {
            JSONObject r = routine(c, id(w)); JSONArray a = r == null ? null : r.optJSONArray("steps");
            for (int i = 0; depth == 0 && a != null && i < a.length(); i++) resolve(c, p, a.getJSONObject(i), out, 1);
        } else if (w.equals("due")) {
            int id = Rooms.due(p, Home.history(c)); n.put("what", id < 0 ? "all" : "room:" + id); if (id >= 0) n.put("m2", Rooms.area(p, id)); out.put(n);
        } else if (w.equals("each")) {
            if (p == null || p.boxes.isEmpty()) out.put(n.put("what", "all"));
            else for (int id : p.boxes.keySet()) out.put(new JSONObject(s.toString()).put("what", "room:" + id).put("m2", Rooms.area(p, id)));
        } else if (w.startsWith("room:")) {
            if (p != null && !p.boxes.containsKey((int) id(w))) return; // a room of another map
            if (p != null) n.put("m2", Rooms.area(p, (int) id(w))); out.put(n);
        } else if (w.startsWith("zone:")) {
            JSONObject z = Home.zone(c, id(w)); if (z == null) return;
            n.put("rect", new JSONArray().put(z.getDouble("a")).put(z.getDouble("b")).put(z.getDouble("c")).put(z.getDouble("d")));
            for (String k : new String[]{"mop", "suction", "times"}) if (n.optInt(k, -1) < 0 && z.optInt(k, -1) >= 0) n.put(k, z.optInt(k));
            out.put(n);
        } else out.put(n);
    }

    static void start(Context c, Robot r, JSONArray places) throws Exception {
        synchronized (Home.class) {
            Plan p = Plan.cached(c); JSONArray steps = new JSONArray(); for (int i = 0; i < places.length(); i++) resolve(c, p, places.getJSONObject(i), steps, 0);
            if (steps.length() == 0) throw new IllegalStateException();
            Scan.cancel(c, r); Robot.Status s = r.status(); prefs(c).edit().remove("queue").apply();
            Home.beforeStart(c, r);
            JSONObject only = steps.getJSONObject(0);
            if (steps.length() == 1 && only.optString("what").equals("all") && only.optInt("mop", -1) < 0 && only.optInt("suction", -1) < 0 && only.optInt("times", 0) == 0 && !wood(c, p)) { r.start(s.edge); return; } // the robot needs no help with this
            Queue q = Queue.make(steps, System.currentTimeMillis()); q.base = new int[]{s.mopMode, s.suction, s.water, s.repeat};
            // rooms it is meant to do, to look for gaps at the end; a run of every room counts as the whole house
            JSONArray rooms = new JSONArray(); java.util.Set<Integer> ids = new java.util.HashSet<>(); boolean all = false;
            for (int i = 0; i < steps.length(); i++) { String w = steps.getJSONObject(i).optString("what"); if (w.equals("all")) all = true; else if (w.startsWith("room:") && ids.add((int) id(w))) rooms.put(id(w)); }
            all |= p != null && !p.boxes.isEmpty() && ids.containsAll(p.boxes.keySet());
            prefs(c).edit().putBoolean("part", !all).putString("runRooms", rooms.toString()).apply();
            go(c, r, q, q.base); q.sent(System.currentTimeMillis()); save(c, q);
        }
    }
    private static int[] how(Context c, Queue q, JSONObject step) {
        String w = step.optString("what"); Plan p = Plan.cached(c); JSONObject room = w.startsWith("room:") ? opts(c, (int) id(w)) : new JSONObject();
        JSONArray z = step.optJSONArray("rect"); // a zone has the floor of the room it's in; the whole house, the most delicate
        try {
            if (w.equals("all") && wood(c, p)) room.put("floor", "wood");
            if (z != null && p != null) { int in = p.roomAt((z.getDouble(0) + z.getDouble(2)) / 2, (z.getDouble(1) + z.getDouble(3)) / 2); if (in >= 0) room.put("floor", opts(c, in).optString("floor")); }
        } catch (Exception ignored) { }
        return Queue.how(step, room, q.base, Home.night(c));
    }
    private static void set(Robot r, int[] h, int[] was) throws Exception {
        if (h[0] != was[0]) r.mopMode(h[0]); if (h[1] != was[1]) r.suction(h[1]);
        if (h[2] != was[2] && h[0] != 0) r.water(h[2]); if (h[3] != was[3]) r.repeat(h[3] == 1);
    }
    private static void go(Context c, Robot r, Queue q, int[] was) throws Exception {
        JSONObject s = q.now(); JSONArray z = s.optJSONArray("rect"); int[] h = how(c, q, s); int times = Math.max(1, s.optInt("times", 1)); if (z != null) h[3] = q.base[3]; // a zone says how many times by itself
        set(r, h, was); int edge = r.status().edge;
        if (z != null) r.zone(z.getDouble(0), z.getDouble(1), z.getDouble(2), z.getDouble(3), times);
        else if (s.optString("what").equals("all")) r.start(edge);
        else r.startRooms(edge, new int[]{(int) id(s.optString("what"))});
    }
    /** After charging, the step that was left halfway. */
    static void resume(Context c, Robot r) throws Exception {
        synchronized (Home.class) { Queue q = of(c); if (q == null) return; go(c, r, q, new int[]{-1, -1, -1, -1}); q.sent(System.currentTimeMillis()); save(c, q); }
    }
    static void hold(Context c) { synchronized (Home.class) { Queue q = of(c); if (q != null) { // what it did until now goes in this cleaning; the rest will be another
            prefs(c).edit().putInt("addArea", q.sumArea).putInt("addMin", q.sumMin).apply(); q.sumArea = q.sumMin = 0; q.hold = true; save(c, q); } } }

    /** Called with every status, before anything else looks at it. */
    static void observe(Context c, Robot r, Robot.Status s) {
        Queue q = of(c); if (q == null) return;
        int what = q.step(s, System.currentTimeMillis());
        if (what == Queue.NEXT) {
            try { go(c, r, q, new int[]{-1, -1, -1, -1}); q.sent(System.currentTimeMillis()); } catch (Exception ignored) { } // it asks again on the next look
        } else if (what != Queue.NOTHING) {
            save(c, q); clear(c);
            restore(r, q);
            JSONObject left = what == Queue.DEAD ? q.now() : q.after();
            if (what != Queue.DONE && left != null) Home.notify(c, 12, "No terminé la lista", "Quedó sin limpiar: " + label(c, Plan.cached(c), left.optString("what")) + ".", false);
            return;
        }
        save(c, q);
    }
    /** «Paso 1 de 3, luego Cocina». Null when there's only one thing to do. */
    static String line(Context c, Plan p) {
        Queue q = of(c); if (q == null || q.steps.length() < 2) return null;
        return "Paso " + (q.at + 1) + " de " + q.steps.length() + (q.after() == null ? "" : ", luego " + label(c, p, q.after().optString("what")));
    }
    /** What a step does, when it isn't the usual. */
    static String how(JSONObject s) {
        List<String> l = new ArrayList<>(); if (s.optInt("mop", -1) >= 0) l.add(Robot.MOP[s.optInt("mop")]); if (s.optInt("suction", -1) >= 0) l.add(Robot.SUCTION[s.optInt("suction")]); if (s.optInt("times", 0) > 1) l.add("Dos pasadas");
        return l.isEmpty() ? "Como siempre" : String.join(", ", l);
    }
}
