package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The house in 3D, and the short sentences on the main screen. */
public class HouseTest {
    private static Tilt tilt(double f, double ang) { Tilt t = new Tilt(); t.f = f; t.ang = ang; t.hx = 500; t.hy = 800; return t; }

    @Test public void lyingFlatItIsTheNormalMap() {
        assertArrayEquals(new float[]{123, 456}, tilt(0, 35).to(123, 456, 90), 1e-3f);
    }
    @Test public void aTapFindsTheSamePlaceItWasDrawnAt() {
        for (double ang : new double[]{-150, -35, 0, 80}) {
            Tilt t = tilt(1, ang); float[] s = t.to(321, 987, 0);
            assertArrayEquals(new float[]{321, 987}, t.back(s[0], s[1]), 1e-2f);
        }
    }
    @Test public void theMatrixDrawsWhereToSays() {
        Tilt t = tilt(0.6, -35); float[] m = t.matrix(), s = t.to(200, 300, 0);
        assertEquals(s[0], m[0] * 200 + m[1] * 300 + m[2], 1e-2f); assertEquals(s[1], m[3] * 200 + m[4] * 300 + m[5], 1e-2f);
    }
    @Test public void wallsRiseUpTheScreen() { assertEquals(tilt(1, 20).to(10, 10, 0)[1] - 50, tilt(1, 20).to(10, 10, 50)[1], 1e-3f); }
    @Test public void turningTheLongWayComesBackTheShortWay() { Tilt t = tilt(1, 725); t.unwind(); assertEquals(5, t.ang, 1e-9); }

    @Test public void theBoxHoldsEveryCorner() {
        double[] xy = {-3, -2, 3, -2, 3, 2, -3, 2};
        assertArrayEquals(new double[]{-3, -2, 3, 2}, tilt(0, 40).span(xy), 1e-9);
        assertArrayEquals(new double[]{-2, -3 * Tilt.SQUASH, 2, 3 * Tilt.SQUASH}, tilt(1, 90).span(xy), 1e-9);
    }
    @Test public void aLongHouseIsStoodUpOnATallScreen() {
        double[] xy = {-4, -1.5, 4, -1.5, 4, 1.5, -4, 1.5};
        assertEquals(65, Math.abs(Tilt.best(xy, 400, 700, 0.4)), 0); assertEquals(25, Math.abs(Tilt.best(xy, 700, 200, 0.4)), 0);
    }
    @Test public void saysWhyTheCloudCouldNotReachIt() {
        assertEquals("Tu sesión de Xiaomi caducó", Say.why(new Exception("Tu sesión de Xiaomi caducó: vuelve a iniciarla")));
        assertEquals("Apagada o sin Wi-Fi", Say.why(new Miio.DeviceError("device offline"))); assertEquals("Sin respuesta de Xiaomi", Say.why(new java.net.SocketTimeoutException()));
    }

    @Test public void namesThatCollideMoveApart() {
        List<float[]> taken = new ArrayList<>(); taken.add(new float[]{0, 0, 100, 20});
        assertArrayEquals(new float[]{50, 24, 150, 44}, MapView.place(taken, new float[]{50, 4, 150, 24}, 20), 1e-3f);
        assertArrayEquals(new float[]{200, 4, 300, 24}, MapView.place(taken, new float[]{200, 4, 300, 24}, 20), 1e-3f);
    }
    @Test public void aZoneOverTheWholeHouseLeavesTheRoomsWithinReach() {
        int[] room = {400, 400, 439, 459}; // 2 × 3 m
        assertTrue(MapView.covers(new double[]{-1, -1, 3, 2.6}, room)); assertFalse(MapView.covers(new double[]{0, 0, 1, 1}, room));
    }
    @Test public void xiaomiRoomNamesInSpanish() {
        Plan p = new Plan(); p.names.put(10, "room1"); p.names.put(12, "Cocina");
        assertEquals("Cuarto 1", p.name(10)); assertEquals("Cuarto 2", p.name(11)); assertEquals("Cocina", p.name(12));
    }
    @Test public void theNameGoesInsideAnLShapedRoom() {
        Plan p = new Plan(); p.width = 5; p.height = 5; p.pixels = new byte[25];
        for (int i = 0; i < 5; i++) { p.pixels[i] = 10; p.pixels[i * 5] = 10; }
        int[] c = p.center(10); assertEquals(10, p.pixels[c[1] * 5 + c[0]]);
        assertNull(p.center(11));
    }

