package com.lumacontrol.filtro;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.util.*;

/** Home, iOS Settings style: large title, summary, actions and grouped options. */
public class MainActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(44), dp(16), dp(48));
        sv.addView(col); col.setPadding(dp(16), dp(44), dp(16), dp(120));
        FrameLayout root = new FrameLayout(this); root.addView(sv); root.addView(dock(), new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS})
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 1);
        Daily.schedule(this); MeaningJob.schedule(this);
        Media.prefs(this).edit().remove("apiKey").remove("cloud").remove("cloudAll").remove("batches").apply(); // OpenAI removed: forget the key
    }
    @Override protected void onResume() { super.onResume(); build(); pickChats(); Meaning.warm(this); }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }
    /** After ExportService read your WhatsApp chat list: choose which ones to export. */
    private void pickChats() {
        if (!getIntent().getBooleanExtra("pickChats", false)) return;
        getIntent().removeExtra("pickChats");
        String[] names = Media.prefs(this).getString("waChats", "").split("\n");
        if (names.length == 0 || names[0].isEmpty()) return;
        boolean[] on = new boolean[names.length];
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Qué chats exporto?")
            .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
            .setPositiveButton("Exportar", (d, w) -> { Set<String> s = new HashSet<>(); for (int i = 0; i < names.length; i++) if (on[i]) s.add(names[i]); if (!s.isEmpty()) ExportService.start(this, s.size(), s); })
            .setNegativeButton("Cancelar", null).show();
    }
    /** Floating glass bar: quick review modes + Limpieza. */
    private View dock() {
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(10), dp(8), dp(8), dp(8));
        android.graphics.drawable.GradientDrawable bg = round(0xf2ffffff, 99); bg.setStroke(dp(1), 0xffe4e4ee); bar.setBackground(bg); bar.setElevation(dp(14));
        Object[][] it = {{R.drawable.ic_search, "Buscar", "search"}, {R.drawable.ic_cards, "Una por una", "one"}, {R.drawable.ic_grid, "Ver todas", "all"}, {R.drawable.ic_tools, "Más", "tools"}};
        for (Object[] x : it) {
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER); b.setPadding(0, dp(4), 0, dp(2));
            ImageView ic = new ImageView(this); ic.setImageResource((int) x[0]); ic.setColorFilter(0xff3a3a48); b.addView(ic, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView l = text((String) x[1], 11, MUTED, false); b.addView(l, lp(-2, -2, 3));
            b.setOnClickListener(v -> { String k = (String) x[2]; startActivity("search".equals(k) ? new Intent(this, SearchActivity.class).putExtra("focus", true)
                : "all".equals(k) ? new Intent(this, AllActivity.class) : "tools".equals(k) ? new Intent(this, ToolsActivity.class) : new Intent(this, ReviewActivity.class)); });
            bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
        TextView go = orb("", 0xffb06cff, 0xffff7a9c, 56, () -> startActivity(new Intent(this, GridActivity.class)));
        android.graphics.drawable.Drawable sp = getDrawable(R.drawable.ic_sparkle); sp.setTint(0xffffffff); sp.setBounds(0, 0, dp(26), dp(26));
        go.setCompoundDrawables(sp, null, null, null); go.setPadding(dp(15), 0, 0, 0);
        bar.addView(go);
        FrameLayout wrap = new FrameLayout(this); wrap.setPadding(dp(18), 0, dp(18), dp(22)); wrap.setClipToPadding(false);
        wrap.addView(bar, new FrameLayout.LayoutParams(-1, -2)); return wrap;
    }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { build(); }

    private void build() {
        col.removeAllViews();
        SharedPreferences p = Media.prefs(this);
        // Header: vault · greeting · trash with badge
        LinearLayout hr = new LinearLayout(this); hr.setGravity(Gravity.CENTER_VERTICAL);
        hr.addView(square(R.drawable.ic_lock, null, () -> startActivity(new Intent(this, VaultActivity.class))));
        LinearLayout ht = new LinearLayout(this); ht.setOrientation(LinearLayout.VERTICAL); ht.setPadding(dp(14), 0, dp(8), 0);
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        ht.addView(display(h < 12 ? "Buenos días," : h < 19 ? "Buenas tardes," : "Buenas noches,", 16, MUTED, 500));
        TextView q = display("¿listo para limpiar?", 25, FG, 800); q.setLetterSpacing(-0.03f); ht.addView(q, lp(-2, -2, 4));
        hr.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = new TextView(this);
        hr.addView(square(R.drawable.ic_trash, badge, () -> startActivity(new Intent(this, AllActivity.class).putExtra("mode", "trash"))));
        col.addView(hr);

        // Hero: black card with rainbow glow
        FrameLayout hero = new FrameLayout(this); hero.setBackground(heroBg()); hero.setClipToOutline(true); hero.setElevation(dp(8));
        if (Build.VERSION.SDK_INT >= 28) { hero.setOutlineSpotShadowColor(0xffd07cff); hero.setOutlineAmbientShadowColor(0xffd07cff); }
        LinearLayout hc = new LinearLayout(this); hc.setOrientation(LinearLayout.VERTICAL); hc.setPadding(dp(24), dp(24), dp(22), dp(22));
        boolean busy = Indexer.running || Meaning.indexing || Meaning.downloading;
        TextView lab = display(busy ? "ANALIZANDO…" : "POR REVISAR", 14, 0xffffffff, 800); lab.setLetterSpacing(0.12f); hc.addView(lab);
        TextView big = display("…", 46, 0xffffffff, 800); big.setLetterSpacing(-0.03f); big.setShadowLayer(dp(8), 0, dp(2), 0x55000000); hc.addView(big, lp(-2, -2, 10));
        TextView sub = display(" ", 15, 0xe6ffffff, 500); hc.addView(sub, lp(-2, -2, 4));
        LinearLayout bot = new LinearLayout(this); bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.addView(display("Empecemos  →", 17, 0xf2ffffff, 600), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView play = new ImageView(this); play.setImageResource(R.drawable.ic_play); play.setColorFilter(0xff111111); int pp = dp(16); play.setPadding(pp + dp(2), pp, pp - dp(2), pp);
        GradientDrawable pb = new GradientDrawable(); pb.setShape(GradientDrawable.OVAL); pb.setColor(0xffffffff); play.setBackground(pb); play.setElevation(dp(4));
        bot.addView(play, new LinearLayout.LayoutParams(dp(60), dp(60)));
        hc.addView(bot, lp(-1, -2, 22));
        hero.addView(hc);
        TextView prog = display(" ", 13, 0xffffffff, 700); prog.setPadding(dp(14), dp(8), dp(14), dp(8)); prog.setBackground(round(0x66000000, 99));
        prog.setOnClickListener(v -> startActivity(new Intent(this, AnalyzeActivity.class)));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); pl.topMargin = dp(20); pl.rightMargin = dp(20); hero.addView(prog, pl);
        sparkle(hero, Gravity.TOP | Gravity.END, 8, 54, 15); sparkle(hero, Gravity.BOTTOM | Gravity.START, 14, 10, 14); sparkle(hero, Gravity.BOTTOM | Gravity.END, 100, 18, 11);
        press(hero, () -> startActivity(new Intent(this, GridActivity.class)));
        col.addView(hero, lp(-1, -2, 22));

        // Stats + album scope
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false);
        LinearLayout chips = new LinearLayout(this); hs.addView(chips);
        Set<String> sel = Media.albums(this);
        TextView sc = pill(sel.isEmpty() ? "Todos los chats ›" : String.join(", ", sel) + " ›", ACC, CARD, FG); sc.setMaxWidth(dp(220)); sc.setElevation(dp(1));
        sc.setOnClickListener(v -> startActivity(new Intent(this, ToolsActivity.class).putExtra("albums", true)));
        chips.addView(sc);
        addChip(chips, pill(p.getInt("kept", 0) + " guardadas", GREEN, CARD, FG));
        addChip(chips, pill(p.getInt("trashed", 0) + " a la papelera", RED, CARD, FG));
        addChip(chips, pill(Media.mb(p.getLong("freed", 0)) + " liberados", 0xffff9f0a, CARD, FG));
        col.addView(hs, lp(-1, -2, 14));

        // Quick access 2×2
        LinearLayout ch = new LinearLayout(this); ch.setGravity(Gravity.BOTTOM);
        TextView cap = caption("Acceso rápido"); ch.addView(cap, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = display("Más herramientas →", 15, 0xff3a3a46, 700); more.setPadding(dp(8), 0, dp(4), dp(10));
        more.setOnClickListener(v -> startActivity(new Intent(this, ToolsActivity.class))); ch.addView(more);
        col.addView(ch);
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        gradTile(r1, R.drawable.ic_shuffle, "Aleatorio", "toca para mezclar", 0xffc86bfa, 0xff9b4dff, () -> review("random"));
        TextView recP = gradTile(r1, R.drawable.ic_recent, "Recientes", "toca para explorar", 0xff3ec6ff, 0xff2a7bff, () -> review("recent"));
        TextView simP = gradTile(r2, R.drawable.ic_similar, "Similares", "casi iguales", 0xff34d399, 0xff10a36a, () -> startActivity(new Intent(this, SimilarActivity.class)));
        TextView capP = gradTile(r2, R.drawable.ic_capture, "Capturas", "por revisar", 0xffff6b8b, 0xffe8365d, () -> review("captures"));
        col.addView(r1, lp(-1, -2, 0)); col.addView(r2, lp(-1, -2, 12));

        // Explore by month
        boolean grid = p.getBoolean("monthGrid", true);
        LinearLayout mh = new LinearLayout(this); mh.setGravity(Gravity.CENTER_VERTICAL);
        mh.addView(caption("Explorar por mes"), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout seg = new LinearLayout(this); seg.setBackground(round(CARD, 99)); seg.setPadding(dp(4), dp(4), dp(4), dp(4)); seg.setElevation(dp(1));
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == grid; boolean g = i == 1;
            TextView s = display(g ? "▦ cuadrícula" : "☰ lista", 14, on ? 0xffffffff : 0xff55555f, 700); s.setPadding(dp(14), dp(7), dp(14), dp(8));
            s.setBackground(round(on ? 0xff111111 : 0x00000000, 99)); s.setOnClickListener(v -> { p.edit().putBoolean("monthGrid", g).apply(); build(); }); seg.addView(s);
        }
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.topMargin = dp(18); mh.addView(seg, sl);
        col.addView(mh);
        LinearLayout months = new LinearLayout(this); months.setOrientation(LinearLayout.VERTICAL); col.addView(months);

        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false);
            long bytes = 0; int caps = 0, recent = 0; long week = System.currentTimeMillis() - 7 * 86400_000L;
            Map<String, List<Media.Item>> m = new LinkedHashMap<>(); java.text.SimpleDateFormat k = new java.text.SimpleDateFormat("yyyy-MM", Locale.ROOT);
            for (Media.Item it : pend) { bytes += it.size; if (Ai.isCapture(this, it)) caps++; if (it.date > week) recent++; m.computeIfAbsent(k.format(new Date(it.date)), x -> new ArrayList<>()).add(it); }
            int n = pend.size(), cp = caps, rc = recent; long by = bytes;
            int tr = Media.trashed(this).size() + (Bin.usable() ? Bin.list().size() : 0);
            int done = Media.done(this).size(); int pct = done + n == 0 ? 100 : Math.round(done * 100f / (done + n));
            runOnUiThread(() -> {
                if (isFinishing()) return;
                big.setText(n == 0 ? "Todo listo ✓" : String.format(Locale.getDefault(), "%,d", n).replace(',', '.'));
                sub.setText(n == 0 ? "No queda nada por revisar" : "fotos y videos · " + Media.mb(by));
                prog.setText(Indexer.running ? "⚡ Paso 1 · " + pct(Indexer.done, Indexer.total) : Meaning.indexing ? "⚡ Paso 2 · " + pct(Meaning.done, Meaning.total) : Meaning.downloading ? "⬇️ Modelo" : pct + " % revisado");
                if (tr > 0) { badge.setText(tr > 99 ? "99+" : String.valueOf(tr)); badge.setVisibility(View.VISIBLE); }
                recP.setText(withDot(rc + " esta semana", 0xff3ec6ff)); capP.setText(withDot(cp + " por revisar", 0xffff6b8b));
                months(months, m, grid);
            });
        }).start();
        if (busy) col.postDelayed(() -> { if (!isFinishing()) build(); }, 4000);
    }
    private static String pct(int a, int n) { return n == 0 ? "…" : (a * 100 / n) + " %"; }
    private CharSequence withDot(String s, int c) {
        android.text.SpannableString sp = new android.text.SpannableString("●  " + s);
        sp.setSpan(new android.text.style.ForegroundColorSpan(c), 0, 1, 0); sp.setSpan(new android.text.style.RelativeSizeSpan(0.7f), 0, 1, 0); return sp;
    }
    private void review(String mode) { startActivity(new Intent(this, ReviewActivity.class).putExtra("mode", mode)); }
    private void addChip(LinearLayout row, TextView t) { t.setElevation(dp(1)); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(8); l.bottomMargin = dp(3); row.addView(t, l); }
    /** Square soft button (vault / trash) with an optional purple badge. */
    private View square(int icon, TextView badge, Runnable r) {
        FrameLayout f = new FrameLayout(this); f.setClipChildren(false); f.setClipToPadding(false);
        ImageView iv = new ImageView(this); iv.setImageResource(icon); iv.setColorFilter(0xff2a2a33); int pd = dp(15); iv.setPadding(pd, pd, pd, pd);
        GradientDrawable d = round(0xffeeeef4, 18); d.setStroke(dp(1), 0xffe2e2ea); iv.setBackground(d);
        f.addView(iv, new FrameLayout.LayoutParams(dp(54), dp(54)));
        if (badge != null) {
            badge.setTextSize(12); badge.setTextColor(0xffffffff); badge.setTypeface(font(800)); badge.setGravity(Gravity.CENTER); badge.setPadding(dp(6), 0, dp(6), 0); badge.setMinWidth(dp(26));
            GradientDrawable bd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xffc86bfa, 0xff8b5cf6}); bd.setCornerRadius(dp(99)); bd.setStroke(dp(2), BG); badge.setBackground(bd);
            badge.setVisibility(View.GONE); FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, dp(26), Gravity.TOP | Gravity.END); bl.topMargin = -dp(9); bl.rightMargin = -dp(9); f.addView(badge, bl);
        }
        press(f, r); f.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54))); return f;
    }
    private android.graphics.drawable.Drawable heroBg() {
        GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff1fd1c1, 0xff6ee7b7, 0xfffcd34d, 0xfffb923c, 0xfff472b6, 0xffa855f7, 0xff6366f1});
        GradientDrawable sides = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xf2000000, 0x22000000, 0x00000000, 0x22000000, 0xf2000000});
        GradientDrawable down = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x33000000, 0xcc000000, 0xff000000});
        GradientDrawable diag = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xcc000000, 0x00000000, 0x00000000});
        for (GradientDrawable g : new GradientDrawable[]{rainbow, sides, down, diag}) g.setCornerRadius(dp(36));
        return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{rainbow, diag, sides, down});
    }
    private void sparkle(FrameLayout f, int gravity, int mx, int my, int sp) {
        TextView s = text("✦", sp, 0xffffffff, false); s.setAlpha(0.9f);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, gravity);
        if ((gravity & Gravity.END) == Gravity.END) l.rightMargin = dp(mx); else l.leftMargin = dp(mx);
        if ((gravity & Gravity.BOTTOM) == Gravity.BOTTOM) l.bottomMargin = dp(my); else l.topMargin = dp(my);
        f.addView(s, l);
        s.animate().alpha(0.35f).setDuration(1400 + mx * 10).withEndAction(() -> s.animate().alpha(0.95f).setDuration(1400).start()).start();
    }
    private void months(LinearLayout box, Map<String, List<Media.Item>> m, boolean grid) {
        box.removeAllViews();
        if (m.isEmpty()) { box.addView(text("Nada por revisar.", 14, MUTED, false)); return; }
        java.text.SimpleDateFormat nf = new java.text.SimpleDateFormat("LLLL yyyy", new Locale("es")), sf = new java.text.SimpleDateFormat("LLL", new Locale("es"));
        List<String> keys = new ArrayList<>(m.keySet()); Collections.sort(keys, Collections.reverseOrder());
        int size = cellSize(3, 26); LinearLayout row = null; LinearLayout g = null; int i = 0;
        if (!grid) { g = group(); box.addView(g); }
        for (String key : keys) {
            List<Media.Item> l = m.get(key);
            Calendar c = Calendar.getInstance(); c.set(Integer.parseInt(key.substring(0, 4)), Integer.parseInt(key.substring(5)) - 1, 1, 0, 0, 0); c.set(Calendar.MILLISECOND, 0);
            long from = c.getTimeInMillis(); c.add(Calendar.MONTH, 1); long to = c.getTimeInMillis();
            String name = nf.format(new Date(from)); name = name.substring(0, 1).toUpperCase() + name.substring(1); String title = name;
            Runnable open = () -> startActivity(new Intent(this, AllActivity.class).putExtra("from", from).putExtra("to", to).putExtra("title", title));
            if (!grid) { long by = 0; for (Media.Item it : l) by += it.size; row(g, "🗓", 0xff30b0c7, name, l.size() + " · " + Media.mb(by), open); continue; }
            if (i % 3 == 0) { row = new LinearLayout(this); box.addView(row, lp(-1, -2, i == 0 ? 0 : 12)); }
            LinearLayout cellBox = new LinearLayout(this); cellBox.setOrientation(LinearLayout.VERTICAL);
            FrameLayout ce = cell(l.get(0), size, null, open); ce.setClipToOutline(true); ce.setBackground(round(0xffe6e6ec, 22));
            cellBox.addView(ce, new LinearLayout.LayoutParams(size, size));
            String sm = sf.format(new Date(from)).replace(".", ""); sm = sm.substring(0, 1).toUpperCase() + sm.substring(1);
            TextView tt = display(sm + " " + key.substring(0, 4), 15, FG, 700); tt.setPadding(dp(4), dp(7), 0, 0); cellBox.addView(tt);
            TextView cn = text(l.size() + " por revisar", 12.5f, MUTED, false); cn.setPadding(dp(4), dp(1), 0, 0); cellBox.addView(cn);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(size, -2); if (i % 3 > 0) cl.leftMargin = dp(10); row.addView(cellBox, cl);
            i++;
        }
    }
    private TextView stat(LinearLayout row, String big, String small, int color, int bg) {
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); s.setBackground(round(bg, 20)); s.setPadding(dp(14), dp(12), dp(10), dp(12));
        TextView b = text(big, 20, color, true); s.addView(b); s.addView(text(small, 12.5f, MUTED, false));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) l.leftMargin = dp(8);
        row.addView(s, l); return b;
    }
    private void tile(LinearLayout row, String icon, String title, String desc, int color, boolean filled, TextView extra, Runnable r) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(16), dp(16), dp(14), dp(16));
        t.setBackground(round(filled ? color : CARD, 26)); t.setElevation(dp(filled ? 4 : 1)); t.setMinimumHeight(dp(140));
        TextView ic = text(icon, 20, 0xffffffff, true); ic.setGravity(Gravity.CENTER); ic.setBackground(round(filled ? 0x33ffffff : color, 14));
        t.addView(ic, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView ti = text(title, 17, filled ? 0xffffffff : FG, true); t.addView(ti, lp(-2, -2, 14));
        t.addView(text(desc, 12.5f, filled ? 0xddffffff : MUTED, false));
        if (extra != null) { extra.setTextSize(12.5f); extra.setTextColor(color); extra.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0)); t.addView(extra, lp(-2, -2, 4)); }
        t.setOnClickListener(v -> r.run());
        t.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start(); else if (e.getAction() != MotionEvent.ACTION_MOVE) v.animate().scaleX(1f).scaleY(1f).setDuration(120).start(); return false; });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) l.leftMargin = dp(10);
        row.addView(t, l);
    }
    /** Progress ring: how much of WhatsApp's media you already reviewed. */
    static class Ring extends View {
        float v; final android.graphics.Paint bg = new android.graphics.Paint(1), fg = new android.graphics.Paint(1), tx = new android.graphics.Paint(1);
        Ring(android.content.Context c) { super(c); float d = c.getResources().getDisplayMetrics().density;
            bg.setStyle(android.graphics.Paint.Style.STROKE); bg.setStrokeWidth(11 * d); bg.setColor(ACC2);
            fg.setStyle(android.graphics.Paint.Style.STROKE); fg.setStrokeWidth(11 * d); fg.setStrokeCap(android.graphics.Paint.Cap.ROUND); fg.setColor(ACC);
            tx.setTextAlign(android.graphics.Paint.Align.CENTER); tx.setTextSize(22 * d); tx.setColor(FG); tx.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }
        void set(float f) { android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, f); a.setDuration(700); a.addUpdateListener(x -> { v = (float) x.getAnimatedValue(); invalidate(); }); a.start(); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float p = bg.getStrokeWidth() / 2 + 2; android.graphics.RectF r = new android.graphics.RectF(p, p, getWidth() - p, getHeight() - p);
            c.drawArc(r, 0, 360, false, bg); c.drawArc(r, -90, 360 * v, false, fg);
            c.drawText(Math.round(v * 100) + "%", getWidth() / 2f, getHeight() / 2f - (tx.descent() + tx.ascent()) / 2, tx);
        }
    }
    private void edit(String title, String msg, String value, boolean secret, boolean multi, java.util.function.Consumer<String> done) {
        EditText e = new EditText(this); e.setText(value); e.setTextColor(FG);
        if (secret) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (multi) { e.setMinLines(5); e.setGravity(Gravity.TOP); }
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setMessage(msg).setView(f)
            .setPositiveButton("Guardar", (d, w) -> { done.accept(e.getText().toString().trim()); build(); }).setNegativeButton("Cancelar", null).show();
    }
}
