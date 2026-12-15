package com.lumacontrol.filtro;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Similar photos side by side: the best one (largest) stays, the rest come pre-marked for the trash. */
public class SimilarActivity extends Ui {
    private LinearLayout col; private final Set<String> sel = new HashSet<>(); private List<List<Media.Item>> groups = new ArrayList<>(); private TextView go;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(BG);
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(120));
        sv.addView(col); root.addView(sv);
        go = button("", RED, 0xffffffff); go.setElevation(dp(8)); go.setVisibility(View.GONE);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); gl.setMargins(dp(16), 0, dp(16), dp(26)); root.addView(go, gl);
        go.setOnClickListener(v -> { List<Media.Item> l = new ArrayList<>(); for (List<Media.Item> g : groups) for (Media.Item it : g) if (sel.contains(it.key())) l.add(it); trash(l, this::analyse); });
        setContentView(root);
        analyse();
    }
    private void analyse() {
        col.removeAllViews(); sel.clear(); go.setVisibility(View.GONE);
        col.addView(largeTitle("Similares"));
        col.addView(scope(), lp(-2, -2, 6));
        TextView p = text("Buscando fotos casi iguales…", 15, MUTED, false); col.addView(p, lp(-1, -2, 6));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); col.addView(pb, lp(-1, dp(8), 12));
        new Thread(() -> {
            List<List<Media.Item>> g = Similar.groups(this, Media.pending(this, false), (d, t) -> runOnUiThread(() -> { pb.setMax(t); pb.setProgress(d); p.setText("Comparando " + d + " de " + t + "… (la primera vez tarda, luego es rápido)"); }));
            runOnUiThread(() -> { groups = g; show(); });
        }).start();
    }
    private void show() {
        col.removeAllViews();
        col.addView(largeTitle("Similares"));
        col.addView(scope(), lp(-2, -2, 6));
        int extra = 0; long bytes = 0;
        for (List<Media.Item> g : groups) for (int i = 1; i < g.size(); i++) { sel.add(g.get(i).key()); extra++; bytes += g.get(i).size; }
        col.addView(text(groups.isEmpty() ? "No hay fotos parecidas. ✓" : groups.size() + " grupos · " + extra + " sobran · " + Media.mb(bytes), 15, MUTED, false), lp(-1, -2, 4));
        col.addView(text("La mejor (la más grande) queda sin marcar. Toca para cambiar, mantén presionada para verla en grande.", 13, MUTED, false), lp(-1, -2, 4));
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy · h:mm a", new Locale("es"));
        int size = dp(112);
        for (List<Media.Item> g : groups) {
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(round(CARD, 24)); card.setElevation(dp(1)); card.setPadding(dp(14), dp(12), 0, dp(14));
            card.addView(text(g.size() + " parecidas · " + f.format(new Date(g.get(0).date)), 14, FG, true));
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(this); row.setPadding(0, 0, dp(14), 0);
            for (int i = 0; i < g.size(); i++) {
                FrameLayout c = cell(g.get(i), size, sel, null);
                if (i == 0) { TextView best = text("★ Mejor", 11, 0xffffffff, true); best.setPadding(dp(7), dp(2), dp(7), dp(2)); best.setBackground(round(GREEN, 99));
                    FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); bl.rightMargin = bl.bottomMargin = dp(6); c.addView(best, bl); }
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i > 0) l.leftMargin = dp(6); row.addView(c, l);
            }
            hs.addView(row); card.addView(hs, lp(-1, -2, 10));
            col.addView(card, lp(-1, -2, 14));
        }
        onSelection();
    }
    @Override void onSelection() { go.setVisibility(sel.isEmpty() ? View.GONE : View.VISIBLE); go.setText("Mandar " + sel.size() + " a la papelera"); }
}
