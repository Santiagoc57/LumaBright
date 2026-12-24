package com.lumacontrol.aspiradora;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.List;
import org.json.JSONObject;

/** The picture of a finished cleaning: the house, the m² and the minutes. To keep or to share. */
final class Ticket {
    static final int W = 1080, H = 1400;

    static Bitmap draw(Context c, JSONObject run) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(b); cv.drawColor(Ui.BG);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        text(cv, p, "Casa limpia", 72, 140, 76, Ui.INK, Ui.SANS_MED);
        text(cv, p, when(run), 72, 200, 38, Ui.MUTED, Ui.SANS);
        List<double[]> path = Home.path(run);
        Bitmap map = MapView.snapshot(c, W, 860, path); if (map != null) cv.drawBitmap(map, 0, 235, null);
        p.setColor(Ui.PANEL); cv.drawRoundRect(48, 1110, W - 48, H - 48, 48, 48, p);
        text(cv, p, run.optInt("area") + " m²", 100, 1240, 88, Ui.SAGE, Ui.SANS_MED);
        text(cv, p, run.optInt("min") + " min", 580, 1240, 88, Ui.SAGE, Ui.SANS_MED);
        text(cv, p, "de suelo", 100, 1300, 36, Ui.MUTED, Ui.SANS); text(cv, p, "limpiando", 580, 1300, 36, Ui.MUTED, Ui.SANS);
        return b;
    }
    static String when(JSONObject run) {
        String s = new java.text.SimpleDateFormat("EEEE d 'de' MMMM, HH:mm", new java.util.Locale("es")).format(new java.util.Date(run.optLong("t")));
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
    private static void text(Canvas c, Paint p, String s, float x, float y, float size, int color, android.graphics.Typeface f) {
        p.setColor(color); p.setTextSize(size); p.setTypeface(f); c.drawText(s, x, y, p);
    }
}
