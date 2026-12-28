package com.lumacontrol.aspiradora;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;

/**
 * The house: the real floor plan (or the cells the robot has visited), what this cleaning has covered lit up, the dock
 * and the robot. It stands up in 3D, where one finger turns it, or lies flat as a normal map, where one finger moves it.
 * Two fingers zoom. A selected wall or zone (the «box») is dragged whole or by its handles, always on the flat map.
 */
public class MapView extends View {
    public interface Listener {
        /** The map was touched. */ void touched();
        /** A spot was picked (or a room was tapped). */ void spot(double x, double y); void room(int id);
        /** The box was moved or resized. */ void changed();
        /** A saved wall or zone was tapped (null = empty floor, only while editing). */ void selected(org.json.JSONObject o);
    }
    public static final int CLEAN = 1, WALL = 2, NOGO = 3, NAMED = 4, FURN = 5;
    /** 0 just look, 1 a tap picks a spot, 2 adjusting a zone to clean. */
    public int pick;
    /** Editing walls, no-go areas and named zones. */
    public boolean edit;
    /** What's being adjusted: x1,y1,x2,y2 in metres (rectangles always x1<x2, y1<y2). boxObj is the saved item it belongs to. */
    public double[] box; public int boxKind; public org.json.JSONObject boxObj;
    /** A finger is on the map: don't rebuild the screen now. */
    public boolean touching;
    static final int FLOOR = 0xff1a2931, WALL_TOP = 0xffa9c6c8, WALL_LOW = 0xff20343c, WALL_HIGH = 0xff34525c, DOT = 0xff1c2a31;
    private org.json.JSONArray zones, walls, furniture;
    public void furniture(org.json.JSONArray f) { furniture = f; }
    private java.util.List<double[]> gaps = new java.util.ArrayList<>();
    /** Pieces a cleaning missed. */
    public void gaps(java.util.List<double[]> g) { gaps = g; invalidate(); }
    /** Rooms chosen to clean, in order. */
    public java.util.List<Integer> picked = new java.util.ArrayList<>(); private String look = "";
    private final java.util.Map<Integer, String> floors = new java.util.HashMap<>();
    /** Paints the rooms again when the choice or a kind of floor changes. */
    public void looks(java.util.List<Integer> chosen) {
        picked = new java.util.ArrayList<>(chosen); floors.clear();
        if (plan != null) for (int id : plan.boxes.keySet()) { String f = Jobs.opts(getContext(), id).optString("floor"); if (!f.isEmpty()) floors.put(id, f); }
        String l = picked + "" + floors; if (!l.equals(look)) { look = l; if (plan != null) plan(plan, offX, offY); }
    }
    /** Planks and tiles, faintly. */
    private int floorColor(int id, int x, int y) {
        String f = floors.get(id); int col = ROOM_COLORS[id % ROOM_COLORS.length]; if (f == null) return col;
        if (f.equals("wood")) return y % 5 == 0 || (x + y / 5 * 17) % 34 == 0 ? 0xff241d18 : 0xff33291f;
        return x % 8 == 0 || y % 8 == 0 ? 0xff14222a : 0xff243b46;
    }
    /** The past cleaning on screen was made on another map: nothing of this one goes with it. */
    boolean foreign;
    private java.util.List<double[]> other; // a past cleaning to show instead of today's path
    public void overlays(org.json.JSONArray zones, org.json.JSONArray walls) { this.zones = zones; this.walls = walls; invalidate(); }
    public void showPath(java.util.List<double[]> p) { other = p == null || p.size() < 2 ? null : p; playAt = 0; invalidate(); }
    private long playAt; // when the replay started; 0 = the whole path at once
    /** Cleans the house again on the map, in a few seconds. */
    public void replay(java.util.List<double[]> p) { showPath(p); heat = false; playAt = other == null ? 0 : android.os.SystemClock.uptimeMillis(); }
    /** 0 to 1 while it plays. */
    private double played() {
        if (playAt == 0 || other == null) return 1;
        double k = (android.os.SystemClock.uptimeMillis() - playAt) / (double) Math.max(4000, Math.min(12000, other.size() * 25));
        if (k >= 1) { playAt = 0; return 1; }
        postInvalidateOnAnimation(); return k;
    }
    /** Where the robot was at part k of the path: x, y, heading in degrees, last point passed. */
    static double[] along(java.util.List<double[]> p, double k) {
        double at = Math.max(0, Math.min(1, k)) * (p.size() - 1); int i = Math.min(p.size() - 2, (int) at); double f = at - i;
        double[] a = p.get(i), b = p.get(i + 1);
        return new double[]{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, Math.toDegrees(Math.atan2(b[1] - a[1], b[0] - a[0])), i};
    }

    // past cleanings, oldest first: the floor they cleaned fades with the days
    private final java.util.List<java.util.List<double[]>> runs = new java.util.ArrayList<>(); private final java.util.List<Long> runAt = new java.util.ArrayList<>(); private long runsKey = -1;
    public void history(org.json.JSONArray h) {
        long key = h.length() == 0 ? 0 : h.optJSONObject(h.length() - 1).optLong("t"); if (key == runsKey) return;
        runsKey = key; runs.clear(); runAt.clear(); hist = h; when.clear();
        for (int i = Math.max(0, h.length() - 10); i < h.length(); i++) { java.util.List<double[]> p = Home.path(h.optJSONObject(i)); if (p.size() > 1 && (plan == null || plan.mine(h.optJSONObject(i)))) { runs.add(p); runAt.add(h.optJSONObject(i).optLong("t")); } }
        invalidate();
    }
    private org.json.JSONArray hist = new org.json.JSONArray(); private final java.util.Map<Integer, Long> when = new java.util.HashMap<>();
    /** When a room was last cleaned; 0 if it isn't known. */
    public long cleanedAt(int room) { return when.computeIfAbsent(room, k -> Rooms.cleanedAt(plan, hist, k)); }
    /** The room that has waited the longest; -1 without a plan. */
    public int due() { int best = -1; if (plan != null) for (int id : plan.boxes.keySet()) if (best < 0 || cleanedAt(id) < cleanedAt(best)) best = id; return best; }
    public String roomsOf(org.json.JSONObject run) {
        java.util.List<String> n = new java.util.ArrayList<>(); if (plan != null) for (int id : Rooms.of(plan, run)) n.add(plan.name(id)); return String.join(", ", n);
    }
    private Path line(java.util.List<double[]> pts, int n) {
        Path pa = new Path(); for (int i = 0; i < n; i++) { double[] q = pts.get(i); if (i == 0) pa.moveTo(sx(q[0]), sy(q[1])); else pa.lineTo(sx(q[0]), sy(q[1])); }
        return pa;
    }

