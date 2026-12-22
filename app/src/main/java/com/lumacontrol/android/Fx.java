package com.lumacontrol.android;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Small effects drawn by hand (no libraries). With Android's animations switched off everything stays still. */
final class Fx {
    private Fx() { }
    static boolean moves() { return ValueAnimator.areAnimatorsEnabled(); }
    private static float dp(View v) { return v.getResources().getDisplayMetrics().density; }
    private static int alpha(int color, float a) { return color & 0xFFFFFF | Math.round(Math.max(0, Math.min(1, a)) * 255) << 24; }

    // ---------- a glow whose size says how much ----------
    static final class Glow extends Drawable {
        private final View v; private final int color; private float now, to; private final float r; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path clip = new Path();
        Glow(View v, int color, float radiusDp) { this.v = v; this.color = color; r = radiusDp; }
        void level(float k) { if (to == k) return; to = k; if (!moves()) { now = k; } invalidateSelf(); }
        @Override public void draw(Canvas c) {
            now += (to - now) * .14f; Rect b = getBounds(); float d = dp(v), R = (50 + 230 * now) * d, x = b.right - 38 * d, y = b.top + 34 * d;
            clip.reset(); clip.addRoundRect(new RectF(b), r * d, r * d, Path.Direction.CW); c.save(); c.clipPath(clip);
            p.setShader(new RadialGradient(x, y, R, new int[]{alpha(color, .25f + .5f * now), alpha(color, .16f * now + .04f), alpha(color, 0)}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP)); c.drawCircle(x, y, R, p); p.setShader(null);
            p.setColor(alpha(color, .5f + .5f * now)); c.drawCircle(x, y, (6 + 6 * now) * d, p); p.setStrokeWidth(2.5f * d); p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < 8; i++) { double an = i * Math.PI / 4 + now * 1.6; float f = (10 + 8 * now) * d, h = f + (2 + 5 * now) * d; c.drawLine(x + (float) Math.cos(an) * f, y + (float) Math.sin(an) * f, x + (float) Math.cos(an) * h, y + (float) Math.sin(an) * h, p); }
            c.restore(); if (Math.abs(to - now) > .003f) v.postInvalidateOnAnimation();
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
