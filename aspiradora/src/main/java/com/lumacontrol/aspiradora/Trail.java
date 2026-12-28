package com.lumacontrol.aspiradora;

import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Our own map of the house: every place the robot has been, as 15 cm cells, plus the path of the current cleaning.
 * The real floor plan lives only in Xiaomi's cloud; this one is built locally from get_curpos.
 */
public class Trail {
    static final double CELL = 0.15;
    public final Set<Integer> cells = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** How many cleanings went over each cell. */
    public final java.util.Map<Integer, Integer> visits = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<Integer> thisRun = new HashSet<>();
    public final List<double[]> path = new java.util.concurrent.CopyOnWriteArrayList<>();
    public double[] robot; // last x, y, heading
    private double[] last;
    private File file;

    public Trail(File file) { this.file = file; load(); }
    private static Trail one;
    /** One shared map for the screen and the watcher. */
    public static synchronized Trail of(Context c) { if (one == null) one = new Trail(Maps.drawing(c.getApplicationContext())); return one; }
    public static synchronized void reload(Context c) { one = null; }
    private boolean running;
    private final java.util.LinkedHashSet<String> recent = new java.util.LinkedHashSet<>();
    public synchronized boolean running() { return running; }
    public synchronized void endRun() { running = false; recent.clear(); save(); }

    static int key(int cx, int cy) { return ((cx + 32768) << 16) | ((cy + 32768) & 0xffff); }
    static int cx(int k) { return (k >>> 16) - 32768; }
    static int cy(int k) { return (k & 0xffff) - 32768; }

    /** Adds new positions; marks a robot-wide band (about 45 cm) along the way. Returns true if anything changed. */
    public synchronized boolean add(List<double[]> pts) {
        boolean changed = false;
        for (double[] p : pts) {
            // get_curpos repeats its buffer for ~10 s: skip points we already took
            String k = Math.round(p[0] * 1000) + "," + Math.round(p[1] * 1000) + "," + Math.round(p[2]);
            if (!recent.add(k)) continue;
            if (recent.size() > 400) { java.util.Iterator<String> it = recent.iterator(); it.next(); it.remove(); }
            if (last != null && Math.hypot(p[0] - last[0], p[1] - last[1]) < 0.02) { robot = p; continue; }
            step(p); changed = true;
        }
        return changed;
    }
    private void step(double[] p) {
        if (last != null) {
            double d = Math.hypot(p[0] - last[0], p[1] - last[1]);
            if (d < 1.0) for (double t = CELL / 2; t < d; t += CELL / 2) mark(last[0] + (p[0] - last[0]) * t / d, last[1] + (p[1] - last[1]) * t / d);
        }
        mark(p[0], p[1]); path.add(p); last = p; robot = p;
    }

    /** The robot turned out to be on another map: this one stays as it was, and the cleaning under way goes to the other. */
    synchronized void to(File f, boolean fresh) {
        if (f.equals(file)) return;
        List<double[]> run = running ? new ArrayList<>(path) : null;
        if (run != null) { for (int k : thisRun) { int v = visits.getOrDefault(k, 1); if (v <= 1) { visits.remove(k); cells.remove(k); } else visits.put(k, v - 1); } path.clear(); }
        save(); file = f; cells.clear(); visits.clear(); thisRun.clear(); path.clear(); last = null; robot = null;
        if (!fresh) load();
        if (run != null) { path.clear(); for (double[] p : run) step(p); }
        save();
    }
    /** Takes out what isn't on this map. */
    synchronized void tidy(Plan p) {
        if (p.pixels == null) return;
        if (!p.fits(path)) { path.clear(); last = null; robot = null; }
        cells.removeIf(k -> !p.on((cx(k) + 0.5) * CELL, (cy(k) + 0.5) * CELL)); visits.keySet().retainAll(cells); save();
    }

    private void mark(double x, double y) {
        int x0 = (int) Math.floor(x / CELL), y0 = (int) Math.floor(y / CELL);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
            int k = key(x0 + dx, y0 + dy); cells.add(k);
            if (thisRun.add(k)) visits.merge(k, 1, Integer::sum);
        }
    }

    /** A new cleaning starts: keep the house, forget the old path. */
    public synchronized void newRun() { path.clear(); last = null; running = true; thisRun.clear(); }
    public int maxVisits() { int m = 0; for (int v : visits.values()) m = Math.max(m, v); return m; }
    public synchronized void clear() { cells.clear(); visits.clear(); thisRun.clear(); path.clear(); last = null; robot = null; save(); }

    public synchronized void save() {
        try {
            JSONArray c = new JSONArray(); for (int k : cells) c.put(k);
            JSONArray p = new JSONArray(); for (double[] q : path) p.put(Math.round(q[0] * 1000)).put(Math.round(q[1] * 1000));
            JSONObject v = new JSONObject(); for (java.util.Map.Entry<Integer, Integer> e : visits.entrySet()) v.put(String.valueOf(e.getKey()), e.getValue());
            Files.write(file.toPath(), new JSONObject().put("cells", c).put("path", p).put("visits", v).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void load() {
        try {
            if (!file.exists()) return;
            JSONObject o = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            JSONArray c = o.optJSONArray("cells"); for (int i = 0; c != null && i < c.length(); i++) cells.add(c.getInt(i));
            JSONObject v = o.optJSONObject("visits");
            if (v != null) for (java.util.Iterator<String> it = v.keys(); it.hasNext(); ) { String k = it.next(); visits.put(Integer.parseInt(k), v.getInt(k)); }
            JSONArray p = o.optJSONArray("path");
            for (int i = 0; p != null && i + 1 < p.length(); i += 2) path.add(new double[]{p.getLong(i) / 1000.0, p.getLong(i + 1) / 1000.0, 0});
        } catch (Exception ignored) { }
    }
}
