package com.lumacontrol.aspiradora;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** What the plan and the past cleanings say about each room. */
final class Rooms {
    static double area(Plan p, int id) {
        int n = 0; for (int i = 0; p.pixels != null && i < p.pixels.length; i++) { int v = p.pixels[i] & 0xff; if (Plan.room(v) && Plan.roomId(v) == id) n++; }
        return n * 0.0025;
    }
    /** Rooms a path really cleaned, not just crossed. */
    static List<Integer> of(Plan p, List<double[]> path) {
        Map<Integer, Integer> n = new java.util.TreeMap<>(); for (double[] q : path) n.merge(p.roomAt(q[0], q[1]), 1, Integer::sum);
        List<Integer> out = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : n.entrySet()) if (e.getKey() >= 0 && e.getValue() >= 12 && e.getValue() >= path.size() * 0.08) out.add(e.getKey());
        return out;
    }
    static List<Integer> of(Plan p, JSONObject run) {
        JSONArray a = run.optJSONArray("rooms"); if (a == null) return p == null ? new ArrayList<>() : of(p, Home.path(run));
        List<Integer> out = new ArrayList<>(); for (int i = 0; i < a.length(); i++) out.add(a.optInt(i)); return out;
    }
    /** When a room was last cleaned; 0 if it isn't known. */
    static long cleanedAt(Plan p, JSONArray hist, int room) {
        for (int i = hist.length() - 1; i >= 0; i--) if ((p == null || p.mine(hist.optJSONObject(i))) && of(p, hist.optJSONObject(i)).contains(room)) return hist.optJSONObject(i).optLong("t");
        return 0;
    }
    /** The room that has waited the longest; -1 without a plan. */
    static int due(Plan p, JSONArray hist) {
        int best = -1; long old = Long.MAX_VALUE;
        if (p != null) for (int id : p.boxes.keySet()) { long t = cleanedAt(p, hist, id); if (t < old) { old = t; best = id; } }
        return best;
    }

    /**
     * Pieces of floor the robot didn't go over, as rectangles {a, b, c, d}, the biggest first. None if most of it is
     * missing: that was a cleaning cut short. `visits` (may be null) leaves out what it has never been able to reach.
     */
    static List<double[]> gaps(Plan p, List<double[]> path, List<Integer> rooms, JSONArray walls, JSONArray furniture, Map<Integer, Integer> visits) {
        final int k = 3; int w = p.width / k, h = p.height / k; double cell = k / 20.0;
        byte[] g = new byte[w * h]; int floor = 0, most = 0; // 0 not floor, 1 missing, 2 done
        if (visits != null) for (int v : visits.values()) most = Math.max(most, v);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            boolean in = true;
            for (int b = 0; in && b < k; b++) for (int a = 0; in && a < k; a++) { int v = p.pixels[(y * k + b) * p.width + x * k + a] & 0xff; in = Plan.room(v) && rooms.contains(Plan.roomId(v)); }
            if (!in) continue;
            double mx = Plan.toM((x + 0.5) * k), my = Plan.toM((y + 0.5) * k);
            if (inside(walls, mx, my) || inside(furniture, mx, my)) continue;
            if (most >= 3 && !visits.containsKey(Trail.key((int) Math.floor(mx / Trail.CELL), (int) Math.floor(my / Trail.CELL)))) continue;
            g[y * w + x] = 1; floor++;
        }
        for (int i = 0; i < path.size(); i++) {
            double[] q = path.get(i), o = i == 0 ? q : path.get(i - 1); double len = Math.hypot(q[0] - o[0], q[1] - o[1]); if (len > 1) { o = q; len = 0; }
            for (double t = 0; t <= len; t += 0.1) {
                double x = q[0] + (o[0] - q[0]) * (len == 0 ? 0 : t / len), y = q[1] + (o[1] - q[1]) * (len == 0 ? 0 : t / len);
                int cx = (int) Math.floor((x * 20 + 400) / k), cy = (int) Math.floor((y * 20 + 400) / k);
                for (int b = cy - 2; b <= cy + 2; b++) for (int a = cx - 2; a <= cx + 2; a++)
                    if (a >= 0 && b >= 0 && a < w && b < h && g[b * w + a] == 1 && Math.hypot(Plan.toM((a + 0.5) * k) - x, Plan.toM((b + 0.5) * k) - y) < 0.27) g[b * w + a] = 2;
            }
        }
        List<int[]> found = new ArrayList<>(); int missing = 0; int[] todo = new int[w * h];
        for (int i = 0; i < g.length; i++) if (g[i] == 1) {
            int n = 0, top = 0, x0 = w, y0 = h, x1 = 0, y1 = 0; todo[top++] = i; g[i] = 2;
            while (top > 0) {
                int c = todo[--top], x = c % w, y = c / w; n++; x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = Math.max(y1, y);
                for (int d : new int[]{1, -1, w, -w}) { int o = c + d; if (o >= 0 && o < g.length && g[o] == 1) { g[o] = 2; todo[top++] = o; } }
            }
            missing += n;
            if (n * cell * cell >= 0.6 && Math.min(x1 - x0, y1 - y0) + 1 >= 3) found.add(new int[]{n, x0, y0, x1 + 1, y1 + 1});
        }
        List<double[]> out = new ArrayList<>(); if (missing > floor / 2) return out;
        found.sort((a, b) -> b[0] - a[0]);
        for (int[] f : found) if (out.size() < 4) out.add(new double[]{Plan.toM(f[1] * k), Plan.toM(f[2] * k), Plan.toM(f[3] * k), Plan.toM(f[4] * k), f[0] * cell * cell});
        return out;
    }
    private static boolean inside(JSONArray a, double x, double y) {
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.optJSONObject(i); if (o.has("a") && x > o.optDouble("a") - 0.1 && x < o.optDouble("c") + 0.1 && y > o.optDouble("b") - 0.1 && y < o.optDouble("d") + 0.1) return true; }
        return false;
    }

    static final class Month { int area, min, n, room = -1; final int[] day = new int[32]; }
    /** One month (0 = January) of cleanings: totals, m² of each day and the room cleaned most often. */
    static Month month(Plan p, JSONArray hist, int year, int month) {
        Month m = new Month(); Map<Integer, Integer> times = new java.util.TreeMap<>(); java.util.Calendar k = java.util.Calendar.getInstance();
        for (int i = 0; i < hist.length(); i++) {
            JSONObject r = hist.optJSONObject(i); k.setTimeInMillis(r.optLong("t")); if (k.get(java.util.Calendar.YEAR) != year || k.get(java.util.Calendar.MONTH) != month) continue;
            m.n++; m.area += r.optInt("area"); m.min += r.optInt("min"); m.day[k.get(java.util.Calendar.DAY_OF_MONTH)] += r.optInt("area");
            for (int id : of(p, r)) if (times.merge(id, 1, Integer::sum) > times.getOrDefault(m.room, 0)) m.room = id;
        }
        return m;
    }
}
