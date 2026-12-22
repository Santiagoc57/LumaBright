package com.lumacontrol.aspiradora;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** The robot seen from above, inside its battery ring. Spins a sweep while cleaning, breathes while charging. */
public class DialView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int battery = -1, mode; // 0 idle, 1 cleaning, 2 returning, 3 charging, 4 error, 5 offline
    private long t0 = System.currentTimeMillis();
    private final float d;

    public DialView(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; setLayerType(LAYER_TYPE_SOFTWARE, null); }

    public void set(int battery, int mode) {
        if (battery == this.battery && mode == this.mode) return;
        this.battery = battery; this.mode = mode; invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, R = Math.min(w, h) / 2 - 10 * d;
        float t = (System.currentTimeMillis() - t0) / 1000f;
        int accent = mode == 4 ? Ui.CLAY : battery >= 0 && battery < 20 ? Ui.CLAY : Ui.SAGE;

        // battery ring
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(9 * d); p.clearShadowLayer();
        p.setColor(Ui.LINE); c.drawCircle(cx, cy, R, p);
        RectF ring = new RectF(cx - R, cy - R, cx + R, cy + R);
        if (battery >= 0) { p.setColor(accent); c.drawArc(ring, -90, 360f * battery / 100f, false, p); }

        // sweep while cleaning / returning
        if (mode == 1 || mode == 2) {
            float rr = R - 22 * d; RectF o = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
            p.setStrokeWidth(3 * d);
            float start = (t * (mode == 1 ? 120 : 60)) % 360;
            for (int i = 0; i < 6; i++) {
                p.setColor(withAlpha(accent, 200 - i * 32));
                c.drawArc(o, start - i * 14, 10, false, p);
            }
        }

        // robot body
        float br = R * 0.62f;
        float breathe = mode == 3 ? (float) (0.5 + 0.5 * Math.sin(t * 2.2)) : 0;
        if (mode == 3) { p.setStyle(Paint.Style.FILL); p.setColor(withAlpha(Ui.SAGE, (int) (40 * breathe))); c.drawCircle(cx, cy, br + 14 * d, p); }
        p.setStyle(Paint.Style.FILL); p.setColor(Color.WHITE);
        p.setShadowLayer(14 * d, 0, 5 * d, 0x22000000);
        c.drawCircle(cx, cy, br, p); p.clearShadowLayer();
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * d); p.setColor(Ui.LINE);
        c.drawCircle(cx, cy, br * 0.82f, p);
        // bumper at the front
        p.setStrokeWidth(4 * d); p.setColor(mode == 5 ? Ui.LINE : Ui.INK);
        RectF bump = new RectF(cx - br + 3 * d, cy - br + 3 * d, cx + br - 3 * d, cy + br - 3 * d);
        c.drawArc(bump, 215, 110, false, p);
        // laser tower
        p.setStyle(Paint.Style.FILL); p.setColor(Ui.INK);
        c.drawCircle(cx, cy - br * 0.38f, br * 0.2f, p);
        p.setColor(mode == 5 ? Ui.MUTED : accent);
        c.drawCircle(cx, cy - br * 0.38f, br * 0.08f, p);
        // two buttons
        p.setColor(Ui.LINE);
        c.drawRoundRect(new RectF(cx - br * 0.28f, cy + br * 0.12f, cx - br * 0.06f, cy + br * 0.22f), 9 * d, 9 * d, p);
        c.drawRoundRect(new RectF(cx + br * 0.06f, cy + br * 0.12f, cx + br * 0.28f, cy + br * 0.22f), 9 * d, 9 * d, p);

        // percent under the robot
        if (battery >= 0) {
            p.setColor(Ui.INK); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.SERIF); p.setTextSize(22 * d);
            c.drawText(battery + "%", cx, cy + br * 0.62f, p);
        }
        if (mode == 1 || mode == 2 || mode == 3) postInvalidateOnAnimation();
    }

    static int withAlpha(int color, int a) { return (Math.max(0, Math.min(255, a)) << 24) | (color & 0xffffff); }
}
