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
    /** In mode 0: 0 just look (drag moves the map), 1 tap picks a spot, 2 drag draws a zone. */
    public int pick;
    static final int FLOOR = 0xffc6d6f6, WALLC = 0xff565b63, GRID_BG = 0xffe7eaef, DOT = 0xffc9ced7;
    private org.json.JSONArray zones, walls;
    private java.util.List<double[]> other; // a past cleaning to show instead of today's path
    public void overlays(org.json.JSONArray zones, org.json.JSONArray walls) { this.zones = zones; this.walls = walls; invalidate(); }
    public void showPath(java.util.List<double[]> p) { other = p; invalidate(); }

    // ── real floor plan from the cloud, heat map, stuck spots ──
    public Plan plan; private Bitmap planBmp; public double offX, offY; // plan frame = our frame + off
    private int pMinX, pMinY, pMaxX, pMaxY; public int selRoom = -1;
    public boolean heat; private java.util.List<double[]> stuck = new java.util.ArrayList<>();
    public void stuck(java.util.List<double[]> pts) { stuck = pts; invalidate(); }
    static final int[] ROOM_COLORS = {0xffe3ece6, 0xfff3e6d8, 0xffe6e3f0, 0xffe0ecf0, 0xfff0e2e6, 0xffeef0dc, 0xffe8e0d4, 0xffdde9e1};
    public void plan(Plan p, double ox, double oy) {
        plan = p; offX = ox; offY = oy; planBmp = null;
        if (p != null && p.pixels != null) {
            int w = p.width, h = p.height; int[] px = new int[w * h];
            pMinX = w; pMinY = h; pMaxX = 0; pMaxY = 0;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int v = p.pixels[y * w + x] & 0xff, col;
                if (v == 0) col = 0;
                else if (v == Plan.WALL) col = WALLC;
                else if (Plan.room(v)) { int id = Plan.roomId(v); col = id == selRoom ? 0xffcfe0d6 : ROOM_COLORS[id % ROOM_COLORS.length]; }
                else col = FLOOR;
                px[(h - 1 - y) * w + x] = col; // flip: row 0 of the file is the lowest y
                if (v != 0) { pMinX = Math.min(pMinX, x); pMaxX = Math.max(pMaxX, x); pMinY = Math.min(pMinY, y); pMaxY = Math.max(pMaxY, y); }
            }
            planBmp = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        }
        invalidate();
    }
    public void selectRoom(int id) { selRoom = id; plan(plan, offX, offY); }
    /** Room under a point of our frame. */
    public int roomAt(double x, double y) { return plan == null ? -1 : plan.roomAt(x + offX, y + offY); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private Trail trail;
    private Listener listener;
    private double minX, minY, maxX, maxY, scale; private float ox, oy;
    public double[] spot, zone; // selection in metres
    private float downX, downY; private boolean drawing; private long downAt;
    private final Runnable longPress = () -> { drawing = true; double[] w = world(downX, downY); zone = new double[]{w[0], w[1], w[0], w[1]}; spot = null; performHapticFeedback(HAPTIC_FEEDBACK_ENABLED); invalidate(); };

    /** The map as a picture (for the notification and the widget). Null if there's nothing drawn yet. */
    public static Bitmap snapshot(Context c, int w, int h) {
        Trail t = Trail.of(c);
        if (t.cells.isEmpty() && t.path.isEmpty()) return null;
        MapView v = new MapView(c); v.set(t, null);
        Plan p = Plan.cached(c);
        if (p != null) v.plan(p, Home.prefs(c).getFloat("planOffX", 0), Home.prefs(c).getFloat("planOffY", 0));
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b); cv.drawColor(GRID_BG); v.draw(cv);
        return b;
    }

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
        if (planBmp != null && pMaxX > pMinX) {
            minX = Math.min(minX, Plan.toM(pMinX) - offX); maxX = Math.max(maxX, Plan.toM(pMaxX + 1) - offX);
            minY = Math.min(minY, Plan.toM(pMinY) - offY); maxY = Math.max(maxY, Plan.toM(pMaxY + 1) - offY);
        }
        float pad = 18 * d, w = getWidth() - 2 * pad - insetRight, h = getHeight() - 2 * pad - insetTop - insetBottom;
        scale = Math.min(w / (maxX - minX), h / (maxY - minY));
        scale *= 0.72f;                       // like Mi Home: the house sits in the middle with floor grid around it
        if (scale > 90 * d) scale = 90 * d;   // a tiny map shouldn't fill the screen with giant pixels
        ox = pad + (float) ((w - (maxX - minX) * scale) / 2); oy = pad + insetTop + (float) ((h - (maxY - minY) * scale) / 2);
        // the user's pinch and drag on top of the fitted view: screen' = screen × zoom + t
        scale *= zoom; ox = ox * zoom + tx; oy = oy * zoom + ty;
    }

    // ── zoom & pan ──
    private Runnable pendingSpot;
    /** Room taken by things floating over the map (px), so the house is fitted in what's left. */
    public float insetTop, insetBottom, insetRight;
    /** 0 idle, 1 cleaning, 2 going home, 3 charging. */
    public int state;
    public void state(int s) { if (s != state) { state = s; invalidate(); } }
    private float zoom = 1, tx, ty, lastDist, lastMx, lastMy, lastX, lastY; private boolean gesture, panning; private long lastTap;
    public boolean zoomed() { return zoom != 1 || tx != 0 || ty != 0; }
    public void resetView() { zoom = 1; tx = 0; ty = 0; invalidate(); }
    private void zoomBy(float k, float fx, float fy) {
        float nz = Math.max(1f, Math.min(12f, zoom * k)); k = nz / zoom; zoom = nz;
        tx = (tx - fx) * k + fx; ty = (ty - fy) * k + fy;
        if (zoom == 1f) { tx = 0; ty = 0; }
        invalidate();
    }
    private float sx(double x) { return ox + (float) ((x - minX) * scale); }
    private float sy(double y) { return oy + (float) ((maxY - y) * scale); } // y up in the robot, down on screen
    private double[] world(float x, float y) { return new double[]{minX + (x - ox) / scale, maxY - (y - oy) / scale}; }

    @Override protected void onDraw(Canvas c) {
        if (trail == null) return;
        if (!drawing) fit();
        // dotted grid every 25 cm (or wider when zoomed out), like a floor-plan app
        float gs = (float) (0.25 * scale); while (gs < 14 * d) gs *= 2;
        p.setStyle(Paint.Style.FILL); p.setColor(DOT);
        float gx0 = sx(Math.floor(minX)) % gs, gy0 = sy(Math.floor(minY)) % gs;
        for (float gx = gx0; gx < getWidth(); gx += gs) for (float gy = gy0; gy < getHeight(); gy += gs) c.drawCircle(gx, gy, 1.1f * d, p);
        if (planBmp != null) {
            RectF dst = new RectF(sx(Plan.toM(0) - offX), sy(Plan.toM(plan.height) - offY), sx(Plan.toM(plan.width) - offX), sy(Plan.toM(0) - offY));
            Paint bp = new Paint(); bp.setFilterBitmap(false); c.drawBitmap(planBmp, null, dst, bp);
        }
        float cs = (float) (Trail.CELL * scale) + 0.6f;
        p.setStyle(Paint.Style.FILL);
        if (heat) {
            int max = Math.max(1, trail.maxVisits());
            for (java.util.Map.Entry<Integer, Integer> e : trail.visits.entrySet()) {
                int k = e.getKey(); float f = e.getValue() / (float) max;
                p.setColor(f < 0.34f ? 0xfff0d9b5 : f < 0.67f ? 0xff9fc2b0 : 0xff3e6b5b);
                float x = sx(Trail.cx(k) * Trail.CELL), y = sy((Trail.cy(k) + 1) * Trail.CELL); c.drawRect(x, y, x + cs, y + cs, p);
            }
        } else if (planBmp == null) {
            p.setColor(FLOOR);
            for (int k : trail.cells) { float x = sx(Trail.cx(k) * Trail.CELL), y = sy((Trail.cy(k) + 1) * Trail.CELL); c.drawRect(x, y, x + cs, y + cs, p); }
        }
        // room names on the plan
        if (plan != null) {
            p.setTextSize(11.5f * d); p.setTypeface(Ui.SANS_MED); p.setTextAlign(Paint.Align.CENTER); p.setColor(Ui.MUTED);
            for (java.util.Map.Entry<Integer, int[]> e : plan.boxes.entrySet()) {
                int[] b = e.getValue(); if ((b[2] - b[0]) * (b[3] - b[1]) < 400) continue;
                float cx = sx(Plan.toM((b[0] + b[2]) / 2.0) - offX), cy = sy(Plan.toM((b[1] + b[3]) / 2.0) - offY);
                c.drawText(plan.name(e.getKey()), cx, cy, p);
            }
        }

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

        // where it got stuck
        for (double[] s : stuck) {
            p.setStyle(Paint.Style.FILL); p.setColor(s.length > 2 && s[2] >= 2 ? Ui.CLAY : 0x99d0704a);
            float r = (s.length > 2 && s[2] >= 2 ? 7 : 4) * d; c.drawCircle(sx(s[0]), sy(s[1]), r, p);
            if (s.length > 2 && s[2] >= 2) { p.setColor(Color.WHITE); p.setTextSize(9 * d); p.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf((int) s[2]), sx(s[0]), sy(s[1]) + 3 * d, p); }
        }

        // dock: a green tile with a bolt, like the charger seen from above
        boolean docked = state == 3 || state == 0 && trail.robot == null;
        float dx = sx(0), dy = sy(0) + (docked ? 15 * d : 0);
        p.setStyle(Paint.Style.FILL); p.setColor(0xff3fae6a); p.setShadowLayer(4 * d, 0, 1.5f * d, 0x33000000);
        c.drawRoundRect(new RectF(dx - 11 * d, dy - 8 * d, dx + 11 * d, dy + 8 * d), 5 * d, 5 * d, p); p.clearShadowLayer();
        Path bolt = new Path(); bolt.moveTo(dx + 1.5f * d, dy - 5.5f * d); bolt.lineTo(dx - 3.5f * d, dy + 0.8f * d); bolt.lineTo(dx - 0.2f * d, dy + 0.8f * d);
        bolt.lineTo(dx - 1.5f * d, dy + 5.5f * d); bolt.lineTo(dx + 3.5f * d, dy - 0.8f * d); bolt.lineTo(dx + 0.2f * d, dy - 0.8f * d); bolt.close();
        p.setColor(Color.WHITE); c.drawPath(bolt, p);

        // the robot: always visible (at the dock when we don't know where it is)
        double[] rp = trail.robot != null && !docked ? trail.robot : plan != null && plan.robot != null && !docked ? new double[]{plan.robot[0] - offX, plan.robot[1] - offY, plan.robot[2]} : new double[]{0, 0, 90};
        float rx = sx(rp[0]), ry = sy(rp[1]) - (docked ? 4 * d : 0), R = 12 * d;
        if (state == 1 || state == 2) { // pulse while it works
            float ph = (System.currentTimeMillis() % 1600) / 1600f;
            p.setColor(state == 1 ? Ui.SAGE : 0xff3fae6a); p.setAlpha((int) (90 * (1 - ph))); c.drawCircle(rx, ry, R + 18 * d * ph, p); p.setAlpha(255);
            postInvalidateDelayed(40);
        }
        p.setColor(Color.WHITE); p.setShadowLayer(7 * d, 0, 2.5f * d, 0x40000000); c.drawCircle(rx, ry, R, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * d); p.setColor(0xffd9d4ca); c.drawCircle(rx, ry, R - 1.2f * d, p);
        double hd = Math.toRadians(rp.length > 2 ? rp[2] : 90);
        float hx = (float) Math.cos(hd), hy = (float) -Math.sin(hd);
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.INK); c.drawCircle(rx - hx * 2.5f * d, ry - hy * 2.5f * d, 4.6f * d, p); // lidar turret
        p.setColor(state == 1 ? Ui.SAGE : state == 2 ? 0xff3fae6a : 0xff9aa39e);
        c.drawCircle(rx + hx * 7.5f * d, ry + hy * 7.5f * d, 1.8f * d, p);                                             // front light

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
        // two fingers: pinch to zoom and drag to move, in any mode
        if (e.getPointerCount() >= 2) {
            float mx = (e.getX(0) + e.getX(1)) / 2, my = (e.getY(0) + e.getY(1)) / 2, dist = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
            if (!gesture || e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
                gesture = true; removeCallbacks(longPress);
                if (drawing) { drawing = false; zone = null; }
                lastDist = dist; lastMx = mx; lastMy = my; return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                tx += mx - lastMx; ty += my - lastMy;
                if (lastDist > 10 * d) zoomBy(dist / lastDist, mx, my);
                lastDist = dist; lastMx = mx; lastMy = my; invalidate();
            }
            if (e.getActionMasked() == MotionEvent.ACTION_POINTER_UP) { lastX = -1; }
            return true;
        }
        if (gesture) { // the last finger of a pinch: wait for it to lift
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) gesture = false;
            return true;
        }
        if (panning && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            tx += e.getX() - lastX; ty += e.getY() - lastY; lastX = e.getX(); lastY = e.getY(); invalidate(); return true;
        }
        if (panning && (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) { panning = false; return true; }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); downAt = System.currentTimeMillis(); drawing = false;
                getParent().requestDisallowInterceptTouchEvent(true);
                if (mode != 0 || pick == 2) longPress.run();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (drawing) { double[] w = world(e.getX(), e.getY()); zone[2] = w[0]; zone[3] = w[1]; invalidate(); }
                else if (Math.hypot(e.getX() - downX, e.getY() - downY) > 12 * d) {
                    // in «Limpiar», a quick drag with one finger moves the map (keep pressed to draw a zone instead)
                    removeCallbacks(longPress);
                    if (mode == 0 && pick != 2) { panning = true; lastX = e.getX(); lastY = e.getY(); }
                }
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
                } else if (mode == 0 && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * d && System.currentTimeMillis() - downAt < 350
                        && System.currentTimeMillis() - lastTap < 280) {
                    // double tap: zoom in there, or back to the whole house
                    lastTap = 0; removeCallbacks(pendingSpot); invalidate();
                    if (zoomed()) resetView(); else zoomBy(2.5f, e.getX(), e.getY());
                } else if (mode == 0 && pick == 1 && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * d && System.currentTimeMillis() - downAt < 350) {
                    lastTap = System.currentTimeMillis();
                    double[] w = world(e.getX(), e.getY());
                    pendingSpot = () -> { spot = w; zone = null; invalidate(); if (listener != null) listener.spot(w[0], w[1]); };
                    postDelayed(pendingSpot, 290); // wait: it may be a double tap
                } else if (mode == 0 && Math.hypot(e.getX() - downX, e.getY() - downY) < 12 * d && System.currentTimeMillis() - downAt < 350) {
                    lastTap = System.currentTimeMillis(); // just looking: only a double tap does something
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(longPress); drawing = false; return true;
        }
        return false;
    }
}
