package com.lumacontrol.filtro;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Small effects drawn by hand (no libraries). With Android's animations switched off everything stays still. */
final class Fx {
    private Fx() { }
    static boolean moves() { return ValueAnimator.areAnimatorsEnabled(); }
    private static int alpha(int color, float a) { return color & 0xFFFFFF | Math.round(Math.max(0, Math.min(1, a)) * 255) << 24; }

    // ---------- a ball of dots that turns while something thinks ----------
    static final class Orb extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final int a, b;
        Orb(Context c, int from, int to) { super(c); a = from; b = to; }
        private int mix(float k) { return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * k), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * k), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k)); }
        @Override protected void onDraw(Canvas c) {
            float t = moves() ? android.os.SystemClock.uptimeMillis() % 3600_000 / 1000f : 1, w = getWidth(), h = getHeight(), R = Math.min(w, h) * .38f;
            p.setShader(new RadialGradient(w / 2, h / 2, R * 1.3f, alpha(b, .35f), alpha(b, 0), Shader.TileMode.CLAMP)); c.drawCircle(w / 2, h / 2, R * 1.3f, p); p.setShader(null);
            for (int i = 0; i < 150; i++) {
                double y = 1 - 2 * (i + .5) / 150, q = Math.sqrt(1 - y * y), f = i * 2.39996 + t * .9;
                float wave = 1 + .1f * (float) Math.sin(t * 2.6 + y * 4 + i % 3), x = (float) (Math.cos(f) * q) * wave, z = (float) (Math.sin(f) * q) * wave;
                float tilt = .4f, yy = (float) y * wave * (float) Math.cos(tilt) - z * (float) Math.sin(tilt), zz = (float) y * wave * (float) Math.sin(tilt) + z * (float) Math.cos(tilt), near = (zz + 1.1f) / 2.2f;
                p.setColor(alpha(mix((float) (y + 1) / 2), .2f + .8f * near)); c.drawCircle(w / 2 + x * R, h / 2 + yy * R, R * (.014f + .034f * near), p);
            }
            if (moves() && isShown()) postInvalidateOnAnimation();
        }
    }
}
