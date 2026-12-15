package com.lumacontrol.filtro;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Everything as thumbnails (1 to 6 per row) or the WhatsApp trash. Tap selects, hold previews big. */
public class AllActivity extends Ui {
    private boolean trashMode; private long from, to;
    private List<Media.Item> all = new ArrayList<>(), shown = new ArrayList<>();
    private final Set<String> sel = new HashSet<>();
    private String filter = "Todas"; private EditText search;
    private GridView grid; private TextView title, sub; private LinearLayout bar, chips; private FrameLayout barWrap;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        trashMode = "trash".equals(getIntent().getStringExtra("mode"));
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(dp(16), dp(50), dp(16), dp(8));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        from = getIntent().getLongExtra("from", 0); to = getIntent().getLongExtra("to", Long.MAX_VALUE);
        title = largeTitle(trashMode ? "Papelera" : getIntent().hasExtra("title") ? getIntent().getStringExtra("title") : "Todas"); title.setTextSize(28); top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView all0 = chip("Todo", ACC2, ACC); all0.setOnClickListener(v -> { if (sel.size() == shown.size()) sel.clear(); else for (Media.Item it : shown) sel.add(it.key()); refresh(); });
        top.addView(all0);
        head.addView(top);
        sub = text("Cargando…", 14, MUTED, false); head.addView(sub);
        if (!trashMode) head.addView(scope(), lp(-2, -2, 6));
        search = new EditText(this); search.setHint("🔍  Buscar: chat, texto en la foto, perro, factura…"); search.setSingleLine(true); search.setTextSize(15);
        search.setTextColor(FG); search.setHintTextColor(MUTED); search.setBackground(round(0xffe9e8f2, 99)); search.setPadding(dp(16), dp(10), dp(16), dp(10));
        search.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(android.text.Editable e) { if (!trashMode) Find.q = e.toString(); qh.removeCallbacksAndMessages(null); qh.postDelayed(AllActivity.this::refresh, 400); } });
        if (!trashMode && Find.active()) search.setText(Find.q);
        head.addView(search, lp(-1, -2, 10));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        chips = new LinearLayout(this); hs.addView(chips); head.addView(hs, lp(-1, -2, 12));
        head.addView(sizePicker(this::refresh), lp(-2, -2, 10));
        root.addView(head);
        grid = new GridView(this); grid.setVerticalSpacing(dp(4)); grid.setHorizontalSpacing(dp(4)); grid.setPadding(dp(12), dp(4), dp(12), dp(110)); grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        FrameLayout body = new FrameLayout(this); body.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER); bar.setPadding(dp(10), dp(10), dp(10), dp(10)); bar.setBackground(round(CARD, 99)); bar.setElevation(dp(8));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(26);
        body.addView(bar, bl); bar.setVisibility(View.GONE);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        load();
    }
    private void load() {
        new Thread(() -> {
            List<Media.Item> l = trashMode ? trashAll() : Media.pending(this, Media.prefs(this).getBoolean("oldest", false));
            l.removeIf(it -> it.taken < from || it.taken >= to);
            long[] only = getIntent().getLongArrayExtra("ids");
            if (only != null) { Map<Long, Media.Item> m = new HashMap<>(); for (Media.Item it : l) m.put(it.id, it); l.clear(); for (long x : only) if (m.containsKey(x)) l.add(m.get(x)); }
            runOnUiThread(() -> { all = l; sel.retainAll(keys(l)); buildChips(); refresh(); });
        }).start();
    }
    private List<Media.Item> trashAll() { List<Media.Item> l = new ArrayList<>(Bin.usable() ? Bin.list() : new ArrayList<>()); l.addAll(Media.trashed(this)); return l; }
    private Set<String> keys(List<Media.Item> l) { Set<String> s = new HashSet<>(); for (Media.Item it : l) s.add(it.key()); return s; }
    private void buildChips() {
        chips.removeAllViews();
        String[] fs = trashMode ? new String[]{"Todas", "Videos"} : new String[]{"Todas", "Fotos", "Videos", "Grandes (+2 MB)", "Último mes", "Más de un año"};
        for (String f : fs) {
            boolean on = f.equals(filter);
            TextView c = chip(f, on ? FG : CARD, on ? 0xffffffff : FG); if (!on) c.setElevation(dp(1));
            c.setOnClickListener(v -> { filter = f; sel.clear(); buildChips(); refresh(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); l.bottomMargin = dp(3); chips.addView(c, l);
        }
    }
    private void refresh() {
        long now = System.currentTimeMillis();
        shown = new ArrayList<>();
        for (Media.Item it : all) {
            boolean ok;
            switch (filter) {
                case "Fotos": ok = !it.video; break; case "Videos": ok = it.video; break;
                case "Grandes (+2 MB)": ok = it.size > 2_000_000; break;
                case "Último mes": ok = now - it.taken < 30L * 86400_000; break;
                case "Más de un año": ok = now - it.taken > 365L * 86400_000; break;
                default: ok = true;
            }
            if (ok) shown.add(it);
        }
        String sq = search == null ? "" : search.getText().toString().trim();
        if (sq.length() > 1 && getIntent().getLongArrayExtra("ids") == null) {
            List<Media.Item> base = shown; int gen = ++searchGen; sub.setText("Buscando «" + sq + "»…");
            new Thread(() -> { Find.Result r = Find.run(this, base, sq); runOnUiThread(() -> { if (gen != searchGen) return; exact = r.exact; shown = r.items; draw(); }); }).start();
            return;
        }
        exact = new HashSet<>(); draw();
    }
    private int searchGen; private Set<String> exact = new HashSet<>(); private final android.os.Handler qh = new android.os.Handler(android.os.Looper.getMainLooper());
    private void draw() {
        if (filter.startsWith("Grandes")) shown.sort((a, b) -> Long.compare(b.size, a.size));
        long bytes = 0; for (Media.Item it : shown) bytes += it.size;
        sub.setText(shown.size() + (trashMode ? " en la papelera · se borran solas a los 30 días" : " por revisar") + " · " + Media.mb(bytes));
        int n = cols(), size = cellSize(n, 12);
        grid.setNumColumns(n); grid.setColumnWidth(size);
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return shown.get(i).id; }
            public View getView(int i, View cv, ViewGroup p) {
                Media.Item it = shown.get(i);
                FrameLayout c = cell(it, size, sel, null);
                if (exact.contains(it.key())) exactBadge(c);
                if (trashMode && it.expires > 0) {
                    long d = Math.max(0, (it.expires - System.currentTimeMillis()) / 86400_000);
                    TextView t = text(d + " d", 11, 0xffffffff, true); t.setPadding(dp(6), dp(1), dp(6), dp(1)); t.setBackground(round(0x99000000, 99));
                    FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END); l.rightMargin = l.bottomMargin = dp(6); c.addView(t, l);
                }
                c.setLayoutParams(new AbsListView.LayoutParams(size, size)); return c;
            }
        });
        onSelection();
    }
    @Override void onSelection() {
        bar.removeAllViews();
        if (sel.isEmpty()) { bar.setVisibility(View.GONE); return; }
        bar.setVisibility(View.VISIBLE);
        List<Media.Item> l = new ArrayList<>(); for (Media.Item it : shown) if (sel.contains(it.key())) l.add(it);
        TextView n = text(l.size() + "", 16, FG, true); n.setPadding(dp(12), 0, dp(10), 0); bar.addView(n);
        if (trashMode) {
            act("↺ Restaurar", GREEN2, GREEN, () -> restore(l, this::load));
            act("Borrar para siempre", RED2, RED, () -> purge(l, this::load));
        } else {
            act("Guardar", GREEN2, GREEN, () -> new Thread(() -> { int ok = 0; for (Media.Item it : l) if (Media.keep(this, it)) ok++; Media.markDone(this, l, true); int f = ok;
                runOnUiThread(() -> { Toast.makeText(this, f + " guardadas en Google Fotos", Toast.LENGTH_SHORT).show(); trash(l, () -> { sel.clear(); load(); }); }); }).start());
            act("Papelera", RED2, RED, () -> trash(l, () -> { sel.clear(); load(); }));
            act("🔒", ACC2, ACC, () -> Vault.unlock(this, "Mover " + l.size() + " a la bóveda", () -> new Thread(() -> {
                List<Media.Item> done = new ArrayList<>(); for (Media.Item it : l) if (Vault.add(this, it) != null) done.add(it);
                runOnUiThread(() -> { Toast.makeText(this, done.size() + " cifradas en la bóveda. Ahora borra los originales de WhatsApp.", Toast.LENGTH_LONG).show();
                    purge(done, () -> { Media.markDone(this, done, true); sel.clear(); load(); }); });
            }).start()));
        }
    }
    private void act(String s, int bg, int fg, Runnable r) {
        TextView t = chip(s, bg, fg); t.setPadding(dp(16), dp(11), dp(16), dp(11)); t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(6); bar.addView(t, l);
    }
}
