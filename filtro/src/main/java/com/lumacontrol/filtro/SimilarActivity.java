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
            raw = g; Set<String> ex = excluded(g);
            runOnUiThread(() -> { groups = filter(g, ex); show(); });
        }).start();
    }
    private List<List<Media.Item>> raw = new ArrayList<>();
    private Set<String> rules() { return new LinkedHashSet<>(Media.prefs(this).getStringSet("simEx", new HashSet<>())); }
    /** Keys of photos that match an exclusion («sin gatos», «sin Juan»). */
    private Set<String> excluded(List<List<Media.Item>> g) {
        Set<String> out = new HashSet<>(); Set<String> r = rules(); if (r.isEmpty()) return out;
        List<Media.Item> flat = new ArrayList<>(); for (List<Media.Item> x : g) flat.addAll(x);
        Set<String> keys = new HashSet<>(); for (Media.Item it : flat) keys.add(it.key());
        for (String rule : r) {
            if (rule.startsWith("q:")) for (Media.Item it : Find.run(this, flat, rule.substring(2)).items) out.add(it.key());
            else if (rule.startsWith("p:")) for (Faces.Group fg : Faces.groups(this, keys)) if (rule.substring(2).equals(fg.name)) out.addAll(fg.photos);
        }
        return out;
    }
    private static List<List<Media.Item>> filter(List<List<Media.Item>> g, Set<String> ex) {
        if (ex.isEmpty()) return g; List<List<Media.Item>> o = new ArrayList<>();
        for (List<Media.Item> x : g) { int hit = 0; for (Media.Item it : x) if (ex.contains(it.key())) hit++; if (hit * 2 < x.size()) o.add(x); }
        return o;
    }
    private void exclusions() {
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout row = new LinearLayout(this); hs.addView(row);
        TextView add = chip("🚫 Excluir…", ACC2, ACC); add.setOnClickListener(v -> addRule()); row.addView(add);
        for (String r : rules()) { TextView c = chip((r.startsWith("p:") ? "👤 sin " : "🔍 sin ") + r.substring(2) + "  ✕", CARD, FG); c.setElevation(dp(1));
            c.setOnClickListener(v -> { Set<String> s2 = rules(); s2.remove(r); Media.prefs(this).edit().putStringSet("simEx", s2).apply(); refilter(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(8); l.bottomMargin = dp(3); row.addView(c, l); }
        col.addView(hs, lp(-1, -2, 10));
    }
    private void addRule() {
        List<String> names = new ArrayList<>(Faces.named(this).keySet());
        String[] o = new String[names.size() + 1]; o[0] = "🔍 Por búsqueda (ej: gatos, memes)…"; for (int i = 0; i < names.size(); i++) o[i + 1] = "👤 " + names.get(i);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("No mostrar grupos de…").setItems(o, (d, w) -> {
            if (w > 0) { save("p:" + names.get(w - 1)); return; }
            EditText e = new EditText(this); e.setHint("gatos, capturas, comida…"); FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Excluir por búsqueda").setView(f)
                .setPositiveButton("Excluir", (d2, w2) -> { String q = e.getText().toString().trim(); if (q.length() > 1) save("q:" + q); }).setNegativeButton("Cancelar", null).show();
        }).show();
    }
    private void save(String r) { Set<String> s2 = rules(); s2.add(r); Media.prefs(this).edit().putStringSet("simEx", s2).apply(); refilter(); }
    private void refilter() { new Thread(() -> { Set<String> ex = excluded(raw); runOnUiThread(() -> { groups = filter(raw, ex); sel.clear(); show(); }); }).start(); }
    private void show() {
        col.removeAllViews();
        col.addView(largeTitle("Similares"));
        col.addView(scope(), lp(-2, -2, 6));
        exclusions();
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
