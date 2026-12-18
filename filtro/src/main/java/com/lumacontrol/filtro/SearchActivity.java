package com.lumacontrol.filtro;

import android.content.SharedPreferences;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;

/**
 * One search, one order (like DigUp): meaning (EmbeddingGemma, on the phone) + exact words (text in the photo, labels, chat).
 * Empty box: smart albums and your recent searches. «Buscar parecidas» arrives here with a photo instead of words.
 */
public class SearchActivity extends Ui {
    static final String[][] ALBUMS = {{"🧾 Recibos", "recibo, factura o comprobante de pago"}, {"🪪 Documentos", "cédula, documento de identidad o papel oficial"},
        {"🐶 Mascotas", "un perro o un gato"}, {"🏞 Paisajes", "paisaje o lugar al aire libre"}, {"👨‍👩‍👧 Personas", "foto de personas juntas"},
        {"🍽 Comida", "comida o un plato servido"}, {"🎉 Fiestas", "fiesta, cumpleaños o celebración"}, {"💬 Capturas de chat", "captura de pantalla de una conversación de chat"},
        {"😂 Memes", "un meme"}, {"🌅 Buenos días", "imagen de buenos días con flores y frase"}};
    /** Suggested searches: shown only when you really have some. */
    static final String[][] IDEAS = {{"🧾 Recibos", "recibo, factura o comprobante de pago"}, {"💬 Chats", "captura de pantalla de una conversación de chat"}, {"😂 Memes", "un meme"}, {"🌅 Saludos", "imagen de buenos días con flores y frase"},
        {"🍽 Comida", "comida o un plato servido"}, {"🎉 Fiestas", "fiesta, cumpleaños o celebración"}, {"🏞 Paisajes", "paisaje o lugar al aire libre"}, {"🐶 Mascotas", "un perro o un gato"}, {"🚗 Carros y motos", "un carro o una moto"},
        {"🛍 Productos", "foto de un producto en venta con precio"}, {"👗 Ropa", "ropa, zapatos o accesorios"}, {"📣 Publicidad", "afiche de publicidad, promoción o evento"}, {"📱 Redes sociales", "captura de pantalla de instagram, tiktok o facebook"},
        {"🗺 Mapas", "captura de un mapa o una ubicación"}, {"⚽ Deportes", "un partido o un marcador deportivo"}, {"🖼 Frases", "imagen con una frase escrita"}, {"📄 Papeles", "una hoja de papel o documento fotografiado"}, {"🖥 Pantallas", "foto de una pantalla de computador o televisor"}, {"🤳 Selfis", "una selfi"}};
    private LinearLayout col, res; private EditText q; private TextView info; private List<Media.Item> items = new ArrayList<>();
    private volatile boolean stop; private final Handler h = new Handler(Looper.getMainLooper());
    private Map<String, Float> sem = new HashMap<>(); private String like;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getIntent() != null) { // Buscar = the same view as everything else (filters, order, chats, selection)
            android.content.Intent i = new android.content.Intent(this, AllActivity.class).putExtra("search", true).putExtra("focus", getIntent().getBooleanExtra("focus", false));
            if (getIntent().hasExtra("like")) i.putExtra("like", getIntent().getStringExtra("like"));
            startActivity(i); finish(); return;
        }
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv);
        like = getIntent().getStringExtra("like");
        col.addView(largeTitle(like != null ? "Parecidas" : "Buscar"));
        col.addView(scope(), lp(-2, -2, 6));
        q = new EditText(this); q.setHint("perro en la playa, factura, cumpleaños…"); q.setSingleLine(true); q.setTextColor(FG); q.setHintTextColor(MUTED);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH); q.setBackground(round(0xffe9e8f2, 99)); q.setPadding(dp(18), dp(12), dp(18), dp(12)); q.setTextSize(16);
        if (like == null) col.addView(q, lp(-1, -2, 14));
        info = text("Preparando…", 13, MUTED, false); col.addView(info, lp(-1, -2, 8));
        res = new LinearLayout(this); res.setOrientation(LinearLayout.VERTICAL); col.addView(res, lp(-1, -2, 8));
        if (like == null && Find.active()) { q.setText(Find.q); q.setSelection(q.length()); }
        q.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable e) { search(); } });
        q.setOnEditorActionListener((v, a, e) -> { remember(q.getText().toString().trim()); return false; });
        if (like == null && getIntent().getBooleanExtra("focus", false)) { q.requestFocus(); getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); }
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false);
            runOnUiThread(() -> { items = l; lastFor = ""; search(); });
            if (like != null) { float[] v = Meaning.vec(this, like); if (v != null) { Map<String, Float> m = Meaning.scores(this, l, v); runOnUiThread(() -> { sem = m; search(); }); } return; }
            int n = 0, todo = 0; for (Media.Item it : l) if (!it.video && Ai.searchable(this, it) == null) todo++;
            for (Media.Item it : l) {
                if (stop) break;
                if (it.video || Ai.searchable(this, it) != null) continue;
                Ai.index(this, it); n++;
                if (n % 25 == 0) { int k = n, t = todo; Ai.save(this); runOnUiThread(() -> { info.setText("Leyendo texto de las fotos: " + k + " de " + t); }); }
            }
            Ai.save(this);
            runOnUiThread(() -> { info.setText(status()); });
        }).start();
    }
    private String status() {
        int m = Meaning.count(this);
        return m > 0 ? "🧠 Entiende " + m + " fotos por significado" + (Meaning.indexing ? " (leyendo más…)" : "") : "Solo palabras exactas · termina «Entender» en Analizar";
    }
    @Override protected void onDestroy() { stop = true; Ai.save(this); super.onDestroy(); }

    private Find.Result last; private String lastFor = "";
    private void search() {
        res.removeAllViews();
        String s = like == null ? q.getText().toString().trim() : "";
        if (like == null) Find.q = s;
        if (like == null && s.length() < 2) { home(); return; }
        if (like == null && !s.equals(lastFor)) {
            res.addView(text("Buscando…", 15, MUTED, false));
            h.removeCallbacksAndMessages(null);
            List<Media.Item> l = items;
            h.postDelayed(() -> new Thread(() -> { Find.Result r = Find.run(this, l, s); runOnUiThread(() -> { last = r; lastFor = s; if (s.equals(q.getText().toString().trim())) search(); }); }).start(), 350);
            h.postDelayed(() -> remember(s), 2500);
            return;
        }
        List<Media.Item> hits = new ArrayList<>(); Set<String> exact = new HashSet<>();
        if (like != null) {
            List<Object[]> o = new ArrayList<>(); float best = -9; for (float f : sem.values()) best = Math.max(best, f);
            for (Media.Item it : items) { Float m = sem.get(it.key()); if (m != null && !it.key().equals(like) && m >= best - 0.12f) o.add(new Object[]{it, m}); }
            o.sort((x, y) -> Float.compare((float) y[1], (float) x[1])); for (Object[] x : o) hits.add((Media.Item) x[0]);
        } else if (last != null) { hits = last.items; exact = last.exact; }
        res.addView(text(hits.size() + " resultados", 15, FG, true));
        if (!hits.isEmpty()) {
            List<Media.Item> fh = hits;
            LinearLayout acts = new LinearLayout(this);
            TextView one = chip("👆 Una por una", ACC, 0xffffffff); one.setOnClickListener(v -> { remember(s); startActivity(new android.content.Intent(this, ReviewActivity.class).putExtra("ids", ids(fh))); });
            TextView all = chip("▦ Ver todas", CARD, FG); all.setElevation(dp(1)); all.setOnClickListener(v -> { remember(s); startActivity(new android.content.Intent(this, AllActivity.class).putExtra("ids", ids(fh)).putExtra("title", "«" + s + "»")); });
            TextView clean = chip("🎯 " + Find.LEVELS[Find.precision(this)] + " ▾", CARD, FG); clean.setElevation(dp(1));
            clean.setOnClickListener(v -> new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Precisión")
                .setSingleChoiceItems(new String[]{"Exacta · pocas, casi siempre correctas", "Normal", "Amplia · trae más, algunas fallan"}, Find.precision(this), (d, w) -> { Find.setPrecision(this, w); d.dismiss(); lastFor = ""; search(); }).show());
            for (TextView t : new TextView[]{one, all, clean}) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); acts.addView(t, l); }
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.addView(acts); res.addView(hs, lp(-1, -2, 10));
        }
        int per = 3, size = cellSize(per, 16); LinearLayout row = null;
        for (int i = 0; i < Math.min(hits.size(), 300); i++) {
            Media.Item it = hits.get(i);
            if (i % per == 0) { row = new LinearLayout(this); res.addView(row, lp(-1, -2, i == 0 ? 10 : 4)); }
            FrameLayout c = cell(it, size, null, () -> { remember(s); openViewer(it); });
            if (exact.contains(it.key())) exactBadge(c);
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % per > 0) l.leftMargin = dp(4); row.addView(c, l);
        }
        if (!hits.isEmpty() && like == null) res.addView(text("«Aa»: la palabra aparece escrita en la foto o en su descripción. Las demás se parecen por significado. Esta búsqueda queda activa en Limpieza, Ver todas y Una por una hasta que la quites.", 12, MUTED, false), lp(-1, -2, 10));
    }
    static long[] ids(List<Media.Item> l) { long[] r = new long[l.size()]; for (int i = 0; i < r.length; i++) r[i] = l.get(i).id; return r; }
    /** Empty box: recent searches + smart albums. */
    private void home() {
        List<String> rec = recent();
        if (!rec.isEmpty()) {
            res.addView(text("Recientes", 15, FG, true), lp(-1, -2, 6));
            res.addView(chips(rec.toArray(new String[0]), null, true), lp(-1, -2, 8));
        }
        res.addView(text("Álbumes inteligentes", 15, FG, true), lp(-1, -2, 18));
        String[] names = new String[ALBUMS.length], prompts = new String[ALBUMS.length];
        for (int i = 0; i < ALBUMS.length; i++) { names[i] = ALBUMS[i][0]; prompts[i] = ALBUMS[i][1]; }
        res.addView(chips(names, prompts, false), lp(-1, -2, 8));
        if (Meaning.count(this) == 0) res.addView(text("Los álbumes funcionan mejor con «Buscar por significado» activo.", 12.5f, MUTED, false), lp(-1, -2, 10));
    }
    private View chips(String[] label, String[] query, boolean removable) {
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null; int w = 0, max = getResources().getDisplayMetrics().widthPixels - dp(40);
        for (int i = 0; i < label.length; i++) {
            String put = query == null ? label[i] : query[i];
            TextView c = chip((removable ? "🕘 " : "") + label[i], CARD, FG); c.setElevation(dp(1));
            c.setOnClickListener(v -> { q.setText(put); q.setSelection(put.length()); });
            if (removable) c.setOnLongClickListener(v -> { forget(put); search(); return true; });
            c.measure(0, 0); int cw = c.getMeasuredWidth() + dp(8);
            if (row == null || w + cw > max) { row = new LinearLayout(this); wrap.addView(row, lp(-1, -2, 6)); w = 0; }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); row.addView(c, l); w += cw;
        }
        return wrap;
    }
    private List<String> recent() { String r = Media.prefs(this).getString("recentQ", ""); List<String> l = new ArrayList<>(); for (String x : r.split("\n")) if (!x.isEmpty()) l.add(x); return l; }
    private void remember(String s) {
        if (s.length() < 3 || !s.equals(q.getText().toString().trim())) return;
        for (String[] a : ALBUMS) if (a[1].equals(s)) return;
        List<String> l = recent(); l.remove(s); l.add(0, s); while (l.size() > 8) l.remove(l.size() - 1);
        Media.prefs(this).edit().putString("recentQ", String.join("\n", l)).apply();
    }
    private void forget(String s) { List<String> l = recent(); l.remove(s); Media.prefs(this).edit().putString("recentQ", String.join("\n", l)).apply(); }
}
