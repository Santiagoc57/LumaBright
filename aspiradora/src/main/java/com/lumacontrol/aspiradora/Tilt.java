package com.lumacontrol.aspiradora;

/**
 * How the map lies on the screen: flat (f = 0) or as a house seen from above at an angle (f = 1), turned `ang` degrees
 * around hx,hy. Everything is laid out flat first; this only moves it.
 */
final class Tilt {
    static final double SQUASH = 0.58;
    double f, ang = -32, hx, hy;

    double ty() { return 1 - (1 - SQUASH) * f; }
    /** Where a flat point ends up, z px above the floor. */
    float[] to(double x, double y, double z) {
        double a = Math.toRadians(ang * f), c = Math.cos(a), s = Math.sin(a), X = x - hx, Y = y - hy;
        return new float[]{(float) (hx + X * c - Y * s), (float) (hy + (X * s + Y * c) * ty() - z * f)};
    }
    /** The flat point of the floor under a point of the screen. */
    float[] back(double x, double y) {
        double a = Math.toRadians(ang * f), c = Math.cos(a), s = Math.sin(a), X = x - hx, Y = (y - hy) / ty();
        return new float[]{(float) (hx + X * c + Y * s), (float) (hy - X * s + Y * c)};
    }
    /** The same as `to` for the floor, as the nine values of an android Matrix. */
    float[] matrix() {
        double a = Math.toRadians(ang * f), c = Math.cos(a), s = Math.sin(a), k = ty();
        return new float[]{(float) c, (float) -s, (float) (hx - hx * c + hy * s), (float) (s * k), (float) (c * k), (float) (hy - (hx * s + hy * c) * k), 0, 0, 1};
    }
    /** Forget whole turns, so it lies down by the short way. */
    void unwind() { ang = ang % 360; if (ang > 180) ang -= 360; if (ang < -180) ang += 360; }
}
