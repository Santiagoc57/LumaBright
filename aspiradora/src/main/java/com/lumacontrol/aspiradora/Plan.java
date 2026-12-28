package com.lumacontrol.aspiradora;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.Inflater;

/**
 * The real floor plan the robot uploads to Xiaomi's cloud (walls, rooms with names, dock, robot).
 * Format as read by vacuum-map-parser-viomi: little-endian sections, each starting with the map id.
 * Map coordinates: pixel = metres × 20 + 400; row 0 of the image is the lowest y.
 */
public class Plan {
    public long id = Maps.HOME;      // the robot's number for this map; 0 while it isn't saved
    long tag = Maps.HOME;            // the same, as written in the history
    public int width, height;
    public byte[] pixels;            // width*height, row 0 = lowest y
    public double[] dock, robot;     // x, y (metres, map frame)
    public final Map<Integer, String> names = new LinkedHashMap<>();
    public final Map<Integer, int[]> boxes = new LinkedHashMap<>(); // room id → x0,y0,x1,y1 in pixels
    public final List<double[]> restricted = new ArrayList<>();

    static final int WALL = 0xff;
    static boolean room(int v) { return (v >= 10 && v <= 59) || (v >= 60 && v <= 109); }
    static int roomId(int v) { return v >= 60 ? v - 50 : v; }
    public static double toM(double px) { return (px - 400) / 20.0; }

    public static Plan parse(byte[] zipped) throws Exception {
        byte[] d = inflate(zipped);
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        int flags = b.getInt(0), mapId = b.getInt(4);
        b.position(4);
        Plan p = new Plan(); p.id = mapId & 0xffffffffL;
        if ((flags & 0x1) != 0) { magic(b, mapId); skip(b, 0x28); }
        if ((flags & 0x2) != 0) {
            magic(b, mapId); skip(b, 8);
            p.height = b.getInt(); p.width = b.getInt(); skip(b, 20);
            if ((long) p.width * p.height > 4_000_000 || p.width <= 0 || p.height <= 0) throw new Exception("Plano con tamaño raro");
            p.pixels = new byte[p.width * p.height]; b.get(p.pixels);
            for (int y = 0; y < p.height; y++) for (int x = 0; x < p.width; x++) {
                int v = p.pixels[y * p.width + x] & 0xff;
                if (!room(v)) continue;
                int id = roomId(v); int[] bx = p.boxes.get(id);
                if (bx == null) p.boxes.put(id, new int[]{x, y, x, y});
                else { bx[0] = Math.min(bx[0], x); bx[1] = Math.min(bx[1], y); bx[2] = Math.max(bx[2], x); bx[3] = Math.max(bx[3], y); }
            }
        }
        if ((flags & 0x4) != 0) { magic(b, mapId); skip(b, 4); int n = b.getInt(); skip(b, n * 9); }
        if ((flags & 0x8) != 0) { magic(b, mapId); p.dock = pos(b, true); }
        if ((flags & 0x10) != 0) {
            magic(b, mapId); skip(b, 4); int n = b.getInt();
            for (int i = 0; i < n; i++) { skip(b, 12); double[] a = pos(b, false), q = pos(b, false), c = pos(b, false), e = pos(b, false); skip(b, 48);
                if (a != null && c != null) p.restricted.add(new double[]{a[0], a[1], q[0], q[1], c[0], c[1], e[0], e[1]}); }
        }
        if ((flags & 0x20) != 0) { magic(b, mapId); skip(b, 4); int n = b.getInt(); skip(b, n * 92); }
        if ((flags & 0x40) != 0) { magic(b, mapId); skip(b, 4); skip(b, 12); }
        if ((flags & 0x80) != 0) { magic(b, mapId); skip(b, 5); p.robot = pos(b, true); }
        if ((flags & 0x800) != 0) { magic(b, mapId); resync(b, mapId); }
        if ((flags & 0x1000) != 0) {
            try {
                magic(b, mapId);
                str(b); long arg = b.getInt() & 0xffffffffL;
                while (arg > 1) { str(b); arg = b.getInt() & 0xffffffffL; }
                int count = b.getInt();
                for (int i = 0; i < count && i < 64; i++) { int id = b.get() & 0xff; String name = str(b); skip(b, 1); skip(b, 8); skip(b, 6); p.names.put(id, name); }
            } catch (Exception ignored) { } // names are a bonus
        }
        return p;
    }

