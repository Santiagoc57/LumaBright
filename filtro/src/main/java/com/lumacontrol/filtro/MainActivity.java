package com.lumacontrol.filtro;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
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
        sv.addView(col); col.setPadding(dp(16), dp(44), dp(16), dp(60));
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
    @Override protected void onResume() { super.onResume(); build(); pickChats(); finishWaiting();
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
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) { build(); }

    /** What you decided one by one and stayed waiting because Android closed the app. */
    private void finishWaiting() {
        if (ReviewActivity.open > 0 || Decided.keys(this).isEmpty()) return;
        if (!Bin.usable()) { List<Media.Item> l = Decided.list(this, 0); trash(l, () -> { Decided.remove(this, l, 0); build(); }); return; }
        new Thread(() -> { long[] r = Decided.settle(this); runOnUiThread(() -> { if (isFinishing()) return; if (r[0] > 0) Toast.makeText(this, "Terminé lo que dejaste a medias: " + r[0] + " a la papelera", Toast.LENGTH_LONG).show(); build(); }); }).start();
    }
    private void go(Class<?> c) { startActivity(new Intent(this, c)); }
    private void review(String mode, int limit) { Intent i = new Intent(this, ReviewActivity.class); if (mode != null) i.putExtra("mode", mode); if (limit > 0) i.putExtra("limit", limit); startActivity(i); }

    /** Where you stopped last time; null if there's nowhere to go back to. */
    private Media.Item stopped;
    /** Everything from the newest on. If you had left it halfway, it asks first. */
    private void recent() {
        Media.Item it = stopped; if (it == null) { recent(false); return; }
        String day = new java.text.SimpleDateFormat("d MMM yyyy", new Locale("es")).format(new Date(it.taken));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Volver a donde estabas?").setMessage("La última vez ibas por el " + day + ".")
            .setPositiveButton("Seguir ahí", (d, w) -> recent(false)).setNegativeButton("Desde la más reciente", (d, w) -> recent(true)).show();
    }
    /** Going on keeps the direction you were going in; starting over is always from the newest. */
    private void recent(boolean fresh) {
        String by = fresh || stopped == null ? "Recientes" : Media.prefs(this).getString("reviewBy", ReviewActivity.order(this)); if (by.equals("Aleatorio")) by = "Recientes";
        startActivity(new Intent(this, ReviewActivity.class).putExtra("by", by).putExtra("fresh", fresh));
    }

    private volatile int built;
    private void build() {
        int my = ++built; col.removeAllViews();
        // Header: greeting · trash · vault
        LinearLayout hr = new LinearLayout(this); hr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ht = new LinearLayout(this); ht.setOrientation(LinearLayout.VERTICAL); ht.setPadding(dp(4), 0, dp(8), 0);
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        ht.addView(display(h < 12 ? "Buenos días," : h < 19 ? "Buenas tardes," : "Buenas noches,", 16, MUTED, 500));
        TextView q = display("¿listo para limpiar?", 25, FG, 800); q.setLetterSpacing(-0.03f); ht.addView(q, lp(-2, -2, 4));
        hr.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        hr.addView(square(R.drawable.ic_trash, "Papelera", () -> startActivity(new Intent(this, AllActivity.class).putExtra("mode", "trash"))));
        View vault = square(R.drawable.ic_lock, "Bóveda", () -> go(VaultActivity.class)); ((LinearLayout.LayoutParams) vault.getLayoutParams()).leftMargin = dp(8); hr.addView(vault);
        col.addView(hr);
        // Search
        LinearLayout sb = new LinearLayout(this); sb.setGravity(Gravity.CENTER_VERTICAL); sb.setPadding(dp(16), dp(13), dp(16), dp(13)); sb.setBackground(round(0xffe9e8f2, 99)); sb.addView(icon(R.drawable.ln_search, MUTED, 20));
        TextView st = text("Busca: perro en la playa, factura…", 15, MUTED, false); st.setPadding(dp(10), 0, 0, 0); sb.addView(st); press(sb, () -> startActivity(new Intent(this, AllActivity.class).putExtra("search", true).putExtra("focus", true))); col.addView(sb, lp(-1, -2, 18));

        // Hero: how much is analysed, and one tap to go there
        FrameLayout hero = new FrameLayout(this); hero.setBackground(heroBg()); hero.setClipToOutline(true); hero.setElevation(dp(8)); hero.setOutlineSpotShadowColor(0xffd07cff); hero.setOutlineAmbientShadowColor(0xffd07cff);
        LinearLayout hc = new LinearLayout(this); hc.setOrientation(LinearLayout.VERTICAL); hc.setPadding(dp(24), dp(24), dp(22), dp(22));
        TextView lab = display("ANALIZAR", 14, 0xffffffff, 800); lab.setLetterSpacing(0.12f); hc.addView(lab);
        TextView big = display("…", 46, 0xffffffff, 800); big.setLetterSpacing(-0.03f); big.setShadowLayer(dp(8), 0, dp(2), 0x55000000); hc.addView(big, lp(-2, -2, 10));
        TextView sub = display(" ", 15, 0xe6ffffff, 500); hc.addView(sub, lp(-2, -2, 4));
        LinearLayout bot = new LinearLayout(this); bot.setGravity(Gravity.CENTER_VERTICAL); TextView start = display("Analizar", 19, 0xffffffff, 700); bot.addView(start, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView play = new ImageView(this); play.setImageResource(R.drawable.ic_play); play.setColorFilter(0xff111111); int pp = dp(16); play.setPadding(pp + dp(2), pp, pp - dp(2), pp);
        GradientDrawable pb = new GradientDrawable(); pb.setShape(GradientDrawable.OVAL); pb.setColor(0xffffffff); play.setBackground(pb); play.setElevation(dp(4)); bot.addView(play, new LinearLayout.LayoutParams(dp(60), dp(60)));
        hc.addView(bot, lp(-1, -2, 22)); hero.addView(hc);
        TextView prog = display(" ", 13, 0xffffffff, 700); prog.setPadding(dp(14), dp(8), dp(14), dp(8)); prog.setBackground(round(0x66000000, 99)); prog.setVisibility(View.GONE); prog.setOnClickListener(v -> go(AnalyzeActivity.class)); heroProg = prog; // only while it analyses
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END); pl.topMargin = dp(20); pl.rightMargin = dp(20); hero.addView(prog, pl); working();
        sparkle(hero, Gravity.TOP | Gravity.END, 8, 54, 15); sparkle(hero, Gravity.BOTTOM | Gravity.START, 14, 10, 14); sparkle(hero, Gravity.BOTTOM | Gravity.END, 100, 18, 11);
        press(hero, () -> go(AnalyzeActivity.class)); col.addView(hero, lp(-1, -2, 14));
        LinearLayout quick = new LinearLayout(this); TextView few = chip("⚡ Solo 20 fotos", CARD, FG); few.setOnClickListener(v -> review(null, 20)); addChip(quick, few);
        TextView day = chip("", CARD, FG); day.setVisibility(View.GONE); day.setOnClickListener(v -> review("day", 0)); addChip(quick, day); col.addView(quick, lp(-1, -2, 12));

        // Limpieza rápida
        LinearLayout qc = new LinearLayout(this); qc.setGravity(Gravity.CENTER_VERTICAL); qc.setPadding(dp(16), dp(14), dp(14), dp(14)); qc.setBackground(round(CARD, 24)); qc.setElevation(dp(1));
        qc.addView(iconBox(R.drawable.ic_sparkle, 0xffb06cff, 0xffff7a9c, 42, 11)); LinearLayout qt = new LinearLayout(this); qt.setOrientation(LinearLayout.VERTICAL); qt.setPadding(dp(14), 0, dp(8), 0);
        qt.addView(display("Limpieza rápida", 17, FG, 800)); qt.addView(text("Montones ya armados: borra, guarda o mira cada uno", 12.5f, MUTED, false), lp(-2, -2, 3)); qc.addView(qt, new LinearLayout.LayoutParams(0, -2, 1)); qc.addView(text("›", 22, MUTED, false));
        press(qc, () -> go(QuickActivity.class)); col.addView(qc, lp(-1, -2, 12));

        // Six ways in
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this), r3 = new LinearLayout(this);
        TextView recP = gradTile(r1, R.drawable.ic_recent, "Recientes", "…", 0xff3ec6ff, 0xff2a7bff, this::recent);
        TextView ranP = gradTile(r1, R.drawable.ic_shuffle, "Aleatorio", "…", 0xffc86bfa, 0xff9b4dff, () -> review("random", 0));
        gradTile(r2, R.drawable.ic_similar, "Similares", "Elige la mejor", 0xff34d399, 0xff10a36a, () -> go(SimilarActivity.class));
        TextView capP = gradTile(r2, R.drawable.ic_capture, "Capturas", "…", 0xffff6b8b, 0xffe8365d, () -> startActivity(new Intent(this, AllActivity.class).putExtra("filter", Jobs.F_CAP)));
        gradTile(r3, R.drawable.ln_calendar, "Por mes", "Mes a mes", 0xff2fc4d6, 0xff1795ad, () -> go(MonthsActivity.class));
        gradTile(r3, R.drawable.ln_folder, "Otros archivos", "PDF, audios, zip…", 0xffc58bf2, 0xffaf52de, () -> go(OtherActivity.class));
        col.addView(r1, lp(-1, -2, 20)); col.addView(r2, lp(-1, -2, 12)); col.addView(r3, lp(-1, -2, 12));

        // The rest, one line each
        LinearLayout g = group(); col.addView(g, lp(-1, -2, 20));
        row(g, "⚙", 0xff3a3a46, "Más ajustes", null, () -> go(ToolsActivity.class));

        String at = Media.prefs(this).getString("reviewAt", null); java.time.LocalDate today = java.time.LocalDate.now();
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false); long bytes = 0; int caps = 0, same = 0; Media.Item mark = null, newest = null;
            for (Media.Item it : pend) { bytes += it.size; if (Ai.isCapture(this, it)) caps++; if (ReviewActivity.fits("day", it.taken, today)) same++; if (it.key().equals(at)) mark = it; if (newest == null || it.taken > newest.taken) newest = it; }
            int n = pend.size(), cp = caps, sd = same; long by = bytes; Media.Item where = mark == newest ? null : mark; int[] an = Jobs.share(this, pend); int pc = an[1] == 0 ? 100 : Math.round(an[0] * 100f / an[1]);
            runOnUiThread(() -> {
                if (isFinishing() || my != built) return;
                stopped = where; big.setText(n == 0 ? "Todo listo ✓" : pc + " %"); sub.setText(n == 0 ? "No queda nada por revisar" : number(n) + " por revisar · " + Media.mb(by)); start.setText(pc >= 100 ? "Ver lo que encontré" : "Analizar lo que falta"); few.setVisibility(n > 20 ? View.VISIBLE : View.GONE);
                day.setText("📅 Un día como hoy · " + number(sd)); day.setVisibility(sd > 0 ? View.VISIBLE : View.GONE);
                dot(recP, where != null ? "Seguir donde ibas" : number(n) + " por revisar", 0xff3ec6ff); dot(ranP, "De todas", 0xffc86bfa); dot(capP, number(cp) + " por revisar", 0xffff6b8b);
            });
            Auto.refresh(this, pend); // bursts, designs and private ones, for the filters
        }).start();
    }
    private static void dot(TextView t, String s, int c) {
        android.text.SpannableString sp = new android.text.SpannableString("●  " + s); sp.setSpan(new android.text.style.ForegroundColorSpan(c), 0, 1, 0); sp.setSpan(new android.text.style.RelativeSizeSpan(0.7f), 0, 1, 0); t.setText(sp);
    }
    private TextView heroProg; private final Runnable tick = this::working;
    /** While analysing: a small label on the card that takes you there. */
    private void working() {
        col.removeCallbacks(tick); if (isFinishing()) return; boolean busy = Jobs.busy() || Meaning.downloading; heroProg.setVisibility(busy ? View.VISIBLE : View.GONE); if (!busy) return;
        heroProg.setText(Jobs.running >= 0 ? "⚡ " + Jobs.NAME[Jobs.running] + " · " + (Jobs.total == 0 ? "…" : Jobs.done * 100 / Jobs.total + " %") : Meaning.downloading ? "⬇️ Modelo" : "⚡ Entender"); col.postDelayed(tick, 4000);
    }
    private void addChip(LinearLayout row, TextView t) { t.setElevation(dp(1)); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(8); l.bottomMargin = dp(3); row.addView(t, l); }
    /** Square soft button (trash / vault). */
    private View square(int icon, String name, Runnable r) {
        ImageView iv = new ImageView(this); iv.setImageResource(icon); iv.setColorFilter(0xff2a2a33); iv.setContentDescription(name); int pd = dp(14); iv.setPadding(pd, pd, pd, pd);
        GradientDrawable d = round(0xffeeeef4, 18); d.setStroke(dp(1), 0xffe2e2ea); iv.setBackground(d); press(iv, r); iv.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(50))); return iv;
    }
}
