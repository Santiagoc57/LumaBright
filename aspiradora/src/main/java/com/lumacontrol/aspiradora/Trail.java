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
    public final Set<Integer> cells = new HashSet<>();
    public final List<double[]> path = new ArrayList<>();
    public double[] robot; // last x, y, heading
    private double[] last;
    private final File file;

    public Trail(File file) { this.file = file; load(); }
    public static Trail of(Context c) { return new Trail(new File(c.getFilesDir(), "mapa.json")); }

    static int key(int cx, int cy) { return ((cx + 32768) << 16) | ((cy + 32768) & 0xffff); }
    static int cx(int k) { return (k >>> 16) - 32768; }
    static int cy(int k) { return (k & 0xffff) - 32768; }

    /** Adds new positions; marks a robot-wide band (about 45 cm) along the way. Returns true if anything changed. */
    public boolean add(List<double[]> pts) {
        boolean changed = false;
        for (double[] p : pts) {
            if (last != null && Math.hypot(p[0] - last[0], p[1] - last[1]) < 0.02) { robot = p; continue; }
            if (last != null) {
                double d = Math.hypot(p[0] - last[0], p[1] - last[1]);
                if (d < 1.0) for (double t = CELL / 2; t < d; t += CELL / 2) mark(last[0] + (p[0] - last[0]) * t / d, last[1] + (p[1] - last[1]) * t / d);
            }
            mark(p[0], p[1]); path.add(p); last = p; robot = p; changed = true;
        }
        return changed;
    }

    private void mark(double x, double y) {
        int x0 = (int) Math.floor(x / CELL), y0 = (int) Math.floor(y / CELL);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) cells.add(key(x0 + dx, y0 + dy));
    }

    /** A new cleaning starts: keep the house, forget the old path. */
    public void newRun() { path.clear(); last = null; }
    public void clear() { cells.clear(); path.clear(); last = null; robot = null; save(); }

    public void save() {
        try {
            JSONArray c = new JSONArray(); for (int k : cells) c.put(k);
            JSONArray p = new JSONArray(); for (double[] q : path) p.put(Math.round(q[0] * 1000)).put(Math.round(q[1] * 1000));
            Files.write(file.toPath(), new JSONObject().put("cells", c).put("path", p).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private void load() {
        try {
            if (!file.exists()) return;
            JSONObject o = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            JSONArray c = o.optJSONArray("cells"); for (int i = 0; c != null && i < c.length(); i++) cells.add(c.getInt(i));
            JSONArray p = o.optJSONArray("path");
            for (int i = 0; p != null && i + 1 < p.length(); i += 2) path.add(new double[]{p.getLong(i) / 1000.0, p.getLong(i + 1) / 1000.0, 0});
        } catch (Exception ignored) { }
    }
}