    private static JSONArray runs(int... areaMin) throws Exception {
        JSONArray a = new JSONArray(); for (int i = 0; i < areaMin.length; i += 2) a.put(new JSONObject().put("area", areaMin[i]).put("min", areaMin[i + 1])); return a;
    }
    @Test public void aWholeCleaningTakesTheUsualTime() throws Exception { assertEquals(30, Say.usual(runs(22, 28, 3, 4, 21, 30, 22, 60))); }
    @Test public void aRoomSaysNothingAboutTheWholeHouse() throws Exception {
        JSONArray a = runs(22, 28); a.put(new JSONObject().put("area", 20).put("min", 90).put("part", true));
        assertEquals(28, Say.usual(a));
    }
    @Test public void whatIsLeftFollowsTodaysPace() throws Exception {
        JSONArray a = runs(20, 20, 20, 20);
        assertEquals(20, Say.left(a, 0, 0)); assertEquals(10, Say.left(a, 10, 10));
        assertEquals(15, Say.left(a, 10, 20)); // half way at half the pace: between the usual 10 and today's 20
        assertEquals(0, Say.left(a, 21, 22)); assertEquals(0, Say.left(runs(), 5, 5));
    }
    @Test public void inEnglish() {
        L.en = true;
        try {
            assertEquals("3 days ago", Say.ago(3 * 86400000L)); assertEquals("just now", Say.ago(1000));
            assertEquals("Your Xiaomi session expired", Say.why(new Exception("Your Xiaomi session expired: sign in again")));
            assertEquals("1.5", Say.num(1.5));
        } finally { L.en = false; }
        assertEquals("hace 3 días", Say.ago(3 * 86400000L)); assertEquals("1,5", Say.num(1.5));
    }
    @Test public void theFloorFadesWithTheDays() {
        assertEquals(1, Say.fresh(0), 0.01); assertTrue(Say.fresh(2) < Say.fresh(1)); assertEquals(0, Say.fresh(8), 0.001);
    }
    @Test public void theReplayWalksThePath() {
        List<double[]> p = List.of(new double[]{0, 0}, new double[]{2, 0}, new double[]{2, 2});
        assertArrayEquals(new double[]{1, 0, 0, 0}, MapView.along(p, 0.25), 1e-9);
        assertArrayEquals(new double[]{2, 1, 90, 1}, MapView.along(p, 0.75), 1e-9);
        assertArrayEquals(new double[]{2, 2, 90, 1}, MapView.along(p, 1), 1e-9);
    }
    @Test public void withoutCleaningsThereIsNoGuess() throws Exception { assertEquals(-1, Say.usual(runs())); assertEquals(-1, Say.usual(runs(1, 1))); }
    @Test public void careOnlyAsksForWhatIsNeeded() {
        assertTrue(Say.needs(12, 0, new int[]{10, 10, 10, 10}).isEmpty()); assertTrue(Say.needs(12, 0, null).isEmpty());
        assertEquals(java.util.List.of("Vacía el depósito", "Cambia: filtro"), Say.needs(95, 0, new int[]{10, 10, 175, 10}));
        assertEquals(2, Say.worn(new int[]{10, 10, 175, 10})); assertEquals(-1, Say.worn(new int[]{10, 10, 10, 10}));
    }
    @Test public void timeAgo() {
        long m = 60000;
        assertEquals("ahora mismo", Say.ago(20000)); assertEquals("hace 5 min", Say.ago(5 * m)); assertEquals("hace 3 h", Say.ago(200 * m));
        assertEquals("hace 1 día", Say.ago(25 * 60 * m)); assertEquals("hace 3 días", Say.ago(75 * 60 * m));
    }
    @Test public void theLastStateIsRemembered() {
        Robot.Status s = new Robot.Status(); s.state = 5; s.battery = 97; s.suction = 3; s.volume = 7; s.charge = 1;
        Robot.Status r = Robot.Status.read(s.save());
        assertEquals(5, r.state); assertEquals(97, r.battery); assertEquals(3, r.suction); assertEquals(7, r.volume); assertEquals(11, r.water); assertEquals(1, r.charge);
        assertNull(Robot.Status.read("")); assertNull(Robot.Status.read("[1,2]"));
    }
}
