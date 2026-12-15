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
    private LinearLayout col, res; private EditText q; private TextView info; private List<Media.Item> items = new ArrayList<>();
    private volatile boolean stop; private final Handler h = new Handler(Looper.getMainLooper());
    private String semQ = ""; private Map<String, Float> sem = new HashMap<>(); private String like;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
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
        q.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(Editable e) { search(); } });
        q.setOnEditorActionListener((v, a, e) -> { remember(q.getText().toString().trim()); return false; });
        if (like == null && getIntent().getBooleanExtra("focus", false)) { q.requestFocus(); getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); }
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false);
            runOnUiThread(() -> { items = l; search(); });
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
        return m > 0 ? "🧠 Entiende " + m + " fotos por significado" + (Meaning.indexing ? " (leyendo más…)" : "") : "Solo palabras exactas · activa «Buscar por significado» en el inicio";
    }
    @Override protected void onDestroy() { stop = true; Ai.save(this); super.onDestroy(); }

    private void search() {
        res.removeAllViews();
        String s = q.getText().toString().trim();
        if (like == null && s.length() < 2) { home(); return; }
        if (like == null && !s.equals(semQ) && Meaning.ready(this) && Meaning.count(this) > 0) {
            h.removeCallbacksAndMessages(null);
            h.postDelayed(() -> new Thread(() -> { try { float[] v = Meaning.text(this, s); Map<String, Float> m = Meaning.scores(this, items, v);
                runOnUiThread(() -> { sem = m; semQ = s; search(); }); } catch (Throwable e) { Meaning.error = String.valueOf(e.getMessage()); } }).start(), 450);
            h.postDelayed(() -> remember(s), 2500);
        }
        // one order: meaning score, plus a bonus for exact words
        String[] words = Ai.plain(s).split("\\s+");
        boolean useSem = like != null || s.equals(semQ);
        float best = -9; for (float f : (useSem ? sem.values() : Collections.<Float>emptyList())) best = Math.max(best, f);
        List<Object[]> hits = new ArrayList<>();
        for (Media.Item it : items) {
            if (it.key().equals(like)) continue;
            Float m = useSem ? sem.get(it.key()) : null;
            boolean exact = false;
            if (like == null) { String t = Ai.searchable(this, it); if (t != null) { exact = true; for (String w : words) if (!t.contains(w)) { exact = false; break; } } }
            boolean close = m != null && m >= best - 0.12f;
            if (!exact && !close) continue;
            hits.add(new Object[]{it, (m == null ? 0 : m) + (exact ? 0.2f : 0), exact});
        }
        hits.sort((a, b) -> Float.compare((float) b[1], (float) a[1]));
        res.addView(text(hits.size() + " resultados" + (useSem || like != null ? "" : Meaning.count(this) > 0 ? " · pensando…" : ""), 15, FG, true));
        int per = 3, size = cellSize(per, 16); LinearLayout row = null;
        for (int i = 0; i < Math.min(hits.size(), 300); i++) {
            Media.Item it = (Media.Item) hits.get(i)[0];
            if (i % per == 0) { row = new LinearLayout(this); res.addView(row, lp(-1, -2, i == 0 ? 10 : 4)); }
            FrameLayout c = cell(it, size, null, () -> { remember(s); openViewer(it); });
            if ((boolean) hits.get(i)[2]) { TextView t = text("Aa", 10, 0xffffffff, true); t.setPadding(dp(5), dp(1), dp(5), dp(1)); t.setBackground(round(0x99000000, 99));
                FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START); tl.setMargins(dp(5), 0, 0, dp(5)); c.addView(t, tl); }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % per > 0) l.leftMargin = dp(4); row.addView(c, l);
        }
        if (!hits.isEmpty()) res.addView(text("«Aa»: la palabra aparece escrita en la foto o en su descripción. Las demás se parecen por significado.", 12, MUTED, false), lp(-1, -2, 10));
    }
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
