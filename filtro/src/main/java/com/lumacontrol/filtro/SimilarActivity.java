package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Similar photos side by side: the best one stays, the rest come pre-marked. «Hasta aquí» trashes only the groups you already scrolled past,
 * so you can stop whenever you want. How alike, how close in time and which one stays are yours to set.
 */
public class SimilarActivity extends Ui {
    private static final int PAGE = 40;
    private LinearLayout col, list, bar; private ScrollView sv; private TextView here, every, info; private int drawn; private volatile int gen;
    private final Set<String> sel = new HashSet<>(); private List<List<Media.Item>> groups = new ArrayList<>(), raw = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this); root.setBackgroundColor(BG); sv = new ScrollView(this);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(130)); sv.addView(col); root.addView(sv);
        bar = new LinearLayout(this); bar.setVisibility(View.GONE); here = button("", RED, 0xffffffff); here.setTextSize(15); here.setElevation(dp(8)); every = button("", CARD, RED); every.setTextSize(15); every.setElevation(dp(8));
        bar.addView(here, new LinearLayout.LayoutParams(0, -2, 1.5f)); LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(0, -2, 1); el.leftMargin = dp(8); bar.addView(every, el); bar.setClipChildren(false);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); gl.setMargins(dp(16), 0, dp(16), dp(26)); root.addView(bar, gl);
        here.setOnClickListener(v -> ask(seen())); every.setOnClickListener(v -> ask(groups.size()));
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> { if (list != null && drawn < groups.size() && y + sv.getHeight() > col.getHeight() - dp(900)) more(); onSelection(); });
        setContentView(root); analyse();
    }
    @Override protected void onDestroy() { gen++; super.onDestroy(); }

    private void analyse() {
        int my = ++gen; col.removeAllViews(); list = null; sel.clear(); groups = new ArrayList<>(); bar.setVisibility(View.GONE);
        col.addView(largeTitle("Similares")); col.addView(scope(), lp(-2, -2, 6));
        TextView p = text("Buscando fotos parecidas…", 15, MUTED, false); col.addView(p, lp(-1, -2, 6));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); col.addView(pb, lp(-1, dp(8), 12));
        int[] cfg = cfg();
        new Thread(() -> {
            List<List<Media.Item>> g = Similar.groups(this, Media.pending(this, false), (d, t) -> runOnUiThread(() -> { pb.setMax(t); pb.setProgress(d); p.setText("Comparando " + d + " de " + t + "… (la primera vez tarda, luego es rápido)"); }), cfg[0], cfg[1]);
            for (List<Media.Item> x : g) keepFirst(x, cfg[2]); Set<String> ex = excluded(g);
            runOnUiThread(() -> { if (my != gen) return; raw = g; groups = filter(g, ex); mark(); show(); });
        }).start();
    }
    // ---------- settings ----------
    private static final String[][] OPT = {
        {"Casi idénticas", "Parecidas", "Amplio", "Muy amplio"}, {"2 minutos", "El mismo día", "Cualquier fecha"}, {"La más pesada", "La de mejor calidad", "La más nueva", "La más antigua"}};
    private static final String[][] SUB = {
        {"la misma toma repetida", "lo normal", "misma escena, otro ángulo", "mismo tema; revisa bien"}, {"solo ráfagas", "", "también reenviadas otro día"}, {"suele ser la original", "nítida, bien de luz, ojos abiertos", "", ""}};
    private static final String[] KEY = {"simLevel", "simTime", "simBest"}, HEAD = {"Qué tan parecidas", "Tomadas con una diferencia de", "Cuál se queda"}; private static final int[] DEF = {1, 2, 0};
    private int[] cfg() { int[] o = new int[3]; for (int i = 0; i < 3; i++) o[i] = Media.prefs(this).getInt(KEY[i], DEF[i]); return o; }
    private void settings() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); int[] now = cfg(), was = cfg(); android.app.Dialog[] d = new android.app.Dialog[1]; Runnable[] fill = new Runnable[1];
        fill[0] = () -> { c.removeAllViews();
            c.addView(text("Comparo dos cosas: la forma y la luz de la imagen, y lo que la IA entiende que hay en ella" + (Find.smart(this) ? "." : " (esto último cuando termines «Entender» en Analizar)."), 13.5f, MUTED, false));
            for (int i = 0; i < 3; i++) { int k = i; c.addView(sheetHeader(HEAD[i])); for (int j = 0; j < OPT[i].length; j++) { int w = j; c.addView(sheetRow(OPT[i][j], SUB[i][j], now[i] == j, () -> { now[k] = w; fill[0].run(); })); } }
            if (now[0] > 1) c.addView(text("En amplio no marco nada por ti: entran fotos distintas que quizá quieras guardar.", 13, RED, false), lp(-1, -2, 8)); };
        fill[0].run(); TextView ok = button("Buscar así", ACC, 0xffffffff);
        ok.setOnClickListener(v -> { d[0].dismiss(); if (Arrays.equals(now, was)) return; android.content.SharedPreferences.Editor e = Media.prefs(this).edit(); for (int i = 0; i < 3; i++) e.putInt(KEY[i], now[i]); e.apply(); analyse(); });
        d[0] = sheet("Cómo buscar similares", c, ok);
    }
    private void keepFirst(List<Media.Item> g, int how) {
        Media.Item best = how == 1 ? Auto.best(this, g) : how == 2 ? Collections.max(g, (a, b) -> Long.compare(Similar.when(this, a), Similar.when(this, b))) : how == 3 ? Collections.min(g, (a, b) -> Long.compare(Similar.when(this, a), Similar.when(this, b))) : g.get(0);
        if (best != null && g.remove(best)) g.add(0, best);
    }
    /** Pre-marks every copy but the best, except in the wide levels. */
    private void mark() { sel.clear(); if (cfg()[0] < 2) markAll(); }
    private void markAll() { for (List<Media.Item> g : groups) for (int i = 1; i < g.size(); i++) sel.add(g.get(i).key()); }

    // ---------- exclusions ----------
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
        List<List<Media.Item>> o = new ArrayList<>();
        for (List<Media.Item> x : g) { int hit = 0; for (Media.Item it : x) if (ex.contains(it.key())) hit++; if (hit * 2 < x.size()) o.add(x); }
        return o;
    }
    private void addRule() {
        List<String> names = new ArrayList<>(Faces.named(this).keySet());
        String[] o = new String[names.size() + 1]; o[0] = "🔍 Por búsqueda (ej: gatos, memes)…"; for (int i = 0; i < names.size(); i++) o[i + 1] = "👤 " + names.get(i);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("No mostrar grupos de…").setItems(o, (d, w) -> {
            if (w > 0) { save("p:" + names.get(w - 1)); return; }
            EditText e = new EditText(this); e.setHint("gatos, capturas, comida…"); FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Excluir por búsqueda").setView(f)
                .setPositiveButton("Excluir", (d2, w2) -> { String q = e.getText().toString().trim(); if (q.length() > 1) save("q:" + q); }).setNegativeButton("Cancelar", null).show();
        }).show();
    }
    private void save(String r) { Set<String> s = rules(); s.add(r); Media.prefs(this).edit().putStringSet("simEx", s).apply(); refilter(); }
    private void refilter() { int my = ++gen; List<List<Media.Item>> g = raw; new Thread(() -> { Set<String> ex = excluded(g); runOnUiThread(() -> { if (my != gen) return; groups = filter(g, ex); mark(); show(); }); }).start(); }

    // ---------- the list ----------
    private void show() {
        col.removeAllViews(); col.addView(largeTitle("Similares")); col.addView(scope(), lp(-2, -2, 6)); int[] c = cfg();
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout row = new LinearLayout(this); row.setPadding(0, 0, 0, dp(3)); hs.addView(row);
        TextView set = menuChip(R.drawable.ln_tune, OPT[0][c[0]] + " · " + OPT[1][c[1]].toLowerCase(new Locale("es")), false); set.setOnClickListener(v -> settings()); row.addView(set);
        TextView add = menuChip(R.drawable.ln_block, "Excluir", false); add.setOnClickListener(v -> addRule()); LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, -2); al.leftMargin = al.rightMargin = dp(8); row.addView(add, al);
        for (String r : rules()) row.addView(activeChip("Sin " + r.substring(2), false, () -> { Set<String> s = rules(); s.remove(r); Media.prefs(this).edit().putStringSet("simEx", s).apply(); refilter(); }));
        TextView m = chip(sel.isEmpty() ? "Marcar todas menos la mejor" : "Quitar marcas", ACC2, ACC); m.setOnClickListener(v -> { if (sel.isEmpty()) markAll(); else sel.clear(); show(); }); if (!groups.isEmpty()) row.addView(m);
        col.addView(hs, lp(-1, -2, 10)); info = text("", 15, MUTED, false); col.addView(info, lp(-1, -2, 4));
        if (!groups.isEmpty()) col.addView(text("Toca una foto para marcarla o desmarcarla; mantenla presionada para verla en grande. «Hasta aquí» borra solo lo marcado en los grupos que ya pasaste.", 13, MUTED, false), lp(-1, -2, 4));
        if (c[0] > 1) { LinearLayout w = new LinearLayout(this); w.setOrientation(LinearLayout.VERTICAL); w.setPadding(dp(16), dp(14), dp(16), dp(14)); w.setBackground(round(ACC2, 22));
            w.addView(text("Buscas en «" + OPT[0][c[0]] + "»: entran fotos distintas, por eso no marco ninguna.", 14, FG, false)); TextView rec = chip("Volver a lo recomendado", ACC, 0xffffffff); rec.setOnClickListener(v -> { android.content.SharedPreferences.Editor e = Media.prefs(this).edit(); for (String k : KEY) e.remove(k); e.apply(); analyse(); }); w.addView(rec, lp(-2, -2, 10)); col.addView(w, lp(-1, -2, 12)); }
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); col.addView(list); drawn = 0; sv.scrollTo(0, 0); more(); col.post(this::onSelection);
    }
    private void more() {
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy", new Locale("es")); int size = dp(112);
        for (int end = Math.min(groups.size(), drawn + PAGE); drawn < end; drawn++) { List<Media.Item> g = groups.get(drawn);
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(round(CARD, 24)); card.setElevation(dp(1)); card.setPadding(dp(14), dp(12), 0, dp(14));
            card.addView(text(g.size() + " parecidas · " + f.format(new Date(Similar.when(this, g.get(0)))), 14, FG, true));
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout row = new LinearLayout(this); row.setPadding(0, 0, dp(14), 0);
            for (int i = 0; i < g.size(); i++) { FrameLayout c = cell(g.get(i), size, sel, null);
                if (i == 0) { TextView best = text("★ Se queda", 11, 0xffffffff, true); best.setPadding(dp(7), dp(2), dp(7), dp(2)); best.setBackground(round(GREEN, 99)); FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); bl.rightMargin = bl.bottomMargin = dp(6); c.addView(best, bl); }
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i > 0) l.leftMargin = dp(6); row.addView(c, l); }
            hs.addView(row); card.addView(hs, lp(-1, -2, 10)); list.addView(card, lp(-1, -2, 14)); }
    }
    /** How many groups are fully above the bottom buttons: what you have really seen. */
    private int seen() {
        if (list == null) return 0; int y = sv.getScrollY() + sv.getHeight() - dp(96) - list.getTop(), n = 0;
        while (n < list.getChildCount() && list.getChildAt(n).getHeight() > 0 && list.getChildAt(n).getBottom() <= y) n++; return n;
    }
    private List<Media.Item> marked(int upTo) { List<Media.Item> l = new ArrayList<>(); for (int i = 0; i < Math.min(upTo, groups.size()); i++) for (Media.Item it : groups.get(i)) if (sel.contains(it.key())) l.add(it); return l; }
    private void ask(int upTo) {
        List<Media.Item> l = marked(upTo); if (l.isEmpty()) return; long b = 0; for (Media.Item it : l) b += it.size; boolean all = upTo >= groups.size(); int unseen = groups.size() - seen();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Mandar " + number(l.size()) + " a la papelera?")
            .setMessage(Media.mb(b) + (all ? ", de los " + number(groups.size()) + " grupos." + (unseen > 0 ? " Todavía no has visto " + number(unseen) + " de ellos." : "") : ", solo de los " + number(upTo) + " grupos que ya pasaste. Los otros " + number(groups.size() - upTo) + " quedan igual.") + "\nSe pueden restaurar durante 30 días.")
            .setNegativeButton("Cancelar", null).setPositiveButton("A la papelera", (d, w) -> { List<List<Media.Item>> done = new ArrayList<>(groups.subList(0, Math.min(upTo, groups.size()))); trash(l, () -> after(l, done)); }).show();
    }
    /** The reviewed groups leave the list; the rest stay exactly as you had them. */
    private void after(List<Media.Item> l, List<List<Media.Item>> done) {
        Set<String> gone = new HashSet<>(); for (Media.Item it : Media.doneFilter(this, l)) gone.add(it.key()); if (gone.isEmpty()) return; // cancelled
        Set<List<Media.Item>> out = Collections.newSetFromMap(new IdentityHashMap<>()); out.addAll(done);
        for (List<List<Media.Item>> x : Arrays.asList(groups, raw)) x.removeIf(out::contains); sel.removeAll(gone); show();
    }
    @Override void onSelection() {
        if (list == null) return; int s = seen(); long b = 0; List<Media.Item> a = marked(groups.size()), h = marked(s); for (Media.Item it : a) b += it.size;
        info.setText(groups.isEmpty() ? "No hay fotos parecidas con estos ajustes. ✓" : number(groups.size()) + " grupos · " + number(a.size()) + " marcadas · " + Media.mb(b));
        bar.setVisibility(a.isEmpty() ? View.GONE : View.VISIBLE); here.setText("Hasta aquí · " + number(h.size())); here.setAlpha(h.isEmpty() ? 0.5f : 1f); every.setText("Todas · " + number(a.size()));
    }
}
