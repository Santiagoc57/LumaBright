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

    private void results(int total) {
        col.removeAllViews();
        col.addView(largeTitle("Limpieza"));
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
            TextView k = button("Guardar " + selK.size() + " en Google Fotos", GREEN, BG);
            k.setOnClickListener(v -> {
                List<Media.Item> l = new ArrayList<>(); for (Media.Item it : keepS) if (selK.contains(it.key())) l.add(it);
                k.setText("Guardando…"); k.setEnabled(false);
                new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                    runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en «WhatsApp guardadas»", Toast.LENGTH_SHORT).show(); keepS.removeAll(l); results(total - l.size()); }); }).start();
            });
            col.addView(k, lp(-1, -2, 10));
        }
        if (asked > 0) {
            TextView a = button("👆 Revisar " + asked + " dudosas una por una", CARD, FG);
            a.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class)));
            col.addView(a, lp(-1, -2, 18));
        }
        if (total > BATCH) {
            TextView more = button("Analizar las siguientes " + BATCH, CARD, ACC);
            more.setOnClickListener(v -> analyse());
            col.addView(more, lp(-1, -2, 10));
        }
        col.addView(text("Toca una foto para quitarle o ponerle la selección; mantenla presionada para verla en grande.", 12.5f, MUTED, false), lp(-1, -2, 14));
    }
    private void section(String title, List<Media.Item> list, Set<String> sel, int color) {
        if (list.isEmpty()) return;
        TextView ht = text(title + "  " + list.size(), 22, FG, true); col.addView(ht, lp(-1, -2, 26)); TextView hs = text(list == trashS ? "Cadenas, memes, capturas y duplicadas" : "Personas, mascotas, paseos y momentos", 14, MUTED, false); col.addView(hs, lp(-1, -2, 2)); TextView spacer = new TextView(this); col.addView(spacer, lp(-1, dp(8), 0));
        int per = 3, size = (getResources().getDisplayMetrics().widthPixels - dp(32) - dp(2) * (per - 1)) / per;
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, 2)); }
            Media.Item it = list.get(i);
            FrameLayout cell = new FrameLayout(this);
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setBackgroundColor(CARD);
            cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            TextView mark = text("✓", 14, 0xffffffff, true); mark.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setShape(android.graphics.drawable.GradientDrawable.OVAL); d.setColor(ACC); d.setStroke(dp(1.5f), 0xffffffff); mark.setBackground(d);
            FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END); ml.topMargin = ml.rightMargin = dp(5);
            cell.addView(mark, ml);
            if (it.video) { TextView pv = text("▶", 18, 0xffffffff, true); cell.addView(pv, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); }
            Runnable paint = () -> { boolean on = sel.contains(it.key()); mark.setVisibility(on ? View.VISIBLE : View.INVISIBLE); iv.setAlpha(on ? 1f : 0.4f); };
            paint.run();
            cell.setOnClickListener(v -> { if (!sel.remove(it.key())) sel.add(it.key()); paint.run(); refreshButtons(); });
            cell.setOnLongClickListener(v -> {
                Toast.makeText(this, why.containsKey(it.key()) ? why.get(it.key()) : "", Toast.LENGTH_SHORT).show();
                openViewer(it);
                return true;
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(size, size); if (i % per > 0) cl.leftMargin = dp(2);
            row.addView(cell, cl);
            new Thread(() -> { Bitmap b = Media.thumb(this, it, 300); if (b != null) runOnUiThread(() -> iv.setImageBitmap(b)); }).start();
        }
    }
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
