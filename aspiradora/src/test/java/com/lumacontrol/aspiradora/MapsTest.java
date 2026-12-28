package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The robot can be on the saved map or on a new scan: neither may be painted over the other. */
public class MapsTest {
    private static Plan floor(int x0, int y0, int x1, int y1) {
        Plan p = new Plan(); p.width = p.height = 800; p.pixels = new byte[640000];
        for (int y = y0; y < y1; y++) for (int x = x0; x < x1; x++) p.pixels[y * 800 + x] = 1;
        return p;
    }
    private static List<double[]> line(double x0, double x1, double y) { List<double[]> l = new ArrayList<>(); for (double x = x0; x0 < x1 ? x < x1 : x > x1; x += x0 < x1 ? 0.1 : -0.1) l.add(new double[]{x, y, 0}); return l; }
    private static File tmp(String n) throws Exception { File f = File.createTempFile(n, ".json"); assertTrue(f.delete()); f.deleteOnExit(); return f; }

    @Test public void aPathOfAnotherMapIsNoticed() {
        Plan room = floor(400, 400, 480, 480); // 4 × 4 m to the right of the dock
        assertTrue(room.fits(line(0.2, 3.8, 2))); assertFalse(room.fits(line(1, -7, 2)));
    }
    @Test public void theSameHouseWithAnotherNumber() {
        assertTrue(floor(400, 400, 480, 480).same(floor(400, 400, 484, 480)));
        assertFalse("a room inside a bigger scan is not the same map", floor(400, 400, 480, 480).same(floor(300, 380, 480, 560)));
    }
    @Test public void eachMapKeepsItsThings() {
        assertEquals("zones", Maps.key(-1, -1, "zones")); assertEquals("zones", Maps.key(17, 17, "zones"));
        assertEquals("zones@0", Maps.key(0, 17, "zones")); assertEquals("zones@23", Maps.key(23, 17, "zones"));
    }
    @Test public void aRunMovesToItsOwnMapAndLeavesTheOtherClean() throws Exception {
        File home = tmp("casa"), scan = tmp("nuevo"); Trail t = new Trail(home);
        t.newRun(); t.add(line(0, 2, 1)); t.endRun(); java.util.Map<Integer, Integer> before = new java.util.HashMap<>(t.visits);
        t.newRun(); t.add(line(0, -5, 1)); t.to(scan, true);
        assertEquals("the path goes along", 50, t.path.size(), 1); assertTrue(t.running());
        for (int k : t.cells) assertTrue(Trail.cx(k) * Trail.CELL < 0.4);
        t.add(line(-5, -6, 1)); t.endRun(); assertTrue(t.path.size() > 55);
        t.to(home, false); assertEquals("the saved map is as it was", before, t.visits); assertNull("where it was on the other map means nothing here", t.robot);
        assertTrue(new Trail(scan).path.size() > 55);
    }
    @Test public void tidyingTakesOutWhatIsNotOnTheMap() throws Exception {
        Trail t = new Trail(tmp("mezcla")); t.newRun(); t.add(line(0.3, 3.5, 2)); t.endRun(); int ok = t.cells.size();
        t.newRun(); t.add(line(0.3, -7, 2)); t.endRun(); t.tidy(floor(400, 400, 480, 480));
        assertTrue(t.path.isEmpty()); for (int k : t.cells) assertTrue(Trail.cx(k) * Trail.CELL > -0.35); assertTrue(t.cells.size() >= ok); assertEquals(t.cells, t.visits.keySet());
    }
    @Test public void runsOfAnotherMapSayNothingAboutTheseRooms() throws Exception {
        Plan p = floor(400, 400, 480, 480); p.boxes.put(10, new int[]{400, 400, 479, 479});
        JSONArray h = new JSONArray().put(new JSONObject().put("t", 5).put("map", 0).put("rooms", new JSONArray().put(10)));
        assertEquals(0, Rooms.cleanedAt(p, h, 10));
        h.put(new JSONObject().put("t", 7).put("map", Maps.HOME).put("rooms", new JSONArray().put(10))); assertEquals(7, Rooms.cleanedAt(p, h, 10));
    }
    @Test public void joiningTwoRooms() throws Exception {
        Object[] sent = new Object[2]; new Robot((m, p) -> { sent[0] = m; sent[1] = p; return new JSONArray().put("ok"); }).join(17, 10, 11);
        JSONObject o = (JSONObject) sent[1]; assertEquals("arrange_room", sent[0]); assertEquals(17, o.getLong("mapId")); assertEquals("[[10,11]]", o.get("roomArr").toString()); assertEquals(0, o.getInt("type"));
        Plan was = floor(400, 400, 480, 480), now = floor(400, 400, 480, 480);
        for (int i = 0; i < 640000; i++) if (was.pixels[i] != 0) { was.pixels[i] = (byte) (i % 800 < 440 ? 10 : 11); now.pixels[i] = 11; }
        was.boxes.put(10, null); was.boxes.put(11, null); assertEquals("nothing has changed yet", -1, Maps.joined(was, was, 10, 11));
        now.boxes.put(11, null); assertEquals(11, Maps.joined(was, now, 10, 11));
        assertEquals("[{\"what\":\"room:11\"},{\"what\":\"room:101\"}]", Maps.moved("[{\"what\":\"room:10\"},{\"what\":\"room:101\"}]", 10, 11));
    }
    @Test public void howOftenThePlanIsLookedAt() {
        assertEquals(8000, Maps.wait(0, true)); assertEquals(60000, Maps.wait(5, true));
        assertTrue(Maps.wait(1, false) < 60000); assertTrue(Maps.wait(5, false) > 3600000);
    }
}
