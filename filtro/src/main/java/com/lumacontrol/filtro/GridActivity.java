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
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48)); sv.setBackgroundColor(BG);
        sv.addView(col); setContentView(sv);
        analyse();
    }
    /** Back from the swipe review: drop what was decided there. */
    @Override protected void onRestart() { super.onRestart(); if (progress != null && col.getChildCount() > 0 && (trashS.size() + keepS.size()) > 0) {
        Set<String> d = Media.done(this); trashS.removeIf(it -> d.contains(it.key())); keepS.removeIf(it -> d.contains(it.key())); results(lastTotal); } }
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
        col.addView(hr);
        col.addView(scope(), lp(-2, -2, 6));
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
            TextView sw = button("👆 Revisar estas una por una (deslizando)", ACC2, ACC);
            sw.setOnClickListener(v -> { List<Media.Item> l = new ArrayList<>(); for (Media.Item it : trashS) if (selT.contains(it.key())) l.add(it); if (l.isEmpty()) l = trashS;
                long[] ids = new long[l.size()]; for (int i = 0; i < ids.length; i++) ids[i] = l.get(i).id;
                startActivity(new Intent(this, ReviewActivity.class).putExtra("ids", ids)); });
            col.addView(sw, lp(-1, -2, 8));
        }
        section("Para guardar", keepS, selK, GREEN);
        if (!keepS.isEmpty()) {
            int rest0 = keepS.size() - selK.size();
            TextView k = button(rest0 > 0 ? "Guardar " + selK.size() + " · " + rest0 + " a la papelera" : "Guardar " + selK.size() + " en Google Fotos", GREEN, 0xffffffff);
            k.setOnClickListener(v -> {
                List<Media.Item> keep = new ArrayList<>(), rest = new ArrayList<>();
                for (Media.Item it : keepS) (selK.contains(it.key()) ? keep : rest).add(it);
                k.setText("Guardando…"); k.setEnabled(false);
                new Thread(() -> { int ok = 0; for (Media.Item it : keep) if (Media.keep(this, it)) ok++; Media.markDone(this, keep, true); int f = ok;
                    runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en «WhatsApp guardadas»", Toast.LENGTH_SHORT).show(); keepS.removeAll(keep);
                        List<Media.Item> all = new ArrayList<>(rest); all.addAll(keep);
                        trash(all, () -> { keepS.removeAll(Media.doneFilter(this, rest)); results(lastTotal - keep.size()); }); }); }).start();
            });
            col.addView(k, lp(-1, -2, 10));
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
            if (t.startsWith("Guardar ")) { int r = keepS.size() - selK.size(); ((TextView) v).setText(r > 0 ? "Guardar " + selK.size() + " · " + r + " a la papelera" : "Guardar " + selK.size() + " en Google Fotos"); }
        }
    }
}
