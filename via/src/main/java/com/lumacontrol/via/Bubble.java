package com.lumacontrol.via;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Floating speed bubble over Maps: speed in the circle, the camera limit in a small red sign. Draggable; position is remembered. */
class Bubble {
    private static FrameLayout v; private static TextView speed, limit;
    static void show(Context c) {
        if (v != null || !Cams.prefs(c).getBoolean("bubble", true) || !Settings.canDrawOverlays(c)) return;
        float d = c.getResources().getDisplayMetrics().density;
        WindowManager wm = c.getSystemService(WindowManager.class);
        v = new FrameLayout(c);
        speed = new TextView(c); speed.setTextColor(0xffffffff); speed.setTextSize(22); speed.setGravity(Gravity.CENTER);
        speed.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(0xee000000); g.setStroke((int) (3 * d), 0xffffc857); speed.setBackground(g);
        v.addView(speed, new FrameLayout.LayoutParams((int) (64 * d), (int) (64 * d), Gravity.BOTTOM | Gravity.START));
        limit = new TextView(c); limit.setTextColor(0xff000000); limit.setTextSize(12); limit.setGravity(Gravity.CENTER); limit.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable s = new GradientDrawable(); s.setShape(GradientDrawable.OVAL); s.setColor(0xffffffff); s.setStroke((int) (3 * d), 0xffe24b4a); limit.setBackground(s);
        v.addView(limit, new FrameLayout.LayoutParams((int) (30 * d), (int) (30 * d), Gravity.TOP | Gravity.END));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams((int) (80 * d), (int) (80 * d), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = Cams.prefs(c).getInt("bx", (int) (12 * d)); lp.y = Cams.prefs(c).getInt("by_", (int) (300 * d));
        v.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            @Override public boolean onTouch(View w, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; moved = false; return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawX() - sx) + Math.abs(e.getRawY() - sy) > 12) moved = true;
                        lp.x = ox + (int) (e.getRawX() - sx); lp.y = oy + (int) (e.getRawY() - sy); try { wm.updateViewLayout(v, lp); } catch (Exception ignored) {} return true;
                    case MotionEvent.ACTION_UP:
                        if (moved) Cams.prefs(c).edit().putInt("bx", lp.x).putInt("by_", lp.y).apply();
                        else c.startActivity(new android.content.Intent(c, MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                        return true;
                }
                return false;
            }
        });
        try { wm.addView(v, lp); } catch (Exception e) { v = null; return; }
        update(0, 0, false);
    }
    static void update(int kmh, int lim, boolean over) {
        if (v == null) return;
        speed.setText(String.valueOf(kmh)); speed.setTextColor(over ? 0xffff6b6b : 0xffffffff);
        limit.setVisibility(lim > 0 ? View.VISIBLE : View.GONE); limit.setText(String.valueOf(lim));
    }
    static void hide(Context c) {
        if (v == null) return;
        try { c.getSystemService(WindowManager.class).removeView(v); } catch (Exception ignored) {}
        v = null;
    }
}
