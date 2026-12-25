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
    /** The month in one picture: totals and a calendar where each day is as bright as the floor cleaned. */
    static Bitmap month(Rooms.Month m, int year, int month, String room) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(b); cv.drawColor(Ui.BG); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        text(cv, p, monthName(year, month), 72, 140, 76, Ui.INK, Ui.SANS_MED);
        text(cv, p, room == null ? "Así quedó tu casa" : "El cuarto que más limpió: " + room, 72, 200, 38, Ui.MUTED, Ui.SANS);
        java.util.Calendar k = java.util.Calendar.getInstance(); k.clear(); k.set(year, month, 1);
        int first = (k.get(java.util.Calendar.DAY_OF_WEEK) + 5) % 7, days = k.getActualMaximum(java.util.Calendar.DAY_OF_MONTH), top = 1; for (int v : m.day) top = Math.max(top, v);
        float s = 122, gap = 14, x0 = (W - 7 * s - 6 * gap) / 2; p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 7; i++) text(cv, p, Sched.DAYS[i], x0 + i * (s + gap) + s / 2, 290, 34, Ui.MUTED, Ui.SANS_MED);
        for (int d = 1; d <= days; d++) {
            int q = first + d - 1; float x = x0 + q % 7 * (s + gap), y = 320 + q / 7 * (s + gap); boolean on = m.day[d] > 0; float f = 0.35f + 0.65f * m.day[d] / top;
            p.setColor(on ? MapView.mix(Ui.PANEL, Ui.SAGE, f) : Ui.PANEL); cv.drawRoundRect(x, y, x + s, y + s, 30, 30, p);
            text(cv, p, String.valueOf(d), x + s / 2, y + s / 2 + 14, 38, on && f > 0.55f ? Ui.ON : on ? Ui.INK : Ui.MUTED, on ? Ui.SANS_MED : Ui.SANS);
        }
        String[] big = {m.area + " m²", m.min / 60 + " h " + m.min % 60, String.valueOf(m.n)}, small = {"de suelo", "limpiando", m.n == 1 ? "limpieza" : "limpiezas"};
        for (int i = 0; i < 3; i++) { float x = W * (2 * i + 1) / 6f; text(cv, p, big[i], x, 1260, 72, Ui.SAGE, Ui.SANS_MED); text(cv, p, small[i], x, 1316, 36, Ui.MUTED, Ui.SANS); }
        return b;
    }
    static String monthName(int year, int month) {
        java.util.Calendar k = java.util.Calendar.getInstance(); k.clear(); k.set(year, month, 1);
        String s = new java.text.SimpleDateFormat("LLLL yyyy", new java.util.Locale("es")).format(k.getTime()); return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
    static String when(JSONObject run) {
        String s = new java.text.SimpleDateFormat("EEEE d 'de' MMMM, HH:mm", new java.util.Locale("es")).format(new java.util.Date(run.optLong("t")));
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }
    private static void text(Canvas c, Paint p, String s, float x, float y, float size, int color, android.graphics.Typeface f) {
        p.setColor(color); p.setTextSize(size); p.setTypeface(f); c.drawText(s, x, y, p);
    }
}
