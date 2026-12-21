package com.lumacontrol.via;

import static org.junit.Assert.*;
import org.junit.Test;

public class ApproachTest {
    interface Path { double[] at(double s); } // metres east, north after s metres

    /** Drives the path towards a camera at (0,0) with a fix per second; returns the distance spoken first, or -1. */
    static float firstAlert(Path p, double len, double ms, boolean road, float watches) {
        Approach a = new Approach(); double[] o = null; int city = 300;
        for (double s = 0; s < len; s += ms) {
            double[] q = p.at(s); float d = (float) Math.hypot(q[0], q[1]);
            if (o != null) {
                float step = (float) Math.hypot(q[0] - o[0], q[1] - o[1]), hd = deg(q[0] - o[0], q[1] - o[1]), to = deg(-q[0], -q[1]);
                a.fix(d, step, road); float soon = Approach.soon(d, (float) ms);
                if (Approach.ahead(d, Approach.angle(hd, to), watches < 0 ? -1 : Approach.angle(hd, watches), road, false)
                    && (soon <= (road ? 500 : city) && a.closing >= 2 || road && soon <= 2000 && a.closing >= 5)) return soon;
            }
            o = q;
        }
        return -1;
    }
    static float deg(double x, double y) { return (float) ((Math.toDegrees(Math.atan2(x, y)) + 360) % 360); }

    @Test public void cityAt300() {
        float d = firstAlert(s -> new double[]{10, s - 1500}, 1600, 14, false, 0);
        assertTrue("" + d, d > 280 && d <= 300); assertEquals("300 metros", Approach.distText(d));
    }
    @Test public void highwayAt2km() {
        float d = firstAlert(s -> new double[]{10, s - 4000}, 4100, 22, true, -1);
        assertTrue("" + d, d > 1950 && d <= 2000); assertEquals("2 kilómetros", Approach.distText(d));
    }
    @Test public void mountainRoadWithBends() {
        float d = firstAlert(s -> new double[]{180 * Math.sin((4000 - s) / 250), s - 4000}, 4000, 16, true, 0);
        assertTrue("" + d, d > 1500);
    }
    @Test public void curvedAvenue() { // 900 m radius, like the river avenues
        float d = firstAlert(s -> { double g = (1500 - s) / 900; return new double[]{900 * (1 - Math.cos(g)), -900 * Math.sin(g)}; }, 1500, 17, false, -1);
        assertTrue("" + d, d > 230);
    }
    @Test public void parallelStreetStaysQuiet() { assertEquals(-1, firstAlert(s -> new double[]{120, s - 1500}, 3000, 14, false, -1), 0); }
    @Test public void otherDirectionStaysQuiet() { assertEquals(-1, firstAlert(s -> new double[]{12, s - 1500}, 3000, 14, false, 180), 0); }

    static Cams.Cam cam(double la, double lo, int lim, String name) { Cams.Cam k = new Cams.Cam(); k.lat = la; k.lon = lo; k.limit = lim; k.name = name; return k; }
    @Test public void cityOrRoad() {
        assertFalse(Roads.isRoad(cam(6.1833, -75.5895, 80, "Carrera 42 Calle 77C / RUTA 2509 PR 70+427 · Itagüí")));
        assertFalse(Roads.isRoad(cam(6.1755, -75.5948, 50, "Avenida Regional por Calle 37 Sur (tramo de vía)")));
        assertFalse(Roads.isRoad(cam(10.99, -74.80, 0, "CALLE 72 CON CARRERA 44")));
        assertTrue(Roads.isRoad(cam(6.0595, -75.6398, 80, "Ruta 6003 PR 93+484")));
        assertTrue(Roads.isRoad(cam(6.163167, -75.545675, 60, "Ruta 5601, Avenida Las Palmas en el PR 13+380")));
        assertTrue(Roads.isRoad(cam(6.30, -75.65, 0, "CFD Vía Tunel de Occidente Km 4,1")));
        assertTrue(Roads.isRoad(cam(6.1088, -75.4560, 60, "vía Rionegro - Don Diego KM 03+670")));
    }
}
