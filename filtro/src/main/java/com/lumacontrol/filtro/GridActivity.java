package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** AI quick clean: analyses the next batch, then shows «Basura» and «Para guardar» grids, everything pre-selected; one tap each. */
public class GridActivity extends Ui {
    private LinearLayout col; private TextView progress;
    private final List<Media.Item> trashS = new ArrayList<>(), keepS = new ArrayList<>();
    private final Set<String> selT = new HashSet<>(), selK = new HashSet<>();
    private final Map<String, String> why = new HashMap<>();
    private volatile boolean stop;
    private int asked;

    private final List<Media.Item> askS = new ArrayList<>(); private final Set<String> selA = new HashSet<>();
    private String mode = "both"; // trash | keep | both
    int batch() { return Media.prefs(this).getInt("batch", 120); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48)); sv.setBackgroundColor(BG);
        sv.addView(col); setContentView(sv);
        ask();
    }
    /** First: what do you want to do today? */
    private void ask() {
        col.removeAllViews();
        col.addView(largeTitle("Limpieza"));
        col.addView(scope(), lp(-2, -2, 6));
        col.addView(text("¿Qué quieres hacer?", 20, FG, true), lp(-1, -2, 22));
        choice("🗑", "Eliminar basura", "La IA busca cadenas, memes, capturas y duplicadas", RED, RED2, "trash");
        choice("♥", "Guardar mis fotos", "La IA busca personas, mascotas, paseos y momentos", GREEN, GREEN2, "keep");
        choice("✨", "Las dos cosas", "Te muestra ambas y las dudosas", ACC, ACC2, "both");
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(text("Fotos por análisis", 15, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
        for (int n : new int[]{60, 120, 300, 600, 2000}) {
            boolean on = n == batch(); TextView c = chip(n == 2000 ? "Todas" : String.valueOf(n), on ? FG : CARD, on ? 0xffffffff : FG); if (!on) c.setElevation(dp(1)); c.setTextSize(13);
            c.setOnClickListener(v -> { Media.prefs(this).edit().putInt("batch", n).apply(); ask(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(5); r.addView(c, l);
        }
        col.addView(r, lp(-1, -2, 22));
        col.addView(text("Lo ya analizado sale al instante; lo nuevo tarda ~0,3 s por foto. «Analizar todas» en el inicio lo deja listo de antemano.", 12.5f, MUTED, false), lp(-1, -2, 8));
    }
    private void choice(String icon, String title, String desc, int color, int bg, String m) {
        LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); c.setBackground(round(CARD, 24)); c.setElevation(dp(1)); c.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView ic = text(icon, 22, color, true); ic.setGravity(Gravity.CENTER); ic.setBackground(round(bg, 16)); c.addView(ic, new LinearLayout.LayoutParams(dp(50), dp(50)));
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(14), 0, 0, 0);
        t.addView(text(title, 17, FG, true)); t.addView(text(desc, 13, MUTED, false)); c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(text("›", 24, 0xffc4c4cc, false));
        c.setOnClickListener(v -> { mode = m; analyse(); });
        col.addView(c, lp(-1, -2, 10));
    }
    /** Back from the swipe review: drop what was decided there. */
    @Override protected void onRestart() { super.onRestart(); if (lastTotal > 0) {
        Set<String> d = Media.done(this); trashS.removeIf(it -> d.contains(it.key())); keepS.removeIf(it -> d.contains(it.key())); askS.removeIf(it -> d.contains(it.key())); results(lastTotal); } }
    @Override protected void onDestroy() { stop = true; super.onDestroy(); }

    private void analyse() {
        col.removeAllViews(); trashS.clear(); keepS.clear(); askS.clear(); selT.clear(); selK.clear(); selA.clear(); asked = 0;
        col.addView(largeTitle("Limpieza"));
        progress = text("Buscando…", 15, MUTED, false); col.addView(progress, lp(-1, -2, 10));
        int B = batch();
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(B);
        col.addView(pb, lp(-1, dp(8), 10));
        boolean oldest = Media.prefs(this).getBoolean("oldest", false);
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, oldest);
            List<Media.Item> batch = pend.subList(0, Math.min(B, pend.size()));
            Set<String> hashes = new HashSet<>();
            int n = 0;
            for (Media.Item it : batch) {
                if (stop) return;
                Ai.Verdict v = Ai.judge(this, it, hashes);
                why.put(it.key(), v.why);
                if (v.kind == Ai.TRASH) { trashS.add(it); selT.add(it.key()); } else if (v.kind == Ai.KEEP) { keepS.add(it); selK.add(it.key()); } else { askS.add(it); asked++; }
                int k = ++n;
                if (k % 5 == 0 || k == batch.size()) runOnUiThread(() -> { pb.setMax(batch.size()); pb.setProgress(k); progress.setText("Analizando " + k + " de " + batch.size() + " · " + trashS.size() + " basura · " + keepS.size() + " para guardar"); });
                if (k % 100 == 0) Ai.save(this);
            }
            Ai.save(this);
            int total = pend.size();
            runOnUiThread(() -> results(total));
        }).start();
    }

    private int lastTotal; private String q = Find.q; private final android.os.Handler qh = new android.os.Handler(android.os.Looper.getMainLooper());
    private Find.Result fr; private String frFor = "", running = null;
    private List<Media.Item> match(List<Media.Item> l) {
        String qq = q.trim(); if (qq.length() < 2) return l;
        if (!qq.equals(frFor)) {
            if (!qq.equals(running)) { running = qq;
                List<Media.Item> all = new ArrayList<>(trashS); all.addAll(keepS); all.addAll(askS);
                new Thread(() -> { Find.Result r = Find.run(this, all, qq); runOnUiThread(() -> { fr = r; frFor = qq; running = null; if (qq.equals(q.trim())) results(lastTotal); }); }).start(); }
            return new ArrayList<>();
        }
        Map<String, Integer> pos = new HashMap<>(); for (int i = 0; i < fr.items.size(); i++) pos.put(fr.items.get(i).key(), i);
        List<Media.Item> r = new ArrayList<>(); for (Media.Item it : l) if (pos.containsKey(it.key())) r.add(it);
        r.sort((x, y) -> pos.get(x.key()) - pos.get(y.key())); return r;
    }
    private void results(int total) {
        lastTotal = total;
        col.removeAllViews();
        col.addView(largeTitle("Limpieza"));
        col.addView(scope(), lp(-2, -2, 6));
        // view switch
        LinearLayout seg = new LinearLayout(this); seg.setBackground(round(0xffe9e8f2, 99)); seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        String[][] ms = {{"trash", "🗑 Eliminar"}, {"keep", "♥ Guardar"}, {"both", "Todo"}};
        for (String[] m : ms) { boolean on = m[0].equals(mode); TextView o = text(m[1], 14, on ? FG : MUTED, true); o.setPadding(dp(14), dp(7), dp(14), dp(7));
            if (on) { o.setBackground(round(CARD, 99)); o.setElevation(dp(1)); } o.setOnClickListener(v -> { mode = m[0]; results(lastTotal); }); seg.addView(o); }
        col.addView(seg, lp(-2, -2, 12));
        col.addView(sizePicker(() -> results(lastTotal)), lp(-2, -2, 10));
        EditText search = new EditText(this); search.setHint("🔍  Buscar: perro, playa, factura, texto…"); search.setText(q); search.setSingleLine(true);
        search.setTextSize(15); search.setTextColor(FG); search.setHintTextColor(MUTED); search.setBackground(round(CARD, 99)); search.setPadding(dp(16), dp(11), dp(16), dp(11));
        boolean focus = !q.isEmpty();
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {} public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) { qh.removeCallbacksAndMessages(null); String nq = e.toString(); qh.postDelayed(() -> { if (!nq.equals(q)) { q = nq; Find.q = nq; results(lastTotal); } }, 450); } });
        col.addView(search, lp(-1, -2, 12));
        if (focus) { search.requestFocus(); search.setSelection(q.length()); }
        if (!q.equals(Find.q)) { q = Find.q; search.setText(q); }
        List<Media.Item> trashS = match(this.trashS), keepS = match(this.keepS), askS = match(this.askS);
        if (q.trim().length() > 1) col.addView(text((!q.trim().equals(frFor) ? "Buscando…" : (trashS.size() + keepS.size() + askS.size()) + " coinciden · la búsqueda sigue activa en las otras pantallas") + (Meaning.count(this) > 0 ? "" : " · activa «Buscar por significado» para que entienda lo que se ve"), 13, MUTED, false), lp(-1, -2, 6));
        boolean showT = !mode.equals("keep"), showK = !mode.equals("trash");
        if ((showT ? trashS.size() : 0) + (showK ? keepS.size() : 0) + (mode.equals("both") ? askS.size() : 0) == 0)
            col.addView(text(total == 0 ? "No hay nada pendiente. ¡Todo revisado!" : "En este grupo la IA no encontró nada de esto. Analiza las siguientes o mira las dudosas.", 15, MUTED, false), lp(-1, -2, 12));
        if (showT) section("Basura sugerida", "Cadenas, memes, capturas y duplicadas", trashS, selT, RED);
        if (showK) section("Para guardar", "Personas, mascotas, paseos y momentos", keepS, selK, GREEN);
        if (mode.equals("both")) section("Dudosas", "La IA no está segura: tú decides", askS, selA, ACC);
        if (total > batch()) {
            TextView more = button("Analizar las siguientes " + (batch() >= 2000 ? "" : batch()), ACC2, ACC);
            more.setOnClickListener(v -> analyse());
            col.addView(more, lp(-1, -2, 22));
        }
        TextView again = button("Cambiar qué quiero hacer", CARD, FG); again.setElevation(dp(1)); again.setOnClickListener(v -> ask());
        col.addView(again, lp(-1, -2, 10));
        col.addView(text("Toca una foto para marcarla o desmarcarla; mantenla presionada para verla en grande. Los botones de cada grupo actúan sobre las marcadas: si en «Basura» ves una que quieres, márcala sola y toca Guardar.", 12.5f, MUTED, false), lp(-1, -2, 14));
    }
    private void section(String title, String desc, List<Media.Item> list, Set<String> sel, int color) {
        if (list.isEmpty()) return;
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL);
        tt.addView(text(title + "  " + list.size(), 22, FG, true));
        tt.addView(text(desc, 14, MUTED, false));
        h.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        TextView t = chip(sel.size() == list.size() ? "Desmarcar todo" : "Marcar todo", color == RED ? RED2 : color == GREEN ? GREEN2 : ACC2, color);
        t.setOnClickListener(v -> { if (sel.size() == list.size()) sel.clear(); else for (Media.Item it : list) sel.add(it.key()); results(lastTotal); });
        h.addView(t);
        col.addView(h, lp(-1, -2, 26));
        int per = cols(), size = cellSize(per, 16);
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 12 : 4)); }
            FrameLayout cell = cell(list.get(i), size, sel, null);
            if (fr != null && q.trim().equals(frFor) && fr.exact.contains(list.get(i).key())) exactBadge(cell);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(size, size); if (i % per > 0) cl.leftMargin = dp(4);
            row.addView(cell, cl);
        }
        // actions for this group, on the marked ones
        LinearLayout acts = new LinearLayout(this);
        TextView del = button("", RED2, RED), keep = button("", GREEN2, GREEN), swipe = button("👆", CARD, ACC);
        del.setTag(new Object[]{"del", sel}); keep.setTag(new Object[]{"keep", sel});
        del.setOnClickListener(v -> { List<Media.Item> l = marked(list, sel); trash(l, () -> { list.removeAll(Media.doneFilter(this, l)); sel.clear(); results(lastTotal - l.size()); }); });
        keep.setOnClickListener(v -> { List<Media.Item> l = marked(list, sel); if (l.isEmpty()) return; keep.setText("Guardando…");
            new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en Google Fotos", Toast.LENGTH_SHORT).show(); list.removeAll(l); sel.clear();
                    trash(l, () -> results(lastTotal - l.size())); }); }).start(); });
        swipe.setElevation(dp(1));
        swipe.setOnClickListener(v -> { List<Media.Item> l = marked(list, sel); if (l.isEmpty()) l = list;
            long[] ids = new long[l.size()]; for (int i = 0; i < ids.length; i++) ids[i] = l.get(i).id;
            startActivity(new Intent(this, ReviewActivity.class).putExtra("ids", ids)); });
        acts.addView(del, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, -2, 1); kl.leftMargin = dp(8); acts.addView(keep, kl);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(58), -2); sl.leftMargin = dp(8); acts.addView(swipe, sl);
        col.addView(acts, lp(-1, -2, 12));
        label(del, sel); label(keep, sel);
    }
    private static List<Media.Item> marked(List<Media.Item> list, Set<String> sel) { List<Media.Item> l = new ArrayList<>(); for (Media.Item it : list) if (sel.contains(it.key())) l.add(it); return l; }
    private void label(TextView b, Set<String> sel) {
        boolean del = "del".equals(((Object[]) b.getTag())[0]); int n = sel.size();
        b.setText(del ? "🗑 Papelera · " + n : "♥ Guardar · " + n); b.setAlpha(n == 0 ? 0.45f : 1f); b.setEnabled(n > 0);
    }
    @Override void onSelection() { refresh(col); }
    @SuppressWarnings("unchecked")
    private void refresh(ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) { View v = g.getChildAt(i);
            if (v instanceof TextView && v.getTag() instanceof Object[]) label((TextView) v, (Set<String>) ((Object[]) v.getTag())[1]);
            else if (v instanceof ViewGroup) refresh((ViewGroup) v); }
    }
}
