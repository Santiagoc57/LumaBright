package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;

public class ScanTest {
    private static final long MIN = 60000;
    private static Robot.Status s(int state) { Robot.Status s = new Robot.Status(); s.state = state; s.battery = 90; return s; }
    private static Plan plan(long id, int side) {
        Plan p = new Plan(); p.id = id; p.width = p.height = 800; p.pixels = new byte[640000];
        for (int y = 400; y < 400 + side; y++) for (int x = 400; x < 400 + side; x++) p.pixels[y * 800 + x] = 1; return p;
    }
    @Test public void quietAndOnlyAlongTheWalls() throws Exception {
        List<String> l = new ArrayList<>(); Scan.send(new Robot((m, p) -> { l.add(m + p); return null; }));
        assertEquals("[set_mop[0], set_suction[0], set_mode_withroom[2,1,0]]", l.toString());
    }
    @Test public void looksAtTheMapOnceItIsBack() throws Exception {
        JSONObject q = new JSONObject().put("t", 0);
        assertEquals("it takes a moment to leave", Scan.NOTHING, Scan.step(q, s(5), 20000));
        assertEquals(Scan.NOTHING, Scan.step(q, s(3), MIN)); assertEquals(Scan.NOTHING, Scan.step(q, s(4), 9 * MIN));
        assertEquals("the map takes a little to be saved", Scan.NOTHING, Scan.step(q, s(5), 10 * MIN));
        assertEquals(Scan.LOOK, Scan.step(q, s(5), 11 * MIN));
    }
    @Test public void neverLeftOrWasLeftHalfway() throws Exception {
        assertEquals(Scan.NEVER, Scan.step(new JSONObject().put("t", 0), s(5), 4 * MIN));
        JSONObject q = new JSONObject().put("t", 0); Scan.step(q, s(3), MIN);
        assertEquals("a pause is fine", Scan.NOTHING, Scan.step(q, s(2), 2 * MIN)); assertEquals(Scan.STOPPED, Scan.step(q, s(2), 13 * MIN));
    }
    @Test public void whatCameOut() {
        double was = Scan.floor(plan(17, 80)); assertEquals(16, was, 0.01);
        assertEquals(Scan.UNSAVED, Scan.verdict(17, was, plan(0, 160))); assertEquals(Scan.SAVED, Scan.verdict(17, was, plan(17, 160)));
        assertEquals(Scan.SAVED, Scan.verdict(-1, 0, plan(20, 80))); assertEquals(Scan.SAME, Scan.verdict(17, was, plan(17, 82)));
    }
}