    private static void magic(ByteBuffer b, int mapId) throws Exception { int m = b.getInt(); if (m != mapId) throw new Exception("Plano dañado"); }
    private static void skip(ByteBuffer b, int n) { b.position(b.position() + n); }
    private static double[] pos(ByteBuffer b, boolean angle) {
        float x = b.getFloat(), y = b.getFloat(); float a = angle ? b.getFloat() : 0;
        if (x == 1100 || y == 1100) return null;
        return new double[]{x, y, Math.toDegrees(a)};
    }
    private static String str(ByteBuffer b) { int n = b.get() & 0xff; byte[] s = new byte[n]; b.get(s); return new String(s, java.nio.charset.StandardCharsets.UTF_8); }
    private static void resync(ByteBuffer b, int mapId) {
        for (int i = b.position(); i + 4 <= b.limit(); i++) if (b.getInt(i) == mapId) { b.position(i); return; }
        b.position(b.limit());
    }
    static byte[] inflate(byte[] z) throws Exception {
        Inflater in = new Inflater(); in.setInput(z);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] k = new byte[65536];
        while (!in.finished()) { int n = in.inflate(k); if (n == 0 && (in.needsInput() || in.needsDictionary())) break; o.write(k, 0, n); if (o.size() > 20_000_000) throw new Exception("Plano demasiado grande"); }
        in.end(); return o.toByteArray();
    }

    /** True if there is house within 15 cm of that point. */
    boolean on(double x, double y) {
        int px = (int) Math.round(x * 20 + 400), py = (int) Math.round(y * 20 + 400);
        for (int b = Math.max(0, py - 3); b <= Math.min(height - 1, py + 3); b++) for (int a = Math.max(0, px - 3); a <= Math.min(width - 1, px + 3); a++) if (pixels[b * width + a] != 0) return true;
        return false;
    }
    /** Whether a path was made on this map: another one has its own origin, and most of it falls outside. */
    boolean fits(List<double[]> path) {
        if (pixels == null || path.isEmpty()) return true;
        int in = 0; for (double[] q : path) if (on(q[0], q[1])) in++;
        return in >= path.size() * 0.8;
    }
    /** Whether a past cleaning was on this map. The old ones don't say it: their path does. */
    boolean mine(org.json.JSONObject run) { return run.has("map") ? run.optLong("map") == tag : fits(Home.path(run)); }
    /** The same house, seen twice: they share most of the floor. */
    boolean same(Plan o) {
        if (pixels == null || o.pixels == null || pixels.length != o.pixels.length) return false;
        int both = 0, any = 0; for (int i = 0; i < pixels.length; i++) { boolean a = pixels[i] != 0, b = o.pixels[i] != 0; if (a && b) both++; if (a || b) any++; }
        return any > 0 && both >= any * 0.7;
    }

    /** Room id under a point in metres, or -1. */
    public int roomAt(double x, double y) {
        if (pixels == null) return -1;
        int px = (int) Math.round(x * 20 + 400), py = (int) Math.round(y * 20 + 400);
        if (px < 0 || py < 0 || px >= width || py >= height) return -1;
        int v = pixels[py * width + px] & 0xff; return room(v) ? roomId(v) : -1;
    }
    public String name(int id) {
        String n = names.get(id);
        if (n == null || n.isEmpty()) return "Cuarto " + (id - 9);
        if (n.matches("(?i)room\\s*0+")) return "Cuarto " + (id - 9); // after merging
        return n.matches("(?i)room\\s*\\d+") ? "Cuarto " + n.replaceAll("\\D", "") : n; // Xiaomi's own default names
    }
    /** The pixel of a room closest to its middle (the middle of an L is outside). Null if there's no such room. */
    int[] center(int id) {
        long sx = 0, sy = 0, n = 0;
        for (int i = 0; pixels != null && i < pixels.length; i++) { int v = pixels[i] & 0xff; if (room(v) && roomId(v) == id) { sx += i % width; sy += i / width; n++; } }
        if (n == 0) return null;
        double cx = sx / (double) n, cy = sy / (double) n, best = 1e18; int[] out = null;
        for (int i = 0; i < pixels.length; i++) {
            int v = pixels[i] & 0xff; if (!room(v) || roomId(v) != id) continue;
            double q = Math.pow(i % width - cx, 2) + Math.pow(i / width - cy, 2); if (q < best) { best = q; out = new int[]{i % width, i / width}; }
        }
        return out;
    }

    // ───────────── download & cache ─────────────

    /** The saved map and a scan that isn't saved yet go in different files: one never takes the place of the other. */
    static File file(Context c, boolean scan) { return new File(c.getFilesDir(), scan ? "plano-nuevo.zlib" : "plano.zlib"); }
    private static Plan read(File f) { try { return f.exists() ? parse(Files.readAllBytes(f.toPath())) : null; } catch (Exception e) { return null; } }
    static Plan cached(Context c) { Plan p = read(file(c, Maps.unsaved(c))); return p == null ? null : named(c, p); }
    /** The plan a past cleaning was made on; null if it's gone. */
    static Plan of(Context c, org.json.JSONObject run) {
        Plan p = read(Maps.scan(c, run.optLong("t"))); if (p != null) { p.tag = Maps.NEW; return p; }
        p = cached(c); return p != null && p.mine(run) ? p : null;
    }

    /** Downloads the current plan through the cloud and keeps a copy. */
    static Plan download(Context c) throws Exception {
        byte[] z = Cloud.of(c).mapFile();
        Plan p = parse(z);
        File f = file(c, p.id == Maps.NEW); boolean news = !f.exists() || !java.util.Arrays.equals(z, Files.readAllBytes(f.toPath())); long was = Maps.now(c);
        Plan old = read(file(c, false)), scan = read(file(c, true));
        Files.write(f.toPath(), z);
        Maps.arrived(c, p, old, scan);
        if (news || Maps.now(c) != was) Maps.version++;
        return named(c, p);
    }

    /** Room names given in this app win over Xiaomi's. */
    private static Plan named(Context c, Plan p) {
        p.tag = Maps.tag(c);
        try {
            org.json.JSONObject o = new org.json.JSONObject(Home.prefs(c).getString(Maps.key(c, "roomNames"), "{}"));
            for (java.util.Iterator<String> it = o.keys(); it.hasNext(); ) { String k = it.next(); p.names.put(Integer.parseInt(k), o.getString(k)); }
        } catch (Exception ignored) { }
        return p;
    }
    static void rename(Context c, Plan p, int id, String name) {
        try {
            org.json.JSONObject o = new org.json.JSONObject(Home.prefs(c).getString(Maps.key(c, "roomNames"), "{}")).put(String.valueOf(id), name);
            Home.prefs(c).edit().putString(Maps.key(c, "roomNames"), o.toString()).apply(); p.names.put(id, name);
        } catch (Exception ignored) { }
    }
}
