package com.lumacontrol.filtro;

import android.graphics.*;
import android.view.View;

/** Progress ring with the percentage inside. */
final class Ring extends View {
    private float v; final Paint bg = new Paint(1), fg = new Paint(1), tx = new Paint(1);
    Ring(android.content.Context c) {
        super(c); float d = c.getResources().getDisplayMetrics().density; for (Paint p : new Paint[]{bg, fg}) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(11 * d); } bg.setColor(Ui.ACC2); fg.setColor(Ui.ACC); fg.setStrokeCap(Paint.Cap.ROUND);
        tx.setTextAlign(Paint.Align.CENTER); tx.setTextSize(22 * d); tx.setColor(Ui.FG); tx.setTypeface(Typeface.DEFAULT_BOLD);
    }
    void now(float f) { v = f; invalidate(); }
    @Override protected void onDraw(Canvas c) {
        float p = bg.getStrokeWidth() / 2 + 2; RectF r = new RectF(p, p, getWidth() - p, getHeight() - p); c.drawArc(r, 0, 360, false, bg); c.drawArc(r, -90, 360 * v, false, fg);
        c.drawText(Math.round(v * 100) + " %", getWidth() / 2f, getHeight() / 2f - (tx.descent() + tx.ascent()) / 2, tx);
    }
}
