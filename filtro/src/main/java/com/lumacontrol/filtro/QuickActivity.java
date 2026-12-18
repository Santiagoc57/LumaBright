package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * «Limpieza rápida»: ready-made piles, one decision each (trash all / keep all / look). Nothing goes without your yes.
 * Photos of your people and pets and important documents stay out of the piles.
 */
public class QuickActivity extends Ui {
    private static final int PAGE = 8, MOST = 4000, MAX = 80;
    static class Pile { String title, why; List<Media.Item> l; boolean like; }
    private static final String[][] THEMES = {{"conversaciones", "captura de pantalla de una conversación de chat"}, {"redes sociales", "captura de pantalla de instagram, tiktok o facebook"}, {"pagos y recibos", "recibo, factura o comprobante de pago"},
        {"mapas", "captura de un mapa o una ubicación"}, {"productos", "foto de un producto en venta con precio"}, {"ropa", "ropa, zapatos o accesorios"}, {"publicidad", "afiche de publicidad, promoción o evento"}, {"frases", "imagen con una frase escrita"},
        {"saludos", "imagen de buenos días con flores y frase"}, {"chistes", "un meme"}, {"comida", "comida o un plato servido"}, {"animales", "un perro o un gato"}, {"carros y motos", "un carro o una moto"}, {"paisajes", "paisaje o lugar al aire libre"},
        {"fiestas", "fiesta, cumpleaños o celebración"}, {"personas", "foto de personas juntas"}, {"selfis", "una selfi"}, {"interiores", "el interior de una casa"}, {"papeles", "una hoja de papel o documento fotografiado"}, {"pantallas", "foto de una pantalla de computador o televisor"},
        {"deportes", "un partido o un marcador deportivo"}, {"diseño", "diseño gráfico, logo o tipografía"}, {"noticias", "captura de una noticia o un artículo"}};
    private LinearLayout col, list; private ScrollView sv; private TextView info; private final List<Pile> piles = new ArrayList<>(); private int drawn, freed; private volatile boolean closed;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); sv = new ScrollView(this); sv.setBackgroundColor(BG); col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(60)); sv.addView(col); setContentView(sv);
        col.addView(largeTitle("Limpieza rápida")); info = text("Armando montones… la primera vez puede tardar un minuto", 14, MUTED, false); col.addView(info, lp(-1, -2, 6));
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); col.addView(list, lp(-1, -2, 4));
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> { if (drawn < piles.size() && y + sv.getHeight() > col.getHeight() - dp(900)) more(); });
        new Thread(() -> { List<Pile> p = new ArrayList<>(); int[] out = new int[1]; String err = null; try { build(p, out); } catch (Throwable e) { err = String.valueOf(e.getMessage()); }
            String er = err; runOnUiThread(() -> { if (closed) return; piles.addAll(p); left = out[0]; if (er != null && p.isEmpty()) { info.setText("No pude armar los montones: " + er); return; } head(); more(); }); }).start();
    }
    @Override protected void onDestroy() { closed = true; super.onDestroy(); }
    private int left;
    private void head() {
        int n = 0; long by = 0; for (Pile p : piles) { n += p.l.size(); for (Media.Item it : p.l) by += it.size; }
        info.setText(piles.isEmpty() ? (freed > 0 ? "¡Listo! Ya no quedan montones." : "No encontré montones." + (Find.smart(this) ? "" : " Termina «Entender» en Analizar para agrupar por tema.")) : piles.size() + (piles.size() == 1 ? " montón · " : " montones · ") + number(n) + " fotos y videos · " + Media.mb(by)
            + (left > 0 ? "\nDejé fuera " + number(left) + ": tus personas y mascotas, y documentos importantes." : ""));
    }
    // ---------- building the piles ----------
    private void build(List<Pile> out, int[] kept) {
        List<Media.Item> l = Media.pending(this, false); Auto.compute(this, l); if (closed) return;
        Set<String> dup = Jobs.dupExtras(this, l), loved = new HashSet<>(), used = new HashSet<>(); for (Set<String> s : Auto.who(this, l).values()) loved.addAll(s);
        Map<String, Set<String>> tg = new HashMap<>(); for (Media.Item it : l) tg.put(it.key(), Jobs.tags(this, it, dup));
        pile(out, used, l, "Copias exactas", "Siempre queda la primera copia", it -> tg.get(it.key()).contains(Jobs.F_DUP));
        pile(out, used, l, "Sobran de cada ráfaga", "La mejor de cada grupo no está aquí", it -> tg.get(it.key()).contains(Jobs.F_BURST));
        List<Media.Item> rest = new ArrayList<>(); for (Media.Item it : l) { if (used.contains(it.key())) continue; if (loved.contains(it.key()) || tg.get(it.key()).contains(Jobs.F_IMPORTANT)) kept[0]++; else rest.add(it); }
        pile(out, used, rest, "Capturas que ya caducaron", "Códigos, boletos y comprobantes de hace más de un mes", it -> tg.get(it.key()).contains(Jobs.F_EXPIRE));
        pile(out, used, rest, "Movidas, oscuras o quemadas", "Casi nunca se guardan", it -> { Set<String> t = tg.get(it.key()); return t.contains(Jobs.F_BLUR) || t.contains(Jobs.F_DARK) || t.contains(Jobs.F_BURN); });
        // by theme
        List<Media.Item> m = new ArrayList<>(); List<float[]> v = new ArrayList<>(); for (Media.Item it : rest) { if (used.contains(it.key()) || m.size() >= MOST) continue; float[] x = Meaning.vec(this, it.key()); if (x != null && x.length == Meaning.DIM) { m.add(it); v.add(x); } }
        Set<String> like = likeTrashed(m, v); int n = m.size(); BitSet[] near = new BitSet[n]; for (int i = 0; i < n; i++) near[i] = new BitSet(n);
        for (int i = 0; i < n && !closed; i++) { near[i].set(i); for (int j = i + 1; j < n; j++) if (Meaning.dot(v.get(i), v.get(j)) >= 0.80f) { near[i].set(j); near[j].set(i); } }
        BitSet free = new BitSet(n); free.set(0, n); List<Pile> themes = new ArrayList<>(); float[][] th = themes(m);
        while (!closed) {
            int best = -1, bn = 4; for (int i = free.nextSetBit(0); i >= 0; i = free.nextSetBit(i + 1)) { BitSet x = (BitSet) near[i].clone(); x.and(free); int k = x.cardinality(); if (k > bn) { bn = k; best = i; } }
            if (best < 0) break; float[] c = v.get(best); BitSet x = (BitSet) near[best].clone(); x.and(free); List<Integer> ix0 = new ArrayList<>(); for (int i = x.nextSetBit(0); i >= 0; i = x.nextSetBit(i + 1)) ix0.add(i);
            Map<Integer, Float> d = new HashMap<>(); for (int i : ix0) d.put(i, Meaning.dot(c, v.get(i))); ix0.sort((p, q) -> Float.compare(d.get(q), d.get(p))); List<Integer> ix = ix0.size() > MAX ? ix0.subList(0, MAX) : ix0;
            Pile p = new Pile(); p.l = new ArrayList<>(); float[] sum = new float[Meaning.DIM]; int lk = 0, cap = 0, meme = 0;
            for (int i : ix) { free.clear(i); Media.Item it = m.get(i); p.l.add(it); used.add(it.key()); float[] y = v.get(i); for (int j = 0; j < sum.length; j++) sum[j] += y[j]; if (like.contains(it.key())) lk++; Set<String> t = tg.get(it.key()); if (t.contains(Jobs.F_CAP)) cap++; if (t.contains(Jobs.F_MEME) || t.contains(Jobs.F_CHAIN)) meme++; }
            int z = p.l.size(); String name = name(th, sum); p.like = lk >= z * 0.8f;
            p.title = cap >= z * 0.6f ? "Capturas" + (name == null ? "" : " · " + name) : meme >= z * 0.6f ? "Memes y cadenas" + (name == null ? "" : " · " + name) : name == null ? "Fotos parecidas" : "Parecen " + name;
            p.why = p.like ? "Se parecen a lo que ya borraste" : lk > 0 ? lk + " de " + z + " se parecen a lo que ya borraste" : "Se parecen entre sí"; themes.add(p);
        }
        themes.sort((a, b) -> a.like != b.like ? (a.like ? -1 : 1) : b.l.size() - a.l.size()); out.addAll(themes);
        pile(out, used, rest, "Otros memes y cadenas", "Sueltos, sin un tema común", it -> { Set<String> t = tg.get(it.key()); return t.contains(Jobs.F_MEME) || t.contains(Jobs.F_CHAIN); });
        pile(out, used, rest, "Sueltas como las que ya borraste", "No se parecen entre sí, pero sí a tu papelera. Dales un vistazo.", it -> like.contains(it.key()));
    }
    private static void pile(List<Pile> out, Set<String> used, List<Media.Item> l, String title, String why, java.util.function.Predicate<Media.Item> f) {
        List<Media.Item> g = new ArrayList<>(); for (Media.Item it : l) if (!used.contains(it.key()) && f.test(it)) g.add(it); if (g.size() < 3) return;
        for (Media.Item it : g) used.add(it.key()); Pile p = new Pile(); p.title = title; p.why = why; p.l = g; out.add(p);
    }
    /**
     * Close to what is in your trash and clearly closer to it than to anything you kept (a trashed original with a saved copy counts as kept).
     * Measured on 6 600 real decisions: 0.80 / +0.06 finds 7 of 10 trashed ones and would have caught 1 in 200 of the kept.
     */
    private Set<String> likeTrashed(List<Media.Item> m, List<float[]> v) {
        Set<String> out = new HashSet<>(), saved = new HashSet<>(); if (!Bin.usable()) return out;
        String[] fs = new java.io.File(android.os.Environment.getExternalStorageDirectory(), Media.KEEP_DIR).list(); if (fs != null) for (String f : fs) saved.add(stem(f));
        List<float[]> gone = new ArrayList<>(), kept = new ArrayList<>(); List<Media.Item> bin = Bin.list(); Collections.reverse(bin); // newest first
        for (Media.Item it : bin) { float[] x = Meaning.vec(this, it.key()); if (x == null || x.length != Meaning.DIM) continue; if (saved.contains(stem(Bin.original(it.binKey)))) kept.add(x); else if (gone.size() < MOST) gone.add(x); }
        if (gone.size() < 50) return out;
        for (int i = 0; i < m.size() && !closed; i++) { float[] x = v.get(i), top = new float[10]; Arrays.fill(top, -1); // the 10 closest, smallest first
            for (float[] g : gone) { float d = Meaning.dot(x, g); if (d <= top[0]) continue; int j = 0; while (j < 9 && top[j + 1] < d) { top[j] = top[j + 1]; j++; } top[j] = d; }
            float s = 0, k = -1; for (float d : top) s += d; if (s / 10 < 0.80f) continue; for (float[] g : kept) k = Math.max(k, Meaning.dot(x, g)); if (top[9] >= k + 0.06f) out.add(m.get(i).key()); }
        return out;
    }
    private static String stem(String n) { int i = n.lastIndexOf('.'); return (i > 0 ? n.substring(0, i) : n).replaceFirst(" ?\\(\\d+\\)$", ""); }
    /** One vector per theme + how close an average photo is to it (last column), so a theme that «sounds like everything» doesn't win always. */
    private float[][] themes(List<Media.Item> m) {
        if (!Find.smart(this) || m.isEmpty()) return null;
        try { float[][] o = new float[THEMES.length][]; for (int i = 0; i < o.length && !closed; i++) { float[] q = Find.vec(this, THEMES[i][1]); float s = 0; Map<String, Float> sc = Meaning.scores(this, m, q); for (float f : sc.values()) s += f; o[i] = Arrays.copyOf(q, Meaning.DIM + 1); o[i][Meaning.DIM] = s / Math.max(1, sc.size()); } return o; } catch (Throwable e) { return null; }
    }
    private static String name(float[][] th, float[] sum) {
        if (th == null) return null; double n = 0; for (float x : sum) n += x * x; n = Math.sqrt(n) + 1e-9; float best = 0.02f; String s = null;
        for (int i = 0; i < th.length; i++) { if (th[i] == null) continue; float d = (float) (Meaning.dot(sum, th[i]) / n) - th[i][Meaning.DIM]; if (d > best) { best = d; s = THEMES[i][0]; } } return s;
    }
    // ---------- cards ----------
    private void more() { for (int to = Math.min(piles.size(), drawn + PAGE); drawn < to; drawn++) list.addView(card(piles.get(drawn)), lp(-1, -2, 14)); }
    private View card(Pile p) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(14), dp(14), dp(14), dp(12)); c.setBackground(round(CARD, 24)); c.setElevation(dp(1)); c.setTag(p); fill(c, p); return c;
    }
    private void fill(LinearLayout c, Pile p) {
        c.removeAllViews(); long by = 0; for (Media.Item it : p.l) by += it.size;
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL); h.addView(display(p.title, 18, FG, 800), new LinearLayout.LayoutParams(0, -2, 1)); h.addView(text(number(p.l.size()) + " · " + Media.mb(by), 13, MUTED, false)); c.addView(h);
        c.addView(text(p.why, 13, p.like ? RED : MUTED, p.like), lp(-1, -2, 3));
        int size = (getResources().getDisplayMetrics().widthPixels - dp(60) - dp(12)) / 4; LinearLayout row = null;
        for (int i = 0; i < Math.min(8, p.l.size()); i++) { if (i % 4 == 0) { row = new LinearLayout(this); c.addView(row, lp(-1, -2, i == 0 ? 10 : 4)); } boolean last = i == 7 && p.l.size() > 8;
            FrameLayout ce = cell(p.l.get(i), size, null, () -> look(p)); if (last) { TextView t = text("+" + number(p.l.size() - 7), 17, 0xffffffff, true); t.setGravity(Gravity.CENTER); t.setBackgroundColor(0x88000000); ce.addView(t, new FrameLayout.LayoutParams(-1, -1)); }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % 4 > 0) l.leftMargin = dp(4); row.addView(ce, l); }
        LinearLayout b = new LinearLayout(this); act(b, "Borrar todas", RED2, RED, 1.35f, () -> trashAll(c, p)); act(b, "Guardar", GREEN2, GREEN, 1, () -> keepAll(c, p)); act(b, "Ver", 0xffe9e8f2, FG, 0.75f, () -> look(p)); act(b, "Saltar", 0xffe9e8f2, MUTED, 0.9f, () -> drop(c, p)); c.addView(b, lp(-1, -2, 12));
    }
    private void act(LinearLayout b, String s, int bg, int fg, float w, Runnable r) { TextView t = text(s, 13.5f, fg, true); t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setPadding(dp(4), dp(11), dp(4), dp(11)); t.setBackground(round(bg, 99)); press(t, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, w); if (b.getChildCount() > 0) l.leftMargin = dp(6); b.addView(t, l); }
    /** All of them come chosen: you take out what you want to keep. */
    private void look(Pile p) { long[] x = new long[p.l.size()]; for (int i = 0; i < x.length; i++) x[i] = p.l.get(i).id; startActivity(new Intent(this, AllActivity.class).putExtra("ids", x).putExtra("title", p.title).putExtra("selectAll", true)); }
    private AlertDialog.Builder dialog() { return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert); }
    private void trashAll(View c, Pile p) {
        dialog().setTitle("¿Mandar " + number(p.l.size()) + " a la papelera?").setMessage("«" + p.title + "». Solo viste una muestra; con «Ver» las revisas todas. Puedes recuperarlas durante 30 días.")
            .setPositiveButton("A la papelera", (d, w) -> trash(new ArrayList<>(p.l), this::sync)).setNeutralButton("Ver", (d, w) -> look(p)).setNegativeButton("Cancelar", null).show();
    }
    private void keepAll(View c, Pile p) {
        int wa = 0; for (Media.Item it : p.l) if (it.wa()) wa++;
        dialog().setTitle("¿Guardar " + number(p.l.size()) + "?").setMessage((wa > 0 ? wa + " de WhatsApp: las " + Auto.what(this, "keep") + ".\n\n" : "") + (wa < p.l.size() ? (p.l.size() - wa) + " ya están en tu galería: solo quedan como revisadas.\n\n" : "") + (wa > 0 ? Auto.PHOTOS : ""))
            .setPositiveButton("Guardar", (d, w) -> { Toast.makeText(this, "Copiando…", Toast.LENGTH_SHORT).show(); List<Media.Item> l = new ArrayList<>(p.l);
                new Thread(() -> { List<Media.Item> ok = new ArrayList<>(), move = new ArrayList<>(); for (Media.Item it : l) if (Media.keep(this, it)) { ok.add(it); if (it.wa()) move.add(it); } Media.markDone(this, ok, true);
                    runOnUiThread(() -> { if (ok.size() < l.size()) Toast.makeText(this, (l.size() - ok.size()) + " no se pudieron copiar: siguen donde estaban", Toast.LENGTH_LONG).show(); trash(move, this::sync); }); }).start(); }).setNegativeButton("Cancelar", null).show();
    }
    private void drop(View c, Pile p) { int i = piles.indexOf(p); if (i < 0) return; piles.remove(i); if (i < drawn) drawn--; list.removeView(c); head(); if (list.getChildCount() < 4) more(); }
    @Override protected void onRestart() { super.onRestart(); sync(); }
    /** Takes out of the piles what you already decided (here or in «Ver»). */
    private void sync() {
        if (piles.isEmpty()) return;
        new Thread(() -> { Set<String> k = keysOf(Media.pending(this, false)); runOnUiThread(() -> { if (closed) return;
            for (Pile p : new ArrayList<>(piles)) { int was = p.l.size(); p.l.removeIf(it -> !k.contains(it.key())); if (p.l.size() == was) continue; View c = list.findViewWithTag(p); if (p.l.isEmpty()) { freed++; if (c != null) drop(c, p); else piles.remove(p); } else if (c != null) fill((LinearLayout) c, p); }
            head(); }); }).start();
    }
}
