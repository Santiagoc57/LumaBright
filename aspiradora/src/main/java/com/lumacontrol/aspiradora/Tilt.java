package com.lumacontrol.aspiradora;

/**
 * How the map lies on the screen: flat (f = 0) or as a house seen from above at an angle (f = 1), turned `ang` degrees
 * around hx,hy. Everything is laid out flat first; this only moves it.
 */
final class Tilt {
    static final double SQUASH = 0.66;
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
    /** Box on the screen of some floor points {x, y, x, y…} given around the pivot: left, top, right, bottom. */
    double[] span(double[] xy) {
        double a = Math.toRadians(ang * f), c = Math.cos(a), s = Math.sin(a), k = ty();
        double[] b = {1e9, 1e9, -1e9, -1e9};
        for (int i = 0; i + 1 < xy.length; i += 2) {
            double x = xy[i] * c - xy[i + 1] * s, y = (xy[i] * s + xy[i + 1] * c) * k;
            b[0] = Math.min(b[0], x); b[1] = Math.min(b[1], y); b[2] = Math.max(b[2], x); b[3] = Math.max(b[3], y);
        }
        return b;
    }
    /** The slanted turn that makes the house biggest in w × h. */
    static double best(double[] xy, double w, double h, double wall) {
        Tilt t = new Tilt(); t.f = 1; double top = -1, out = -32;
        for (int a = 25; a <= 65; a += 5) for (int side = -1; side <= 1; side += 2) {
            t.ang = a * side; double[] b = t.span(xy); double k = Math.min(w / (b[2] - b[0]), h / (b[3] - b[1] + wall));
            if (k > top * 1.01) { top = k; out = t.ang; }
        }
        return out;
    }
    /** Forget whole turns, so it lies down by the short way. */
    void unwind() { ang = ang % 360; if (ang > 180) ang -= 360; if (ang < -180) ang += 360; }
}
