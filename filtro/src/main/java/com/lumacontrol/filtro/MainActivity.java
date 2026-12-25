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
        if (Welcome.fresh(this)) { startActivity(new Intent(this, WelcomeActivity.class)); finish(); return; }
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(44), dp(16), dp(48));
        sv.addView(col); col.setPadding(dp(16), dp(44), dp(16), dp(120));
        FrameLayout root = new FrameLayout(this); root.addView(sv);
        setContentView(root);
        new Thread(() -> Faces.upgrade(this)).start(); try { getSystemService(android.app.job.JobScheduler.class).cancel(7); } catch (Exception ignored) {} // one time: redo faces with aligned crops
        List<String> need = new ArrayList<>();
        for (String p : new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS})
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (!need.isEmpty() && !getIntent().getBooleanExtra("welcomed", false)) requestPermissions(need.toArray(new String[0]), 1);
        root.postDelayed(() -> Update.auto(this), 1500);
        Daily.schedule(this); MeaningJob.schedule(this);
        Media.prefs(this).edit().remove("apiKey").remove("cloud").remove("cloudAll").remove("batches").apply(); // OpenAI removed: forget the key
    }
    @Override protected void onResume() { super.onResume(); build(); pickChats();
        String rm = Media.prefs(this).getString("restoreMsg", ""); if (!rm.isEmpty()) { Media.prefs(this).edit().remove("restoreMsg").apply(); new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Copia recuperada ✓").setMessage(rm).setPositiveButton("Entendido", null).show(); }
        if (Media.prefs(this).getInt("rulesReady", 0) > 0 && !Jobs.busy()) Auto.confirm(this, false); Meaning.warm(this); }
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
        android.graphics.drawable.GradientDrawable bg = round(0xfcffffff, 99); bg.setStroke(dp(1), 0xffe4e4ee); bar.setBackground(bg); bar.setElevation(dp(14));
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
        LinearLayout ht = new LinearLayout(this); ht.setOrientation(LinearLayout.VERTICAL); ht.setPadding(dp(4), 0, dp(8), 0);
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        ht.addView(display(h < 12 ? "Buenos días," : h < 19 ? "Buenas tardes," : "Buenas noches,", 16, MUTED, 500));
        TextView q = display("¿listo para limpiar?", 25, FG, 800); q.setLetterSpacing(-0.03f); ht.addView(q, lp(-2, -2, 4));
        hr.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        hr.addView(square(R.drawable.ic_lock, null, () -> startActivity(new Intent(this, VaultActivity.class))));
        col.addView(hr);

        // Hero: black card with rainbow glow
        FrameLayout hero = new FrameLayout(this); hero.setBackground(heroBg()); hero.setClipToOutline(true); hero.setElevation(dp(8));
        if (Build.VERSION.SDK_INT >= 28) { hero.setOutlineSpotShadowColor(0xffd07cff); hero.setOutlineAmbientShadowColor(0xffd07cff); }
        LinearLayout hc = new LinearLayout(this); hc.setOrientation(LinearLayout.VERTICAL); hc.setPadding(dp(24), dp(24), dp(22), dp(22));
        boolean busy = Jobs.busy() || Meaning.downloading;
        TextView lab = display(busy ? "ANALIZANDO…" : "POR REVISAR", 14, 0xffffffff, 800); lab.setLetterSpacing(0.12f); hc.addView(lab);
        TextView big = display("…", 46, 0xffffffff, 800); big.setLetterSpacing(-0.03f); big.setShadowLayer(dp(8), 0, dp(2), 0x55000000); hc.addView(big, lp(-2, -2, 10));
        TextView sub = display(" ", 15, 0xe6ffffff, 500); hc.addView(sub, lp(-2, -2, 4));
        LinearLayout bot = new LinearLayout(this); bot.setGravity(Gravity.CENTER_VERTICAL);
        bot.addView(display(busy ? "Ver el análisis  →" : "Analizar  →", 17, 0xf2ffffff, 600), new LinearLayout.LayoutParams(0, -2, 1));
        ImageView play = new ImageView(this); play.setImageResource(R.drawable.ic_play); play.setColorFilter(0xff111111); int pp = dp(16); play.setPadding(pp + dp(2), pp, pp - dp(2), pp);
        GradientDrawable pb = new GradientDrawable(); pb.setShape(GradientDrawable.OVAL); pb.setColor(0xffffffff); play.setBackground(pb); play.setElevation(dp(4));
        if (busy) bot.addView(new Fx.Orb(this, 0xffffffff, 0xff8be9ff), new LinearLayout.LayoutParams(dp(92), dp(92)));
        else bot.addView(play, new LinearLayout.LayoutParams(dp(60), dp(60)));
        hc.addView(bot, lp(-1, -2, 22));
        hero.addView(hc);
        TextView prog = display(" ", 13, 0xffffffff, 700); prog.setPadding(dp(14), dp(8), dp(14), dp(8)); prog.setBackground(round(0x66000000, 99));
        prog.setOnClickListener(v -> startActivity(new Intent(this, AnalyzeActivity.class))); heroProg = prog;
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); pl.topMargin = dp(20); pl.rightMargin = dp(20); hero.addView(prog, pl);
        sparkle(hero, Gravity.TOP | Gravity.END, 8, 54, 15); sparkle(hero, Gravity.BOTTOM | Gravity.START, 14, 10, 14); sparkle(hero, Gravity.BOTTOM | Gravity.END, 100, 18, 11);
        press(hero, () -> startActivity(new Intent(this, AnalyzeActivity.class)));
        col.addView(hero, lp(-1, -2, 22));

        // Limpieza rápida
        LinearLayout qc = new LinearLayout(this); qc.setGravity(Gravity.CENTER_VERTICAL); qc.setPadding(dp(16), dp(14), dp(14), dp(14)); qc.setBackground(round(CARD, 24)); qc.setElevation(dp(1));
        qc.addView(iconBox(R.drawable.ln_similar, 0xffb06cff, 0xffff7a9c, 42, 11)); LinearLayout qt = new LinearLayout(this); qt.setOrientation(LinearLayout.VERTICAL); qt.setPadding(dp(14), 0, dp(8), 0);
        qt.addView(display("Limpieza rápida", 17, FG, 800)); qt.addView(text("Montones ya armados: borra, guarda o mira cada uno", 12.5f, MUTED, false), lp(-2, -2, 3)); qc.addView(qt, new LinearLayout.LayoutParams(0, -2, 1)); qc.addView(text("›", 22, MUTED, false));
        press(qc, () -> startActivity(new Intent(this, QuickActivity.class))); col.addView(qc, lp(-1, -2, 14));

        // Stats + album scope
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); hs.setClipToPadding(false);
        LinearLayout chips = new LinearLayout(this); hs.addView(chips);
        Set<String> sel = Media.albums(this);
        TextView sc = pill(sel.isEmpty() ? "Todos los chats ›" : String.join(", ", sel) + " ›", ACC, CARD, FG); sc.setMaxWidth(dp(220)); sc.setElevation(dp(1));
        sc.setOnClickListener(v -> startActivity(new Intent(this, ToolsActivity.class).putExtra("albums", true)));
        chips.addView(sc);
        TextView srcP = pill(Media.SOURCES[Media.source(this)] + " ›", 0xff30b0c7, CARD, FG); srcP.setOnClickListener(v -> ToolsActivity.pickSource(this, this::build)); addChip(chips, srcP);
        addChip(chips, pill(p.getInt("kept", 0) + " guardadas", GREEN, CARD, FG));
        addChip(chips, pill(p.getInt("trashed", 0) + " a la papelera", RED, CARD, FG));
        addChip(chips, pill(Media.mb(p.getLong("freed", 0)) + " liberados", 0xffff9f0a, CARD, FG));
        col.addView(hs, lp(-1, -2, 14));

        // Quick access 3×3
        LinearLayout ch = new LinearLayout(this); ch.setGravity(Gravity.BOTTOM);
        TextView cap = caption("Acceso rápido"); ch.addView(cap, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = display("Ajustes →", 15, 0xff3a3a46, 700); more.setPadding(dp(8), 0, dp(4), dp(10));
        more.setOnClickListener(v -> startActivity(new Intent(this, ToolsActivity.class))); ch.addView(more);
        col.addView(ch);
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this), r3 = new LinearLayout(this);
        TextView allP = mini(r1, R.drawable.ic_search, "Buscar", 0xffc86bfa, 0xff9b4dff, () -> startActivity(new Intent(this, AllActivity.class)));
        TextView recP = mini(r1, R.drawable.ic_cards, "Una por una", 0xff3ec6ff, 0xff2a7bff, () -> startActivity(new Intent(this, ReviewActivity.class)));
        mini(r1, R.drawable.ln_folder, "Referentes", 0xff6b7cff, 0xff4a4ad8, () -> startActivity(new Intent(this, AllActivity.class).putExtra("filter", Jobs.F_DESIGN)));
        mini(r2, R.drawable.ln_person, "Personas", 0xff5ab0ff, 0xff2a7bff, () -> startActivity(new Intent(this, PeopleActivity.class)));
        mini(r2, R.drawable.ic_similar, "Similares", 0xff34d399, 0xff10a36a, () -> startActivity(new Intent(this, SimilarActivity.class)));
        mini(r2, R.drawable.ln_calendar, "Por mes", 0xff4fd1e0, 0xff1795ad, () -> startActivity(new Intent(this, MonthsActivity.class)));
        TextView capP = mini(r3, R.drawable.ic_capture, "Capturas", 0xffff6b8b, 0xffe8365d, () -> startActivity(new Intent(this, AllActivity.class).putExtra("filter", Jobs.F_CAP)));
        TextView anaP = mini(r3, R.drawable.ic_sparkle, "Analizar", 0xffffb340, 0xffff7a1a, () -> startActivity(new Intent(this, AnalyzeActivity.class)));
        TextView trP = mini(r3, R.drawable.ic_trash, "Papelera", 0xff8e8e9a, 0xff4a4a55, () -> startActivity(new Intent(this, AllActivity.class).putExtra("mode", "trash")));
        col.addView(r1, lp(-1, -2, 0)); col.addView(r2, lp(-1, -2, 10)); col.addView(r3, lp(-1, -2, 10));
        if (busy) anaP.setText("trabajando…");
        others();
        // What it found: folded list (shows the last result at once, refreshes behind)
        LinearLayout foundBox = new LinearLayout(this); foundBox.setOrientation(LinearLayout.VERTICAL); col.addView(foundBox, lp(-1, -2, 22));
        Jobs.Stats cached = Jobs.cachedStats(this); if (cached != null) foundFold(foundBox, cached);
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false);
            long bytes = 0; int caps = 0, recent = 0; long week = System.currentTimeMillis() - 7 * 86400_000L;
            for (Media.Item it : pend) { bytes += it.size; if (Ai.isCapture(this, it)) caps++; if (it.taken > week) recent++; }
            int n = pend.size(), cp = caps, rc = recent; long by = bytes;
            int tr = Media.trashed(this).size() + (Bin.usable() ? Bin.list().size() : 0);
            int done = Media.done(this).size(); int pct = done + n == 0 ? 100 : Math.round(done * 100f / (done + n));
            runOnUiThread(() -> {
                if (isFinishing()) return;
                big.setText(n == 0 ? "Todo listo ✓" : String.format(Locale.US, "%,d", n).replace(',', L.en ? ',' : '.'));
                sub.setText(n == 0 ? "No queda nada por revisar" : "fotos y videos · " + Media.mb(by));
                prog.setText(Jobs.running >= 0 ? "⚡ " + Jobs.NAME[Jobs.running] + " · " + pct(Jobs.done, Jobs.total) : Meaning.indexing ? "⚡ Entender" : Meaning.downloading ? "⬇️ Modelo" : pct + " % revisado");
                if (Jobs.running >= 0) anaP.setText(Jobs.NAME[Jobs.running] + " · " + pct(Jobs.done, Jobs.total));
                allP.setText(n(n)); recP.setText(n(n) + " por revisar"); capP.setText(n(cp) + " por revisar"); trP.setText(n(tr) + " recuperables");
            });
            long age = Jobs.statsAge(this); // only when a job finished since, or every 15 min
            if (cached != null && age >= Jobs.finishedAt && System.currentTimeMillis() - age < 15 * 60_000) return;
            Jobs.Stats fs = Jobs.stats(this); Jobs.saveStats(this, fs);
            runOnUiThread(() -> { if (!isFinishing()) foundFold(foundBox, fs); });
        }).start();
        if (busy) col.postDelayed(this::tickBusy, 4000);
    }
    /** «Otros archivos»: the same tiles as the photos, for what isn't one. Shows the last numbers at once and counts again behind. */
    private void others() {
        LinearLayout ch = new LinearLayout(this); ch.setGravity(Gravity.BOTTOM); ch.addView(caption("Otros archivos"), new LinearLayout.LayoutParams(0, -2, 1)); col.addView(ch);
        if (!Bin.usable()) { LinearLayout g = group(); row(g, "📁", 0xffaf52de, "Ver audios, documentos…", "Dar acceso", () -> startActivity(new Intent(this, OtherActivity.class))); col.addView(g); return; }
        TextView all = display("Ver todo →", 15, 0xff3a3a46, 700); all.setPadding(dp(8), 0, dp(4), dp(10)); all.setOnClickListener(v -> startActivity(new Intent(this, OtherActivity.class))); ch.addView(all);
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this), r3 = new LinearLayout(this); TextView[] t = new TextView[8];
        t[0] = mini(r1, R.drawable.ic_search, "Buscar", 0xffc86bfa, 0xff9b4dff, () -> files(FilesActivity.ALL, false));
        t[1] = mini(r1, R.drawable.ic_cards, "Una por una", 0xff3ec6ff, 0xff2a7bff, () -> files(FilesActivity.ALL, true));
        TextView dup = mini(r1, R.drawable.ic_similar, "Repetidos", 0xff34d399, 0xff10a36a, () -> startActivity(new Intent(this, DupFilesActivity.class))); dup.setText("copias exactas");
        t[2] = mini(r2, R.drawable.ln_doc, "Documentos", 0xff5ab0ff, 0xff2a7bff, () -> files(3, false));
        t[3] = mini(r2, R.drawable.ln_music, "Audios", 0xffc86bfa, 0xff8b3fd9, () -> files(2, false));
        t[4] = mini(r2, R.drawable.ln_mic, "Notas de voz", 0xffff6b8b, 0xffe8365d, () -> files(1, false));
        t[5] = mini(r3, R.drawable.ln_sticker, "Stickers", 0xffffb340, 0xffff7a1a, () -> files(0, false));
        t[6] = mini(r3, R.drawable.ic_play, "GIFs", 0xff4fd1e0, 0xff1795ad, () -> files(4, false));
        t[7] = mini(r3, R.drawable.ln_download, "Descargas", 0xff8e8e9a, 0xff4a4a55, () -> files(FilesActivity.DOWNLOADS, false));
        col.addView(r1, lp(-1, -2, 0)); col.addView(r2, lp(-1, -2, 10)); col.addView(r3, lp(-1, -2, 10));
        String[] was = Media.prefs(this).getString("othersSay", "").split("\n"); if (was.length == t.length) for (int i = 0; i < t.length; i++) t[i].setText(was[i]);
        new Thread(() -> { String[] s = new String[t.length]; int[] cats = {-1, -1, 3, 2, 1, 0, 4, -1}; int sum = OtherActivity.files(new java.io.File(OtherActivity.ROOT + OtherActivity.CATS[5][0])).size();
            for (int i = 2; i < s.length; i++) { List<java.io.File> l = i == 7 ? DupFilesActivity.downloads() : OtherActivity.files(new java.io.File(OtherActivity.ROOT + OtherActivity.CATS[cats[i]][0])); long z = 0; for (java.io.File f : l) z += f.length(); sum += l.size(); s[i] = l.isEmpty() ? "vacío" : n(l.size()) + " · " + FilesActivity.size(z); }
            s[0] = n(sum) + " archivos"; s[1] = "borra o conserva"; Media.prefs(this).edit().putString("othersSay", String.join("\n", s)).apply();
            runOnUiThread(() -> { if (!isFinishing()) for (int i = 0; i < t.length; i++) t[i].setText(s[i]); }); }).start();
    }
    private void files(int cat, boolean one) { startActivity(new Intent(this, FilesActivity.class).putExtra("cat", cat).putExtra("one", one)); }
    private static String n(int v) { return String.format(Locale.US, "%,d", v).replace(',', L.en ? ',' : '.'); }
    private TextView heroProg;
    /** While analyzing: only the progress text changes (no full rebuild, no recount). */
    private void tickBusy() {
        if (isFinishing()) return;
        if (!(Jobs.busy() || Meaning.downloading)) { build(); return; }
        if (heroProg != null) heroProg.setText(Jobs.running >= 0 ? "⚡ " + Jobs.NAME[Jobs.running] + " · " + pct(Jobs.done, Jobs.total) : Meaning.indexing ? "⚡ Entender" : "⬇️ Modelo");
        col.postDelayed(this::tickBusy, 4000);
    }
    /** Small 3-column tile: icon, name, one line of status. */
    private TextView mini(LinearLayout row, int icon, String title, int c1, int c2, Runnable r) {
        LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(12), dp(13), dp(10), dp(12));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{0xffffffff, 0xffffffff, (c1 & 0x00ffffff) | 0x40000000});
        bg.setCornerRadius(dp(22)); bg.setStroke(dp(1), 0xfff0eff5); t.setBackground(bg); t.setElevation(dp(1.5f));
        t.addView(iconBox(icon, c1, c2, 36, 11));
        TextView ti = display(title, 15.5f, FG, 800); ti.setSingleLine(true); ti.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(ti, lp(-2, -2, 10));
        float room = (getResources().getDisplayMetrics().widthPixels - dp(52)) / 3f - dp(24), wide = ti.getPaint().measureText(title); if (wide > room) ti.setTextSize(Math.max(11.5f, 15.5f * room / wide)); // «Notas de voz» whole, a bit smaller
        TextView st = text(" ", 11.5f, MUTED, false); st.setSingleLine(true); st.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(st, lp(-2, -2, 2));
        press(t, r);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1); if (row.getChildCount() > 0) l.leftMargin = dp(10); row.addView(t, l); return st;
    }
    /** «Lo que encontré» folded: one line; tap opens the list. */
    private void foundFold(LinearLayout box, Jobs.Stats st) {
        box.removeAllViews(); boolean open = Media.prefs(this).getBoolean("foundOpen", false);
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(dp(16), dp(14), dp(12), dp(14)); head.setBackground(round(CARD, open ? 0 : 22)); head.setElevation(dp(1));
        if (open) { GradientDrawable g = new GradientDrawable(); g.setColor(CARD); g.setCornerRadii(new float[]{dp(22), dp(22), dp(22), dp(22), 0, 0, 0, 0}); head.setBackground(g); }
        head.addView(icon(R.drawable.ic_sparkle, ACC, 20));
        long total = 0; int cats = 0; for (String k : st.found.keySet()) { cats++; total += st.bytes.getOrDefault(k, 0L); }
        TextView t = display("Lo que encontré", 16, FG, 800); t.setPadding(dp(12), 0, 0, 0); head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(text(cats + " grupos", 13, MUTED, false));
        ImageView ex = icon(R.drawable.ln_expand, MUTED, 22); ex.setRotation(open ? 180 : 0); ((LinearLayout.LayoutParams) ex.getLayoutParams()).leftMargin = dp(6); head.addView(ex);
        head.setOnClickListener(v -> { Media.prefs(this).edit().putBoolean("foundOpen", !open).apply(); foundFold(box, st); });
        box.addView(head);
        if (!open) return;
        LinearLayout g = new LinearLayout(this); g.setOrientation(LinearLayout.VERTICAL); GradientDrawable gb = new GradientDrawable(); gb.setColor(CARD); gb.setCornerRadii(new float[]{0, 0, 0, 0, dp(22), dp(22), dp(22), dp(22)}); g.setBackground(gb); g.setElevation(dp(1));
        AnalyzeActivity.foundList(this, g, st); box.addView(g);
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
        void now(float f) { v = f; invalidate(); }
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
