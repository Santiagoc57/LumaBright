package com.lumacontrol.via;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Trip log (last 120 trips) and the weekly summary: km, average speed, cameras, times over the limit. */
class Trips {
    static void add(Context c, long start, double km, long min, long movingMs, float max, int cams, int over) {
        try {
            JSONArray a = new JSONArray(Cams.prefs(c).getString("trips", "[]"));
            a.put(new JSONObject().put("t", start).put("km", km).put("min", min).put("mv", movingMs).put("max", Math.round(max)).put("cams", cams).put("over", over));
            JSONArray b = new JSONArray(); for (int i = Math.max(0, a.length() - 120); i < a.length(); i++) b.put(a.get(i));
            Cams.prefs(c).edit().putString("trips", b.toString()).apply();
        } catch (Exception ignored) {}
    }
    static List<JSONObject> all(Context c) {
        List<JSONObject> out = new ArrayList<>();
        try { JSONArray a = new JSONArray(Cams.prefs(c).getString("trips", "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getJSONObject(i)); } catch (Exception ignored) {}
        return out;
    }
    private static long weekStart(long t) {
        Calendar k = Calendar.getInstance(); k.setFirstDayOfWeek(Calendar.MONDAY); k.setTimeInMillis(t);
        k.set(Calendar.HOUR_OF_DAY, 0); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        while (k.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) k.add(Calendar.DAY_OF_YEAR, -1);
        return k.getTimeInMillis();
    }

    static void show(MainActivity a, LinearLayout col) {
        List<JSONObject> trips = all(a);
        TextView h = text(a, "TUS VIAJES", 12, MainActivity.MUTED, true); h.setLetterSpacing(0.08f);
        col.addView(h, lp(a, 24));
        if (trips.isEmpty()) { col.addView(card(a, text(a, "Aún no hay viajes. Aquí verás cada semana tus kilómetros, velocidad promedio y si pasaste alguna cámara por encima del límite.", 13.5f, MainActivity.MUTED, false)), lp(a, 8)); return; }
        // Group by week (Monday), newest first.
        TreeMap<Long, double[]> weeks = new TreeMap<>(Collections.reverseOrder()); // km, moving ms, trips, over, cams, max
        for (JSONObject t : trips) {
            double[] w = weeks.computeIfAbsent(weekStart(t.optLong("t")), k -> new double[6]);
            w[0] += t.optDouble("km"); w[1] += t.optLong("mv"); w[2]++; w[3] += t.optInt("over"); w[4] += t.optInt("cams"); w[5] = Math.max(w[5], t.optInt("max"));
        }
        long thisWeek = weekStart(System.currentTimeMillis());
        // This week's km per day as bars (One UI style).
        double[] day = new double[7]; double top = 0, tot = 0;
        for (JSONObject t : trips) { long ts = t.optLong("t"); if (ts >= thisWeek) { int i = (int) Math.min(6, (ts - thisWeek) / 86400_000L); day[i] += t.optDouble("km"); } }
        for (double v : day) { top = Math.max(top, v); tot += v; }
        LinearLayout bc = new LinearLayout(a); bc.setOrientation(LinearLayout.VERTICAL);
        bc.addView(text(a, String.format(Locale.getDefault(), "Esta semana · %.0f km", tot), 13, MainActivity.MUTED, false));
        LinearLayout bars = new LinearLayout(a); bars.setGravity(android.view.Gravity.BOTTOM);
        LinearLayout labels = new LinearLayout(a);
        String[] dn = L.en ? new String[]{"M", "T", "W", "T", "F", "S", "S"} : new String[]{"L", "M", "M", "J", "V", "S", "D"};
        int todayIdx = (int) Math.min(6, (System.currentTimeMillis() - thisWeek) / 86400_000L);
        for (int i = 0; i < 7; i++) {
            android.view.View b = new android.view.View(a);
            GradientDrawable g = new GradientDrawable(); g.setCornerRadius(a.dp(6)); g.setColor(day[i] > 0 ? MainActivity.ACC : 0xff2a3644); b.setBackground(g);
            int hh = top > 0 ? (int) Math.max(a.dp(8), a.dp(80) * day[i] / top) : a.dp(8);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, hh, 1); l.leftMargin = l.rightMargin = a.dp(5);
            bars.addView(b, l);
            TextView t = text(a, dn[i], 11.5f, i == todayIdx ? MainActivity.FG : MainActivity.MUTED, i == todayIdx); t.setGravity(android.view.Gravity.CENTER);
            labels.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, a.dp(84)); bl.topMargin = a.dp(10);
        bc.addView(bars, bl); bc.addView(labels);
        col.addView(card(a, bc), lp(a, 8));
        int shown = 0;
        for (Map.Entry<Long, double[]> e : weeks.entrySet()) {
            if (shown++ >= 6) break;
            double[] w = e.getValue();
            boolean now = e.getKey() == thisWeek;
            LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL);
            String title = now ? "Esta semana" : e.getKey() == thisWeek - 7 * 86400_000L ? "Semana pasada" : "Semana del " + new SimpleDateFormat("d 'de' MMM", new Locale("es")).format(new Date(e.getKey()));
            c.addView(text(a, title, 15, MainActivity.FG, true));
            LinearLayout stats = new LinearLayout(a); stats.setPadding(0, a.dp(8), 0, 0);
            double avg = w[1] > 0 ? w[0] / (w[1] / 3600_000.0) : 0;
            stat(a, stats, String.format(Locale.getDefault(), "%.0f", w[0]), "km");
            stat(a, stats, avg > 0 ? String.valueOf(Math.round(avg)) : "–", "km/h prom.");
            stat(a, stats, String.valueOf((int) w[2]), w[2] == 1 ? "viaje" : "viajes");
            stat(a, stats, String.valueOf((int) w[3]), "excesos");
            c.addView(stats);
            String foot = (int) w[4] + " cámaras pasadas · máx " + (int) w[5] + " km/h" + (w[3] == 0 ? " · ¡sin excesos! 👏" : "");
            c.addView(text(a, foot, 12.5f, w[3] == 0 ? 0xffa9e7b5 : MainActivity.MUTED, false));
            col.addView(card(a, c), lp(a, 8));
        }
        // Last trips of this week, one line each.
        SimpleDateFormat df = new SimpleDateFormat("EEE d · h:mm a", new Locale("es"));
        int n = 0;
        for (int i = trips.size() - 1; i >= 0 && n < 5; i--, n++) {
            JSONObject t = trips.get(i);
            double avg = t.optLong("mv") > 0 ? t.optDouble("km") / (t.optLong("mv") / 3600_000.0) : 0;
            String s = df.format(new Date(t.optLong("t"))) + "   " + String.format(Locale.getDefault(), "%.1f km · %d min · prom %d · máx %d", t.optDouble("km"), t.optLong("min"), Math.round(avg), t.optInt("max"))
                + (t.optInt("over") > 0 ? " · " + t.optInt("over") + (t.optInt("over") > 1 ? " excesos" : " exceso") : "");
            TextView tv = text(a, s, 12.5f, MainActivity.MUTED, false); tv.setPadding(a.dp(14), a.dp(6), a.dp(14), 0);
            col.addView(tv);
        }
    }
    private static void stat(MainActivity a, LinearLayout row, String big, String small) {
        LinearLayout s = new LinearLayout(a); s.setOrientation(LinearLayout.VERTICAL);
        s.addView(text(a, big, 22, MainActivity.ACC, true)); s.addView(text(a, small, 11.5f, MainActivity.MUTED, false));
        row.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private static LinearLayout card(MainActivity a, android.view.View v) {
        LinearLayout c = new LinearLayout(a); c.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12));
        GradientDrawable g = new GradientDrawable(); g.setColor(MainActivity.CARD); g.setCornerRadius(a.dp(24)); c.setBackground(g);
        c.addView(v, new LinearLayout.LayoutParams(-1, -2)); return c;
    }
    private static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t;
    }
    private static LinearLayout.LayoutParams lp(MainActivity a, int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = a.dp(top); return l; }
}
