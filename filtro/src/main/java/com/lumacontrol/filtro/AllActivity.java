package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/**
 * The one view for everything (Todas, Capturas, a month, a search, «Lo que encontré», Papelera), Google Photos style:
 * grid or one by one, order, filter chips, chat filter; tap opens, hold + drag selects many.
 */
public class AllActivity extends Ui {
    static final String[] ORDERS = {"Recientes", "Antiguas", "Aleatorio", "Pesadas", "Relevancia"};
    static final String[][] PLACES = {{"Playa", "Beach|Sea|Lake|Swimming|Surfing", "una foto en la playa o el mar"}, {"Montaña", "Mountain|Hiking|Cliff|Volcano", "un paisaje de montaña"},
        {"Ciudad", "Skyscraper|Building|Bridge|Tower|Road|Street", "una calle o edificios de una ciudad"}, {"Comida", "Food|Cake|Pizza|Bread|Fruit|Cuisine|Dessert", "comida en un plato"},
        {"Naturaleza", "Plant|Flower|Tree|Garden|Forest|Grass|Sky|Sunset", "naturaleza, plantas, árboles o un atardecer"}, {"Fiesta", "Party|Balloon|Cake|Christmas|Wedding|Concert", "una fiesta o celebración"},
        {"Casa", "Room|Bed|Couch|Kitchen|Furniture", "el interior de una casa"}, {"Carro", "Car|Vehicle|Motorcycle|Wheel", "un carro o una moto"}};
    private boolean trashMode; private long from, to; private long[] ids;
    private List<Media.Item> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Map<String, Set<String>> tags = new HashMap<>(); private final Map<String, Integer> verdict = new HashMap<>();
    private final Set<String> sel = new HashSet<>(); private Set<String> chats = new HashSet<>(); private Map<String, Integer> conf = new HashMap<>();
    private String filter = "Todas", place = null, order; private EditText search; private long seed = System.nanoTime();
    private GridView grid; private TextView title, sub, orderChip, chatChip; private LinearLayout bar, chips, head; private int searchGen; private Set<String> exact = new HashSet<>();
    private final android.os.Handler qh = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        trashMode = "trash".equals(getIntent().getStringExtra("mode"));
        ids = getIntent().getLongArrayExtra("ids");
        if (getIntent().hasExtra("filter")) filter = getIntent().getStringExtra("filter");
        order = ids != null ? "Relevancia" : Media.prefs(this).getString("order", "Recientes");
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(dp(16), dp(50), dp(16), dp(8));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        from = getIntent().getLongExtra("from", 0); to = getIntent().getLongExtra("to", Long.MAX_VALUE);
        String t0 = trashMode ? "Papelera" : getIntent().hasExtra("title") ? getIntent().getStringExtra("title") : "Filtro".equals(filter) || "Todas".equals(filter) ? "Todas" : filter;
        title = largeTitle(t0); title.setTextSize(28); top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(top);
        sub = text("Cargando…", 14, MUTED, false); head.addView(sub);
        // Grid / one by one
        LinearLayout seg = new LinearLayout(this); seg.setBackground(round(0xffe9e8f2, 99)); seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        TextView g1 = display("▦  Cuadrícula", 14, FG, 700); g1.setPadding(dp(14), dp(7), dp(14), dp(8)); g1.setBackground(round(CARD, 99)); g1.setElevation(dp(1)); seg.addView(g1);
        TextView g2 = display("👆  Una por una", 14, MUTED, 700); g2.setPadding(dp(14), dp(7), dp(14), dp(8)); seg.addView(g2);
        g2.setOnClickListener(v -> oneByOne());
        if (!trashMode) head.addView(seg, lp(-2, -2, 10));
        search = new EditText(this); search.setHint("🔍  Buscar: gato, factura, playa, un chat…"); search.setSingleLine(true); search.setTextSize(15);
        search.setTextColor(FG); search.setHintTextColor(MUTED); search.setBackground(round(0xffe9e8f2, 99)); search.setPadding(dp(16), dp(10), dp(16), dp(10));
        search.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(android.text.Editable e) { if (!trashMode) Find.q = e.toString(); qh.removeCallbacksAndMessages(null); qh.postDelayed(AllActivity.this::refresh, 450); } });
        if (!trashMode && Find.active() && ids == null) search.setText(Find.q);
        head.addView(search, lp(-1, -2, 10));
        LinearLayout tools = new LinearLayout(this); tools.setGravity(Gravity.CENTER_VERTICAL);
        orderChip = chip("", CARD, FG); orderChip.setElevation(dp(1)); orderChip.setOnClickListener(v -> pickOrder()); tools.addView(orderChip);
        chatChip = chip("", CARD, FG); chatChip.setElevation(dp(1)); chatChip.setOnClickListener(v -> pickChats());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.leftMargin = dp(8); if (!trashMode) tools.addView(chatChip, cl);
        TextView prec = chip("🎯 " + Find.LEVELS[Find.precision(this)], CARD, FG); prec.setElevation(dp(1));
        prec.setOnClickListener(v -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Precisión de la búsqueda")
            .setSingleChoiceItems(new String[]{"Exacta · pocas, casi siempre correctas", "Normal", "Amplia · trae más, algunas fallan"}, Find.precision(this), (d, w) -> { Find.setPrecision(this, w); prec.setText("🎯 " + Find.LEVELS[w]); d.dismiss(); refresh(); }).show());
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-2, -2); pl.leftMargin = dp(8); tools.addView(prec, pl);
        TextView ppl = chip("👤 Personas", CARD, FG); ppl.setElevation(dp(1)); ppl.setOnClickListener(v -> startActivity(new Intent(this, PeopleActivity.class)));
        LinearLayout.LayoutParams ppl2 = new LinearLayout.LayoutParams(-2, -2); ppl2.leftMargin = dp(8); if (!trashMode && ids == null) tools.addView(ppl, ppl2);
        View sp = new View(this); LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(dp(8), 1); tools.addView(sp, spl);
        TextView allSel = chip("Elegir todo", ACC2, ACC); allSel.setOnClickListener(v -> { if (sel.size() == shown.size()) sel.clear(); else for (Media.Item it : shown) sel.add(it.key()); redraw(); });
        tools.addView(allSel);
        HorizontalScrollView ts = new HorizontalScrollView(this); ts.setHorizontalScrollBarEnabled(false); ts.addView(tools); head.addView(ts, lp(-1, -2, 10));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this); hs.addView(chips); head.addView(hs, lp(-1, -2, 10));
        head.addView(sizePicker(this::redraw), lp(-2, -2, 10));
        root.addView(head);
        grid = new GridView(this); grid.setVerticalSpacing(dp(4)); grid.setHorizontalSpacing(dp(4)); grid.setPadding(dp(12), dp(4), dp(12), dp(110)); grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        FrameLayout body = new FrameLayout(this); body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(8), dp(8), dp(8), dp(8)); bar.setBackground(round(CARD, 99)); bar.setElevation(dp(10));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(24);
        HorizontalScrollView bs = new HorizontalScrollView(this); bs.setHorizontalScrollBarEnabled(false); bs.addView(bar); bs.setVisibility(View.GONE); bs.setClipToPadding(false);
        body.addView(bs, bl);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        labels(); load();
    }
    @Override protected void onRestart() { super.onRestart(); load(); }
    private void labels() {
        orderChip.setText("↕ " + order + " ▾");
        chatChip.setText(chats.isEmpty() ? "💬 Todos los chats ▾" : "💬 " + (chats.size() == 1 ? chats.iterator().next() : chats.size() + " chats") + " ▾");
    }
    private void load() {
        new Thread(() -> {
            List<Media.Item> l = trashMode ? trashAll() : Media.pending(this, false);
            l.removeIf(it -> it.taken < from || it.taken >= to);
            if (ids != null) { Map<Long, Media.Item> m = new HashMap<>(); for (Media.Item it : l) m.put(it.id, it); l.clear(); for (long x : ids) if (m.containsKey(x)) l.add(m.get(x)); }
            Set<String> dup = Jobs.dupExtras(this, l); Map<String, Set<String>> tg = new HashMap<>(); Map<String, Integer> vd = new HashMap<>();
            for (Media.Item it : l) { tg.put(it.key(), Jobs.tags(this, it, dup)); Ai.Verdict v = Ai.cached(this, it); if (v != null) vd.put(it.key(), v.kind); }
            runOnUiThread(() -> { all = l; tags.clear(); tags.putAll(tg); verdict.clear(); verdict.putAll(vd); sel.retainAll(keys(l)); buildChips(); refresh(); });
        }).start();
    }
    private List<Media.Item> trashAll() { List<Media.Item> l = new ArrayList<>(Bin.usable() ? Bin.list() : new ArrayList<>()); l.addAll(Media.trashed(this)); return l; }
    private Set<String> keys(List<Media.Item> l) { Set<String> s = new HashSet<>(); for (Media.Item it : l) s.add(it.key()); return s; }
    private int count(String f) { int n = 0; for (Media.Item it : all) if (match(f, it)) n++; return n; }
    private void buildChips() {
        chips.removeAllViews();
        List<String> fs = new ArrayList<>(Arrays.asList("Todas", "Fotos", "Videos"));
        if (!trashMode) fs.addAll(Arrays.asList(Jobs.F_TRASH, Jobs.F_KEEP, Jobs.F_ASK));
        fs.addAll(Arrays.asList(Jobs.F_FACE, Jobs.F_CAP, Jobs.F_MEME, Jobs.F_DOC, Jobs.F_DUP, Jobs.F_BLUR, Jobs.F_DARK, Jobs.F_BURN, "Lugares", "Grandes (+2 MB)", "Último mes", "Más de un año"));
        for (String f : fs) {
            int n = "Lugares".equals(f) || "Todas".equals(f) ? -1 : count(f);
            if (n == 0 && !f.equals(filter)) continue;
            boolean on = f.equals(filter);
            String label = "Lugares".equals(f) ? (on && place != null ? "📍 " + place + " ▾" : "📍 Lugares ▾") : f + (n > 0 ? "  " + n : "");
            TextView c = chip(label, on ? FG : CARD, on ? 0xffffffff : FG); if (!on) c.setElevation(dp(1));
            c.setOnClickListener(v -> { if ("Lugares".equals(f)) { pickPlace(); return; } filter = f; place = null; sel.clear(); buildChips(); refresh(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); l.bottomMargin = dp(3); chips.addView(c, l);
        }
    }
    private boolean match(String f, Media.Item it) {
        long now = System.currentTimeMillis(); Set<String> t = tags.get(it.key()); Integer v = verdict.get(it.key());
        switch (f) {
            case "Todas": case "Lugares": return true;
            case "Fotos": return !it.video; case "Videos": return it.video;
            case "Grandes (+2 MB)": return it.size > 2_000_000;
            case "Último mes": return now - it.taken < 30L * 86400_000;
            case "Más de un año": return now - it.taken > 365L * 86400_000;
            case Jobs.F_TRASH: return v != null && v == Ai.TRASH;
            case Jobs.F_KEEP: return v != null && v == Ai.KEEP;
            case Jobs.F_ASK: return v != null && v == Ai.ASK;
            default: return t != null && t.contains(f);
        }
    }
    private void pickOrder() {
        List<String> o = new ArrayList<>(Arrays.asList(ORDERS)); if (!searching() && ids == null) o.remove("Relevancia");
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ordenar")
            .setSingleChoiceItems(o.toArray(new String[0]), o.indexOf(order), (d, w) -> { order = o.get(w); seed = System.nanoTime(); if (!"Relevancia".equals(order)) Media.prefs(this).edit().putString("order", order).apply(); labels(); d.dismiss(); refresh(); }).show();
    }
    private void pickChats() {
        Map<String, Integer> n = new TreeMap<>(); for (Media.Item it : all) if (it.chat != null && !Media.NO_CHAT.equals(it.chat)) n.merge(it.chat, 1, Integer::sum);
        String[] names = n.keySet().toArray(new String[0]); String[] lab = new String[names.length]; boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) { lab[i] = names[i] + "  ·  " + n.get(names[i]); on[i] = chats.contains(names[i]); }
        if (names.length == 0) { Toast.makeText(this, "Todavía no sé de qué chat es cada foto. Actívalo en Ajustes › Álbumes por chat.", Toast.LENGTH_LONG).show(); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Solo estos chats")
            .setMultiChoiceItems(lab, on, (d, w, c) -> on[w] = c)
            .setPositiveButton("Listo", (d, w) -> { chats = new HashSet<>(); for (int i = 0; i < names.length; i++) if (on[i]) chats.add(names[i]); labels(); refresh(); })
            .setNeutralButton("Todos", (d, w) -> { chats.clear(); labels(); refresh(); }).show();
    }
    private void pickPlace() {
        String[] n = new String[PLACES.length]; for (int i = 0; i < n.length; i++) n[i] = PLACES[i][0];
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Tipo de lugar")
            .setItems(n, (d, w) -> { filter = "Lugares"; place = PLACES[w][0]; sel.clear(); buildChips(); refresh(); }).show();
    }
    private boolean searching() { return search != null && search.getText().toString().trim().length() > 1; }
    private void refresh() {
        List<Media.Item> base = new ArrayList<>();
        for (Media.Item it : all) if (match(filter, it) && (chats.isEmpty() || chats.contains(it.chat))) base.add(it);
        String sq = searching() ? search.getText().toString().trim() : null;
        String[] pl = null; if ("Lugares".equals(filter) && place != null) for (String[] p : PLACES) if (p[0].equals(place)) pl = p;
        if (sq == null && pl == null) { exact = new HashSet<>(); conf = new HashMap<>(); shown = base; if ("Relevancia".equals(order) && ids == null) order = Media.prefs(this).getString("order", "Recientes"); labels(); sort(); draw(); return; }
        int gen = ++searchGen; sub.setText(sq != null ? "Buscando «" + sq + "»…" : "Buscando " + place.toLowerCase() + "…");
        String[] fp = pl;
        new Thread(() -> {
            List<Media.Item> l = base; Set<String> ex = new HashSet<>(); Map<String, Integer> cf = new HashMap<>();
            if (fp != null) { // labels from Analizar + meaning (Entender)
                Set<String> want = new HashSet<>(Arrays.asList(fp[1].split("\\|"))); Find.Result r = Find.run(this, l, fp[2]); Set<String> sem = keys(r.items);
                List<Media.Item> o = new ArrayList<>(); for (Media.Item it : l) { org.json.JSONObject e = Ai.entry(this, it); boolean lab = false;
                    if (e != null) for (String x : e.optString("L").split("\\|")) if (want.contains(x)) { lab = true; break; }
                    if (lab || (sem.contains(it.key()) && r.conf.containsKey(it.key()))) o.add(it); }
                l = o; cf.putAll(r.conf);
            }
            if (sq != null) { Find.Result r = Find.run(this, l, sq); l = r.items; ex = r.exact; cf = r.conf; }
            List<Media.Item> fl = l; Set<String> fe = ex; Map<String, Integer> fc = cf;
            runOnUiThread(() -> { if (gen != searchGen) return; exact = fe; conf = fc; shown = fl;
                if (sq != null && !"Relevancia".equals(order) && Media.prefs(this).getString("order", "Recientes").equals(order)) { order = "Relevancia"; labels(); }
                sort(); draw(); });
        }).start();
    }
    private void sort() {
        switch (order) {
            case "Recientes": shown.sort((a, b) -> Long.compare(b.taken, a.taken)); break;
            case "Antiguas": shown.sort((a, b) -> Long.compare(a.taken, b.taken)); break;
            case "Pesadas": shown.sort((a, b) -> Long.compare(b.size, a.size)); break;
            case "Aleatorio": Collections.shuffle(shown, new Random(seed)); break;
            default: break; // relevance: as found
        }
    }
    private void oneByOne() {
        if (shown.isEmpty()) return;
        long[] x = new long[shown.size()]; for (int i = 0; i < x.length; i++) x[i] = shown.get(i).id;
        startActivity(new Intent(this, ReviewActivity.class).putExtra("ids", x).putExtra("title", title.getText().toString()));
    }

    // ---------- grid + Google Photos selection ----------
    private int size; private BaseAdapter adapter;
    private void draw() {
        long bytes = 0; for (Media.Item it : shown) bytes += it.size;
        sub.setText(shown.size() + (trashMode ? " en la papelera · se borran solas a los 30 días" : " fotos y videos") + " · " + Media.mb(bytes));
        int n = cols(); size = cellSize(n, 12);
        grid.setNumColumns(n); grid.setColumnWidth(size);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return shown.get(i).id; }
            public View getView(int i, View cv, ViewGroup p) {
                Media.Item it = shown.get(i);
                FrameLayout c = cell(it, size, sel.isEmpty() ? null : sel, sel.isEmpty() ? () -> open(it) : null);
                c.setOnLongClickListener(v -> { startDrag(i); return true; });
                if (exact.contains(it.key())) exactBadge(c);
                Integer cf = conf.get(it.key());
                if (cf != null && searching() && !exact.contains(it.key())) { TextView t = text(cf == 3 ? "●●●" : cf == 2 ? "●●" : "●", 8, 0xffffffff, true); t.setPadding(dp(5), dp(2), dp(5), dp(2)); t.setBackground(round(0x99000000, 99));
                    FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START); l.setMargins(dp(5), 0, 0, dp(5)); c.addView(t, l); }
                if (trashMode && it.expires > 0) {
                    long d = Math.max(0, (it.expires - System.currentTimeMillis()) / 86400_000);
                    TextView t = text(d + " d", 11, 0xffffffff, true); t.setPadding(dp(6), dp(1), dp(6), dp(1)); t.setBackground(round(0x99000000, 99));
                    FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); l.rightMargin = l.bottomMargin = dp(6); c.addView(t, l);
                }
                c.setLayoutParams(new AbsListView.LayoutParams(size, size)); return c;
            }
        };
        grid.setAdapter(adapter);
        onSelection();
    }
    private void redraw() { if (adapter == null || cols() != grid.getNumColumns()) { draw(); return; } adapter.notifyDataSetChanged(); onSelection(); }
    private void open(Media.Item it) {
        startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", it.uri.toString()).putExtra("video", it.video).putExtra("key", it.key()));
    }
    // hold a photo, then drag: every photo between the first one and your finger gets selected (or unselected)
    private int anchor = -1, lastPos = -1; private boolean dragOn, dragging; private Set<String> before;
    private void startDrag(int pos) {
        Media.Item it = shown.get(pos); boolean wasEmpty = sel.isEmpty();
        dragOn = !sel.contains(it.key()); before = new HashSet<>(sel); anchor = lastPos = pos; dragging = true;
        if (dragOn) sel.add(it.key()); else sel.remove(it.key());
        grid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        redraw();
    }
    private class Scroller implements Runnable { int dy; public void run() { if (!dragging || dy == 0) return; grid.smoothScrollBy(dy, 0); grid.postDelayed(this, 16); } }
    private final Scroller autoScroll = new Scroller();
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (dragging) {
            int[] loc = new int[2]; grid.getLocationOnScreen(loc);
            float x = e.getRawX() - loc[0], y = e.getRawY() - loc[1];
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                int edge = dp(80), dy = y < edge ? -(int) ((edge - y) / 3) - 4 : y > grid.getHeight() - edge ? (int) ((y - grid.getHeight() + edge) / 3) + 4 : 0;
                boolean was = autoScroll.dy != 0; autoScroll.dy = dy; if (dy != 0 && !was) grid.post(autoScroll);
                int pos = grid.pointToPosition((int) Math.max(1, Math.min(grid.getWidth() - 1, x)), (int) Math.max(1, Math.min(grid.getHeight() - 1, y)));
                if (pos != AdapterView.INVALID_POSITION && pos != lastPos) {
                    lastPos = pos; sel.clear(); sel.addAll(before);
                    for (int i = Math.min(anchor, pos); i <= Math.max(anchor, pos); i++) { String k = shown.get(i).key(); if (dragOn) sel.add(k); else sel.remove(k); }
                    grid.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); redraw();
                }
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                dragging = false; autoScroll.dy = 0; MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle(); return true;
            }
        }
        return super.dispatchTouchEvent(e);
    }
    @Override public void onBackPressed() { if (!sel.isEmpty()) { sel.clear(); redraw(); } else super.onBackPressed(); }
    private boolean hadSel;
    @Override void onSelection() {
        if (hadSel != !sel.isEmpty()) { hadSel = !sel.isEmpty(); if (adapter != null) adapter.notifyDataSetChanged(); }
        bar.removeAllViews(); View wrap = (View) bar.getParent();
        if (sel.isEmpty()) { wrap.setVisibility(View.GONE); return; }
        wrap.setVisibility(View.VISIBLE);
        List<Media.Item> l = new ArrayList<>(); for (Media.Item it : shown) if (sel.contains(it.key())) l.add(it);
        TextView x = text("✕  " + l.size(), 16, FG, true); x.setPadding(dp(12), dp(8), dp(10), dp(8)); x.setOnClickListener(v -> { sel.clear(); redraw(); }); bar.addView(x);
        if (trashMode) {
            act("↺ Restaurar", GREEN2, GREEN, () -> restore(l, () -> { sel.clear(); load(); }));
            act("Borrar para siempre", RED2, RED, () -> purge(l, () -> { sel.clear(); load(); }));
        } else {
            act("🗑 Papelera", RED2, RED, () -> trash(l, () -> { sel.clear(); load(); }));
            act("♥ Guardar", GREEN2, GREEN, () -> new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en Google Fotos", Toast.LENGTH_SHORT).show(); trash(l, () -> { sel.clear(); load(); }); }); }).start());
            act("🔒", ACC2, ACC, () -> Vault.unlock(this, "Mover " + l.size() + " a la bóveda", () -> new Thread(() -> {
                List<Media.Item> done = new ArrayList<>(); for (Media.Item it : l) if (Vault.add(this, it) != null) done.add(it);
                runOnUiThread(() -> { Toast.makeText(this, done.size() + " cifradas en la bóveda. Ahora borra los originales de WhatsApp.", Toast.LENGTH_LONG).show();
                    purge(done, () -> { Media.markDone(this, done, true); sel.clear(); load(); }); });
            }).start()));
            act("↗ WhatsApp", 0xffdcf8e6, 0xff1fa855, () -> shareMany(l));
        }
    }
    private void shareMany(List<Media.Item> l) {
        if (l.size() == 1) { shareWhatsApp(l.get(0).uri, l.get(0).video); return; }
        ArrayList<Uri> u = new ArrayList<>(); boolean v = false, p = false; for (Media.Item it : l) { u.add(it.uri); if (it.video) v = true; else p = true; }
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType(v && p ? "*/*" : v ? "video/*" : "image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(new Intent(i).setPackage("com.whatsapp")); } catch (Exception e) { startActivity(Intent.createChooser(i, "Compartir")); }
    }
    private void act(String s, int bg, int fg, Runnable r) {
        TextView t = chip(s, bg, fg); t.setPadding(dp(14), dp(11), dp(14), dp(11)); t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(6); bar.addView(t, l);
    }
}
