package com.lumacontrol.clima;

import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Next 24 h like the iPhone: hour, icon, a smooth temperature line with labels, and rain bars with %. Scroll it sideways. */
public class HourChart extends View {
    private String[] hours = new String[0], icons = new String[0];
    private double[] temps = new double[0]; private int[] rain = new int[0];
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private static final float COL = 58;

    public HourChart(Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }

    public void set(String[] h, String[] ic, double[] t, int[] r) { hours = h; icons = ic; temps = t; rain = r; requestLayout(); invalidate(); }

    @Override protected void onMeasure(int ws, int hs) { setMeasuredDimension((int) (Math.max(1, hours.length) * COL * d), (int) (196 * d)); }

    @Override protected void onDraw(Canvas c) {
        int n = hours.length; if (n == 0) return;
        float col = COL * d;
        double lo = 999, hi = -999; for (double t : temps) { lo = Math.min(lo, t); hi = Math.max(hi, t); }
        double range = Math.max(2, hi - lo);
        float top = 74 * d, bottom = 128 * d;            // temperature band
        float barTop = 146 * d, barBottom = 178 * d;     // rain band
        float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++) { x[i] = col * i + col / 2; y[i] = (float) (bottom - (temps[i] - lo) / range * (bottom - top)); }

        // hour + icon
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) {
            p.setColor(i == 0 ? 0xfff4f8fa : 0xffb8c7d3); p.setTextSize(13 * d); p.setFakeBoldText(i == 0);
            c.drawText(hours[i], x[i], 16 * d, p);
            p.setFakeBoldText(false); p.setTextSize(21 * d); c.drawText(icons[i], x[i], 44 * d, p);
        }
        // area + line
        Path line = new Path(); line.moveTo(x[0], y[0]);
        for (int i = 1; i < n; i++) { float mx = (x[i - 1] + x[i]) / 2; line.cubicTo(mx, y[i - 1], mx, y[i], x[i], y[i]); }
        Path area = new Path(line); area.lineTo(x[n - 1], bottom + 10 * d); area.lineTo(x[0], bottom + 10 * d); area.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, top, 0, bottom + 10 * d, 0x55ffd27a, 0x00ffd27a, Shader.TileMode.CLAMP)); c.drawPath(area, p);
        p.setShader(new LinearGradient(0, top, 0, bottom, 0xffffc35a, 0xff9fd3ff, Shader.TileMode.CLAMP));
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.6f * d); p.setStrokeCap(Paint.Cap.ROUND); c.drawPath(line, p); p.setShader(null);
        // dots + labels
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < n; i++) {
            p.setColor(0xffffffff); c.drawCircle(x[i], y[i], (i == 0 ? 4.5f : 3f) * d, p);
            p.setTextSize(14 * d); p.setFakeBoldText(true); p.setColor(0xfff4f8fa);
            c.drawText(Math.round(temps[i]) + "°", x[i], y[i] - 9 * d, p); p.setFakeBoldText(false);
        }
        // rain bars
        for (int i = 0; i < n; i++) {
            float bw = 18 * d, bh = (barBottom - barTop) * rain[i] / 100f;
            p.setColor(0x1fffffff); c.drawRoundRect(x[i] - bw / 2, barTop, x[i] + bw / 2, barBottom, 4 * d, 4 * d, p);
            if (rain[i] > 0) { p.setColor(rain[i] >= 50 ? 0xff5fb3ff : 0xaa9fd3ff); c.drawRoundRect(x[i] - bw / 2, barBottom - Math.max(3 * d, bh), x[i] + bw / 2, barBottom, 4 * d, 4 * d, p); }
            p.setTextSize(11 * d); p.setColor(rain[i] >= 10 ? 0xff9fd3ff : 0x66b8c7d3);
            c.drawText(rain[i] + "%", x[i], barBottom + 14 * d, p);
        }
    }
}
