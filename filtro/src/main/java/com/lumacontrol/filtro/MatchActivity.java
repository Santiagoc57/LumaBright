package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** «Buscar más»: candidates for one person or pet, closest first. Tap = Sí es (green), again = No es (red), again = no sé. «Listo» teaches it. */
public class MatchActivity extends Ui {
    private boolean told; private String person, pet, name; private LinearLayout col, bar; private final Map<String, Integer> mark = new HashMap<>(); // 1 sí, 2 no
    private final List<String> keys = new ArrayList<>(); private final Map<String, Faces.Face> faces = new HashMap<>(); private Map<String, Media.Item> byKey = new HashMap<>();
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        person = getIntent().getStringExtra("person"); pet = getIntent().getStringExtra("pet"); name = person != null ? person : pet;
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(130)); sv.addView(col);
        FrameLayout root = new FrameLayout(this); root.addView(sv);
        bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(8), dp(8), dp(8), dp(8)); bar.setBackground(round(CARD, 99)); bar.setElevation(dp(10));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(24); root.addView(bar, bl);
        setContentView(root); load();
    }
    private void load() {
        col.removeAllViews(); mark.clear(); keys.clear(); faces.clear();
        col.addView(largeTitle((pet != null ? "🐾 " : "") + "¿Es " + name + "?"));
        TextView st = text("Buscando parecidas…", 14, MUTED, false); col.addView(st); paintBar();
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false); Map<String, Media.Item> bk = new HashMap<>(); for (Media.Item it : l) bk.put(it.key(), it);
            List<String> ks = new ArrayList<>(); Map<String, Faces.Face> fs = new HashMap<>();
            if (person != null) for (Faces.Face f : Faces.candidates(this, person, bk.keySet(), 60)) { ks.add(f.key); fs.put(f.key, f); }
            else ks.addAll(Find.petCandidates(this, pet, l, 60));
            runOnUiThread(() -> { byKey = bk; keys.addAll(ks); faces.putAll(fs); draw(st); });
        }).start();
    }
    private void draw(TextView st) {
        if (keys.isEmpty()) { st.setText("No encontré más parecidas. " + (pet != null && Jobs.isRunning(Jobs.PETS) ? "Todavía está corriendo «Mascotas»: vuelve en un rato." : "Ya están todas ✓")); paintBar(); return; }
        st.setText("De la más parecida a la menos. Toca: verde = sí es, otra vez: rojo = no es, otra vez: no sé. Luego «Listo».");
        int n = 3, size = cellSize(n, 16); LinearLayout row = null;
        for (int i = 0; i < keys.size(); i++) {
            String k = keys.get(i); Media.Item it = byKey.get(k); if (it == null) continue;
            if (i % n == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 14 : 4)); }
            FrameLayout cell = new FrameLayout(this); ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setBackgroundColor(0xffe4e4ec);
            iv.setClipToOutline(true); iv.setBackground(round(0xffe4e4ec, 14)); cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            TextView badge = text("", 15, 0xffffffff, true); badge.setGravity(Gravity.CENTER); FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP | Gravity.END); blp.setMargins(0, dp(6), dp(6), 0); cell.addView(badge, blp);
            View frame = new View(this); cell.addView(frame, new FrameLayout.LayoutParams(-1, -1));
            Faces.Face f = faces.get(k);
            POOL.execute(() -> { Bitmap bm = f != null ? Faces.crop(this, it, grow(f.box), 300) : Media.thumb(this, it, 360); if (bm != null) runOnUiThread(() -> iv.setImageBitmap(bm)); });
            Runnable paint = () -> { int m = mark.getOrDefault(k, 0);
                badge.setText(m == 1 ? "✓" : m == 2 ? "✕" : ""); badge.setBackground(m == 0 ? null : round(m == 1 ? GREEN : RED, 99));
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(dp(14)); g.setColor(0); if (m > 0) g.setStroke(dp(4), m == 1 ? GREEN : RED); frame.setBackground(g);
                iv.setAlpha(m == 2 ? 0.5f : 1f); };
            paint.run();
            cell.setOnClickListener(v -> { mark.put(k, (mark.getOrDefault(k, 0) + 1) % 3); paint.run(); paintBar(); });
            cell.setOnLongClickListener(v -> { startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", it.uri.toString()).putExtra("video", it.video)); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size); if (i % n > 0) lp.leftMargin = dp(4); row.addView(cell, lp);
        }
        paintBar();
    }
    /** A bit more than the face, so you can tell who it is. */
    private static android.graphics.Rect grow(android.graphics.Rect r) {
        int w = r.width(), h = r.height(); return new android.graphics.Rect(Math.max(0, r.left - w / 3), Math.max(0, r.top - h / 3), Math.min(1000, r.right + w / 3), Math.min(1000, r.bottom + h / 3));
    }
    private void paintBar() {
        bar.removeAllViews(); int yes = 0, no = 0; for (int m : mark.values()) { if (m == 1) yes++; if (m == 2) no++; }
        if (!keys.isEmpty()) bact("Todas sí", ACC2, ACC, () -> { for (String k : keys) mark.put(k, 1); col.removeAllViews(); col.addView(largeTitle((pet != null ? "🐾 " : "") + "¿Es " + name + "?")); TextView st = text("", 14, MUTED, false); col.addView(st); draw(st); });
        int y = yes, nn = no;
        bact(yes + no == 0 ? "Listo" : "Listo · " + yes + " sí · " + no + " no", ACC, 0xffffffff, () -> save(y, nn));
    }
    private void bact(String s, int bg, int fg, Runnable r) { TextView t = chip(s, bg, fg); t.setPadding(dp(16), dp(12), dp(16), dp(12)); t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(6); bar.addView(t, l); }
    private void save(int yes, int no) {
        Set<String> y = new HashSet<>(), n = new HashSet<>(); for (Map.Entry<String, Integer> e : mark.entrySet()) { if (e.getValue() == 1) y.add(e.getKey()); if (e.getValue() == 2) n.add(e.getKey()); }
        if (y.isEmpty() && n.isEmpty()) { finish(); return; }
        new Thread(() -> {
            if (person != null) { if (!y.isEmpty()) Faces.assign(this, person, y); if (!n.isEmpty()) Faces.exclude(this, person, n); }
            else { if (!y.isEmpty()) Find.addPet(this, pet, y); if (!n.isEmpty()) Find.teach(this, pet, n, false); }
            runOnUiThread(() -> { Toast.makeText(this, (yes > 0 ? yes + " sumadas a " + name : "") + (yes > 0 && no > 0 ? " · " : "") + (no > 0 ? no + " descartadas" : "") + " · buscando más…", Toast.LENGTH_SHORT).show(); load(); if (yes > 0 && !told) { told = true; Auto.explain(this, (person != null ? "👤 " : "🐾 ") + name); } });
        }).start();
    }
}
