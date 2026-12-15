package com.lumacontrol.filtro;

import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Time capsule: what's left to review, month by month. */
public class MonthsActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); load(); }
    private void load() {
        col.removeAllViews(); col.addView(largeTitle("Por mes")); col.addView(scope(), lp(-2, -2, 6));
        TextView p = text("Cargando…", 15, MUTED, false); col.addView(p);
        new Thread(() -> {
            Map<String, List<Media.Item>> m = new LinkedHashMap<>();
            SimpleDateFormat k = new SimpleDateFormat("yyyy-MM", Locale.ROOT);
            for (Media.Item it : Media.pending(this, false)) m.computeIfAbsent(k.format(new Date(it.taken)), x -> new ArrayList<>()).add(it);
            runOnUiThread(() -> { p.setText(m.size() + " meses con fotos por revisar"); for (Map.Entry<String, List<Media.Item>> e : m.entrySet()) month(e.getKey(), e.getValue()); });
        }).start();
    }
    private void month(String key, List<Media.Item> l) {
        Calendar c = Calendar.getInstance(); c.set(Integer.parseInt(key.substring(0, 4)), Integer.parseInt(key.substring(5)) - 1, 1, 0, 0, 0); c.set(Calendar.MILLISECOND, 0);
        long from = c.getTimeInMillis(); c.add(Calendar.MONTH, 1); long to = c.getTimeInMillis();
        String name = new SimpleDateFormat("LLLL yyyy", new Locale("es")).format(new Date(from)); name = name.substring(0, 1).toUpperCase() + name.substring(1);
        long bytes = 0; for (Media.Item it : l) bytes += it.size;
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(round(CARD, 24)); card.setElevation(dp(1)); card.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(text(name, 19, FG, true), new LinearLayout.LayoutParams(0, -2, 1));
        h.addView(text(l.size() + " · " + Media.mb(bytes) + "  ›", 14, MUTED, false));
        card.addView(h);
        String title = name;
        Runnable open = () -> startActivity(new Intent(this, AllActivity.class).putExtra("from", from).putExtra("to", to).putExtra("title", title));
        LinearLayout row = new LinearLayout(this); int size = cellSize(4, 30);
        for (int i = 0; i < Math.min(4, l.size()); i++) { FrameLayout ce = cell(l.get(i), size, null, open); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(size, size); if (i > 0) p.leftMargin = dp(4); row.addView(ce, p); }
        card.addView(row, lp(-1, -2, 10));
        card.setOnClickListener(v -> open.run());
        col.addView(card, lp(-1, -2, 12));
    }
}
