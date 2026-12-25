package com.lumacontrol.filtro;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.JSONObject;

/** «Tu avance»: how much is reviewed, what went and what stayed, and the space freed week by week. */
public class ProgressActivity extends Ui {
    private static final int WEEKS = 6;
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48)); sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); new Thread(() -> { int left = Media.pending(this, false).size(), done = Media.done(this).size(); runOnUiThread(() -> { if (!isFinishing()) build(left, done); }); }).start(); }
    private void build(int left, int done) {
        col.removeAllViews(); android.content.SharedPreferences p = Media.prefs(this); JSONObject h = Tally.days(this); LocalDate today = LocalDate.now(); col.addView(largeTitle("Tu avance"));
        LinearLayout top = card(); top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL); Ring ring = new Ring(this); ring.now(done + left == 0 ? 1 : done / (float) (done + left)); top.addView(ring, new LinearLayout.LayoutParams(dp(96), dp(96)));
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(18), 0, 0, 0); t.addView(display(left == 0 ? "Todo revisado ✓" : number(left) + " por revisar", 20, FG, 800)); t.addView(text(number(done) + " ya revisadas", 14, MUTED, false), lp(-2, -2, 4)); top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout r = new LinearLayout(this); col.addView(r, lp(-1, -2, 12)); number(r, number(p.getInt("trashed", 0)), "borradas", RED); number(r, number(p.getInt("kept", 0)), "guardadas", GREEN); number(r, Media.mb(p.getLong("freed", 0)), "liberados", ACC);

        col.addView(caption("Espacio liberado por semana")); LinearLayout w = card(); long[][] week = new long[WEEKS][]; long most = 1; for (int i = 0; i < WEEKS; i++) { week[i] = Tally.week(h, today, i); most = Math.max(most, week[i][2]); }
        if (h.length() == 0) w.addView(text("Desde hoy cuento lo que limpias cada semana. Aquí lo vas a ver.", 14, MUTED, false));
        else for (int i = 0; i < WEEKS; i++) { LocalDate m = today.with(DayOfWeek.MONDAY).minusWeeks(i); if (i > 1 && week[i][0] + week[i][1] + week[i][2] == 0) continue;
            String name = i == 0 ? "Esta semana" : i == 1 ? "La anterior" : m.format(DateTimeFormatter.ofPattern(L.en ? "MMM d" : "d MMM", L.loc()));
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.addView(text(name, 13.5f, i == 0 ? FG : MUTED, i == 0), new LinearLayout.LayoutParams(dp(92), -2));
            LinearLayout track = new LinearLayout(this); float f = week[i][2] / (float) most; View bar = new View(this); bar.setBackground(round(i == 0 ? ACC : 0xffc9c2fb, 5)); if (week[i][2] > 0) track.addView(bar, new LinearLayout.LayoutParams(0, dp(16), Math.max(.03f, f))); track.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1 - f)); row.addView(track, new LinearLayout.LayoutParams(0, -2, 1));
            TextView v = text(Media.mb(week[i][2]), 13.5f, FG, true); v.setGravity(Gravity.END); row.addView(v, new LinearLayout.LayoutParams(dp(74), -2)); w.addView(row, lp(-1, -2, w.getChildCount() == 0 ? 0 : 12)); }
        if (h.length() > 0) w.addView(text("Esta semana: " + number((int) week[0][0]) + " borradas y " + number((int) week[0][1]) + " guardadas", 13, MUTED, false), lp(-1, -2, 14));

        boolean on = p.getBoolean("streak", false); LinearLayout g = group(); col.addView(g, lp(-1, -2, 22)); int n = Tally.streak(h, today);
        row(g, "🔥", 0xffff9f0a, "Racha de días", on ? n + (n == 1 ? " día seguido" : " días seguidos") : "Apagada", () -> { p.edit().putBoolean("streak", !on).apply(); build(left, done); });
    }
    private LinearLayout card() { LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), dp(18), dp(18), dp(18)); c.setBackground(round(CARD, 24)); c.setElevation(dp(1)); col.addView(c, lp(-1, -2, col.getChildCount() == 1 ? 16 : 0)); return c; }
    private void number(LinearLayout r, String n, String what, int color) {
        LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(dp(14), dp(14), dp(8), dp(14)); b.setBackground(round(CARD, 22)); b.setElevation(dp(1)); TextView t = display(n, 21, color, 800); t.setSingleLine(true); b.addView(t); b.addView(text(what, 12.5f, MUTED, false), lp(-2, -2, 4));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (r.getChildCount() > 0) l.leftMargin = dp(8); r.addView(b, l);
    }
}
