package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class TrackerTest {
    static final long M = 60000;

    @Test public void countsARunAndItsCharge() throws Exception {
        JSONObject s = null; long t = 0;
        s = Tracker.observe(s, t, 100, 5, 0, 0);
        s = Tracker.observe(s, t += M, 99, 3, 0, 0);     // starts cleaning
        s = Tracker.observe(s, t += 30 * M, 70, 3, 25, 30);
        s = Tracker.observe(s, t += 10 * M, 60, 3, 40, 40);
        s = Tracker.observe(s, t += 2 * M, 59, 4, 40, 40); // returning: run ends
        JSONArray runs = s.getJSONArray("runs");
        assertEquals(1, runs.length());
        assertEquals(40, runs.getJSONObject(0).getInt("area"));
        assertEquals(41, runs.getJSONObject(0).getInt("used")); // 100 before start → 59
        s = Tracker.observe(s, t += M, 59, 5, 40, 40);      // docked
        s = Tracker.observe(s, t += 60 * M, 90, 5, 40, 40);
        s = Tracker.observe(s, t += 20 * M, 100, 5, 40, 40);
        assertEquals(0.41, s.getDouble("cycles"), 1e-9);
        JSONArray ch = s.getJSONArray("charges");
        assertEquals(1, ch.length());
        assertEquals(80, ch.getJSONObject(0).getLong("min"));
        assertEquals(80.0 / 41, Tracker.minPerPct(ch, 0, 1), 1e-9);
        assertEquals(41.0 / 40, Tracker.perM2(runs, 0, 1), 1e-9);
    }

    @Test public void tinyRunsAreIgnored() throws Exception {
        JSONObject s = Tracker.observe(null, 0, 100, 5, 0, 0);
        s = Tracker.observe(s, M, 99, 3, 1, 1);
        s = Tracker.observe(s, 2 * M, 98, 2, 1, 1);
        assertFalse(s.has("runs"));
    }

    @Test public void healthComparesFirstAndLast() throws Exception {
        JSONArray runs = new JSONArray();
        for (int i = 0; i < 10; i++) runs.put(new JSONObject().put("area", 50).put("used", i < 5 ? 40 : 50));
        assertEquals(80, Tracker.health(runs));
        assertEquals(-1, Tracker.health(new JSONArray()));
    }
}
