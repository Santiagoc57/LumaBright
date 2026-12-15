package com.lumacontrol.filtro;

import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Search inside photos: the text they contain (receipts, IDs, tickets…) and what's in them (perro, playa…). */
public class SearchActivity extends Ui {
    private LinearLayout col, res; private EditText q; private TextView info; private List<Media.Item> items = new ArrayList<>();
    private volatile boolean stop;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv);
        col.addView(largeTitle("Buscar"));
        col.addView(scope(), lp(-2, -2, 6));
        q = new EditText(this); q.setHint("factura, cédula, boleto, perro, playa…"); q.setSingleLine(true); q.setTextColor(FG); q.setHintTextColor(MUTED);
        q.setBackground(round(0xffe9e8f2, 99)); q.setPadding(dp(18), dp(12), dp(18), dp(12)); q.setTextSize(16);
        col.addView(q, lp(-1, -2, 14));
        info = text("Preparando…", 13, MUTED, false); col.addView(info, lp(-1, -2, 8));
        res = new LinearLayout(this); res.setOrientation(LinearLayout.VERTICAL); col.addView(res, lp(-1, -2, 8));
        q.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable e) { search(); } });
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false);
            runOnUiThread(() -> { items = l; search(); });
            int n = 0, todo = 0; for (Media.Item it : l) if (!it.video && Ai.searchable(this, it) == null) todo++;
            for (Media.Item it : l) {
                if (stop) break;
                if (it.video || Ai.searchable(this, it) != null) continue;
                Ai.index(this, it); n++;
                if (n % 25 == 0) { int k = n, t = todo; Ai.save(this); runOnUiThread(() -> { info.setText("Leyendo fotos: " + k + " de " + t + " (puedes buscar mientras)"); search(); }); }
            }
            Ai.save(this);
            runOnUiThread(() -> { info.setText("Todas las fotos leídas ✓"); search(); });
        }).start();
    }
    @Override protected void onDestroy() { stop = true; Ai.save(this); super.onDestroy(); }
    private final android.os.Handler qh = new android.os.Handler(android.os.Looper.getMainLooper()); private List<Media.Item> sem = new ArrayList<>(); private String semQ = "";
    private void search() {
        res.removeAllViews();
        String s = q.getText().toString().trim().toLowerCase(Locale.ROOT);
        if (s.length() < 2) return;
        if (Meaning.ready(this) && Meaning.count(this) > 0 && !s.equals(semQ)) {
            qh.removeCallbacksAndMessages(null);
            qh.postDelayed(() -> new Thread(() -> { try { float[] v = Meaning.text(this, s); List<Media.Item> r = Meaning.rank(this, items, v, 150);
                runOnUiThread(() -> { sem = r; semQ = s; search(); }); } catch (Throwable e) { Meaning.error = e.getMessage(); } }).start(), 500);
        }
        if (s.equals(semQ) && !sem.isEmpty()) {
            res.addView(text("🧠 Por significado · " + sem.size(), 15, ACC, true));
            int per = 3, size = cellSize(per, 16); LinearLayout row = null;
            for (int i = 0; i < sem.size(); i++) { Media.Item it = sem.get(i);
                if (i % per == 0) { row = new LinearLayout(this); res.addView(row, lp(-1, -2, i == 0 ? 10 : 4)); }
                FrameLayout c = cell(it, size, null, () -> openViewer(it));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % per > 0) l.leftMargin = dp(4); row.addView(c, l); }
            res.addView(text("Por palabras", 15, FG, true), lp(-2, -2, 22));
        }
        String[] words = s.split("\\s+");
        List<Media.Item> hits = new ArrayList<>();
        for (Media.Item it : items) { String t = Ai.searchable(this, it); if (t == null) continue; boolean ok = true; for (String w : words) if (!t.contains(w)) { ok = false; break; } if (ok) hits.add(it); }
        res.addView(text(hits.size() + " resultados", 15, FG, true));
        int per = 3, size = cellSize(per, 16); LinearLayout row = null;
        for (int i = 0; i < Math.min(hits.size(), 300); i++) {
            Media.Item it = hits.get(i);
            if (i % per == 0) { row = new LinearLayout(this); res.addView(row, lp(-1, -2, i == 0 ? 10 : 4)); }
            FrameLayout c = cell(it, size, null, () -> openViewer(it));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % per > 0) l.leftMargin = dp(4); row.addView(c, l);
        }
    }
}
