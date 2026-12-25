package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;

/** Files that are not photos (documents, audios, stickers, Download…) with the same tools as the photo view: search, filters, order, views, choose, send and trash. */
public class FilesActivity extends Ui {
    static final int ALL = -1, DOWNLOADS = -2;
    private static final String[][] TYPES = {{"PDF", "pdf"}, {"Word", "doc docx odt rtf pages"}, {"Excel", "xls xlsx xlsm csv ods numbers"}, {"PowerPoint", "ppt pptx odp key"}, {"Comprimidos (zip, rar)", "zip rar 7z tar gz"},
        {"Photoshop (psd)", "psd psb"}, {"Illustrator (ai, eps)", "ai eps svg"}, {"Otros de diseño", "aep prproj indd idml fig sketch xd cdr"}, {"Apps (apk)", "apk apkm apks xapk exe dmg"},
        {"Imágenes", "jpg jpeg png webp heic gif bmp tif tiff"}, {"Videos", "mp4 mov mkv 3gp avi webm"}, {"Audios", "opus mp3 m4a ogg aac wav amr flac"}, {"Texto", "txt json html htm xml md vcf log"}, {"Libros", "epub mobi azw3"}, {"Fuentes", "otf ttf woff woff2"}};
    private static final Map<String, String> EXT = new HashMap<>(); static { for (String[] t : TYPES) for (String e : t[1].split(" ")) EXT.put(e, t[0]); }
    private static final String[] ORDERS = {"Recientes", "Antiguos", "Pesados", "Nombre", "Tipo", "Aleatorio"};
    private static final String JUNK = "Basura sugerida", COPY = "Copias repetidas", SENT = "Enviados", GOT = "Recibidos", BIG = "Más de 10 MB", MID = "Más de 1 MB", MONTH = "Último mes", OLD3 = "Más de 3 meses", OLD12 = "Más de un año";
    private static final String[][] GROUPS = {{"De dónde", SENT, GOT}, {"Para limpiar", JUNK, COPY}, {"Tamaño", BIG, MID}, {"Fecha", MONTH, OLD3, OLD12}};
    private static final android.util.LruCache<String, Bitmap> THUMBS = new android.util.LruCache<String, Bitmap>(48 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); } };

    private int cat; private List<File> all = new ArrayList<>(), shown = new ArrayList<>(); private final Set<File> sel = new HashSet<>(); private Set<File> copies = new HashSet<>();
    private final Set<String> want = new LinkedHashSet<>(), excl = new LinkedHashSet<>(), words = new LinkedHashSet<>(); private String order = "Recientes"; private long seed = System.nanoTime();
    private TextView count; private EditText search; private LinearLayout chips, bar; private ImageView chooseBtn; private GridView grid; private BaseAdapter adapter; private boolean choosing; private int taps; private volatile boolean stop, loaded;
    private volatile int readDone, readTotal; private final Handler h = new Handler(Looper.getMainLooper()); private android.media.MediaPlayer player; private File playing;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); cat = getIntent().getIntExtra("cat", ALL); order = Say.fileOrder(Media.prefs(this).getString("forder", "Recientes"));
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(dp(16), dp(50), dp(16), dp(8));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = largeTitle(cat == ALL ? "Todos los archivos" : cat == DOWNLOADS ? "Descargas" : OtherActivity.CATS[cat][1]); title.setTextSize(26); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); title.setPadding(0, 0, 0, 0);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(iconButton(R.drawable.ln_grid, "Vista: lista o cuadrícula", () -> { Media.prefs(this).edit().putInt(colKey(), cols() % 4 + 1).apply(); keepPlace = true; draw(); }));
        chooseBtn = iconButton(R.drawable.ln_select, "Elegir: 1 toque elegir, 2 todos, 3 salir", this::chooseTap); top.addView(chooseBtn);
        top.addView(iconButton(R.drawable.ln_share, "Enviar", () -> { if (sel.isEmpty()) { choosing = true; taps = 1; redraw(); Toast.makeText(this, "Toca los archivos que quieres enviar y luego ↗", Toast.LENGTH_SHORT).show(); } else send(chosen()); }));
        head.addView(top); count = text("Cargando…", 13.5f, MUTED, false); head.addView(count, lp(-1, -2, 2));
        LinearLayout sb = new LinearLayout(this); sb.setGravity(Gravity.CENTER_VERTICAL); sb.setBackground(round(0xffe9e8f2, 99)); sb.setPadding(dp(14), 0, dp(6), 0); sb.addView(icon(R.drawable.ln_search, MUTED, 20));
        search = new EditText(this); search.setHint(docs() ? "Nombre o texto: factura sin 2023…" : "Buscar por nombre…"); search.setSingleLine(true); search.setTextSize(15); search.setBackground(null); search.setTextColor(FG); search.setHintTextColor(MUTED); search.setPadding(dp(10), dp(11), dp(6), dp(11));
        search.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(android.text.Editable e) { h.removeCallbacks(later); h.postDelayed(later, 300); } });
        sb.addView(search, new LinearLayout.LayoutParams(0, -2, 1)); head.addView(sb, lp(-1, -2, 12));
        chips = new LinearLayout(this); chips.setGravity(Gravity.CENTER_VERTICAL); chips.setPadding(0, dp(2), dp(4), dp(4));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false); hs.addView(chips); head.addView(hs, lp(-1, -2, 10)); root.addView(head);
        grid = new GridView(this); grid.setPadding(dp(12), dp(4), dp(12), dp(110)); grid.setClipToPadding(false); grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        FrameLayout body = new FrameLayout(this); body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(8), dp(8), dp(8), dp(8)); bar.setBackground(round(CARD, 99)); bar.setElevation(dp(10)); bar.setVisibility(View.GONE);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(24); body.addView(bar, bl);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root); buildChips(); load();
    }
    private final Runnable later = this::refresh;
    @Override protected void onPause() { super.onPause(); stopPlay(); }
    @Override protected void onDestroy() { stop = true; h.removeCallbacksAndMessages(null); super.onDestroy(); }
    @Override public void onBackPressed() { if (selecting()) { sel.clear(); choosing = false; taps = 0; redraw(); } else super.onBackPressed(); }

    /** One at a time: the chosen ones, or everything the search and the filters left, in the same order. */
    private void oneByOne() {
        List<File> l = chosen(); boolean picked = !l.isEmpty(); if (!picked) l = shown; if (l.isEmpty()) { Toast.makeText(this, "No hay archivos para revisar", Toast.LENGTH_SHORT).show(); return; }
        Map<File, String> w = new HashMap<>(); for (File f : l) { String x = why(f); if (x != null) w.put(f, x); } int top = grid.getFirstVisiblePosition(); reviewed = true; FileReviewActivity.start(this, l, picked, w, twin, !picked && top > 0 && top < l.size() ? l.get(top) : null);
    }
    private List<File> drawn; private boolean keepPlace; // coming back or changing the view doesn't send you to the top
    private boolean reviewed; private Map<File, File> twin = new HashMap<>();
    /** Back from «Una por una»: what went to the trash leaves the list. */
    @Override protected void onRestart() {
        super.onRestart(); if (!reviewed) return; reviewed = false; List<File> was = all;
        FileReviewActivity.disk.execute(() -> { List<File> l = new ArrayList<>(); for (File f : was) if (f.exists()) l.add(f); if (l.size() == was.size()) return; Set<File> c = new HashSet<>(copies); c.removeIf(f -> !f.exists() || twin.containsKey(f) && !twin.get(f).exists());
            runOnUiThread(() -> { if (all != was) return; all = l; copies = c; keepPlace = true; changed(); }); });
    }

    private boolean docs() { return cat < 0 || OtherActivity.CATS[cat][0].contains("Documents"); }
    private boolean visual() { return cat >= 0 && OtherActivity.CATS[cat][0].matches(".*(Stickers|Gifs|Video)"); }
    private String colKey() { return visual() ? "fcolsV" : docs() ? "fcolsD" : "fcolsA"; }
    @Override int cols() { return Media.prefs(this).getInt(colKey(), visual() ? 4 : docs() ? 2 : 1); }

    private void load() {
        new Thread(() -> {
            List<File> l = cat == ALL ? DupFilesActivity.everything() : cat == DOWNLOADS ? DupFilesActivity.downloads() : OtherActivity.files(new File(OtherActivity.ROOT + OtherActivity.CATS[cat][0]));
            for (File f : l) { meta(f); type(f.getName()); }
            runOnUiThread(() -> { all = l; loaded = true; sel.retainAll(l); refresh(); });
            Set<File> x = new HashSet<>(); Map<File, File> y = new HashMap<>(); for (List<File> g : DupFilesActivity.find(l, () -> stop)) for (File f : g.subList(1, g.size())) { x.add(f); y.put(f, g.get(0)); }
            runOnUiThread(() -> { copies = x; twin = y; buildChips(); if (getIntent().getBooleanExtra("one", false)) { getIntent().removeExtra("one"); if (!isFinishing()) oneByOne(); } if (want.contains(COPY) || want.contains(JUNK) || excl.contains(COPY) || excl.contains(JUNK)) refresh(); });
            if (!docs()) return; // text inside the documents, once (cached)
            List<File> todo = new ArrayList<>(); for (File f : l) if (DocText.readable(f) && DocText.cached(this, f) == null) todo.add(f); if (todo.isEmpty()) return;
            readTotal = todo.size(); readDone = 0; for (File f : todo) { if (stop) break; DocText.get(this, f); if (++readDone % 10 == 0) runOnUiThread(this::paintCount); }
            DocText.save(this); readTotal = 0; if (!stop) runOnUiThread(() -> { if (search.length() > 1 || !words.isEmpty()) refresh(); else paintCount(); });
        }).start();
    }

    /** Size and date, read once: asking the disk for thousands of files on every filter would stutter. */
    private final Map<File, long[]> meta = new java.util.concurrent.ConcurrentHashMap<>();
    private long[] meta(File f) { return meta.computeIfAbsent(f, x -> new long[]{x.length(), x.lastModified()}); }
    private long len(File f) { return meta(f)[0]; }
    private long mod(File f) { return meta(f)[1]; }

    // ---------- kinds and filters ----------
    static String ext(String name) { String n = name.toLowerCase(Locale.ROOT).replaceAll("\\s*\\(\\d+\\)$", ""); int i = n.lastIndexOf('.'); return i < 0 ? "" : n.substring(i + 1).trim(); }
    private static final Map<String, String> KIND = new java.util.concurrent.ConcurrentHashMap<>();
    static String type(String name) { return KIND.computeIfAbsent(name, FilesActivity::typeOf); }
    static boolean audio(String name) { return type(name).equals("Audios"); }
    private static String typeOf(String name) { return EXT.getOrDefault(ext(name), "Otros"); }
    static String glyph(String name) {
        switch (type(name)) { case "PDF": return "📕"; case "Word": return "📘"; case "Excel": return "📗"; case "PowerPoint": return "📙"; case "Comprimidos (zip, rar)": return "🗜"; case "Photoshop (psd)": case "Illustrator (ai, eps)": case "Otros de diseño": return "🎨";
            case "Apps (apk)": return "📦"; case "Imágenes": return "🖼"; case "Videos": return "🎬"; case "Audios": return "🎵"; case "Libros": return "📚"; case "Fuentes": return "🔤"; default: return "📄"; }
    }
    static String catOf(File f) { String p = f.getPath(); for (String[] c : OtherActivity.CATS) if (p.startsWith(OtherActivity.ROOT + c[0])) return c[1]; return "Descargas"; }
    /** Why it looks like junk, or null. */
    private String why(File f) {
        long age = (System.currentTimeMillis() - mod(f)) / 86400_000L; String c = catOf(f);
        if (copies.contains(f)) return "Copia repetida"; if ("Apps (apk)".equals(type(f.getName()))) return "Instalador";
        if (c.equals("Notas de voz") && age > 90) return "Nota de voz de hace " + age / 30 + " meses"; if (c.equals("Stickers") && age > 60) return "Sticker viejo"; if (c.equals("GIFs") && age > 30) return "GIF viejo"; if (c.equals("Audios") && age > 180) return "Audio viejo";
        return c.equals("Documentos") && age > 365 && len(f) > 1_000_000 ? "Pesado y de hace más de un año" : null;
    }
    private boolean match(String k, File f) {
        long age = System.currentTimeMillis() - mod(f), day = 86400_000L;
        if (k.startsWith("t:")) return type(f.getName()).equals(k.substring(2)); if (k.startsWith("c:")) return catOf(f).equals(k.substring(2));
        switch (k) { case SENT: return f.getPath().contains("/Sent/"); case GOT: return !f.getPath().contains("/Sent/"); case BIG: return len(f) > 10_000_000; case MID: return len(f) > 1_000_000;
            case MONTH: return age < 30 * day; case OLD3: return age > 90 * day; case OLD12: return age > 365 * day; case COPY: return copies.contains(f); case JUNK: return why(f) != null; default: return true; }
    }
    private static int groupOf(String k) { if (k.startsWith("t:")) return 100; if (k.startsWith("c:")) return 101; for (int i = 0; i < GROUPS.length; i++) if (Arrays.asList(GROUPS[i]).indexOf(k) > 0) return i; return 102; }
    private static String label(String k) { return k.startsWith("t:") || k.startsWith("c:") ? k.substring(2) : Say.of(k); }
    private String haystack(File f) { String t = DocText.cached(this, f); return Ai.plain(f.getName() + " " + type(f.getName()) + " " + (t == null ? "" : t)); }
    private static boolean has(String hay, String q) { for (String w : Ai.plain(q).split("\\s+")) if (!hay.contains(w)) return false; return true; }
    private void refresh() {
        String typed = search.getText().toString().trim(); List<String> no = new ArrayList<>(words); String yes = typed.length() > 1 ? Find.split(typed, no) : ""; List<File> o = new ArrayList<>();
        for (File f : all) { boolean ok = true; for (String x : excl) if (match(x, f)) { ok = false; break; } if (!ok) continue;
            Map<Integer, Boolean> g = new HashMap<>(); for (String x : want) g.merge(groupOf(x), match(x, f), Boolean::logicalOr); if (g.containsValue(false)) continue;
            if (yes.length() > 1 || !no.isEmpty()) { String hay = haystack(f); if (yes.length() > 1 && !has(hay, yes)) continue; for (String x : no) if (has(hay, x)) { ok = false; break; } if (!ok) continue; }
            o.add(f); }
        Map<File, Long> t = new HashMap<>(); for (File f : o) t.put(f, "Pesados".equals(order) ? -len(f) : "Antiguos".equals(order) ? mod(f) : -mod(f)); // read once: a file may change while sorting
        if ("Nombre".equals(order)) o.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        else if ("Aleatorio".equals(order)) Collections.shuffle(o, new Random(seed));
        else { o.sort((a, b) -> Long.compare(t.get(a), t.get(b))); if ("Tipo".equals(order)) o.sort((a, b) -> type(a.getName()).compareTo(type(b.getName()))); }
        shown = o; sel.retainAll(new HashSet<>(o)); draw();
    }
    private void changed() { sel.clear(); choosing = false; taps = 0; buildChips(); refresh(); }
    private void buildChips() {
        chips.removeAllViews(); int k = want.size() + excl.size() + words.size();
        menu(R.drawable.ln_cards, "Una por una", false, this::oneByOne); TextView one = (TextView) chips.getChildAt(0); one.setCompoundDrawables(one.getCompoundDrawables()[0], null, null, null); // it acts, it doesn't open a list
        menu(R.drawable.ln_sort, order, false, () -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Ordenar").setSingleChoiceItems(ORDERS, Arrays.asList(ORDERS).indexOf(order), (d, w) -> {
            order = ORDERS[w]; seed = System.nanoTime(); Media.prefs(this).edit().putString("forder", order).apply(); d.dismiss(); buildChips(); refresh(); }).show());
        menu(R.drawable.ln_tune, k == 0 ? "Filtros" : "Filtros · " + k, k > 0, this::pickFilter);
        for (String x : new ArrayList<>(want)) chips.addView(activeChip(label(x), true, () -> { want.remove(x); changed(); }));
        for (String x : new ArrayList<>(excl)) chips.addView(activeChip("Sin " + label(x), false, () -> { excl.remove(x); changed(); }));
        for (String x : new ArrayList<>(words)) chips.addView(activeChip("Sin «" + x + "»", false, () -> { words.remove(x); changed(); }));
        if (k == 0) { TextView j = chip("✨ Basura sugerida", ACC2, ACC); j.setOnClickListener(v -> { want.add(JUNK); changed(); for (File f : shown) sel.add(f); choosing = true; taps = 2; redraw(); }); chips.addView(j); }
    }
    private void menu(int ic, String s, boolean on, Runnable r) { TextView t = menuChip(ic, s, on); t.setOnClickListener(v -> r.run()); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); chips.addView(t, l); }
    private void pickFilter() {
        Map<String, Integer> cnt = new HashMap<>();
        filterSheet("Ej.: borrador, recibo", null, want, excl, words, shown.size(), (c, upd) -> {
            java.util.function.ToIntFunction<String> n = x -> { int z = 0; for (File f : all) if (match(x, f)) z++; return z; };
            if (docs()) { String[] t = new String[TYPES.length + 2]; t[0] = "Tipo de archivo"; for (int i = 0; i < TYPES.length; i++) t[i + 1] = "t:" + TYPES[i][0]; t[t.length - 1] = "t:Otros"; filterSection(c, t, want, excl, cnt, n, FilesActivity::label, upd); }
            if (cat == ALL) { String[] t = new String[OtherActivity.CATS.length + 2]; t[0] = "Carpeta"; for (int i = 0; i < OtherActivity.CATS.length; i++) t[i + 1] = "c:" + OtherActivity.CATS[i][1]; t[t.length - 1] = "c:Descargas"; filterSection(c, t, want, excl, cnt, n, FilesActivity::label, upd); }
            for (String[] g : GROUPS) if (cat != DOWNLOADS || g != GROUPS[0]) filterSection(c, g, want, excl, cnt, n, FilesActivity::label, upd);
        }, this::changed);
    }

    // ---------- views: list, 2, 3 or 4 per row ----------
    private void paintCount() { long s = 0; for (File f : shown) s += len(f); count.setText(!loaded ? "Cargando…" : number(shown.size()) + (shown.size() == 1 ? " archivo · " : " archivos · ") + Media.mb(s) + (readTotal > 0 ? " · leyendo texto " + readDone + " de " + readTotal : "")); }
    private void draw() {
        paintCount(); if (applyBtn != null) applyBtn.setText(shown.isEmpty() ? "No queda ninguno" : "Ver " + number(shown.size()));
        int n = cols(), size = cellSize(n, 12); grid.setNumColumns(n); grid.setColumnWidth(size); grid.setVerticalSpacing(dp(n == 1 ? 8 : 4)); grid.setHorizontalSpacing(dp(4));
        adapter = new BaseAdapter() { public int getCount() { return shown.size(); } public Object getItem(int i) { return shown.get(i); } public long getItemId(int i) { return i; }
            public View getView(int i, View cv, ViewGroup p) { File f = shown.get(i); View c = n == 1 ? row(f) : card(f, size, n);
                c.setOnClickListener(v -> { if (selecting()) { if (!sel.remove(f)) sel.add(f); v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); redraw(); } else open(f); });
                c.setOnLongClickListener(v -> { startDrag(i); return true; }); return c; } };
        int at = grid.getFirstVisiblePosition(); File top = !keepPlace || drawn == null || at <= 0 || at >= drawn.size() ? null : drawn.get(at);
        List<File> was = drawn; keepPlace = false; drawn = shown; grid.setAdapter(adapter); paintBar(); if (top == null) return;
        int to = shown.indexOf(top); for (int i = at + 1; to < 0 && i < was.size(); i++) to = shown.indexOf(was.get(i)); if (to < 0) to = shown.size() - 1; if (to >= 0) grid.setSelection(to); // same file on top, or the next one still there
    }
    private void redraw() { if (adapter != null) adapter.notifyDataSetChanged(); paintBar(); }
    private String info(File f) { return new SimpleDateFormat("d MMM yyyy", new Locale("es")).format(new Date(mod(f))) + " · " + size(len(f)); }
    static String size(long b) { return b >= 1 << 20 ? Media.mb(b) : Math.max(1, b >> 10) + " KB"; }
    private View preview(File f, int px) {
        FrameLayout c = new FrameLayout(this); c.setBackgroundColor(0xfff0f0f6); String n = f.getName(), t = type(n);
        TextView e = text(f.equals(playing) ? "⏸" : glyph(n), px > dp(80) ? 34 : 20, FG, false); e.setGravity(Gravity.CENTER); c.addView(e, new FrameLayout.LayoutParams(-1, -1));
        if (!t.equals("PDF") && !t.equals("Imágenes") && !t.equals("Videos")) return c;
        ImageView iv = new ImageView(this); iv.setScaleType(t.equals("PDF") ? ImageView.ScaleType.FIT_START : ImageView.ScaleType.CENTER_CROP); c.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        String key = f.getPath() + px; Bitmap hit = THUMBS.get(key); if (hit != null) { iv.setImageBitmap(hit); e.setVisibility(View.GONE); return c; }
        POOL.execute(() -> { if (stop) return; Bitmap b = t.equals("PDF") ? DocText.preview(f, px) : OtherActivity.thumbOf(f, px); if (b == null) return; THUMBS.put(key, b); runOnUiThread(() -> { iv.setImageBitmap(b); e.setVisibility(View.GONE); }); });
        return c;
    }
    private View row(File f) {
        boolean on = sel.contains(f); LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); c.setBackground(round(on ? ACC2 : CARD, 18)); c.setPadding(dp(10), dp(10), dp(14), dp(10));
        View pv = preview(f, dp(46)); pv.setBackground(round(0xfff0f0f6, 12)); pv.setClipToOutline(true); c.addView(pv, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0); TextView nm = text(f.getName(), 14, FG, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); tx.addView(nm);
        String w = why(f); TextView in = text(info(f) + (w != null ? " · ✨ " + w : ""), 12, w != null ? RED : MUTED, false); tx.addView(in); c.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
        if ("Audios".equals(type(f.getName()))) POOL.execute(() -> { if (stop) return; String d = DocText.duration(f); if (!d.isEmpty()) runOnUiThread(() -> in.setText(d + " min · " + in.getText())); });
        if (on) c.addView(icon(R.drawable.ln_selected, ACC, 20)); c.setLayoutParams(new AbsListView.LayoutParams(-1, -2)); return c;
    }
    private View card(File f, int size, int n) {
        boolean on = sel.contains(f), names = !visual(); FrameLayout c = new FrameLayout(this); c.setBackground(round(on ? ACC2 : CARD, n == 2 ? 18 : 12)); c.setClipToOutline(true);
        LinearLayout in = new LinearLayout(this); in.setOrientation(LinearLayout.VERTICAL); in.addView(preview(f, size), new LinearLayout.LayoutParams(-1, size)); int foot = 0;
        if (names) { foot = dp(n == 2 ? 62 : n == 3 ? 48 : 34); LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(8), dp(5), dp(8), 0);
            TextView nm = text(f.getName(), n == 2 ? 13 : 11, FG, true); nm.setMaxLines(n == 4 ? 1 : n == 2 ? 2 : 1); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); tx.addView(nm);
            if (n < 4) { String w = why(f); TextView i = text(n == 2 ? info(f) : size(len(f)), 11, w != null ? RED : MUTED, false); i.setSingleLine(true); tx.addView(i); } in.addView(tx, new LinearLayout.LayoutParams(-1, foot)); }
        in.setAlpha(on ? 0.6f : 1f); c.addView(in);
        if (selecting()) { TextView m = text(on ? "✓" : "", 13, 0xffffffff, true); m.setGravity(Gravity.CENTER); android.graphics.drawable.GradientDrawable d = round(on ? ACC : 0x55000000, 99); d.setStroke(dp(1.6f), 0xffffffff); m.setBackground(d);
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END); l.topMargin = l.rightMargin = dp(6); c.addView(m, l); }
        c.setLayoutParams(new AbsListView.LayoutParams(size, size + foot)); return c;
    }

    // ---------- choose (tap, hold + drag), trash, send, open ----------
    private boolean selecting() { return choosing || !sel.isEmpty(); }
    private void chooseTap() { if (!selecting()) { choosing = true; taps = 1; } else if (taps < 2 && sel.size() < shown.size()) { sel.addAll(shown); choosing = true; taps = 2; } else { sel.clear(); choosing = false; taps = 0; } redraw(); }
    private List<File> chosen() { List<File> l = new ArrayList<>(); for (File f : shown) if (sel.contains(f)) l.add(f); return l; }
    private void paintBar() {
        boolean on = selecting(); chooseBtn.setImageResource(on ? R.drawable.ln_selected : R.drawable.ln_select); chooseBtn.setColorFilter(on ? 0xffffffff : FG); chooseBtn.setBackground(round(on ? ACC : CARD, 99));
        bar.removeAllViews(); bar.setVisibility(on ? View.VISIBLE : View.GONE); if (!on) return; List<File> l = chosen(); long s = 0; for (File f : l) s += len(f);
        LinearLayout x = new LinearLayout(this); x.setGravity(Gravity.CENTER_VERTICAL); x.setPadding(dp(10), dp(6), dp(12), dp(6)); x.addView(icon(R.drawable.ln_close, FG, 20));
        TextView t = text(l.isEmpty() ? "Toca los archivos para elegir" : number(l.size()) + " · " + Media.mb(s), 15, l.isEmpty() ? MUTED : FG, true); t.setPadding(dp(8), 0, 0, 0); x.addView(t); x.setOnClickListener(v -> { sel.clear(); choosing = false; taps = 0; redraw(); }); bar.addView(x);
        if (l.isEmpty()) return; act(R.drawable.ln_cards, "Una por una", this::oneByOne); act(R.drawable.ln_trash, "Papelera", () -> trashFiles(l)); act(R.drawable.ln_share, "Enviar", () -> send(l));
    }
    private void act(int ic, String name, Runnable r) { ImageView b = icon(ic, FG, 24); b.setPadding(dp(11), dp(11), dp(11), dp(11)); b.setContentDescription(name); press(b, r); bar.addView(b, new LinearLayout.LayoutParams(dp(46), dp(46))); }
    private void trashFiles(List<File> l) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Mandar " + number(l.size()) + " a la papelera?").setMessage("Se pueden restaurar durante 30 días desde Papelera.").setNegativeButton("Cancelar", null)
            .setPositiveButton("A la papelera", (d, w) -> new Thread(() -> { Set<File> gone = new HashSet<>(Bin.putFiles(this, l)); long s = 0; for (File f : l) if (gone.contains(f)) s += len(f); long z = s;
                runOnUiThread(() -> { Toast.makeText(this, gone.size() + " a la papelera" + (gone.size() < l.size() ? " · " + (l.size() - gone.size()) + " no se pudieron mover" : ""), Toast.LENGTH_SHORT).show();
                    android.content.SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", p.getLong("freed", 0) + z).apply(); all = new ArrayList<>(all); all.removeAll(gone); copies.removeAll(gone); keepPlace = true; sel.clear(); choosing = false; taps = 0; refresh(); }); }).start()).show();
    }
    private static Uri uri(Context a, File f) { return androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".files", f); }
    private void send(List<File> fs) { send(this, fs); }
    static void send(Context a, List<File> fs) {
        ArrayList<Uri> u = new ArrayList<>(); for (File f : fs) try { u.add(uri(a, f)); } catch (Exception ignored) {} if (u.isEmpty()) return;
        Intent i = u.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        a.startActivity(Intent.createChooser(i.setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Enviar " + u.size()));
    }
    private void stopPlay() { if (player != null) { player.release(); player = null; } if (playing != null) { playing = null; redraw(); } }
    private void open(File f) {
        if ("Audios".equals(type(f.getName()))) { boolean same = f.equals(playing); stopPlay(); if (same) return;
            try { player = new android.media.MediaPlayer(); player.setDataSource(f.getAbsolutePath()); player.prepare(); player.setOnCompletionListener(m -> stopPlay()); player.start(); playing = f; redraw(); } catch (Exception e) { stopPlay(); Toast.makeText(this, "No se pudo reproducir", Toast.LENGTH_SHORT).show(); } return; }
        view(this, f);
    }
    /** Pictures and videos open in the app's own viewer; the rest, in whatever app reads them. */
    static void view(Context a, File f) {
        String t = type(f.getName()); if ("Imágenes".equals(t) || "Videos".equals(t)) { a.startActivity(new Intent(a, ViewerActivity.class).putExtra("uri", Uri.fromFile(f).toString()).putExtra("video", "Videos".equals(t))); return; }
        try { Uri u = uri(a, f); a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, a.getContentResolver().getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception e) { Toast.makeText(a, "No hay app para abrir este tipo de archivo", Toast.LENGTH_SHORT).show(); }
    }
    private int anchor, last; private boolean dragOn, dragging; private Set<File> before; private int scrollBy;
    private final Runnable scroller = new Runnable() { public void run() { if (!dragging || scrollBy == 0) return; grid.smoothScrollBy(scrollBy, 0); grid.postDelayed(this, 16); } };
    private void startDrag(int i) { File f = shown.get(i); dragOn = !sel.contains(f); before = new HashSet<>(sel); anchor = last = i; dragging = true; if (dragOn) sel.add(f); else sel.remove(f); grid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); redraw(); }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (!dragging) return super.dispatchTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE) { int[] o = new int[2]; grid.getLocationOnScreen(o); float x = e.getRawX() - o[0], y = e.getRawY() - o[1]; int edge = dp(80);
            int dy = y < edge ? -(int) ((edge - y) / 3) - 4 : y > grid.getHeight() - edge ? (int) ((y - grid.getHeight() + edge) / 3) + 4 : 0; boolean was = scrollBy != 0; scrollBy = dy; if (dy != 0 && !was) grid.post(scroller);
            int p = grid.pointToPosition((int) Math.max(1, Math.min(grid.getWidth() - 1, x)), (int) Math.max(1, Math.min(grid.getHeight() - 1, y)));
            if (p != AdapterView.INVALID_POSITION && p != last && p < shown.size()) { last = p; sel.clear(); sel.addAll(before); for (int i = Math.min(anchor, p); i <= Math.max(anchor, p); i++) if (dragOn) sel.add(shown.get(i)); else sel.remove(shown.get(i)); redraw(); }
            return true; }
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) { dragging = false; scrollBy = 0; MotionEvent c = MotionEvent.obtain(e); c.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(c); c.recycle(); }
        return true;
    }
}