    // ── real floor plan from the cloud, heat map, stuck spots ──
    public Plan plan; private Bitmap planBmp, wallBmp; private final java.util.Map<Integer, int[]> centers = new java.util.HashMap<>(); public double offX, offY; // plan frame = our frame + off
    private int pMinX, pMinY, pMaxX, pMaxY;
    public boolean heat; private java.util.List<double[]> stuck = new java.util.ArrayList<>();
    public void stuck(java.util.List<double[]> pts) { stuck = pts; invalidate(); }
    static final int[] ROOM_COLORS = {0xff1a2931, 0xff20304a, 0xff2a2b42, 0xff1d3a3f, 0xff33303a, 0xff263a2f, 0xff2c3338, 0xff1f3244};
    public void plan(Plan p, double ox, double oy) {
        if (p != plan) { when.clear(); runsKey = -1; if (p == null || plan == null || p.tag != plan.tag) turn = Double.NaN; }
        plan = p; edge = null; offX = ox; offY = oy; planBmp = null; wallBmp = null; centers.clear();
        if (p != null && p.pixels != null) {
            int w = p.width, h = p.height;
            pMinX = w; pMinY = h; pMaxX = -1; pMaxY = -1;
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) if (p.pixels[y * w + x] != 0) { pMinX = Math.min(pMinX, x); pMaxX = Math.max(pMaxX, x); pMinY = Math.min(pMinY, y); pMaxY = Math.max(pMaxY, y); }
            if (pMaxX >= pMinX) {
                // only the house, each 5 cm pixel made bigger so the edges stay sharp when turned
                int cw = pMaxX - pMinX + 1, ch = pMaxY - pMinY + 1, k = Math.max(1, Math.min(4, 1400 / Math.max(cw, ch)));
                int[] fl = new int[cw * k * ch * k], wa = new int[fl.length];
                for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) {
                    int v = p.pixels[(pMaxY - y) * w + pMinX + x] & 0xff; if (v == 0) continue; // flip: row 0 of the file is the lowest y
                    boolean wall = v == Plan.WALL; int id = Plan.room(v) ? Plan.roomId(v) : -1;
                    int col = wall ? WALL_LOW : id < 0 ? FLOOR : picked.contains(id) ? 0xff2f7263 : floorColor(id, x, y);
                    for (int b = 0; b < k; b++) for (int a = 0; a < k; a++) { int q = (y * k + b) * cw * k + x * k + a; fl[q] = col; if (wall) wa[q] = Color.WHITE; }
                }
                planBmp = Bitmap.createBitmap(fl, cw * k, ch * k, Bitmap.Config.ARGB_8888);
                wallBmp = Bitmap.createBitmap(wa, cw * k, ch * k, Bitmap.Config.ARGB_8888);
                edge = new double[ch * 4]; int n = 0; // both ends of every row: enough to know how much room the house takes
                double mx = Plan.toM(pMinX) + cw * (Plan.toM(1) - Plan.toM(0)) / 2, my = Plan.toM(pMinY) + ch * (Plan.toM(1) - Plan.toM(0)) / 2;
                for (int y = pMinY; y <= pMaxY; y++) {
                    int a = -1, b = -1; for (int x = pMinX; x <= pMaxX; x++) if (p.pixels[y * w + x] != 0) { if (a < 0) a = x; b = x; }
                    double yy = -(Plan.toM(y) - my); if (a < 0) { a = pMinX; b = pMinX; }
                    edge[n++] = Plan.toM(a) - mx; edge[n++] = yy; edge[n++] = Plan.toM(b + 1) - mx; edge[n++] = yy;
                }
                for (int id : p.boxes.keySet()) centers.put(id, p.center(id));
            }
        }
        invalidate();
    }
    private double[] edge; private double turn = Double.NaN; // outline around its middle, metres, y down; the turn it starts with
    /** Lights up one room (-1 = none). */
    /** Room under a point of our frame. */
    public int roomAt(double x, double y) { return plan == null ? -1 : plan.roomAt(x + offX, y + offY); }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private Trail trail;
    private Listener listener;
    private double minX, minY, maxX, maxY, scale; private float ox, oy;
    public double[] spot; // metres
    private float downX, downY; private long downAt;

    // ── the box ──
    static double[] boxOf(org.json.JSONObject o) {
        return o.optInt("kind") == WALL ? new double[]{o.optDouble("x1"), o.optDouble("y1"), o.optDouble("x2"), o.optDouble("y2")}
            : new double[]{o.optDouble("a"), o.optDouble("b"), o.optDouble("c"), o.optDouble("d")};
    }
    static int kindOf(org.json.JSONObject o) { if (o.has("furn")) return FURN; int k = o.optInt("kind"); return k == WALL || k == NOGO ? k : NAMED; }
    public void select(org.json.JSONObject o) { boxObj = o; box = o == null ? null : boxOf(o); boxKind = o == null ? 0 : kindOf(o); spot = null; invalidate(); }
    /** A new box in the middle of what's on screen, about a thumb wide. */
    public double[] fresh(int kind) {
        double[] m = world(getWidth() / 2f, insetTop + (getHeight() - insetTop - insetBottom) / 2f);
        double h = Math.max(0.4, (kind == NOGO ? 34 : 46) * d / Math.max(1, scale));
        return kind == WALL ? new double[]{m[0] - h, m[1], m[0] + h, m[1]} : new double[]{m[0] - h, m[1] - h, m[0] + h, m[1] + h};
    }
    public void cleanBox() { boxObj = null; box = fresh(CLEAN); boxKind = CLEAN; spot = null; invalidate(); }

    /** Moves the whole box (grab 4) or one handle of it by dx,dy metres. */
    static double[] dragged(double[] b, int kind, int grab, double dx, double dy) {
        double[] n = b.clone();
        if (grab == 4) { n[0] += dx; n[2] += dx; n[1] += dy; n[3] += dy; return n; }
        if (kind == WALL) {
            if (grab == 0) { n[0] += dx; n[1] += dy; } else { n[2] += dx; n[3] += dy; }
            return Math.hypot(n[2] - n[0], n[3] - n[1]) < 0.3 ? null : n;
        }
        double min = 0.5; // the robot is 35 cm wide: smaller areas make no sense
        if (grab == 0 || grab == 3) n[0] = Math.min(b[0] + dx, b[2] - min); else n[2] = Math.max(b[2] + dx, b[0] + min);
        if (grab == 0 || grab == 1) n[1] = Math.min(b[1] + dy, b[3] - min); else n[3] = Math.max(b[3] + dy, b[1] + min);
        return n;
    }
    /** A no-go area over the dock (0,0) would keep the robot from leaving or coming back. */
    static boolean blocksDock(org.json.JSONObject o) {
        return o != null && o.optInt("kind") == NOGO && o.optDouble("a") < 0.3 && o.optDouble("c") > -0.3 && o.optDouble("b") < 0.3 && o.optDouble("d") > -0.3;
    }
    private float[][] handles() {
        return boxKind == WALL ? new float[][]{{sx(box[0]), sy(box[1])}, {sx(box[2]), sy(box[3])}}
            : new float[][]{{sx(box[0]), sy(box[1])}, {sx(box[2]), sy(box[1])}, {sx(box[2]), sy(box[3])}, {sx(box[0]), sy(box[3])}};
    }
    /** A saved zone is only stretched while editing; elsewhere it's just highlighted. */
    private boolean adjustable() { return edit || boxKind == CLEAN; }
    private int grabAt(float x, float y) {
        if (box == null || !adjustable()) return -1;
        float[][] h = handles(); int best = -1; double bd = 26 * d;
        for (int i = 0; i < h.length; i++) { double q = Math.hypot(h[i][0] - x, h[i][1] - y); if (q < bd) { bd = q; best = i; } }
        return best >= 0 ? best : hits(box, boxKind, x, y) ? 4 : -1;
    }
    private boolean hits(double[] b, int kind, float x, float y) {
        float x1 = sx(b[0]), y1 = sy(b[1]), x2 = sx(b[2]), y2 = sy(b[3]);
        if (kind != WALL) return x >= x1 && x <= x2 && y >= y2 && y <= y1;
        double l2 = (x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1), t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - x1) * (x2 - x1) + (y - y1) * (y2 - y1)) / l2));
        return Math.hypot(x1 + t * (x2 - x1) - x, y1 + t * (y2 - y1) - y) < 20 * d;
    }
    private org.json.JSONObject itemAt(float x, float y) {
        for (int kind : new int[]{WALL, NOGO}) for (int i = 0; edit && walls != null && i < walls.length(); i++) {
            org.json.JSONObject o = walls.optJSONObject(i); if (kindOf(o) == kind && hits(boxOf(o), kind, x, y)) return o;
        }
        for (org.json.JSONArray l : new org.json.JSONArray[]{furniture, zones}) for (int i = l == null ? -1 : l.length() - 1; i >= 0; i--) { org.json.JSONObject o = l.optJSONObject(i); if (hits(boxOf(o), NAMED, x, y)) return o; }
        return null;
    }
    private void writeBack() {
        if (boxObj == null) return;
        String[] k = boxKind == WALL ? new String[]{"x1", "y1", "x2", "y2"} : new String[]{"a", "b", "c", "d"};
        try { for (int i = 0; i < 4; i++) boxObj.put(k[i], box[i]); } catch (org.json.JSONException ignored) { }
    }

    /** The map as a picture (for the notification and the widget). Null if there's nothing drawn yet. */
    public static Bitmap snapshot(Context c, int w, int h) { return snapshot(c, w, h, null); }
    /** With a past cleaning, that one instead of today. */
    static Bitmap snapshot(Context c, int w, int h, org.json.JSONObject run) {
        Trail t = Trail.of(c);
        if (run == null && t.cells.isEmpty() && t.path.isEmpty()) return null;
        MapView v = new MapView(c); v.set(t, null); v.view3d(Home.prefs(c).getBoolean("view3d", true), true);
        Plan p = run == null ? Plan.cached(c) : Plan.of(c, run); v.foreign = run != null && (p == null || p.tag != Maps.tag(c));
        if (!v.foreign) v.furniture(Jobs.furniture(c));
        if (run != null) { v.showPath(Home.path(run)); v.state(3); }
        if (p != null) v.plan = p; v.looks(new java.util.ArrayList<>());
        if (p != null) v.plan(p, 0, 0);
        v.history(Home.history(c));
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b); cv.drawColor(Ui.BG); v.draw(cv);
        return b;
    }

    public MapView(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }
    public void set(Trail t, Listener l) { trail = t; listener = l; invalidate(); }
    public void clearSelection() { spot = null; box = null; boxObj = null; boxKind = 0; invalidate(); }

    private void fit() {
        minX = -1; minY = -1; maxX = 1; maxY = 1;
        if (!foreign) for (int k : trail.cells) {
            double x = Trail.cx(k) * Trail.CELL, y = Trail.cy(k) * Trail.CELL;
            minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x + Trail.CELL); maxY = Math.max(maxY, y + Trail.CELL);
        }
        for (double[] q : foreign && other != null ? other : trail.path) { minX = Math.min(minX, q[0]); maxX = Math.max(maxX, q[0]); minY = Math.min(minY, q[1]); maxY = Math.max(maxY, q[1]); }
        if (planBmp != null && pMaxX > pMinX) {
            minX = Plan.toM(pMinX) - offX; maxX = Plan.toM(pMaxX + 1) - offX; minY = Plan.toM(pMinY) - offY; maxY = Plan.toM(pMaxY + 1) - offY;
        }
        float pad = 18 * d, w = getWidth() - 2 * pad, h = Math.max(60 * d, getHeight() - 2 * pad - insetTop - insetBottom);
        double hw = maxX - minX, hh = maxY - minY, e = ease();
        double[] out = edge != null ? edge : new double[]{-hw / 2, -hh / 2, hw / 2, -hh / 2, hw / 2, hh / 2, -hw / 2, hh / 2};
        if (Double.isNaN(turn) && getWidth() > 0) { turn = Tilt.best(out, w, h, WALL_M); tilt.ang = turn; }
        tilt.f = e; double[] sp = tilt.span(out); sp[1] -= WALL_M * e; // the walls stick up
        scale = 0.98 * Math.min(w / (sp[2] - sp[0]), h / (sp[3] - sp[1]));
        if (scale > 90 * d) scale = 90 * d;   // a tiny map shouldn't fill the screen with giant pixels
        ox = pad + (float) ((w - (hw + sp[0] + sp[2]) * scale) / 2); oy = pad + insetTop + (float) ((h - (hh + sp[1] + sp[3]) * scale) / 2);
        // the user's pinch and drag on top of the fitted view: screen' = screen × zoom + t
        scale *= zoom; ox = ox * zoom + tx; oy = oy * zoom + ty;
        // never lose the house off the screen
        float m = 90 * d, cw = (float) ((maxX - minX) * scale), ch = (float) ((maxY - minY) * scale), fx = 0, fy = 0;
        if (zoomed()) {
            if (ox + cw < m) fx = m - ox - cw; else if (ox > getWidth() - m) fx = getWidth() - m - ox;
            if (oy + ch < insetTop + m) fy = insetTop + m - oy - ch; else if (oy > getHeight() - insetBottom - m) fy = getHeight() - insetBottom - m - oy;
            ox += fx; tx += fx; oy += fy; ty += fy;
        }
        tilt.hx = ox + (maxX - minX) * scale / 2; tilt.hy = oy + (maxY - minY) * scale / 2;
    }

    // ── standing up or lying flat ──
    /** Height of the walls in 3D, metres. Low on purpose: they must not hide the floor. */
    private static final double WALL_M = 0.38;
    private final Tilt tilt = new Tilt();
    private boolean view3d; private float stand; private long standAt;
    public boolean view3d() { return view3d; }
    /** Show the house in 3D or as a normal map; `now` skips the movement. */
    public void view3d(boolean on, boolean now) { view3d = on; if (now) stand = on ? 1 : 0; standAt = 0; tilt.unwind(); invalidate(); }
    /** Placing walls and zones needs the flat map, whatever view was chosen. */
    private boolean wants3d() { return view3d && !edit && pick != 2 && box == null; }
    private double ease() { return stand * stand * (3 - 2 * stand); }
    private void step() {
        float goal = wants3d() ? 1 : 0; long now = android.os.SystemClock.uptimeMillis();
        if (stand == goal) { standAt = 0; return; }
        float k = standAt == 0 ? 0 : Math.min(50, now - standAt) / 420f; standAt = now;
        stand = goal > stand ? Math.min(goal, stand + k) : Math.max(goal, stand - k);
        postInvalidateOnAnimation();
    }
    /** Moves a label down until it covers none of those already placed. */
    static float[] place(java.util.List<float[]> taken, float[] r, float step) {
        float[] q = r.clone();
        for (int tries = 0; tries < 8; tries++) {
            boolean hit = false; for (float[] t : taken) if (q[0] < t[2] && q[2] > t[0] && q[1] < t[3] && q[3] > t[1]) hit = true;
            if (!hit) break;
            q[1] += step; q[3] += step;
        }
        taken.add(q); return q;
    }
    private android.animation.ValueAnimator insetAnim; private float insetGoal = -1;
    /** Room taken by the bottom panel; the house glides to its new place. */
    public void bottom(float px) {
        if (px == insetGoal) return;
        boolean first = insetGoal < 0; insetGoal = px; if (insetAnim != null) insetAnim.cancel();
        if (first) { insetBottom = px; invalidate(); return; }
        insetAnim = android.animation.ValueAnimator.ofFloat(insetBottom, px); insetAnim.setDuration(240);
        insetAnim.addUpdateListener(a -> { insetBottom = (float) a.getAnimatedValue(); invalidate(); }); insetAnim.start();
    }

    // ── zoom & pan ──
    private Runnable pendingTap;
    /** Room taken by things floating over the map (px), so the house is fitted in what's left. */
    public float insetTop, insetBottom;
    /** 0 idle, 1 cleaning, 2 going home, 3 charging. */
    public int state;
    public void state(int s) { if (s != state) { state = s; invalidate(); } }
    private float zoom = 1, tx, ty, lastDist, lastMx, lastMy, lastX, lastY; private boolean gesture, panning, dragging; private int grab = -1; private double[] grabBox; private long lastTap; private boolean turning; private int side = 1;
    public boolean zoomed() { return zoom != 1 || tx != 0 || ty != 0; }
    public void resetView() { zoom = 1; tx = 0; ty = 0; if (!Double.isNaN(turn)) tilt.ang = turn; invalidate(); }
    private void zoomBy(float k, float fx, float fy) {
        float nz = Math.max(1f, Math.min(12f, zoom * k)); k = nz / zoom; zoom = nz;
        tx = (tx - fx) * k + fx; ty = (ty - fy) * k + fy;
        if (zoom == 1f) { tx = 0; ty = 0; }
        invalidate();
    }
    private float sx(double x) { return ox + (float) ((x - minX) * scale); }
    private float sy(double y) { return oy + (float) ((maxY - y) * scale); } // y up in the robot, down on screen
    private double[] world(float px, float py) { float[] q = tilt.back(px, py); float x = q[0], y = q[1]; return new double[]{minX + (x - ox) / scale, maxY - (y - oy) / scale}; }

    @Override protected void onDraw(Canvas c) {
        if (trail == null) return;
        step();
        if (!dragging) fit();
        double e = tilt.f;
        if (e < 1) { // dotted grid every 25 cm (or wider when zoomed out), only on the flat map
            float gs = (float) (0.25 * scale); while (gs < 14 * d) gs *= 2;
            p.setStyle(Paint.Style.FILL); p.setColor(DOT); p.setAlpha((int) (255 * (1 - e)));
            float gx0 = sx(Math.floor(minX)) % gs, gy0 = sy(Math.floor(minY)) % gs;
            for (float gx = gx0; gx < getWidth(); gx += gs) for (float gy = gy0; gy < getHeight(); gy += gs) c.drawCircle(gx, gy, 1.1f * d, p);
            p.setAlpha(255);
        }
        Matrix lie = new Matrix(); lie.setValues(tilt.matrix());
        c.save(); c.concat(lie); floor(c); c.restore();
        if (wallBmp != null) walls(c, lie, e);
        fences(c); furniture(c, e);
        for (double[] s : stuck) { // where it got stuck
            boolean many = s.length > 2 && s[2] >= 2; float[] q = tilt.to(sx(s[0]), sy(s[1]), 0);
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.CLAY); p.setAlpha(many ? 255 : 150); c.drawCircle(q[0], q[1], (many ? 8 : 4) * d, p); p.setAlpha(255);
            if (many) { p.setColor(Ui.ON); p.setTypeface(Ui.SANS_MED); p.setTextSize(10 * d); p.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf((int) s[2]), q[0], q[1] + 3.5f * d, p); }
        }
        labels(c);
        robot(c);
        if (box != null) { c.save(); c.concat(lie); drawBox(c); c.restore(); }
    }

    /** Everything painted on the floor. */
    private void floor(Canvas c) {
        if (planBmp != null) { p.setFilterBitmap(true); c.drawBitmap(planBmp, null, planRect(), p); }
        float cs = (float) (Trail.CELL * scale) + 0.6f;
        p.setStyle(Paint.Style.FILL);
        if (heat) {
            int max = Math.max(1, trail.maxVisits());
            for (java.util.Map.Entry<Integer, Integer> e : trail.visits.entrySet()) {
                int k = e.getKey(); float f = e.getValue() / (float) max;
                p.setColor(f < 0.34f ? 0xff27504a : f < 0.67f ? 0xff459a83 : Ui.SAGE);
                float x = sx(Trail.cx(k) * Trail.CELL), y = sy((Trail.cy(k) + 1) * Trail.CELL); c.drawRect(x, y, x + cs, y + cs, p);
            }
        } else if (planBmp == null && !foreign) {
            p.setColor(FLOOR);
            for (int k : trail.cells) { float x = sx(Trail.cx(k) * Trail.CELL), y = sy((Trail.cy(k) + 1) * Trail.CELL); c.drawRect(x, y, x + cs, y + cs, p); }
        }
        if (!heat) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeJoin(Paint.Join.ROUND); p.setStrokeCap(Paint.Cap.ROUND);
            float wide = (float) (0.3 * scale); // as wide as the robot
            long now = System.currentTimeMillis();
            if (other == null) for (int i = 0; i < runs.size(); i++) { // the newest on top, and the brightest
                float k = Say.fresh((now - runAt.get(i)) / 86400000.0); if (k <= 0) continue;
                p.setStrokeWidth(wide); p.setColor(mix(FLOOR, Ui.SAGE, 0.08f + 0.3f * k)); p.setAlpha(picked.isEmpty() ? 255 : 70); c.drawPath(line(runs.get(i), runs.get(i).size()), p);
            }
            java.util.List<double[]> shown = other != null ? other : state == 1 || state == 2 || runs.isEmpty() ? trail.path : runs.get(runs.size() - 1);
            if (shown.size() > 1) {
                double k = played(); Path pa; boolean lit = other != null || state == 1 || state == 2 || runs.isEmpty();
                if (k < 1) { double[] at = along(shown, k); pa = line(shown, (int) at[3] + 1); pa.lineTo(sx(at[0]), sy(at[1])); } else pa = line(shown, shown.size());
                p.setColor(Ui.SAGE);
                if (lit) { p.setStrokeWidth(wide); p.setAlpha(120); c.drawPath(pa, p); }
                p.setStrokeWidth(1.2f * d); p.setAlpha(lit ? 170 : 60); c.drawPath(pa, p); p.setAlpha(255);
            }
        }
        for (double[] g : gaps) { // what it missed
            RectF r = new RectF(sx(g[0]), sy(g[3]), sx(g[2]), sy(g[1]));
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.CLAY); p.setAlpha(60); c.drawRoundRect(r, 5 * d, 5 * d, p); p.setAlpha(255);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f * d); p.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0)); c.drawRoundRect(r, 5 * d, 5 * d, p); p.setPathEffect(null);
        }
        // saved zones
        for (int i = 0; zones != null && i < zones.length(); i++) {
            org.json.JSONObject z = zones.optJSONObject(i); if (hidden(z)) continue;
            RectF r = new RectF(sx(z.optDouble("a")), sy(z.optDouble("d")), sx(z.optDouble("c")), sy(z.optDouble("b")));
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f * d); p.setColor(Ui.SAGE); p.setAlpha(170);
            p.setPathEffect(new DashPathEffect(new float[]{6 * d, 4 * d}, 0)); c.drawRoundRect(r, 5 * d, 5 * d, p); p.setPathEffect(null); p.setAlpha(255);
        }
        // no-go areas
        for (int i = 0; walls != null && i < walls.length(); i++) {
            org.json.JSONObject w = walls.optJSONObject(i); if (w == boxObj || w.optInt("kind") == WALL) continue;
            RectF r = new RectF(sx(w.optDouble("a")), sy(w.optDouble("d")), sx(w.optDouble("c")), sy(w.optDouble("b")));
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.CLAY); p.setAlpha(70); c.drawRect(r, p); p.setAlpha(255);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); c.drawRect(r, p);
        }
        if (spot != null) {
            float half = (float) (0.75 * scale); p.setStyle(Paint.Style.FILL); p.setColor(Ui.SAGE); p.setAlpha(90);
            c.drawRoundRect(new RectF(sx(spot[0]) - half, sy(spot[1]) - half, sx(spot[0]) + half, sy(spot[1]) + half), 6 * d, 6 * d, p);
            p.setAlpha(255); c.drawCircle(sx(spot[0]), sy(spot[1]), 5 * d, p);
        }
    }
    private RectF planRect() { return new RectF(sx(Plan.toM(pMinX) - offX), sy(Plan.toM(pMaxY + 1) - offY), sx(Plan.toM(pMaxX + 1) - offX), sy(Plan.toM(pMinY) - offY)); }
    private boolean hidden(org.json.JSONObject z) { return z == boxObj || boxObj != null && boxKind == NAMED && z.optLong("id") == boxObj.optLong("id"); }

    /** The walls, built like a stack of paper: the same outline again and again, each a little higher. */
    private void walls(Canvas c, Matrix lie, double e) {
        float tall = (float) (WALL_M * scale * e); int n = Math.min(48, (int) Math.ceil(tall / (1.5f * d)));
        Paint w = new Paint(); w.setFilterBitmap(true); RectF r = planRect();
        for (int i = 0; i <= n; i++) {
            float k = n == 0 ? 1 : i / (float) n;
            w.setColorFilter(new PorterDuffColorFilter(i == n ? WALL_TOP : mix(WALL_LOW, WALL_HIGH, k), PorterDuff.Mode.SRC_IN));
            c.save(); c.translate(0, -tall * k); c.concat(lie); c.drawBitmap(wallBmp, null, r, w); c.restore();
        }
    }
    static int mix(int a, int b, float k) {
        int o = 0xff; for (int sh = 16; sh >= 0; sh -= 8) { int x = a >> sh & 0xff, y = b >> sh & 0xff; o = o << 8 | Math.round(x + (y - x) * k) & 0xff; }
        return o;
    }
    private void furniture(Canvas c, double e) {
        if (furniture == null || heat) return;
        java.util.List<org.json.JSONObject> l = new java.util.ArrayList<>(); for (int i = 0; i < furniture.length(); i++) l.add(furniture.optJSONObject(i));
        java.util.function.ToDoubleFunction<org.json.JSONObject> far = o -> { double[] b = o == boxObj && box != null ? box : boxOf(o); return tilt.to(sx((b[0] + b[2]) / 2), sy((b[1] + b[3]) / 2), 0)[1]; };
        l.sort(java.util.Comparator.comparingDouble(far));
        for (org.json.JSONObject o : l) { double[] b = o == boxObj && box != null ? box : boxOf(o); Furniture.draw(c, p, tilt, o.optString("furn"), o.optInt("dir"), sx(b[0]), sy(b[3]), sx(b[2]), sy(b[1]), (float) scale); }
    }
    /** Virtual walls: a line on the flat map, a see-through fence in 3D. */
    private void fences(Canvas c) {
        float tall = (float) (WALL_M * scale);
        for (int i = 0; walls != null && i < walls.length(); i++) {
            org.json.JSONObject w = walls.optJSONObject(i); if (w == boxObj || w.optInt("kind") != WALL) continue;
            float x1 = sx(w.optDouble("x1")), y1 = sy(w.optDouble("y1")), x2 = sx(w.optDouble("x2")), y2 = sy(w.optDouble("y2"));
            float[] a = tilt.to(x1, y1, 0), b = tilt.to(x2, y2, 0), g = tilt.to(x2, y2, tall), h = tilt.to(x1, y1, tall);
            Path q = new Path(); q.moveTo(a[0], a[1]); q.lineTo(b[0], b[1]); q.lineTo(g[0], g[1]); q.lineTo(h[0], h[1]); q.close();
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.CLAY); p.setAlpha(80); c.drawPath(q, p); p.setAlpha(255);
            p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(3 * d); c.drawLine(h[0], h[1], g[0], g[1], p);
        }
    }

    /** Names of rooms and zones, upright and never on top of each other. */
    private void labels(Canvas c) {
        java.util.List<float[]> taken = new java.util.ArrayList<>();
        if (plan != null) for (java.util.Map.Entry<Integer, int[]> e : centers.entrySet()) {
            int[] b = plan.boxes.get(e.getKey()), m = e.getValue(); if (m == null || (b[2] - b[0]) * (b[3] - b[1]) < 400) continue;
            float[] q = tilt.to(sx(Plan.toM(m[0] + 0.5) - offX), sy(Plan.toM(m[1] + 0.5) - offY), 0); int at = picked.indexOf(e.getKey());
            label(c, taken, (at < 0 ? "" : at + 1 + "  ·  ") + plan.name(e.getKey()), q[0], q[1], at < 0 ? Ui.INK : Ui.SAGE);
        }
        for (int i = 0; zones != null && i < zones.length(); i++) {
            org.json.JSONObject z = zones.optJSONObject(i); if (hidden(z)) continue;
            float[] q = tilt.to(sx((z.optDouble("a") + z.optDouble("c")) / 2), sy(z.optDouble("b")), 0); label(c, taken, z.optString("name"), q[0], q[1], Ui.SAGE);
        }
    }
    private void label(Canvas c, java.util.List<float[]> taken, String t, float x, float y, int color) {
        p.setTextSize(12 * d); p.setTypeface(Ui.SANS_MED); p.setTextAlign(Paint.Align.CENTER);
        float w = p.measureText(t) / 2 + 8 * d; float[] r = place(taken, new float[]{x - w, y - 11 * d, x + w, y + 11 * d}, 6 * d);
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.BG); p.setAlpha(190); c.drawRoundRect(new RectF(r[0], r[1], r[2], r[3]), 11 * d, 11 * d, p); p.setAlpha(255);
        p.setColor(color); c.drawText(t, x, (r[1] + r[3]) / 2 + 4.3f * d, p);
    }

    /** The dock and the robot, always in sight even behind a wall. */
    private void robot(Canvas c) {
        double[] again = other != null && playAt != 0 ? along(other, played()) : null; // replaying a cleaning
        boolean docked = again == null && (state == 3 || state == 0 && trail.robot == null); float ty = (float) tilt.ty(), e = (float) tilt.f;
        float[] dk = tilt.to(sx(0), sy(0), 0); float dx = dk[0], dy = dk[1] + (docked ? 15 * d : 0);
        if (!foreign && (plan == null || plan.tag != Maps.NEW || plan.dock != null)) { // a new scan may not know where the dock is
        p.setStyle(Paint.Style.FILL); p.setColor(0xff3fae6a);
        c.drawRoundRect(new RectF(dx - 11 * d, dy - 8 * d, dx + 11 * d, dy + 8 * d), 5 * d, 5 * d, p);
        Path bolt = new Path(); bolt.moveTo(dx + 1.5f * d, dy - 5.5f * d); bolt.lineTo(dx - 3.5f * d, dy + 0.8f * d); bolt.lineTo(dx - 0.2f * d, dy + 0.8f * d);
        bolt.lineTo(dx - 1.5f * d, dy + 5.5f * d); bolt.lineTo(dx + 3.5f * d, dy - 0.8f * d); bolt.lineTo(dx + 0.2f * d, dy - 0.8f * d); bolt.close();
        p.setColor(Color.WHITE); c.drawPath(bolt, p);
        }
        if (foreign && again == null) return;

        // at the dock when we don't know where it is
        double[] rp = again != null ? again : trail.robot != null && !docked ? trail.robot : plan != null && plan.robot != null && !docked ? new double[]{plan.robot[0] - offX, plan.robot[1] - offY, plan.robot[2]} : new double[]{0, 0, 90};
        float R = Math.max(12 * d, (float) (0.17 * scale)), tall = R * 0.5f * e;
        float[] at = tilt.to(sx(rp[0]), sy(rp[1]), 0); float rx = at[0], ry = at[1] - (docked ? 4 * d : 0);
        if (state == 1 || state == 2) { // pulse while it works
            float ph = (System.currentTimeMillis() % 1600) / 1600f, q = R + 18 * d * ph;
            p.setColor(Ui.SAGE); p.setAlpha((int) (120 * (1 - ph))); c.drawOval(new RectF(rx - q, ry - q * ty, rx + q, ry + q * ty), p); p.setAlpha(255);
            postInvalidateDelayed(40);
        }
        p.setColor(0xff8fa5a6); // its side
        for (float z = 0; z < tall; z += 1.5f * d) c.drawOval(new RectF(rx - R, ry - z - R * ty, rx + R, ry - z + R * ty), p);
        ry -= tall;
        p.setColor(Color.WHITE); c.drawOval(new RectF(rx - R, ry - R * ty, rx + R, ry + R * ty), p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.2f * d); p.setColor(0xffc3d2d2); float in = R * 0.84f; c.drawOval(new RectF(rx - in, ry - in * ty, rx + in, ry + in * ty), p);
        double hd = Math.toRadians((rp.length > 2 ? rp[2] : 90) - tilt.ang * tilt.f);
        float hx = (float) Math.cos(hd), hy = (float) -Math.sin(hd) * ty, tr = R * 0.36f;
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.BG); // lidar turret
        float cx = rx - hx * R * 0.2f, cy = ry - hy * R * 0.2f; c.drawOval(new RectF(cx - tr, cy - tr * ty, cx + tr, cy + tr * ty), p);
        p.setColor(state == 1 || state == 2 ? 0xff1fa97c : 0xff9aa39e); c.drawCircle(rx + hx * R * 0.63f, ry + hy * R * 0.63f, R * 0.14f, p); // front light
    }

    private void drawBox(Canvas c) {
        boolean stop = boxKind == WALL || boxKind == NOGO; int col = stop ? Ui.CLAY : Ui.SAGE;
        float x1 = sx(box[0]), y1 = sy(box[1]), x2 = sx(box[2]), y2 = sy(box[3]);
        p.setStrokeCap(Paint.Cap.ROUND); p.setColor(col);
        if (boxKind == WALL) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(5 * d); c.drawLine(x1, y1, x2, y2, p); }
        else {
            RectF r = new RectF(x1, y2, x2, y1);
            p.setStyle(Paint.Style.FILL); p.setAlpha(60); c.drawRoundRect(r, 5 * d, 5 * d, p); p.setAlpha(255);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * d); c.drawRoundRect(r, 5 * d, 5 * d, p);
        }
        if (adjustable()) for (float[] h : handles()) {
            p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE); p.setShadowLayer(3 * d, 0, d, 0x40000000); c.drawCircle(h[0], h[1], 8 * d, p); p.clearShadowLayer();
            p.setColor(col); c.drawCircle(h[0], h[1], 5 * d, p);
        }
        // name and size on a chip above it
        String t = sizeText(); if (boxObj != null && boxKind >= NAMED) t = (boxKind == FURN ? Furniture.name(boxObj.optString("furn")) : boxObj.optString("name")) + "  ·  " + t;
        p.setTypeface(Ui.SANS_MED); p.setTextSize(12 * d); p.setTextAlign(Paint.Align.CENTER);
        float w = p.measureText(t) / 2 + 9 * d, cx = Math.max(w + 4 * d, Math.min(getWidth() - w - 4 * d, (x1 + x2) / 2)), cy = Math.min(y1, y2) - 26 * d;
        p.setStyle(Paint.Style.FILL); p.setColor(col); c.drawRoundRect(new RectF(cx - w, cy - 12 * d, cx + w, cy + 12 * d), 12 * d, 12 * d, p);
        p.setColor(Ui.ON); c.drawText(t, cx, cy + 4.3f * d, p);
    }
    public String sizeText() {
        java.util.Locale es = new java.util.Locale("es");
        return boxKind == WALL ? String.format(es, "%.1f m", Math.hypot(box[2] - box[0], box[3] - box[1])) : String.format(es, "%.1f × %.1f m", box[2] - box[0], box[3] - box[1]);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (trail == null) return false;
        // two fingers: pinch to zoom and drag to move, in any mode
        if (e.getPointerCount() >= 2) {
            float mx = (e.getX(0) + e.getX(1)) / 2, my = (e.getY(0) + e.getY(1)) / 2, dist = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
            if (!gesture || e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
                gesture = true;
                if (dragging) { dragging = false; box = grabBox; writeBack(); } // it was a pinch, not a drag
                grab = -1; panning = false;
                lastDist = dist; lastMx = mx; lastMy = my; return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                tx += mx - lastMx; ty += my - lastMy;
                if (lastDist > 10 * d) zoomBy(dist / lastDist, mx, my);
                lastDist = dist; lastMx = mx; lastMy = my; invalidate();
            }
            return true;
        }
        if (gesture) { // the last finger of a pinch: wait for it to lift
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { gesture = false; touching = false; }
            return true;
        }
        if (panning && turning && e.getActionMasked() == MotionEvent.ACTION_MOVE) { // the side of the house under the finger follows it
            tilt.ang -= (e.getX() - lastX) / d * 0.45 * side; lastX = e.getX(); lastY = e.getY(); invalidate(); return true;
        }
        if (panning && e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            tx += e.getX() - lastX; ty += e.getY() - lastY; lastX = e.getX(); lastY = e.getY(); invalidate(); return true;
        }
        if (panning && (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL)) { panning = false; touching = false; return true; }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true; gesture = panning = dragging = false;
                downX = e.getX(); downY = e.getY(); downAt = e.getEventTime();
                grab = grabAt(downX, downY); grabBox = box == null ? null : box.clone();
                if (listener != null) listener.touched();
                return true;
            case MotionEvent.ACTION_MOVE: {
                float mx = e.getX() - downX, my = e.getY() - downY;
                if (!dragging && Math.hypot(mx, my) > (grab >= 0 ? 4 : 10) * d) {
                    if (grab >= 0) dragging = true; else { panning = true; turning = tilt.f > 0.5; side = downY < tilt.hy ? -1 : 1; lastX = e.getX(); lastY = e.getY(); }
                }
                if (dragging) { double[] n = dragged(grabBox, boxKind, grab, mx / scale, -my / scale); if (n != null) { box = n; invalidate(); } }
                return true;
            }
            case MotionEvent.ACTION_UP:
                touching = false;
                if (dragging) { dragging = false; writeBack(); invalidate(); if (listener != null) listener.changed(); return true; }
                if (e.getEventTime() - downAt < 400 && listener != null) tap(e.getX(), e.getY(), e.getEventTime());
                return true;
            case MotionEvent.ACTION_CANCEL:
                touching = false; if (dragging) { dragging = false; box = grabBox; invalidate(); } return true;
        }
        return false;
    }

    /** A zone bigger than the room under the finger would never let anyone pick that room. */
    static boolean covers(double[] zone, int[] room) {
        double cell = Plan.toM(1) - Plan.toM(0);
        return Math.abs((zone[2] - zone[0]) * (zone[3] - zone[1])) > (room[2] - room[0] + 1) * (room[3] - room[1] + 1) * cell * cell;
    }
    private void tap(float x, float y, long now) {
        if (pick == 1) { spot = world(x, y); invalidate(); listener.spot(spot[0], spot[1]); return; }
        if (pick == 2) return;
        if (edit) { if (grab < 0) { float[] f = tilt.back(x, y); listener.selected(itemAt(f[0], f[1])); } return; }
        if (now - lastTap < 300) { // double tap: zoom in there, or back to the whole house
            lastTap = 0; removeCallbacks(pendingTap);
            if (zoomed()) resetView(); else zoomBy(2.5f, x, y);
            return;
        }
        lastTap = now;
        float[] q = tilt.back(x, y); org.json.JSONObject at = itemAt(q[0], q[1]); double[] w = world(x, y); int room = roomAt(w[0], w[1]);
        org.json.JSONObject o = at != null && room >= 0 && covers(boxOf(at), plan.boxes.get(room)) ? null : at;
        boolean choosing = !picked.isEmpty(); // with rooms already chosen, a tap adds or removes rooms and nothing else
        pendingTap = o != null && !choosing ? () -> listener.selected(o) : room >= 0 ? () -> listener.room(room) : null;
        if (pendingTap != null) postDelayed(pendingTap, 310); // wait: it may be a double tap
    }
}
