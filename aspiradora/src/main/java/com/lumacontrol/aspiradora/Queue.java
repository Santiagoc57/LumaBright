package com.lumacontrol.aspiradora;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Places to clean one after another. The robot only knows one job at a time: when it starts going home after one, it's
 * time to send the next. Each step: {what, m2 (size of the room, to tell a finished one from one cut short), rect, mop, suction, times}.
 */
final class Queue {
    static final int NOTHING = 0, NEXT = 1, DONE = 2, CUT = 3, DEAD = 4;
    /** Without setting off for this long, it isn't going to; without anyone looking for this long, nobody expects it any more. */
    private static final long LATE = 90000, RETRY = 5 * 60000, GAP = 20 * 60000, WAIT = 30 * 60000;

    JSONArray steps = new JSONArray(); int at, sumArea, sumMin;
    /** Mode, power, water and double pass it had before, to leave it as it was. */
    int[] base = {0, 1, 11, 0};
    boolean hold; // charging halfway
    private boolean seen, pending; private long sent, looked, worked; private int area, min;

    static Queue make(JSONArray steps, long now) { Queue q = new Queue(); q.steps = steps; q.sent(now); return q; }
    JSONObject now() { return steps.optJSONObject(Math.min(at, steps.length() - 1)); }
    JSONObject after() { return steps.optJSONObject(at + 1); }
    boolean active() { return !hold; }
    /** The order of the current step got through. */
    void sent(long now) { sent = looked = now; pending = seen = hold = false; area = min = 0; }

    int step(Robot.Status s, long now) {
        if (hold) return NOTHING;
        long gap = now - looked; looked = now;
        if (gap > GAP) return DEAD;
        if (pending) return now - sent > RETRY ? DEAD : NEXT;
        if (s.cleaning()) { seen = true; worked = now; area = s.area; min = s.minutes; return NOTHING; }
        if (s.paused()) return NOTHING;
        if (!seen) return now - sent > LATE ? DEAD : NOTHING;
        if (s.error > 0 && s.error < 2000 && s.error != 502) return now - worked > WAIT ? CUT : NOTHING; // stuck: it needs hands first
        if (area < (int) (now().optDouble("m2", 0) * 0.3)) return CUT; // someone sent it home
        if (at + 1 >= steps.length()) return DONE;
        at++; sumArea += area; sumMin += min; pending = true; seen = false; sent = now;
        return NEXT;
    }

    /** Mode, power, water and double pass (0/1) for a step: its own, or the room's, or what the robot had. */
    static int[] how(JSONObject step, JSONObject room, int[] base, boolean night) {
        int[] h = base.clone(); String[] k = {"mop", "suction", "water"};
        for (int i = 0; i < 3; i++) for (JSONObject o : new JSONObject[]{room, step}) if (o.optInt(k[i], -1) >= 0) h[i] = o.optInt(k[i]);
        for (JSONObject o : new JSONObject[]{room, step}) if (o.optInt("times", 0) > 0) h[3] = o.optInt("times") > 1 ? 1 : 0;
        if ("wood".equals(room.optString("floor"))) h[2] = 11;
        if (night) h[1] = 0;
        return h;
    }

    String save() {
        try {
            return new JSONObject().put("steps", steps).put("n", new JSONArray(java.util.Arrays.asList(at, sumArea, sumMin, area, min, hold ? 1 : 0, seen ? 1 : 0, pending ? 1 : 0)))
                .put("t", new JSONArray(java.util.Arrays.asList(sent, looked, worked))).put("base", new JSONArray(java.util.Arrays.asList(base[0], base[1], base[2], base[3]))).toString();
        } catch (Exception e) { return ""; }
    }
    static Queue read(String t) {
        try {
            JSONObject o = new JSONObject(t); JSONArray n = o.getJSONArray("n"), w = o.getJSONArray("t"), b = o.getJSONArray("base"); Queue q = new Queue();
            q.steps = o.getJSONArray("steps"); if (q.steps.length() == 0) return null;
            q.at = n.getInt(0); q.sumArea = n.getInt(1); q.sumMin = n.getInt(2); q.area = n.getInt(3); q.min = n.getInt(4); q.hold = n.getInt(5) == 1; q.seen = n.getInt(6) == 1; q.pending = n.getInt(7) == 1;
            q.sent = w.getLong(0); q.looked = w.getLong(1); q.worked = w.getLong(2); for (int i = 0; i < 4; i++) q.base[i] = b.getInt(i);
            return q;
        } catch (Exception e) { return null; }
    }
}
