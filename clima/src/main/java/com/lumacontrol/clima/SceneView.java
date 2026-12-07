package com.lumacontrol.clima;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Calendar;
import java.util.Random;

/**
 * A calm painted landscape for the alarm screen, matched to the hour: dawn, morning, midday, sunset, dusk or night.
 * Layered mountains, the sun (or moon and stars), drifting clouds, and a sun that slowly rises while the alarm rings.
 */
public class SceneView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(11);
    private final float[] sx = new float[90], sy = new float[90], ss = new float[90];
    private final long born = System.currentTimeMillis();
    private int[] sky; private int[] hills; private int sunColor; private float sunY; private boolean night, moon;

    public SceneView(Context c) { super(c); for (int i = 0; i < sx.length; i++) { sx[i] = rnd.nextFloat(); sy[i] = rnd.nextFloat() * .55f; ss[i] = rnd.nextFloat(); } setHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY) + Calendar.getInstance().get(Calendar.MINUTE) / 60f); }

    /** Greeting for the hour, shown above the clock. */
    public static String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h < 5 ? "Buenas noches" : h < 12 ? "Buenos días" : h < 19 ? "Buenas tardes" : "Buenas noches";
    }

    void setHour(float h) {
        night = false; moon = false;
        if (h >= 5 && h < 7) { sky = new int[]{0xff2b3a67, 0xff8a6fa8, 0xfff6a96b}; hills = new int[]{0xff6b5b8c, 0xff4a3f6b, 0xff2c2547}; sunColor = 0xffffc58a; sunY = .62f; }
        else if (h >= 7 && h < 11) { sky = new int[]{0xff3f86d6, 0xff86bfe8, 0xffd8eef7}; hills = new int[]{0xff7fa7b8, 0xff4f7a6a, 0xff2d4d3f}; sunColor = 0xfffff1c4; sunY = .56f; }
        else if (h >= 11 && h < 16) { sky = new int[]{0xff2a74d0, 0xff6fb3ea, 0xffbfe2f6}; hills = new int[]{0xff88aec0, 0xff4e8063, 0xff2a5238}; sunColor = 0xfffffbe6; sunY = .54f; }
        else if (h >= 16 && h < 18.6f) { sky = new int[]{0xff3a2d6b, 0xffd8637a, 0xffffb36b}; hills = new int[]{0xff8a4f6e, 0xff55325a, 0xff2a1a35}; sunColor = 0xffffd08a; sunY = .6f; }
        else if (h >= 18.6f && h < 20) { sky = new int[]{0xff141e3c, 0xff5a4a8a, 0xffd07a86}; hills = new int[]{0xff4a3d6a, 0xff2e2648, 0xff17132a}; sunColor = 0xffffb38a; sunY = .72f; }
        else { sky = new int[]{0xff04081a, 0xff10193d, 0xff24305e}; hills = new int[]{0xff1e2748, 0xff141a33, 0xff0a0d1c}; sunColor = 0xfff1f0e6; sunY = .55f; night = true; moon = true; }
        invalidate();
    }

    private void ridge(Canvas c, float base, float amp, float f1, float f2, float phase, int color, float w, float h) {
        Path path = new Path(); path.moveTo(0, h);
        for (int x = 0; x <= w; x += 6) {
            float t = x / w;
            float y = base - amp * (float) (0.55 * Math.sin(t * f1 + phase) + 0.3 * Math.sin(t * f2 + phase * 2.1) + 0.15 * Math.sin(t * 23 + phase));
            path.lineTo(x, y * h);
        }
        path.lineTo(w, h); path.close();
        p.setShader(null); p.setColor(color); c.drawPath(path, p);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(); if (w == 0) return;
        float t = (System.currentTimeMillis() - born) / 1000f;
        p.setShader(new LinearGradient(0, 0, 0, h * .75f, sky, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p); p.setShader(null);
        if (night) for (int i = 0; i < sx.length; i++) {
            int a = (int) (90 + 160 * (.5 + .5 * Math.sin(t * (0.6 + ss[i]) + i)));
            p.setColor(Color.argb(a, 255, 255, 255)); c.drawCircle(sx[i] * w, sy[i] * h, (0.8f + 1.6f * ss[i]) * getResources().getDisplayMetrics().density, p);
        }
        // Sun / moon: rises a little while the alarm rings (first 60 s).
        float rise = Math.min(1f, t / 60f) * .06f;
        float cx = w * .74f, cy = h * (sunY - rise), r = w * (moon ? .07f : .1f);
        p.setShader(new RadialGradient(cx, cy, r * 5, new int[]{Color.argb(moon ? 70 : 150, Color.red(sunColor), Color.green(sunColor), Color.blue(sunColor)), 0}, null, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r * 5, p); p.setShader(null);
        p.setColor(sunColor); c.drawCircle(cx, cy, r, p);
        if (moon) { p.setColor(sky[1]); c.drawCircle(cx + r * .45f, cy - r * .25f, r * .85f, p); }
        // Soft drifting clouds.
        for (int i = 0; i < 4; i++) {
            float px = ((i * .31f + t * .004f * (1 + i * .3f)) % 1.4f - .2f) * w, py = h * (.12f + i * .08f), cr = w * (.18f + i * .04f);
            p.setShader(new RadialGradient(px, py, cr, new int[]{night ? 0x18ffffff : 0x40ffffff, 0}, null, Shader.TileMode.CLAMP));
            c.drawOval(px - cr, py - cr * .35f, px + cr, py + cr * .35f, p);
        }
        p.setShader(null);
        // Three mountain layers, far to near.
        ridge(c, .66f, .14f, 5.0f, 11f, 1.3f, hills[0], w, h);
        ridge(c, .74f, .12f, 3.4f, 9f, 4.1f, hills[1], w, h);
        ridge(c, .84f, .09f, 2.2f, 7f, 2.6f, hills[2], w, h);
        // Darken the bottom so buttons stay readable.
        p.setShader(new LinearGradient(0, h * .45f, 0, h, 0x00000000, 0xcc000000, Shader.TileMode.CLAMP)); c.drawRect(0, h * .45f, w, h, p); p.setShader(null);
        postInvalidateDelayed(50);
    }
}
