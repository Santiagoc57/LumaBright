package com.lumacontrol.aspiradora;

import static org.junit.Assert.*;
import org.junit.Test;

/** Moving and stretching walls and zones on the map. */
public class BoxTest {
    private static final double[] R = {0, 0, 2, 1};

    @Test public void movingKeepsTheSize() {
        assertArrayEquals(new double[]{1, -1, 3, 0}, MapView.dragged(R, MapView.NOGO, 4, 1, -1), 1e-9);
    }
    @Test public void aCornerMovesOnlyItsSides() {
        assertArrayEquals(new double[]{0, 0, 3, 2}, MapView.dragged(R, MapView.NAMED, 2, 1, 1), 1e-9);
        assertArrayEquals(new double[]{-1, 0, 2, 2}, MapView.dragged(R, MapView.NAMED, 3, -1, 1), 1e-9);
    }
    @Test public void aRectangleNeverTurnsInsideOut() {
        double[] b = MapView.dragged(R, MapView.CLEAN, 0, 9, 9);
        assertArrayEquals(new double[]{1.5, 0.5, 2, 1}, b, 1e-9);
    }
    @Test public void aWallKeepsAUsefulLength() {
        double[] w = {0, 0, 1, 0};
        assertArrayEquals(new double[]{0, 0, 1, 2}, MapView.dragged(w, MapView.WALL, 1, 0, 2), 1e-9);
        assertNull(MapView.dragged(w, MapView.WALL, 1, -0.9, 0));
        assertArrayEquals(new double[]{0, 0, 2, 1}, R, 0); // the original isn't touched
    }
}
