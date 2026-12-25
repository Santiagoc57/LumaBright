package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class RoomsTest {
    /** Two rooms of 4 × 4 m side by side: 10 from x = 0 to 4, 11 from 4 to 8. */
    private static Plan house() {
        Plan p = new Plan(); p.width = p.height = 800; p.pixels = new byte[640000];
        for (int y = 400; y < 480; y++) for (int x = 400; x < 560; x++) p.pixels[y * 800 + x] = (byte) (x < 480 ? 10 : 11);
        p.boxes.put(10, new int[]{400, 400, 479, 479}); p.boxes.put(11, new int[]{480, 400, 559, 479}); return p;
    }
    /** Lanes every 30 cm over a rectangle. */
    private static List<double[]> lanes(double a, double b, double c, double d) {
        List<double[]> l = new ArrayList<>(); boolean up = true;
        for (double y = b + 0.2; y < d; y += 0.3, up = !up) for (double k = 0.2; k <= c - a - 0.2; k += 0.2) l.add(new double[]{up ? a + k : c - k, y, 0});
        return l;
    }
    private static JSONObject run(long t, List<double[]> path) throws Exception {
        JSONArray p = new JSONArray(); for (double[] q : path) p.put((int) (q[0] * 100)).put((int) (q[1] * 100)); return new JSONObject().put("t", t).put("path", p);
    }
    private static final JSONArray NO = new JSONArray();

    @Test public void sizeOfARoom() { assertEquals(16, Rooms.area(house(), 10), 0.01); }
    @Test public void theRoomThatHasWaitedLongest() throws Exception {
        Plan p = house(); JSONArray h = new JSONArray();
        assertEquals("nothing known yet: the first", 10, Rooms.due(p, h));
        h.put(run(1000, lanes(0, 0, 4, 4))); assertEquals("never cleaned goes first", 11, Rooms.due(p, h));
        h.put(run(2000, lanes(4, 0, 8, 4))); assertEquals(10, Rooms.due(p, h)); assertEquals(1000, Rooms.cleanedAt(p, h, 10));
        h.put(new JSONObject().put("t", 3000).put("rooms", new JSONArray().put(10))); assertEquals("old ones keep only the names", 11, Rooms.due(p, h));
        assertEquals(-1, Rooms.due(null, h));
    }
    @Test public void aFullPassLeavesNoGaps() { assertEquals(0, Rooms.gaps(house(), lanes(0, 0, 4, 4), Arrays.asList(10), NO, NO, null).size()); }
    @Test public void aMissedCornerIsFound() throws Exception {
        List<double[]> path = lanes(0, 0, 4, 2.6); path.addAll(lanes(0, 2.5, 2.4, 4));
        List<double[]> g = Rooms.gaps(house(), path, Arrays.asList(10), NO, NO, null);
        assertEquals(1, g.size()); double[] r = g.get(0);
        assertTrue(r[0] > 2 && r[0] < 3 && r[1] > 2.3 && r[1] < 3.1); assertEquals(4, r[2], 0.2); assertEquals(4, r[3], 0.2);
        assertEquals("a wardrobe there is not a gap", 0, Rooms.gaps(house(), path, Arrays.asList(10), NO, new JSONArray().put(new JSONObject().put("a", 2.3).put("b", 2.4).put("c", 4).put("d", 4)), null).size());
    }
    @Test public void aCleaningCutShortIsNotFullOfGaps() { assertEquals(0, Rooms.gaps(house(), lanes(0, 0, 4, 1), Arrays.asList(10), NO, NO, null).size()); }

    @Test public void theMonth() throws Exception {
        java.util.TimeZone was = java.util.TimeZone.getDefault(); java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
        try {
            long d5 = 1796428800000L; // 5 December 2026
            JSONArray h = new JSONArray().put(run(d5, lanes(0, 0, 4, 4)).put("area", 10).put("min", 12)).put(run(d5 + 3600000, lanes(4, 0, 8, 4)).put("area", 8).put("min", 9))
                .put(run(d5 + 86400000, lanes(4, 0, 8, 4)).put("area", 8).put("min", 9)).put(run(d5 + 40 * 86400000L, lanes(0, 0, 4, 4)).put("area", 99));
            Rooms.Month m = Rooms.month(house(), h, 2026, 11);
            assertEquals(3, m.n); assertEquals(26, m.area); assertEquals(30, m.min); assertEquals(18, m.day[5]); assertEquals(8, m.day[6]); assertEquals(11, m.room);
        } finally { java.util.TimeZone.setDefault(was); }
    }
}
