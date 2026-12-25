package com.lumacontrol.aspiradora;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import org.json.JSONObject;

/** Furniture drawn on the map: {furn: kind, dir: side of its head or back (0 up, 1 right, 2 down, 3 left), a, b, c, d}. The robot knows nothing about it. */
final class Furniture {
    static final String[] KINDS = {"bed", "sofa", "table", "closet", "other"};
    static final double[][] SIZE = {{1.5, 2}, {2, 0.9}, {1.4, 0.9}, {1.6, 0.6}, {0.8, 0.8}};
    static String name(String kind) {
        String[] n = {"Cama", "Sofá", "Mesa", "Armario", "Mueble"};
        for (int i = 0; i < 4; i++) if (KINDS[i].equals(kind)) return n[i]; return n[4];
    }
    /** A quarter turn on the spot. */
    static void turn(JSONObject o) {
        try {
            double x = (o.getDouble("a") + o.getDouble("c")) / 2, y = (o.getDouble("b") + o.getDouble("d")) / 2, w = (o.getDouble("c") - o.getDouble("a")) / 2, h = (o.getDouble("d") - o.getDouble("b")) / 2;
            o.put("a", x - h).put("c", x + h).put("b", y - w).put("d", y + w).put("dir", (o.optInt("dir") + 1) % 4);
        } catch (Exception ignored) { }
    }
    static double[] around(double[] b) { double m = 0.6; return new double[]{b[0] - m, b[1] - m, b[2] + m, b[3] + m}; }

    private static final int LOW = 0xff2b3c46, MID = 0xff4a606c, HIGH = 0xff74898f, SOFT = 0xffc3d2d2;
    /** x1,y1 (top left) to x2,y2 on the flat map, in pixels; m = pixels per metre. */
    static void draw(Canvas c, Paint p, Tilt t, String kind, int dir, float x1, float y1, float x2, float y2, float m) {
        float w = x2 - x1, h = y2 - y1;
        switch (kind) {
            case "bed": {
                prism(c, p, t, x1, y1, x2, y2, 0, 0.2f * m, LOW, MID); prism(c, p, t, x1 + w * .03f, y1 + h * .03f, x2 - w * .03f, y2 - h * .03f, 0.2f * m, 0.28f * m, MID, HIGH);
                for (int i = 0; i < 2; i++) { float[] r = side(dir, x1, y1, x2, y2, 0.06f, 0.24f, 0.1f + 0.43f * i, 0.47f + 0.43f * i); prism(c, p, t, r[0], r[1], r[2], r[3], 0.28f * m, 0.33f * m, HIGH, SOFT); }
                break;
            }
            case "sofa": {
                float[] back = side(dir, x1, y1, x2, y2, 0, 0.3f, 0, 1); boolean first = t.to((back[0] + back[2]) / 2, (back[1] + back[3]) / 2, 0)[1] < t.to((x1 + x2) / 2, (y1 + y2) / 2, 0)[1];
                if (first) prism(c, p, t, back[0], back[1], back[2], back[3], 0, 0.36f * m, LOW, HIGH);
                float[] seat = side(dir, x1, y1, x2, y2, 0.3f, 1, 0, 1); prism(c, p, t, seat[0], seat[1], seat[2], seat[3], 0, 0.2f * m, LOW, MID);
                if (!first) prism(c, p, t, back[0], back[1], back[2], back[3], 0, 0.36f * m, LOW, HIGH);
                break;
            }
            case "table": {
                float l = 0.07f * m;
                for (float[] q : new float[][]{{x1, y1}, {x2 - l, y1}, {x1, y2 - l}, {x2 - l, y2 - l}}) prism(c, p, t, q[0], q[1], q[0] + l, q[1] + l, 0, 0.32f * m, LOW, MID);
                p.setAlpha(255); prism(c, p, t, x1, y1, x2, y2, 0.32f * m, 0.36f * m, MID, 0xd074898f); break; // the floor shows a little under it
            }
            case "closet": prism(c, p, t, x1, y1, x2, y2, 0, 0.38f * m, LOW, HIGH); break;
            default: prism(c, p, t, x1, y1, x2, y2, 0, 0.24f * m, LOW, HIGH);
        }
    }
    /** A part of the rectangle: from u1 to u2 going away from the `dir` side, from v1 to v2 along it. */
    private static float[] side(int dir, float x1, float y1, float x2, float y2, float u1, float u2, float v1, float v2) {
        float w = x2 - x1, h = y2 - y1;
        switch (dir) {
            case 0: return new float[]{x1 + w * v1, y1 + h * u1, x1 + w * v2, y1 + h * u2};
            case 2: return new float[]{x1 + w * v1, y2 - h * u2, x1 + w * v2, y2 - h * u1};
            case 1: return new float[]{x2 - w * u2, y1 + h * v1, x2 - w * u1, y1 + h * v2};
            default: return new float[]{x1 + w * u1, y1 + h * v1, x1 + w * u2, y1 + h * v2};
        }
    }
    /** A block: the far sides first, so the near ones cover them, and the top at the end. */
    private static void prism(Canvas c, Paint p, Tilt t, float x1, float y1, float x2, float y2, float z1, float z2, int side, int top) {
        float[][] q = {{x1, y1}, {x2, y1}, {x2, y2}, {x1, y2}}; p.setStyle(Paint.Style.FILL);
        Integer[] o = {0, 1, 2, 3}; float[] far = new float[4];
        for (int i = 0; i < 4; i++) far[i] = t.to((q[i][0] + q[(i + 1) % 4][0]) / 2, (q[i][1] + q[(i + 1) % 4][1]) / 2, 0)[1];
        java.util.Arrays.sort(o, (a, b) -> Float.compare(far[a], far[b])); Path f = new Path();
        if (t.f > 0) for (int i : o) {
            float[] a = q[i], b = q[(i + 1) % 4], k1 = t.to(a[0], a[1], z1), k2 = t.to(b[0], b[1], z1), k3 = t.to(b[0], b[1], z2), k4 = t.to(a[0], a[1], z2);
            f.rewind(); f.moveTo(k1[0], k1[1]); f.lineTo(k2[0], k2[1]); f.lineTo(k3[0], k3[1]); f.lineTo(k4[0], k4[1]); f.close();
            p.setColor(i % 2 == 0 ? side : MapView.mix(side, 0xff000000, 0.18f)); c.drawPath(f, p);
        }
        f.rewind(); for (int i = 0; i < 4; i++) { float[] k = t.to(q[i][0], q[i][1], z2); if (i == 0) f.moveTo(k[0], k[1]); else f.lineTo(k[0], k[1]); } f.close();
        p.setColor(top); c.drawPath(f, p); p.setAlpha(255);
    }
}
