package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** AI quick clean: analyses the next batch, then shows «Basura» and «Para guardar» grids, everything pre-selected; one tap each. */
public class GridActivity extends Ui {
    static final int BATCH = 120;
    private LinearLayout col; private TextView progress;
    private final List<Media.Item> trashS = new ArrayList<>(), keepS = new ArrayList<>();
    private final Set<String> selT = new HashSet<>(), selK = new HashSet<>();
    private final Map<String, String> why = new HashMap<>();
    private volatile boolean stop;
    private int asked;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(44), dp(16), dp(48)); sv.setBackgroundColor(BG);
        sv.addView(col); setContentView(sv);
        analyse();
    }
    @Override protected void onDestroy() { stop = true; super.onDestroy(); }

    private void analyse() {
        col.removeAllViews(); trashS.clear(); keepS.clear(); selT.clear(); selK.clear(); asked = 0;
        col.addView(largeTitle("Limpieza"));
        progress = text("Buscando…", 15, MUTED, false); col.addView(progress, lp(-1, -2, 10));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(BATCH);
        col.addView(pb, lp(-1, dp(8), 10));
        boolean oldest = Media.prefs(this).getBoolean("oldest", false);
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, oldest);
            List<Media.Item> batch = pend.subList(0, Math.min(BATCH, pend.size()));
            Set<String> hashes = new HashSet<>();
            int n = 0;
            for (Media.Item it : batch) {
                if (stop) return;
                Ai.Verdict v = Ai.judge(this, it, hashes);
                why.put(it.key(), v.why);
                if (v.kind == Ai.TRASH) { trashS.add(it); selT.add(it.key()); } else if (v.kind == Ai.KEEP) { keepS.add(it); selK.add(it.key()); } else asked++;
                int k = ++n;
                runOnUiThread(() -> { pb.setProgress(k); progress.setText("Analizando " + k + " de " + batch.size() + " · " + trashS.size() + " basura · " + keepS.size() + " para guardar"); });
            }
            Ai.save(this);
            int total = pend.size();
            runOnUiThread(() -> results(total));
        }).start();
    }

    private int lastTotal;
    private void results(int total) {
        lastTotal = total;
        col.removeAllViews();
        LinearLayout hr = new LinearLayout(this); hr.setGravity(Gravity.CENTER_VERTICAL);
        hr.addView(largeTitle("Limpieza"), new LinearLayout.LayoutParams(0, -2, 1));
        TextView tr = chip("🗑 Papelera", CARD, FG); tr.setElevation(dp(1)); tr.setOnClickListener(v -> startActivity(new Intent(this, AllActivity.class).putExtra("mode", "trash"))); hr.addView(tr);
        col.addView(hr);
        col.addView(sizePicker(() -> results(lastTotal)), lp(-2, -2, 12));
        if (trashS.isEmpty() && keepS.isEmpty()) {
            col.addView(text(total == 0 ? "No hay nada pendiente. ¡Todo revisado!" : "En este grupo la IA no está segura de nada: revísalas una por una.", 15, MUTED, false), lp(-1, -2, 12));
        }
        section("Basura sugerida", trashS, selT, RED);
        if (!trashS.isEmpty()) {
            TextView t = button("Mover " + selT.size() + " a la papelera", RED, 0xffffffff);
            t.setOnClickListener(v -> {
                List<Media.Item> l = new ArrayList<>(); for (Media.Item it : trashS) if (selT.contains(it.key())) l.add(it);
                trash(l, () -> { trashS.removeAll(l); results(total - l.size()); });
            });
            col.addView(t, lp(-1, -2, 10));
        }
        section("Para guardar", keepS, selK, GREEN);
        if (!keepS.isEmpty()) {
            TextView k = button("Guardar " + selK.size() + " en Google Fotos", GREEN, 0xffffffff);
            k.setOnClickListener(v -> {
                List<Media.Item> l = new ArrayList<>(); for (Media.Item it : keepS) if (selK.contains(it.key())) l.add(it);
                k.setText("Guardando…"); k.setEnabled(false);
                new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                    runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en «WhatsApp guardadas»", Toast.LENGTH_SHORT).show(); keepS.removeAll(l); results(total - l.size()); }); }).start();
            });
            col.addView(k, lp(-1, -2, 10));
            if (selK.size() < keepS.size() && !selK.isEmpty()) {
                TextView k2 = button("Guardar " + selK.size() + " y mandar " + (keepS.size() - selK.size()) + " a la papelera", CARD, RED);
                k2.setElevation(dp(1));
                k2.setOnClickListener(v -> {
                    List<Media.Item> keep = new ArrayList<>(), rest = new ArrayList<>();
                    for (Media.Item it : keepS) (selK.contains(it.key()) ? keep : rest).add(it);
                    new Thread(() -> { for (Media.Item it : keep) Media.keep(this, it); Media.markDone(this, keep, true);
                        runOnUiThread(() -> { keepS.removeAll(keep); trash(rest, () -> { keepS.removeAll(rest); results(lastTotal - keep.size()); }); }); }).start();
                });
                col.addView(k2, lp(-1, -2, 8));
            }
        }
        if (asked > 0) {
            TextView a = button("👆 Revisar " + asked + " dudosas una por una", CARD, ACC); a.setElevation(dp(1));
            a.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)));
            col.addView(a, lp(-1, -2, 18));
        }
        if (total > BATCH) {
            TextView more = button("Analizar las siguientes " + BATCH, ACC2, ACC);
            more.setOnClickListener(v -> analyse());
            col.addView(more, lp(-1, -2, 10));
        }
        col.addView(text("Toca una foto para marcarla o desmarcarla. Mantenla presionada para verla en grande como tarjeta.", 12.5f, MUTED, false), lp(-1, -2, 14));
    }
    private void section(String title, List<Media.Item> list, Set<String> sel, int color) {
        if (list.isEmpty()) return;
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL);
        tt.addView(text(title + "  " + list.size(), 22, FG, true));
        tt.addView(text(list == trashS ? "Cadenas, memes, capturas y duplicadas" : "Personas, mascotas, paseos y momentos", 14, MUTED, false));
        h.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        boolean allOn = sel.size() == list.size();
        TextView t = chip(allOn ? "Desmarcar todo" : "Marcar todo", color == RED ? RED2 : GREEN2, color);
        t.setOnClickListener(v -> { if (sel.size() == list.size()) sel.clear(); else for (Media.Item it : list) sel.add(it.key()); results(lastTotal); });
        h.addView(t);
        col.addView(h, lp(-1, -2, 26));
        int per = cols(), size = cellSize(per, 16);
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 12 : 4)); }
            FrameLayout cell = cell(list.get(i), size, sel, null);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(size, size); if (i % per > 0) cl.leftMargin = dp(4);
            row.addView(cell, cl);
        }
    }
    @Override void onSelection() { refreshButtons(); }
    private void refreshButtons() {
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
            if (!(v instanceof TextView)) continue;
            String t = ((TextView) v).getText().toString();
            if (t.startsWith("Mover ")) ((TextView) v).setText("Mover " + selT.size() + " a la papelera");
            if (t.startsWith("Guardar ") && t.contains("Google Fotos")) ((TextView) v).setText("Guardar " + selK.size() + " en Google Fotos");
        }
    }
}
