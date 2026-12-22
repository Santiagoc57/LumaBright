package com.lumacontrol.clima;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** Living background: sky colours follow the weather and the time of day; rain, snow, stars, sun glow or drifting clouds on top. */
public class SkyView extends View {
    static final int CLEAR = 0, CLOUDY = 1, RAIN = 2, STORM = 3, SNOW = 4, FOG = 5;
    private int kind = CLEAR; private boolean day = true; private int hour = 12;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random(7);
    private float[] px = new float[0], py = new float[0], ps = new float[0];
    private long last = 0, flashAt = 0;
    private Shader sky; private int w, h;

    public SkyView(Context c) { super(c); }

    public void set(int weatherCode, boolean isDay, int hourOfDay) {
        kind = weatherCode >= 95 ? STORM : (weatherCode >= 51 && weatherCode <= 67 || weatherCode >= 80 && weatherCode <= 82) ? RAIN
            : (weatherCode >= 71 && weatherCode <= 77 || weatherCode == 85 || weatherCode == 86) ? SNOW
            : (weatherCode == 45 || weatherCode == 48) ? FOG : weatherCode >= 2 ? CLOUDY : CLEAR;
        day = isDay; hour = hourOfDay; sky = null;
        int n = kind == RAIN ? 110 : kind == STORM ? 160 : kind == SNOW ? 70 : kind == CLEAR && !day ? 80 : kind == CLOUDY ? 6 : 0;
        px = new float[n]; py = new float[n]; ps = new float[n];
        for (int i = 0; i < n; i++) { px[i] = rnd.nextFloat(); py[i] = rnd.nextFloat(); ps[i] = .4f + rnd.nextFloat() * .6f; }
        invalidate();
    }

    /** Top / bottom colours of the sky. */
    private int[] colours() {
        boolean dawn = day && (hour < 8), dusk = day && hour >= 17;
        switch (kind) {
            case STORM: return new int[]{0xff23262f, 0xff3a3f4c, 0xff15171c};
            case RAIN: return day ? new int[]{0xff3c5266, 0xff5d7184, 0xff1d2731} : new int[]{0xff141c26, 0xff222d3a, 0xff0b0f14};
            case SNOW: return day ? new int[]{0xff7f97ad, 0xffb7c6d4, 0xff4f6275} : new int[]{0xff1c2633, 0xff2f3c4c, 0xff10151c};
            case FOG: return day ? new int[]{0xff8a96a0, 0xffaab3ba, 0xff4d555c} : new int[]{0xff2a3036, 0xff3a4148, 0xff15181b};
            case CLOUDY: return !day ? new int[]{0xff151d2a, 0xff283446, 0xff0c1118} : dusk ? new int[]{0xff4a4f6e, 0xffb07a6a, 0xff2a2c3c} : new int[]{0xff4f7192, 0xff7d98b0, 0xff223444};
            default:
                if (!day) return new int[]{0xff060b1d, 0xff15204a, 0xff070912};
                if (dawn) return new int[]{0xff3d5f9a, 0xfff2a679, 0xff2b2f4f};
                if (dusk) return new int[]{0xff2e3d75, 0xffe9875e, 0xff2a1d33};
                return new int[]{0xff2f7ed8, 0xff69b2ee, 0xff1f4d80};
        }
    }

    @Override protected void onSizeChanged(int nw, int nh, int ow, int oh) { w = nw; h = nh; sky = null; }

    @Override protected void onDraw(Canvas c) {
        if (sky == null && h > 0) { int[] k = colours(); sky = new LinearGradient(0, 0, 0, h, k, new float[]{0, .45f, 1}, Shader.TileMode.CLAMP); }
        p.setShader(sky); p.setStyle(Paint.Style.FILL); c.drawRect(0, 0, w, h, p); p.setShader(null);
        long now = System.currentTimeMillis(); float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1000f); last = now;
        float dens = getResources().getDisplayMetrics().density;
        boolean anim = true;
        switch (kind) {
            case RAIN: case STORM: {
                p.setColor(0x55cfe3ff); p.setStrokeWidth(1.4f * dens); p.setStrokeCap(Paint.Cap.ROUND);
                for (int i = 0; i < px.length; i++) {
                    py[i] += dt * (1.1f + ps[i]) * (kind == STORM ? 1.4f : 1f); if (py[i] > 1.05f) { py[i] = -.05f; px[i] = rnd.nextFloat(); }
                    float x = px[i] * w, y = py[i] * h, len = (14 + 14 * ps[i]) * dens;
                    c.drawLine(x, y, x - len * .18f, y + len, p);
                }
                if (kind == STORM) {
                    if (now - flashAt > 6000 && rnd.nextFloat() < dt * .25f) flashAt = now;
                    long f = now - flashAt;
                    if (f < 350) { p.setColor(Color.argb((int) (90 * (1 - f / 350f)), 255, 255, 255)); c.drawRect(0, 0, w, h, p); }
                }
                break;
            }
            case SNOW: {
                p.setColor(0xaaffffff);
                for (int i = 0; i < px.length; i++) {
                    py[i] += dt * .12f * (.5f + ps[i]); px[i] += (float) Math.sin(now / 900.0 + i) * dt * .02f;
                    if (py[i] > 1.03f) { py[i] = -.03f; px[i] = rnd.nextFloat(); }
                    c.drawCircle(px[i] * w, py[i] * h, (1.5f + 2.5f * ps[i]) * dens, p);
                }
                break;
            }
            case CLEAR: {
                if (day) {
                    float r = Math.min(w, h) * .55f, cx = w * .85f, cy = h * .06f;
                    float pulse = 1 + .04f * (float) Math.sin(now / 1600.0);
                    p.setShader(new RadialGradient(cx, cy, r * pulse, new int[]{0x66fff3c4, 0x22ffd27a, 0x00ffd27a}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
                    c.drawCircle(cx, cy, r * pulse, p); p.setShader(null);
                } else {
                    for (int i = 0; i < px.length; i++) {
                        int a = (int) (80 + 150 * (.5 + .5 * Math.sin(now / (700.0 + 500 * ps[i]) + i)));
                        p.setColor(Color.argb(a, 255, 255, 255));
                        c.drawCircle(px[i] * w, py[i] * h * .6f, (.6f + 1.2f * ps[i]) * dens, p);
                    }
                }
                break;
            }
            case CLOUDY: case FOG: {
                for (int i = 0; i < px.length; i++) {
                    px[i] += dt * .006f * (.5f + ps[i]); if (px[i] > 1.3f) px[i] = -.3f;
                    float cx = px[i] * w, cy = (kind == FOG ? .2f + py[i] * .7f : py[i] * .35f) * h, r = (110 + 120 * ps[i]) * dens;
                    p.setShader(new RadialGradient(cx, cy, r, new int[]{day ? 0x30ffffff : 0x18ffffff, 0x00ffffff}, null, Shader.TileMode.CLAMP));
                    c.drawCircle(cx, cy, r, p); p.setShader(null);
                }
                break;
            }
            default: anim = false;
        }
        if (!anim || !isShown()) return;
        // rain, snow and lightning move fast; stars, clouds and the sun's glow look the same at 25 frames a second and spare the battery
        if (kind == RAIN || kind == STORM || kind == SNOW) postInvalidateOnAnimation();
        else { removeCallbacks(again); postDelayed(again, 40); }
    }
    private final Runnable again = this::invalidate;
    @Override protected void onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow(); }
}
