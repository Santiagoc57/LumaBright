package com.lumacontrol.aspiradora;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;

/**
 * Draws the Trail: visited cells as a soft sage floor, today's path in ink, the dock and the robot.
 * Tap = pick a spot. Long press and drag = draw a zone.
 */
public class MapView extends View {
    public interface Listener { void spot(double x, double y); void zone(double a, double b, double c, double d); void wall(double x1, double y1, double x2, double y2); }
    /** 0 = clean (tap spot / drag zone), 1 = no-go zone, 2 = wall (drag a line). */
    public int mode;
    private org.json.JSONArray zones, walls;
    private java.util.List<double[]> other; // a past cleaning to show instead of today's path
    public void overlays(org.json.JSONArray zones, org.json.JSONArray walls) { this.zones = zones; this.walls = walls; invalidate(); }
    public void showPath(java.util.List<double[]> p) { other = p; invalidate(); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private Trail trail;
    private Listener listener;
    private double minX, minY, maxX, maxY, scale; private float ox, oy;
    public double[] spot, zone; // selection in metres
    private float downX, downY; private boolean drawing; private long downAt;
    private final Runnable longPress = () -> { drawing = true; double[] w = world(downX, downY); zone = new double[]{w[0], w[1], w[0], w[1]}; spot = null; performHapticFeedback(HAPTIC_FEEDBACK_ENABLED); invalidate(); };

    public MapView(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }
    public void set(Trail t, Listener l) { trail = t; listener = l; invalidate(); }
    public void clearSelection() { spot = null; zone = null; invalidate(); }

    private void fit() {
        minX = -1; minY = -1; maxX = 1; maxY = 1;
        for (int k : trail.cells) {
            double x = Trail.cx(k) * Trail.CELL, y = Trail.cy(k) * Trail.CELL;
            minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x + Trail.CELL); maxY = Math.max(maxY, y + Trail.CELL);
        }
        for (double[] q : trail.path) { minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minY = Math.min(minY, q[1]); maxY = Math.max(maxY, q[1]); }
        float pad = 18 * d, w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
        scale = Math.min(w / (maxX - minX), h / (maxY - minY));
        ox = pad + (float) ((w - (maxX - minX) * scale) / 2); oy = pad + (float) ((h - (maxY - minY) * scale) / 2);
    }
    private float sx(double x) { return ox + (float) ((x - minX) * scale); }
    private float sy(double y) { return oy + (float) ((maxY - y) * scale); } // y up in the robot, down on screen
    private double[] world(float x, float y) { return new double[]{minX + (x - ox) / scale, maxY - (y - oy) / scale}; }

    @Override protected void onDraw(Canvas c) {
        if (trail == null) return;
        if (!drawing) fit();
        float cs = (float) (Trail.CELL * scale) + 0.6f;
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.SAGE_SOFT);
        for (int k : trail.cells) { float x = sx(Trail.cx(k) * Trail.CELL), y = sy((Trail.cy(k) + 1) * Trail.CELL); c.drawRect(x, y, x + cs, y + cs, p); }

