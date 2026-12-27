package com.lumacontrol.android;

import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;

/**
 * The top strip (see PanelService.addEdge) plus a screenshot: hold a finger on the front camera for a second.
 * A ring fills around the hole meanwhile. It only looks at touches the strip already gets; the camera is never used. Pref "camShot".
 */
final class CamHold extends View {
    static final int HOLD = 1000, QUIET = 200; // a swipe down that starts there shows no ring
    private final PanelService svc;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private long since;
    private float x, y;
    private boolean mine, shot; // this touch began on the camera; its picture is already asked for
    private final Runnable shoot = this::shoot;

    CamHold(PanelService s) {
        super(s); svc = s;
        ring.setStyle(Paint.Style.STROKE); ring.setStrokeCap(Paint.Cap.ROUND); ring.setStrokeWidth(dp(3));
    }
    private float dp(float n) { return n * getResources().getDisplayMetrics().density; }

    /** The hole of the camera at the top of the screen, or null (none, or the phone lies on its side). */
    private Rect hole() {
        if (Build.VERSION.SDK_INT < 29) return null;
        Display d = svc.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        DisplayCutout c = d == null ? null : d.getCutout();
        Rect r = c == null ? null : c.getBoundingRectTop();
        return r == null || r.isEmpty() ? null : r;
    }

    void down(MotionEvent e) {
        stop();
        if (!Extras.prefs(svc).getBoolean("camShot", false)) return;
        Rect r = hole();
        if (r == null) return;
        x = e.getRawX(); y = e.getRawY();
        float near = dp(16);
        if (x < r.left - near || x > r.right + near || y > r.bottom + near) return;
        int[] at = new int[2]; getLocationOnScreen(at);
        float rad = Math.min(r.width(), r.height()) / 2f + dp(1), cx = r.exactCenterX() - at[0], cy = r.bottom - Math.min(r.width(), r.height()) / 2f - at[1];
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        ring.setColor(PanelService.accent(svc));
        mine = true;
        since = SystemClock.uptimeMillis();
        h.postDelayed(shoot, HOLD);
        invalidate();
    }
    /**
     * True while the finger belongs to the camera, so the panel must not start opening (it would blur the picture).
     * A resting finger trembles: only a clear swipe lets go, and nothing does once the picture is asked for.
     */
    boolean holds(MotionEvent e) {
        if (!mine || shot) return mine;
        if (Math.hypot(e.getRawX() - x, e.getRawY() - y) <= dp(SystemClock.uptimeMillis() - since > QUIET ? 48 : 28)) return true;
        stop();
        return false;
    }
    void stop() { mine = shot = false; clear(); }
    private void clear() { h.removeCallbacks(shoot); if (since > 0) { since = 0; invalidate(); } }

    private void shoot() {
        shot = true;
        clear();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        Extras.screenshot(svc, 150); // the ring is gone by then
    }

    @Override protected void onDraw(Canvas c) {
        if (since == 0) return;
        float t = (SystemClock.uptimeMillis() - since - QUIET) / (float) (HOLD - QUIET);
        if (t > 0) c.drawArc(oval, -90, 360 * Math.min(1, t), false, ring);
        postInvalidateOnAnimation();
    }
    @Override protected void onDetachedFromWindow() { stop(); super.onDetachedFromWindow(); }
}
