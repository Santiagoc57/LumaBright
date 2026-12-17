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
    private boolean searchMode, choosing; private String like, person; private TextView countPill, precBtn; private ImageView sizeBtn, chooseBtn;
    private List<String> parsed = new ArrayList<>(); private boolean preselected;
    private final Set<String> excl = new LinkedHashSet<>(); private Map<String, Set<String>> people = new LinkedHashMap<>(); private PopupWindow sizePop; private LinearLayout home; private int chooseTaps; private long lastChoose;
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
        searchMode = getIntent().getBooleanExtra("search", false); if (searchMode) order = "Recientes"; like = getIntent().getStringExtra("like"); person = getIntent().getStringExtra("person");
        from = getIntent().getLongExtra("from", 0); to = getIntent().getLongExtra("to", Long.MAX_VALUE);
        String t0 = trashMode ? "Papelera" : like != null ? "Parecidas" : searchMode ? "Buscar" : getIntent().hasExtra("title") ? getIntent().getStringExtra("title") : "Todas".equals(filter) ? "Buscar" : filter;
        // Row 1: title · icon buttons
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        title = largeTitle(t0); title.setTextSize(28); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); title.setPadding(0, 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        sizeBtn = iconButton(R.drawable.ln_grid, "Tamaño", () -> { int[] o = {1, 2, 3, 4, 6}; int c = cols(), k = 0; for (int i = 0; i < o.length; i++) if (o[i] == c) k = i;
            Media.prefs(this).edit().putInt("cols", o[(k + 1) % o.length]).apply(); draw(); });
        sizeBtn.setOnLongClickListener(v -> { View p = sizePicker(() -> { draw(); if (sizePop != null) sizePop.dismiss(); });
            sizePop = new PopupWindow(p, -2, -2, true); sizePop.setElevation(dp(8)); p.setBackground(round(CARD, 99)); sizePop.showAsDropDown(v, 0, dp(6)); return true; });
        top.addView(sizeBtn);
        chooseBtn = iconButton(R.drawable.ln_select, "Elegir: 1 toque elegir, 2 todas, 3 salir", this::chooseTap); top.addView(chooseBtn);
        String petX = getIntent().getStringExtra("pet");
        if (person != null || petX != null) top.addView(iconButton(R.drawable.ln_search, "Buscar más de " + (person != null ? person : petX), () -> {
            Intent mi = new Intent(this, MatchActivity.class); if (person != null) mi.putExtra("person", person); else mi.putExtra("pet", petX); startActivity(mi); }));
        if (!trashMode) { top.addView(iconButton(R.drawable.ln_cards, "Una por una", this::oneByOne)); top.addView(iconButton(R.drawable.ln_share, "Enviar", this::sendTap)); }
        head.addView(top);
        // Row 2: count
        countPill = text("", 13.5f, MUTED, false); head.addView(countPill, lp(-2, -2, 2));
        sub = countPill;
        // Row 3: search with precision inside
        LinearLayout sb = new LinearLayout(this); sb.setGravity(Gravity.CENTER_VERTICAL); sb.setBackground(round(0xffe9e8f2, 99)); sb.setPadding(dp(14), 0, dp(6), 0);
        sb.addView(icon(R.drawable.ln_search, MUTED, 20));
        search = new EditText(this); search.setHint(trashMode ? "Buscar en la papelera…" : "Buscar: gato, factura, playa…"); search.setSingleLine(true); search.setTextSize(15);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); search.setBackground(null);
        search.setTextColor(FG); search.setHintTextColor(MUTED); search.setPadding(dp(10), dp(11), dp(6), dp(11));
        search.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(android.text.Editable e) { qh.removeCallbacksAndMessages(null); qh.postDelayed(AllActivity.this::refresh, 450); } });
        search.setOnEditorActionListener((v, a2, e) -> { remember(search.getText().toString().trim()); return false; });
        sb.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        precBtn = text(Find.LEVELS[Find.precision(this)], 12.5f, ACC, true); precBtn.setPadding(dp(10), dp(6), dp(12), dp(6)); precBtn.setBackground(round(CARD, 99));
        { android.graphics.drawable.Drawable d = getDrawable(R.drawable.ln_target).mutate(); d.setTint(ACC); d.setBounds(0, 0, dp(15), dp(15)); precBtn.setCompoundDrawables(d, null, null, null); precBtn.setCompoundDrawablePadding(dp(5)); }
        precBtn.setOnClickListener(v -> pickPrecision()); sb.addView(precBtn);
        if (like == null) head.addView(sb, lp(-1, -2, 12));
        if (searchMode && getIntent().getBooleanExtra("focus", false)) { search.requestFocus(); getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); }
        // Row 4: one row of menus
        chips = new LinearLayout(this); chips.setGravity(Gravity.CENTER_VERTICAL); chips.setPadding(0, dp(2), dp(4), dp(4));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false); hs.addView(chips); head.addView(hs, lp(-1, -2, 10));
        home = new LinearLayout(this); home.setOrientation(LinearLayout.VERTICAL); head.addView(home);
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
    private void labels() { buildChips(); }
    private void pickPrecision() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        String[] sub = {"Pocas, casi siempre correctas", "Equilibrada", "Trae más, algunas fallan"};
        for (int i = 0; i < 3; i++) { int w = i; c.addView(sheetRow(Find.LEVELS[i] + "  ·  " + sub[i], null, Find.precision(this) == i, () -> { Find.setPrecision(this, w); precBtn.setText(Find.LEVELS[w]); d[0].dismiss(); refresh(); })); }
        d[0] = sheet("Precisión de la búsqueda", c);
    }
    private void load() {
        new Thread(() -> {
            List<Media.Item> l = trashMode ? trashAll() : Media.pending(this, false);
            l.removeIf(it -> it.taken < from || it.taken >= to);
            if (ids != null) { Map<Long, Media.Item> m = new HashMap<>(); for (Media.Item it : l) m.put(it.id, it); l.clear(); for (long x : ids) if (m.containsKey(x)) l.add(m.get(x)); }
            Set<String> dup = Jobs.dupExtras(this, l); Map<String, Set<String>> tg = new HashMap<>(); Map<String, Integer> vd = new HashMap<>();
            for (Media.Item it : l) { tg.put(it.key(), Jobs.tags(this, it, dup)); Ai.Verdict v = Ai.cached(this, it); if (v != null) vd.put(it.key(), v.kind); }
            Map<String, Set<String>> pp = new LinkedHashMap<>();
            if (!trashMode && !Faces.named(this).isEmpty()) for (Faces.Group g : Faces.groups(this, keys(l))) if (g.name != null) pp.put(g.name, new HashSet<>(g.photos));
            runOnUiThread(() -> { people = pp; all = l; tags.clear(); tags.putAll(tg); verdict.clear(); verdict.putAll(vd); sel.retainAll(keys(l)); buildChips(); refresh(); });
        }).start();
    }
    private List<Media.Item> trashAll() { List<Media.Item> l = new ArrayList<>(Bin.usable() ? Bin.list() : new ArrayList<>()); l.addAll(Media.trashed(this)); return l; }
    private Set<String> keys(List<Media.Item> l) { Set<String> s = new HashSet<>(); for (Media.Item it : l) s.add(it.key()); return s; }
    private int count(String f) { int n = 0; for (Media.Item it : all) if (match(f, it)) n++; return n; }
    private void buildChips() {
        if (chips == null) return; chips.removeAllViews();
        addMenu(R.drawable.ln_sort, order, false, this::pickOrder);
        addMenu(R.drawable.ln_chat, chats.isEmpty() ? "Chats" : chats.size() == 1 ? chats.iterator().next() : chats.size() + " chats", !chats.isEmpty(), this::pickChats);
        boolean f = !"Todas".equals(filter);
        addMenu(R.drawable.ln_tune, f ? ("Lugares".equals(filter) && place != null ? place : filter.startsWith("p:") ? filter.substring(2) : filter) : "Filtros", f, this::pickFilter);
        addMenu(R.drawable.ln_block, excl.isEmpty() ? "Sin…" : "Sin " + (excl.size() == 1 ? label(excl.iterator().next()).toLowerCase(new Locale("es")) : excl.size()), !excl.isEmpty(), this::pickExcl);
        if (f || !excl.isEmpty() || !chats.isEmpty()) { ImageView x = iconButton(R.drawable.ln_close, "Quitar filtros", () -> { filter = "Todas"; place = null; excl.clear(); chats.clear(); sel.clear(); buildChips(); refresh(); });
            x.setColorFilter(MUTED); chips.addView(x); }
    }
    private void addMenu(int ic, String label, boolean on, Runnable r) {
        TextView t = menuChip(ic, label, on); t.setMaxWidth(dp(190)); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); chips.addView(t, l);
    }
    private static String label(String k) { return k.startsWith("p:") ? k.substring(2) : k; }
    /** Bottom sheet with every filter and its count (one at a time). */
    private void pickFilter() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        String[][] groups = {{"Tipo", "Todas", "Fotos", "Videos"}, {"IA", Jobs.F_TRASH, Jobs.F_KEEP, Jobs.F_ASK},
            {"Contenido", Jobs.F_DESIGN, Jobs.F_FACE, Jobs.F_ANIMAL, Jobs.F_CAP, Jobs.F_MEME, Jobs.F_CHAIN, Jobs.F_DOC, Jobs.F_IMPORTANT, Jobs.F_EXPIRE, Jobs.F_PRIVATE, "Lugares"},
            {"Calidad", Jobs.F_DUP, Jobs.F_BURST, Jobs.F_BLUR, Jobs.F_EYES, Jobs.F_DARK, Jobs.F_BURN, Jobs.F_BIGVID},
            {"Tamaño y fecha", "Grandes (+2 MB)", "Último mes", "Más de un año"}};
        for (String[] g : groups) {
            if (trashMode && g[0].equals("IA")) continue;
            List<View> rows = new ArrayList<>();
            for (int i = 1; i < g.length; i++) { String fl = g[i]; int n = "Lugares".equals(fl) || "Todas".equals(fl) ? -1 : count(fl); if (n == 0 && !fl.equals(filter)) continue;
                rows.add(sheetRow("Lugares".equals(fl) ? "Lugares…" : fl, n > 0 ? n(n) : null, fl.equals(filter), () -> { d[0].dismiss(); if ("Lugares".equals(fl)) { pickPlace(); return; } filter = fl; place = null; sel.clear(); buildChips(); refresh(); })); }
            if (rows.isEmpty()) continue; c.addView(sheetHeader(g[0])); for (View v : rows) c.addView(v);
        }
        if (!people.isEmpty()) { c.addView(sheetHeader("Personas"));
            for (Map.Entry<String, Set<String>> e : people.entrySet()) { String k = "p:" + e.getKey(); int n = count(k); if (n == 0) continue;
                c.addView(sheetRow(e.getKey(), n(n), k.equals(filter), () -> { d[0].dismiss(); filter = k; place = null; sel.clear(); buildChips(); refresh(); })); } }
        d[0] = sheet("Filtros", c);
    }
    /** «Sin…»: hide people, animals, screenshots… (several at once). */
    private void pickExcl() {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        List<String> opts = new ArrayList<>(Arrays.asList(Jobs.F_FACE, Jobs.F_ANIMAL, Jobs.F_CAP, Jobs.F_MEME, Jobs.F_DOC, "Videos"));
        for (String p : people.keySet()) opts.add("p:" + p);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> { c.removeAllViews(); c.addView(text("Oculta lo que no quieres ver. Puedes marcar varias.", 13, MUTED, false));
            boolean ppl = false;
            for (String o : opts) { if (o.startsWith("p:") && !ppl) { c.addView(sheetHeader("Personas")); ppl = true; }
                int n = count(o); c.addView(sheetRow("Sin " + label(o).toLowerCase(new Locale("es")).replace("con personas", "personas"), n > 0 ? n(n) : null, excl.contains(o), () -> { if (!excl.remove(o)) excl.add(o); fill[0].run(); buildChips(); refresh(); })); } };
        fill[0].run(); d[0] = sheet("Ocultar", c);
    }
    private static String n(int v) { return String.format(Locale.getDefault(), "%,d", v).replace(',', '.'); }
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
            default: if (f.startsWith("p:")) { Set<String> ks = people.get(f.substring(2)); return ks != null && ks.contains(it.key()); } return t != null && t.contains(f);
        }
    }
    private void pickOrder() {
        List<String> o = new ArrayList<>(Arrays.asList(ORDERS)); if (!searching() && ids == null) o.remove("Relevancia");
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ordenar")
            .setSingleChoiceItems(o.toArray(new String[0]), o.indexOf(order), (d, w) -> { order = o.get(w); seed = System.nanoTime(); if (!"Relevancia".equals(order)) Media.prefs(this).edit().putString("order", order).apply(); labels(); d.dismiss(); refresh(); }).show();
    }
    private void pickChats() {
        Map<String, Integer> n = new TreeMap<>(String.CASE_INSENSITIVE_ORDER); for (Media.Item it : all) if (it.chat != null && !Media.NO_CHAT.equals(it.chat)) n.merge(it.chat, 1, Integer::sum);
        if (n.isEmpty()) { Toast.makeText(this, "Todavía no sé de qué chat es cada foto. Actívalo en Ajustes › Álbumes por chat.", Toast.LENGTH_LONG).show(); return; }
        Set<String> pick = new HashSet<>(chats);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(18), dp(8), dp(18), 0);
        EditText f = new EditText(this); f.setHint("🔍 Buscar chat"); f.setSingleLine(true); box.addView(f);
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); ScrollView sv = new ScrollView(this); sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, (int) (getResources().getDisplayMetrics().heightPixels * 0.5)));
        Runnable fill = () -> { list.removeAllViews(); String q = Ai.plain(f.getText().toString().trim());
            for (Map.Entry<String, Integer> e : n.entrySet()) { if (!q.isEmpty() && !Ai.plain(e.getKey()).contains(q)) continue;
                CheckBox cb = new CheckBox(this); cb.setText(e.getKey() + "  ·  " + e.getValue()); cb.setTextSize(15); cb.setChecked(pick.contains(e.getKey()));
                cb.setOnCheckedChangeListener((x, on) -> { if (on) pick.add(e.getKey()); else pick.remove(e.getKey()); }); list.addView(cb); } };
        f.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {} public void afterTextChanged(android.text.Editable e) { fill.run(); } });
        fill.run();
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ver solo estos chats").setView(box)
            .setPositiveButton("Listo", (d, w) -> { chats = pick; labels(); refresh(); })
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
        for (Media.Item it : all) { if (!match(filter, it) || !(chats.isEmpty() || chats.contains(it.chat))) continue;
            boolean hide = false; for (String x : excl) if (match(x, it)) { hide = true; break; } if (!hide) base.add(it); }
        searchHome();
        if (searchMode && !searching() && like == null && "Relevancia".equals(order)) order = "Recientes"; // empty Buscar: the newest first
        if (like != null) {
            int gen = ++searchGen; List<Media.Item> b0 = base;
            new Thread(() -> { float[] v = Meaning.vec(this, like); List<Media.Item> o = new ArrayList<>(); Map<String, Integer> cf = new HashMap<>();
                if (v != null) { Map<String, Float> m = Meaning.scores(this, b0, v); float cut = new float[]{0.86f, 0.78f, 0.70f}[Find.precision(this)];
                    for (Media.Item it : b0) { Float x = m.get(it.key()); if (x != null && x >= cut && !it.key().equals(like)) { o.add(it); cf.put(it.key(), x >= 0.9f ? 3 : x >= 0.82f ? 2 : 1); } }
                    o.sort((p, q) -> Float.compare(m.get(q.key()), m.get(p.key()))); }
                runOnUiThread(() -> { if (gen != searchGen) return; conf = cf; exact = new HashSet<>(); shown = o; order = "Relevancia"; labels(); draw(); }); }).start();
            return;
        }
        String sq = searching() ? search.getText().toString().trim() : null;
        String[] pl = null; if ("Lugares".equals(filter) && place != null) for (String[] p : PLACES) if (p[0].equals(place)) pl = p;
        if (sq == null && pl == null) { exact = new HashSet<>(); conf = new HashMap<>(); shown = base; if ("Relevancia".equals(order) && ids == null) order = Media.prefs(this).getString("order", "Recientes"); labels(); sort(); draw(); return; }
        int gen = ++searchGen; countPill.setText("Buscando…");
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
            List<String> pr = new ArrayList<>();
            if (sq != null) { Find.Result r = Find.run(this, l, sq, people); l = r.items; ex = r.exact; cf = r.conf; pr = r.parsed; }
            List<String> fpr = pr;
            List<Media.Item> fl = l; Set<String> fe = ex; Map<String, Integer> fc = cf;
            runOnUiThread(() -> { if (gen != searchGen) return; exact = fe; conf = fc; shown = fl; parsed = fpr;
                if (sq != null && !"Relevancia".equals(order) && Media.prefs(this).getString("order", "Recientes").equals(order)) { order = "Relevancia"; labels(); }
                sort(); draw();
                if (getIntent().getBooleanExtra("selectAll", false) && !preselected && !shown.isEmpty()) { preselected = true; choosing = true; chooseTaps = 2; for (Media.Item it : shown) sel.add(it.key()); redraw(); } });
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
    private TextView iconBtn(String t, String desc, Runnable r) {
        TextView b = display(t, 14, FG, 700); b.setGravity(Gravity.CENTER); b.setMinWidth(dp(42)); b.setPadding(dp(12), dp(8), dp(12), dp(9));
        b.setBackground(round(CARD, 99)); b.setElevation(dp(1)); b.setContentDescription(desc); press(b, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); l.bottomMargin = dp(3); b.setLayoutParams(l); return b;
    }
    private String gridGlyph() { int c = cols(); return c == 1 ? "▢" : c == 2 ? "▢▢" : c == 3 ? "▦" : c == 4 ? "⊞" : "⣿"; }
    private boolean selecting() { return choosing || !sel.isEmpty(); }
    /** 1 tap: choose mode · 2: all · 3: off. */
    private void chooseTap() {
        if (!selecting()) { choosing = true; chooseTaps = 1; }
        else if (chooseTaps < 2 && sel.size() < shown.size()) { for (Media.Item it : shown) sel.add(it.key()); chooseTaps = 2; }
        else { sel.clear(); choosing = false; chooseTaps = 0; }
        redraw();
    }
    private void paintChoose() {
        boolean on = selecting(); chooseBtn.setImageResource(on ? R.drawable.ln_selected : R.drawable.ln_select);
        chooseBtn.setColorFilter(on ? 0xffffffff : FG); chooseBtn.setBackground(round(on ? ACC : CARD, 99));
    }
    private void sendTap() {
        if (sel.isEmpty()) { choosing = true; chooseTaps = 1; redraw(); Toast.makeText(this, "Toca las fotos que quieres enviar y luego ↗", Toast.LENGTH_SHORT).show(); return; }
        List<Media.Item> l = new ArrayList<>(); for (Media.Item it : shown) if (sel.contains(it.key())) l.add(it);
        sendMenu(l);
    }
    private static final String[][] DEST = {{"💬", "WhatsApp", "com.whatsapp"}, {"☁", "Google Fotos · subir o a un álbum", "com.google.android.apps.photos"},
        {"📁", "Google Drive · eliges la carpeta", "com.google.android.apps.docs"}, {"🗂", "OneDrive · eliges la carpeta", "com.microsoft.skydrive"}, {"↗", "Otras apps…", null}};
    private List<Media.Item> sent; private boolean sentAway;
    void sendMenu(List<Media.Item> l) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        for (String[] x : DEST) { boolean has = x[2] == null || getPackageManager().getLaunchIntentForPackage(x[2]) != null; if (!has) continue;
            c.addView(sheetRow(x[0] + "  " + x[1], null, false, () -> { d[0].dismiss(); sent = new ArrayList<>(l); sentAway = false; share(l, x[2]); })); }
        d[0] = sheet("Enviar " + l.size() + (l.size() == 1 ? " archivo" : " archivos"), c);
    }
    @Override protected void onPause() { super.onPause(); if (sent != null) sentAway = true; }
    @Override protected void onResume() {
        super.onResume();
        if (ViewerActivity.changed) { ViewerActivity.changed = false; load(); }
        if (sent == null || !sentAway) return; List<Media.Item> l = sent; sent = null;
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Y los originales?")
            .setMessage("Cuando se terminen de subir, ¿qué hago con " + (l.size() == 1 ? "el original" : "los " + l.size() + " originales") + "?")
            .setPositiveButton("Papelera (30 días)", (x, w) -> trash(l, () -> { sel.clear(); choosing = false; load(); }))
            .setNeutralButton("Carpeta «Enviados»", (x, w) -> new Thread(() -> { int ok = Media.moveTo(this, l, "Pictures/Enviados");
                runOnUiThread(() -> { Toast.makeText(this, ok + " movidos a Pictures/Enviados", Toast.LENGTH_SHORT).show(); sel.clear(); choosing = false; load(); }); }).start())
            .setNegativeButton("Dejarlos", null).show();
    }
    private void share(List<Media.Item> l, String pkg) {
        ArrayList<Uri> u = new ArrayList<>(); boolean v = false, p = false; for (Media.Item it : l) { u.add(it.uri); if (it.video) v = true; else p = true; }
        Intent i = l.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        i.setType(v && p ? "*/*" : v ? "video/*" : "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(pkg == null ? Intent.createChooser(i, "Enviar") : new Intent(i).setPackage(pkg)); } catch (Exception e) { startActivity(Intent.createChooser(i, "Enviar")); }
    }
    private List<String> recent() { String r = Media.prefs(this).getString("recentQ", ""); List<String> l = new ArrayList<>(); for (String x : r.split("\n")) if (!x.isEmpty()) l.add(x); return l; }
    private void remember(String q) {
        if (q.length() < 3) return; List<String> l = recent(); l.remove(q); l.add(0, q); while (l.size() > 8) l.remove(l.size() - 1);
        Media.prefs(this).edit().putString("recentQ", String.join("\n", l)).apply();
    }
    /** Empty search box: recent searches + smart albums. */
    private void searchHome() {
        home.removeAllViews();
        if (!searchMode || like != null || searching()) return;
        List<String> rec = recent();
        if (!rec.isEmpty()) { home.addView(caption("Recientes")); home.addView(flow(rec.toArray(new String[0]), null, true)); }
        home.addView(caption("Álbumes inteligentes"));
        String[] n = new String[SearchActivity.ALBUMS.length], q = new String[n.length]; for (int i = 0; i < n.length; i++) { n[i] = SearchActivity.ALBUMS[i][0]; q[i] = SearchActivity.ALBUMS[i][1]; }
        home.addView(flow(n, q, false));
    }
    private View flow(String[] label, String[] query, boolean removable) {
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL); LinearLayout row = null; int w = 0, max = getResources().getDisplayMetrics().widthPixels - dp(40);
        for (int i = 0; i < label.length; i++) {
            String put = query == null ? label[i] : query[i];
            TextView c = chip((removable ? "🕘 " : "") + label[i], CARD, FG); c.setElevation(dp(1));
            c.setOnClickListener(v -> { search.setText(put); search.setSelection(put.length()); remember(put); });
            if (removable) c.setOnLongClickListener(v -> { List<String> l = recent(); l.remove(put); Media.prefs(this).edit().putString("recentQ", String.join("\n", l)).apply(); searchHome(); return true; });
            c.measure(0, 0); int cw = c.getMeasuredWidth() + dp(8);
            if (row == null || w + cw > max) { row = new LinearLayout(this); wrap.addView(row, lp(-1, -2, 6)); w = 0; }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); row.addView(c, l); w += cw;
        }
        return wrap;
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
        countPill.setText(n(shown.size()) + (shown.size() == 1 ? " elemento" : " elementos") + " · " + Media.mb(bytes) + (trashMode ? " · se borran solas a los 30 días" : "")
            + (searching() && !parsed.isEmpty() ? "\nEntendí: " + String.join("  ", parsed) : ""));
        int n = cols(); size = cellSize(n, 12);
        grid.setNumColumns(n); grid.setColumnWidth(size);
        adapter = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return shown.get(i).id; }
            public View getView(int i, View cv, ViewGroup p) {
                Media.Item it = shown.get(i);
                FrameLayout c = cell(it, size, selecting() ? sel : null, selecting() ? null : () -> open(it));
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
        ViewerActivity.list = new ArrayList<>(shown);
        startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", it.uri.toString()).putExtra("video", it.video).putExtra("index", shown.indexOf(it)));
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
    @Override public void onBackPressed() { if (selecting()) { sel.clear(); choosing = false; chooseTaps = 0; redraw(); } else super.onBackPressed(); }
    private boolean hadSel;
    @Override void onSelection() {
        if (hadSel != selecting()) { hadSel = selecting(); if (adapter != null) adapter.notifyDataSetChanged(); }
        if (chooseBtn != null) paintChoose();
        bar.removeAllViews(); View wrap = (View) bar.getParent();
        if (!selecting()) { wrap.setVisibility(View.GONE); return; }
        wrap.setVisibility(View.VISIBLE);
        List<Media.Item> l = new ArrayList<>(); for (Media.Item it : shown) if (sel.contains(it.key())) l.add(it);
        LinearLayout x = new LinearLayout(this); x.setGravity(Gravity.CENTER_VERTICAL); x.setPadding(dp(10), dp(6), dp(12), dp(6));
        x.addView(icon(R.drawable.ln_close, FG, 20)); TextView xn = display(String.valueOf(l.size()), 17, FG, 800); xn.setPadding(dp(8), 0, 0, dp(1)); x.addView(xn);
        x.setOnClickListener(v -> { sel.clear(); choosing = false; chooseTaps = 0; redraw(); }); bar.addView(x);
        if (!l.isEmpty()) { View sep = new View(this); sep.setBackgroundColor(SEP); LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(1), dp(24)); sl.rightMargin = dp(4); bar.addView(sep, sl); }
        if (l.isEmpty()) { bar.addView(text("Toca las fotos para elegir", 14, MUTED, false)); return; }
        if (trashMode) {
            act(R.drawable.ln_restore, "Restaurar", () -> restore(l, () -> { sel.clear(); load(); }));
            act(R.drawable.ln_delete_forever, "Borrar para siempre", () -> purge(l, () -> { sel.clear(); load(); }));
        } else {
            act(R.drawable.ln_trash, "Papelera", () -> trash(l, () -> { sel.clear(); load(); }));
            act(R.drawable.ln_heart, "Guardar", () -> new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                List<Media.Item> wa = new ArrayList<>(); for (Media.Item it : l) if (it.wa()) wa.add(it);
                runOnUiThread(() -> { Toast.makeText(this, f + " guardadas", Toast.LENGTH_SHORT).show(); trash(wa, () -> { sel.clear(); load(); }); }); }).start());
            act(R.drawable.ln_lock, "Bóveda", () -> Vault.unlock(this, "Mover " + l.size() + " a la bóveda", () -> new Thread(() -> {
                List<Media.Item> done = new ArrayList<>(); for (Media.Item it : l) if (Vault.add(this, it) != null) done.add(it);
                runOnUiThread(() -> { Toast.makeText(this, done.size() + " cifradas en la bóveda. Ahora borra los originales de WhatsApp.", Toast.LENGTH_LONG).show();
                    purge(done, () -> { Media.markDone(this, done, true); sel.clear(); load(); }); });
            }).start()));
            act(R.drawable.ln_person, "Es una persona o mascota", () -> pickPerson(l));
            if (searching()) { String q0 = search.getText().toString().trim();
                act(R.drawable.ln_selected, "Sí era «" + q0 + "»", () -> teach(q0, l, true));
                act(R.drawable.ln_block, "No era «" + q0 + "»", () -> teach(q0, l, false)); }
            act(R.drawable.ln_share, "Enviar", () -> sendMenu(l));
            boolean vids = false; for (Media.Item it : l) if (it.video && it.wa()) vids = true;
            if (vids) act(R.drawable.ln_compress, "Comprimir videos", () -> compress(l));
            String pet = getIntent().getStringExtra("pet");
            if (pet != null) act(R.drawable.ln_person_off, "No es " + pet, () -> { Find.teach(this, pet, keys(l), false); all.removeAll(l); sel.clear(); refresh(); Toast.makeText(this, "Anotado: no es " + pet, Toast.LENGTH_SHORT).show(); });
            if (person != null) act(R.drawable.ln_person_off, "No es " + person, () -> new Thread(() -> { Faces.exclude(this, person, keys(l)); runOnUiThread(() -> { all.removeAll(l); sel.clear(); refresh(); }); }).start());
        }
    }
    private void shareMany(List<Media.Item> l) {
        if (l.size() == 1) { shareWhatsApp(l.get(0).uri, l.get(0).video); return; }
        ArrayList<Uri> u = new ArrayList<>(); boolean v = false, p = false; for (Media.Item it : l) { u.add(it.uri); if (it.video) v = true; else p = true; }
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType(v && p ? "*/*" : v ? "video/*" : "image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(new Intent(i).setPackage("com.whatsapp")); } catch (Exception e) { startActivity(Intent.createChooser(i, "Compartir")); }
    }
    /** Heavy WhatsApp videos → 720p in the same place; the original goes to the trash (30 days). */
    private void compress(List<Media.Item> l) {
        if (!Bin.usable()) { Toast.makeText(this, "Hace falta el permiso de archivos (Ajustes)", Toast.LENGTH_LONG).show(); return; }
        List<Media.Item> v = new ArrayList<>(); for (Media.Item it : l) if (it.video && it.wa()) v.add(it);
        Toast.makeText(this, "Comprimiendo " + v.size() + (v.size() == 1 ? " video…" : " videos…"), Toast.LENGTH_SHORT).show();
        new Thread(() -> { long saved = 0; int ok = 0;
            for (Media.Item it : v) { java.io.File small = Compress.to720(this, it.uri); if (small == null) continue;
                if (small.length() >= it.size * 0.9) { small.delete(); continue; }
                java.io.File orig = new java.io.File(android.os.Environment.getExternalStorageDirectory(), it.path + it.name);
                if (Bin.put(this, Collections.singletonList(it)).isEmpty()) { small.delete(); continue; }
                try (java.io.InputStream in = new java.io.FileInputStream(small); java.io.OutputStream out = new java.io.FileOutputStream(orig)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
                catch (Exception e) { continue; } finally { small.delete(); }
                orig.setLastModified(it.date); android.media.MediaScannerConnection.scanFile(this, new String[]{orig.getAbsolutePath()}, null, null);
                saved += it.size - orig.length(); ok++; }
            long s = saved; int k = ok;
            runOnUiThread(() -> { Toast.makeText(this, k + " comprimidos · liberaste " + Media.mb(s) + " (originales en la papelera 30 días)", Toast.LENGTH_LONG).show(); sel.clear(); choosing = false; load(); });
        }).start();
    }
    /** The search learns: these were (or weren't) what I meant. */
    private void teach(String q0, List<Media.Item> l, boolean yes) {
        Find.teach(this, q0, keys(l), yes);
        Toast.makeText(this, yes ? "Anotado: así es «" + q0 + "»" : "Anotado: eso no es «" + q0 + "»", Toast.LENGTH_SHORT).show();
        sel.clear(); choosing = false; refresh();
    }
    /** «Es…»: put the chosen photos in a person (or a new one). */
    private void pickPerson(List<Media.Item> l) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); android.app.Dialog[] d = new android.app.Dialog[1];
        Runnable[] done = new Runnable[1];
        java.util.function.Consumer<String> put = name -> { d[0].dismiss(); new Thread(() -> { Faces.assign(this, name, keys(l)); runOnUiThread(() -> {
            Toast.makeText(this, l.size() + (l.size() == 1 ? " foto" : " fotos") + " en " + name, Toast.LENGTH_SHORT).show(); sel.clear(); choosing = false; load(); }); }).start(); };
        c.addView(sheetRow("＋ Nueva persona…", null, false, () -> {
            EditText e = new EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS); e.setHint("Nombre");
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Quién es?").setView(f)
                .setPositiveButton("Guardar", (x, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) put.accept(n); }).setNegativeButton("Cancelar", null).show(); }));
        c.addView(sheetRow("＋ Nueva mascota…", null, false, () -> {
            EditText e = new EditText(this); e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS); e.setHint("Nombre de la mascota");
            FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Cómo se llama?").setView(f)
                .setPositiveButton("Guardar", (x, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) putPet(n, l, d[0]); }).setNegativeButton("Cancelar", null).show(); }));
        List<String> pets = Find.pets(this);
        if (!pets.isEmpty()) c.addView(sheetHeader("Tus mascotas"));
        for (String n : pets) c.addView(sheetRow("🐾 " + n, null, false, () -> putPet(n, l, d[0])));
        List<String> names = new ArrayList<>(Faces.named(this).keySet());
        if (!names.isEmpty()) c.addView(sheetHeader("Tus personas"));
        for (String n : names) c.addView(sheetRow(n, people.containsKey(n) ? n(people.get(n).size()) : null, false, () -> put.accept(n)));
        d[0] = sheet("¿Quién es?", c);
    }
    private void putPet(String name, List<Media.Item> l, android.app.Dialog d) {
        d.dismiss(); Find.addPet(this, name, keys(l));
        Toast.makeText(this, l.size() + (l.size() == 1 ? " foto" : " fotos") + " de " + name + " · búscala escribiendo «" + name + "»", Toast.LENGTH_LONG).show();
        sel.clear(); choosing = false; refresh();
    }
    /** Icon-only action of the selection bar (name on long press). */
    private void act(int ic, String name, Runnable r) {
        ImageView b = new ImageView(this); b.setImageResource(ic); b.setColorFilter(FG); b.setPadding(dp(11), dp(11), dp(11), dp(11)); b.setContentDescription(name);
        b.setBackground(round(0x00000000, 99)); press(b, r);
        b.setOnLongClickListener(v -> { Toast.makeText(this, name, Toast.LENGTH_SHORT).show(); return true; });
        bar.addView(b, new LinearLayout.LayoutParams(dp(46), dp(46)));
    }
}
