package com.lumacontrol.aspiradora;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Which of the robot's maps we are on. Started somewhere it doesn't recognise, the robot scans a new map with number 0,
 * with its own origin, and forgets it if it is never saved. So the drawing, zones, walls, furniture and rooms are kept per map.
 */
final class Maps {
    private Maps() { }
    static final long UNKNOWN = -1, NEW = 0;
    /** How the usual map is written in the history, whatever its number. */
    static final long HOME = 1;
    private static final String[] THINGS = {"zones", "walls", "furniture", "roomOpts", "roomNames", "stuck"};
    /** Grows every time there is another plan to show. */
    static volatile int version;

    static long now(Context c) { return Home.prefs(c).getLong("mapNow", UNKNOWN); }
    private static long home(Context c) { return Home.prefs(c).getLong("mapHome", UNKNOWN); }
    static boolean unsaved(Context c) { return now(c) == NEW; }
    static long tag(Context c) { return now(c) == UNKNOWN || now(c) == home(c) ? HOME : now(c); }

    static String key(long now, long home, String name) { return now == UNKNOWN || now == home ? name : name + "@" + now; }
    static String key(Context c, String name) { return key(now(c), home(c), name); }
    private static File drawing(Context c, long map) { return new File(c.getFilesDir(), map == UNKNOWN || map == home(c) ? "mapa.json" : "mapa-" + map + ".json"); }
    static File drawing(Context c) { return drawing(c, now(c)); }

    /** A plan has just come from the cloud. `old` is the saved one we had, `scan` the last new one; both may be null. */
    static synchronized void arrived(Context c, Plan p, Plan old, Plan scan) {
        SharedPreferences s = Home.prefs(c); Trail t = Trail.of(c); long was = now(c), id = p.id;
        if (home(c) == UNKNOWN && id != NEW) { s.edit().putLong("mapHome", id).putLong("mapNow", id).apply(); t.tidy(p); return; } // the first time: until now it all went to one drawing
        if (id == NEW && old != null && old.id == home(c) && p.same(old)) id = home(c); // the usual house, before the robot has recognised it
        if (id == was) return;
        if (id != NEW && id != home(c)) { // the same map with another number, or the new scan, now saved
            if (old != null && old.id == home(c) && p.same(old)) s.edit().putLong("mapHome", id).apply();
            else if (was == NEW && scan != null && p.same(scan)) carry(c, id, t);
        }
        boolean fresh = id == NEW && t.running();
        SharedPreferences.Editor e = s.edit().putLong("mapNow", id); if (fresh) for (String k : THINGS) e.remove(key(NEW, home(c), k)); e.apply();
        t.to(drawing(c), fresh); if (!t.running()) t.tidy(p);
    }
    private static void carry(Context c, long to, Trail t) {
        SharedPreferences s = Home.prefs(c); SharedPreferences.Editor e = s.edit();
        for (String k : THINGS) { String v = s.getString(k + "@" + NEW, null); if (v != null) e.putString(k + "@" + to, v).remove(k + "@" + NEW); }
        e.apply(); t.save();
        try { Files.copy(drawing(c, NEW).toPath(), drawing(c, to).toPath(), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
    }

    // ───────────── a finished cleaning on a map that may never be saved keeps its own plan ─────────────

    static File scan(Context c, long run) { return new File(c.getFilesDir(), "escaneo-" + run + ".zlib"); }
    static void keep(Context c, long run) {
        try {
            Files.copy(Plan.file(c, true).toPath(), scan(c, run).toPath(), StandardCopyOption.REPLACE_EXISTING);
            File[] all = c.getFilesDir().listFiles((d, n) -> n.startsWith("escaneo-")); if (all == null) return;
            java.util.Arrays.sort(all); for (int i = 0; i < all.length - 10; i++) all[i].delete();
        } catch (Exception ignored) { }
    }

    // ───────────── two rooms made one ─────────────

    /** The room that a and b have become, or -1 if they are still two. */
    static int joined(Plan was, Plan now, int a, int b) {
        int[] p = was.center(a), q = was.center(b); if (p == null || q == null) return -1;
        int x = now.roomAt(Plan.toM(p[0]), Plan.toM(p[1])), y = now.roomAt(Plan.toM(q[0]), Plan.toM(q[1])); return x == y ? x : -1;
    }
    /** What was meant for a room that is gone goes to the one it's now part of. */
    static String moved(String json, int from, int to) { return json.replace("\"room:" + from + "\"", "\"room:" + to + "\""); }
    /** Asks for it and waits to see it on the map. True if it's done. */
    static boolean join(Context c, Robot r, Plan was, int a, int b) throws Exception {
        Exception no = null; try { r.join(was.id, a, b); } catch (Exception e) { no = e; } // the answer may get lost: the map is what counts
        int to = -1;
        for (int i = 0; i < 6 && to < 0; i++) { Thread.sleep(3000); try { to = joined(was, Plan.download(c), a, b); } catch (Exception e) { if (no == null) no = e; } }
        android.util.Log.i("LumaPlan", "fusionar " + a + "+" + b + " = " + to + (no == null ? "" : " (" + no + ")"));
        if (to < 0) return false;
        SharedPreferences s = Home.prefs(c); SharedPreferences.Editor e = s.edit();
        for (String k : new String[]{"sched", "routines"}) { String v = s.getString(k, null); if (v != null) { for (int from : new int[]{a, b}) if (from != to) v = moved(v, from, to); e.putString(k, v); } }
        e.apply(); return true;
    }

    // ───────────── looking at the plan again by itself ─────────────

    private static int kind = -1, looks; private static long lookedAt; private static volatile boolean busy;
    /** How long until the next look, after `n` of them since the robot last changed what it's doing. */
    static long wait(int n, boolean run) { return n == 0 ? 8000 : n == 1 ? 45000 : run ? 60000 : n == 2 ? 3 * 60000 : 6 * 3600000L; }
    static void refresh(Context c, Robot.Status s) {
        boolean run = s.cleaning() || s.returning(); int k = run ? 1 : s.docked() ? 2 : 0; long t = System.currentTimeMillis();
        if (k != kind) { kind = k; looks = 0; lookedAt = t; }
        if (busy || t - lookedAt < wait(looks, run) || !Cloud.of(c).ready()) return;
        busy = true; looks++; lookedAt = t; Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                Plan p = Plan.download(app); JSONArray h = Home.history(app); JSONObject last = h.optJSONObject(h.length() - 1);
                if (!run && p.id == NEW && last != null && last.optLong("map", HOME) == NEW && System.currentTimeMillis() - last.optLong("t") < 10 * 60000) keep(app, last.optLong("t")); // its last look
            } catch (Exception e) { android.util.Log.w("LumaPlan", "solo: " + e.getMessage()); }
            busy = false;
        }).start();
    }
}