        java.util.List<double[]> shown = other != null ? other : trail.path;
        if (shown.size() > 1) {
            Path pa = new Path(); boolean first = true;
            for (double[] q : shown) { if (first) pa.moveTo(sx(q[0]), sy(q[1])); else pa.lineTo(sx(q[0]), sy(q[1])); first = false; }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * d); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(other != null ? 0xaa3e6b5b : 0x661e1d1a);
            c.drawPath(pa, p);
        }

        // saved zones
        p.setTextSize(11 * d); p.setTypeface(Ui.SANS_MED); p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; zones != null && i < zones.length(); i++) {
            org.json.JSONObject z = zones.optJSONObject(i);
            RectF r = new RectF(sx(z.optDouble("a")), sy(z.optDouble("d")), sx(z.optDouble("c")), sy(z.optDouble("b")));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(Ui.SAGE);
            p.setPathEffect(new DashPathEffect(new float[]{6 * d, 4 * d}, 0)); c.drawRoundRect(r, 5 * d, 5 * d, p); p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.SAGE); c.drawText(z.optString("name"), r.centerX(), r.centerY() + 4 * d, p);
        }
        // no-go zones and walls
        for (int i = 0; walls != null && i < walls.length(); i++) {
            org.json.JSONObject w = walls.optJSONObject(i);
            if (w.optInt("kind") == 2) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(Ui.CLAY);
                c.drawLine(sx(w.optDouble("x1")), sy(w.optDouble("y1")), sx(w.optDouble("x2")), sy(w.optDouble("y2")), p);
            } else {
                RectF r = new RectF(sx(w.optDouble("a")), sy(w.optDouble("d")), sx(w.optDouble("c")), sy(w.optDouble("b")));
                p.setStyle(Paint.Style.FILL); p.setColor(0x40d0704a); c.drawRect(r, p);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(Ui.CLAY); c.drawRect(r, p);
            }
        }

        // dock
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.INK);
        c.drawRoundRect(new RectF(sx(0) - 9 * d, sy(0) - 5 * d, sx(0) + 9 * d, sy(0) + 5 * d), 3 * d, 3 * d, p);

        // robot
        if (trail.robot != null) {
            float rx = sx(trail.robot[0]), ry = sy(trail.robot[1]);
            p.setColor(Color.WHITE); p.setShadowLayer(6 * d, 0, 2 * d, 0x33000000); c.drawCircle(rx, ry, 10 * d, p); p.clearShadowLayer();
            p.setColor(Ui.SAGE); c.drawCircle(rx, ry, 6 * d, p);
        }

        // selection
        if (spot != null) {
            float half = (float) (0.75 * scale);
            p.setStyle(Paint.Style.FILL); p.setColor(0x33d0704a);
            c.drawRoundRect(new RectF(sx(spot[0]) - half, sy(spot[1]) - half, sx(spot[0]) + half, sy(spot[1]) + half), 6 * d, 6 * d, p);
            p.setColor(Ui.CLAY); c.drawCircle(sx(spot[0]), sy(spot[1]), 5 * d, p);
        }
        if (zone != null && mode == 2) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(Ui.CLAY);
            c.drawLine(sx(zone[0]), sy(zone[1]), sx(zone[2]), sy(zone[3]), p);
        } else if (zone != null) {
            RectF r = new RectF(sx(Math.min(zone[0], zone[2])), sy(Math.max(zone[1], zone[3])), sx(Math.max(zone[0], zone[2])), sy(Math.min(zone[1], zone[3])));
            p.setStyle(Paint.Style.FILL); p.setColor(0x33d0704a); c.drawRoundRect(r, 6 * d, 6 * d, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setColor(Ui.CLAY); c.drawRoundRect(r, 6 * d, 6 * d, p);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (trail == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); downAt = System.currentTimeMillis(); drawing = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (mode != 0) longPress.run(); else postDelayed(longPress, 350);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (drawing) { double[] w = world(e.getX(), e.getY()); zone[2] = w[0]; zone[3] = w[1]; invalidate(); }
                else if (Math.hypot(e.getX() - downX, e.getY() - downY) > 12 * d) removeCallbacks(longPress);
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(longPress);
                if (drawing && mode == 2) {
                    drawing = false; double[] z = zone; zone = null; invalidate();
                    if (Math.hypot(z[2] - z[0], z[3] - z[1]) >= 0.3 && listener != null) listener.wall(z[0], z[1], z[2], z[3]);
                    return true;
                }
                if (drawing) {
                    drawing = false;
                    double a = Math.min(zone[0], zone[2]), b = Math.min(zone[1], zone[3]), c2 = Math.max(zone[0], zone[2]), d2 = Math.max(zone[1], zone[3]);
                    if (c2 - a < 0.5 || d2 - b < 0.5) { zone = null; invalidate(); return true; }
                    zone = new double[]{a, b, c2, d2}; invalidate();
                    if (listener != null) listener.zone(a, b, c2, d2);
                } else if (mode == 0 && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * d && System.currentTimeMillis() - downAt < 350) {
                    spot = world(e.getX(), e.getY()); zone = null; invalidate();
                    if (listener != null) listener.spot(spot[0], spot[1]);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress); drawing = false; return true;
        }
        return false;
    }
}
