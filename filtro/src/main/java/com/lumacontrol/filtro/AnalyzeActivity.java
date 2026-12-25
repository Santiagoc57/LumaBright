package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** «Analizar»: Immich-style jobs (pause / only missing / redo all), live strip, what it found and what to clean first. */
public class AnalyzeActivity extends Ui {
    private LinearLayout col; private ScrollView sv; private Jobs.Stats st; private boolean live = true; private volatile boolean counting;
    private final Runnable loop = () -> { if (live && !isFinishing()) tick(); };
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48));
        sv.addView(col); setContentView(sv); build();
    }
    @Override protected void onResume() { super.onResume(); live = true; tick(); }
    @Override protected void onPause() { super.onPause(); live = false; }
    private void tick() {
        Context c = getApplicationContext();
        if (!counting) { counting = true; new Thread(() -> { try { Jobs.Stats s = Jobs.stats(c); runOnUiThread(() -> { st = s; if (!isFinishing()) build(); }); } finally { counting = false; } }).start(); }
        col.removeCallbacks(loop); if (live) col.postDelayed(loop, 3000);
    }
    private static String n(int v) { return String.format(Locale.US, "%,d", v).replace(',', L.en ? ',' : '.'); }
    private boolean modelOk() { return Meaning.ready(this); }

    private void build() {
        col.removeAllViews();
        col.addView(largeTitle("Analizar"));
        if (st == null) { col.addView(text("Contando tus fotos…", 15, MUTED, false), lp(-2, -2, 12)); return; }
        hero();
        strip();
        col.addView(caption("Trabajos"));
        for (int j : new int[]{Jobs.BASIC, Jobs.FACES, Jobs.MEANING}) job(j);
        if (modelOk()) job(Jobs.PETS);
        if (!Meaning.error.isEmpty()) { TextView e = text("⚠️ " + Meaning.error, 13, RED, false); e.setPadding(dp(4), dp(8), dp(4), 0); col.addView(e); }
        found();
        tips();
        TextView info = text("Cada trabajo solo procesa lo que le falta: si se corta o lo pausas, sigue donde quedó. «Rehacer todo» borra solo los resultados de ese trabajo. "
            + "Sigue con la app cerrada; para que Android no lo corte: Ajustes › Apps › Luma Clean › Batería › Sin restricciones.", 12.5f, MUTED, false);
        info.setPadding(dp(4), dp(22), dp(4), 0); col.addView(info);
    }

    // ---------- hero ----------
    private void hero() {
        int ok = 0, all = 0; long eta = 0;
        for (int j = 0; j < Jobs.N; j++) { if ((j == Jobs.MEANING || j == Jobs.PETS) && !modelOk()) continue; ok += st.ok[j]; all += st.all[j]; eta += (long) st.left[j] * Jobs.ms(this, j); }
        if (Jobs.running >= 0 && Jobs.total > 0) { int j = Jobs.running; long per = Jobs.done > 0 ? (System.currentTimeMillis() - Jobs.startedAt) / Jobs.done : Jobs.ms(this, j); eta += (long) st.left[j] * (per - Jobs.ms(this, j)); }
        float f = all == 0 ? 1f : ok / (float) all;
        boolean busy = Jobs.busy();
        BatteryManager bm = getSystemService(BatteryManager.class); boolean charging = bm != null && bm.isCharging();

        FrameLayout hero = new FrameLayout(this); hero.setBackground(heroBg()); hero.setClipToOutline(true); hero.setElevation(dp(8));
        if (Build.VERSION.SDK_INT >= 28) { hero.setOutlineSpotShadowColor(0xffd07cff); hero.setOutlineAmbientShadowColor(0xffd07cff); }
        LinearLayout hc = new LinearLayout(this); hc.setOrientation(LinearLayout.VERTICAL); hc.setPadding(dp(22), dp(22), dp(22), dp(22));
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tl = new LinearLayout(this); tl.setOrientation(LinearLayout.VERTICAL);
        String lab = Jobs.running >= 0 ? "ANALIZANDO · " + Jobs.NAME[Jobs.running].toUpperCase() : Meaning.indexing ? "ANALIZANDO · ENTENDER" : busy ? "EN COLA" : f >= 1f ? "TODO AL DÍA" : "EN PAUSA";
        TextView l = display(lab, 13, 0xffffffff, 800); l.setLetterSpacing(0.12f); tl.addView(l);
        TextView big = display(Math.round(f * 100) + " %", 46, 0xffffffff, 800); big.setLetterSpacing(-0.03f); tl.addView(big, lp(-2, -2, 8));
        tl.addView(display(n(ok) + " de " + n(all) + " tareas", 14, 0xccffffff, 500), lp(-2, -2, 2));
        top.addView(tl, new LinearLayout.LayoutParams(0, -2, 1));
        MainActivity.Ring ring = new MainActivity.Ring(this); ring.bg.setColor(0x33ffffff); ring.fg.setColor(0xffffffff); ring.tx.setColor(0x00ffffff); ring.now(f);
        top.addView(ring, new LinearLayout.LayoutParams(dp(92), dp(92)));
        hc.addView(top);
        String when = "";
        if (eta > 0 && f < 1f) { long end = System.currentTimeMillis() + eta; Calendar a = Calendar.getInstance(), b = Calendar.getInstance(); b.setTimeInMillis(end);
            String day = a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) ? "hoy" : b.get(Calendar.DAY_OF_YEAR) - a.get(Calendar.DAY_OF_YEAR) == 1 ? "mañana" : "el " + new SimpleDateFormat("EEEE", new Locale("es")).format(b.getTime());
            when = "Faltan ≈ " + Meaning.left(eta) + " · termina " + day + " a las " + new SimpleDateFormat("h:mm a", new Locale("es")).format(b.getTime()).replace("a. m.", "a. m.").toLowerCase(); }
        else if (f >= 1f) when = "No queda nada por analizar ✓";
        TextView w = display(when, 15, 0xf2ffffff, 600); hc.addView(w, lp(-2, -2, 16));
        TextView pw = display((charging ? "🔌 Cargando" : "🔋 Sin cargar") + (busy && !charging ? " · gasta batería" : ""), 13, 0xb3ffffff, 500); hc.addView(pw, lp(-2, -2, 4));
        TextView go = display(busy ? "⏸  Pausar todo" : f >= 1f ? "✓  Al día" : "▶  Analizar lo que falta", 16, 0xff111111, 800); go.setGravity(Gravity.CENTER);
        go.setPadding(dp(18), dp(14), dp(18), dp(14)); go.setBackground(round(0xffffffff, 99));
        press(go, () -> { if (busy) { Jobs.pauseAll(); toast("Pausado. Lo ya hecho queda guardado."); } else if (f < 1f) startAll(); col.postDelayed(this::tick, 600); });
        hc.addView(go, lp(-1, -2, 18));
        hero.addView(hc);
        sparkle(hero, Gravity.BOTTOM | Gravity.END, 26, 90, 12); sparkle(hero, Gravity.TOP | Gravity.END, 128, 16, 10);
        col.addView(hero, lp(-1, -2, 16));
    }
    private void startAll() {
        if (!modelOk() && !Meaning.downloading) new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("«Entender» necesita un modelo")
            .setMessage("Para buscar por significado hay que descargar un modelo de 388 MB (usa Wi-Fi). Los demás trabajos funcionan sin él.")
            .setPositiveButton("Descargar y analizar", (d, x) -> { Jobs.enqueueAll(this); Meaning.download(this); })
            .setNegativeButton("Sin «Entender»", (d, x) -> Jobs.enqueueAll(this)).show();
        else Jobs.enqueueAll(this);
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    // ---------- live strip ----------
    private void strip() {
        List<Media.Item> r; synchronized (Jobs.recent) { r = new ArrayList<>(Jobs.recent); }
        if (r.isEmpty() || !Jobs.busy()) return;
        col.addView(caption("En vivo"));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this); hs.addView(row);
        int s = dp(62);
        for (int i = 0; i < r.size(); i++) {
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setBackground(round(0xffe6e6ec, 16)); iv.setClipToOutline(true);
            iv.setAlpha(1f - i * 0.05f); loadThumb(iv, r.get(i), 160);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s); if (i > 0) lp.leftMargin = dp(8); row.addView(iv, lp);
        }
        col.addView(hs);
    }

    // ---------- one card per job ----------
    private void job(int j) {
        boolean run = Jobs.isRunning(j), wait = Jobs.queued().contains(j), needModel = j == Jobs.MEANING && !modelOk();
        int ok = st.ok[j], all = st.all[j], left = st.left[j], fail = st.fail[j];
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(16), dp(16), dp(16), dp(14));
        card.setBackground(round(CARD, 26)); card.setElevation(dp(1));
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL);
        TextView ic = text(Jobs.ICON[j], 19, 0xffffffff, true); ic.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Jobs.COLOR[j]); g.setCornerRadius(dp(13)); ic.setBackground(g);
        h.addView(ic, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout tt = new LinearLayout(this); tt.setOrientation(LinearLayout.VERTICAL); tt.setPadding(dp(12), 0, dp(8), 0);
        tt.addView(display(Jobs.NAME[j], 19, FG, 800)); tt.addView(text(Jobs.DESC[j], 12.5f, MUTED, false), lp(-2, -2, 2));
        h.addView(tt, new LinearLayout.LayoutParams(0, -2, 1));
        String state = needModel ? "Sin modelo" : run ? "Trabajando" : wait ? "En cola" : left == 0 ? "Al día" : "En pausa";
        int sc = run ? Jobs.COLOR[j][1] : left == 0 && !needModel ? GREEN : wait ? 0xffff9f0a : MUTED;
        TextView chip = display(state, 12, sc, 700); chip.setPadding(dp(10), dp(5), dp(10), dp(6)); chip.setBackground(round((sc & 0x00ffffff) | 0x1f000000, 99)); h.addView(chip);
        card.addView(h);

        if (!needModel) {
            card.addView(bar(all == 0 ? 1f : ok / (float) all, Jobs.COLOR[j]), lp(-1, dp(8), 14));
            LinearLayout nums = new LinearLayout(this);
            num(nums, n(ok), "listas", FG); num(nums, n(left), "en espera", left > 0 ? 0xffff9f0a : MUTED); if (fail > 0) num(nums, n(fail), "fallaron", RED);
            num(nums, all == 0 ? "—" : (ok * 100 / Math.max(1, all)) + " %", "hecho", Jobs.COLOR[j][1]);
            card.addView(nums, lp(-1, -2, 12));
            if (run && Jobs.running == j && Jobs.total > 0) {
                long per = Jobs.done > 0 ? (System.currentTimeMillis() - Jobs.startedAt) / Jobs.done : 0;
                card.addView(text("▶ " + n(Jobs.done) + " de " + n(Jobs.total) + (per > 0 ? " · " + String.format(Locale.getDefault(), "%.1f s c/u", per / 1000f) + " · faltan ≈ " + Meaning.left(per * (Jobs.total - Jobs.done)) : ""), 13, Jobs.COLOR[j][1], true), lp(-2, -2, 8));
            }
        }
        LinearLayout btns = new LinearLayout(this);
        if (needModel) btn(btns, Meaning.downloading ? "Descargando " + (Meaning.got * 100 / Meaning.SIZE) + " %" : "⬇ Descargar modelo (388 MB)", true, j, () -> { if (!Meaning.downloading) Meaning.download(this); });
        else {
            if (run || wait) btn(btns, "⏸ Pausar", true, j, () -> { Jobs.pause(j); toast("«" + Jobs.NAME[j] + "» en pausa"); });
            else btn(btns, left > 0 ? "▶ Faltantes (" + n(left) + ")" : "✓ Al día", left > 0, j, () -> { if (left > 0) Jobs.enqueue(this, j); });
            btn(btns, "↻ Rehacer todo", false, j, () -> new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Rehacer «" + Jobs.NAME[j] + "»")
                .setMessage("Borra los resultados de este trabajo y lo vuelve a hacer con las " + n(all) + (j == Jobs.MEANING ? ". Es lento: puede tardar horas." : ".") + " Tus fotos y decisiones no se tocan.")
                .setPositiveButton("Rehacer", (d, x) -> { Jobs.redo(this, j); toast("Rehaciendo «" + Jobs.NAME[j] + "»"); }).setNegativeButton("Cancelar", null).show());
            if (fail > 0) btn(btns, "Reintentar " + n(fail), false, j, () -> new Thread(() -> { if (j == Jobs.BASIC) Ai.retryFailed(this); else Meaning.retryFailed(this); Jobs.enqueue(this, j); }).start());
        }
        card.addView(btns, lp(-1, -2, 14));
        col.addView(card, lp(-1, -2, 12));
    }
    private View bar(float f, int[] c) {
        FrameLayout b = new FrameLayout(this); b.setBackground(round(0xffefeef5, 99)); b.setClipToOutline(true);
        View fill = new View(this); GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, c); g.setCornerRadius(dp(99)); fill.setBackground(g);
        b.addView(fill, new FrameLayout.LayoutParams(0, -1));
        b.post(() -> { ViewGroup.LayoutParams p = fill.getLayoutParams(); p.width = Math.round(b.getWidth() * Math.max(0.02f, Math.min(1f, f))); fill.setLayoutParams(p); });
        return b;
    }
    private void num(LinearLayout row, String v, String what, int color) {
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL);
        s.addView(display(v, 18, color, 800)); s.addView(text(what, 12, MUTED, false));
        row.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void btn(LinearLayout row, String s, boolean primary, int j, Runnable r) {
        TextView b = display(s, 13.5f, primary ? 0xffffffff : FG, 700); b.setGravity(Gravity.CENTER); b.setSingleLine(true); b.setPadding(dp(12), dp(10), dp(12), dp(11));
        if (primary) { GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, Jobs.COLOR[j]); g.setCornerRadius(dp(99)); b.setBackground(g); }
        else b.setBackground(round(0xfff0eff5, 99));
        press(b, () -> { r.run(); col.postDelayed(this::tick, 700); });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); if (row.getChildCount() > 0) l.leftMargin = dp(8); row.addView(b, l);
    }

    // ---------- what it found ----------
    private static final String[][] FOUND = {{Jobs.F_DUP, "⧉", "copias exactas"}, {Jobs.F_MEME, "🗯", "memes, cadenas, saludos"}, {Jobs.F_CAP, "📱", "capturas de pantalla"},
        {Jobs.F_BLUR, "🌫", "fotos movidas o desenfocadas"}, {Jobs.F_DARK, "🌑", "casi negras"}, {Jobs.F_BURN, "☀️", "casi blancas"},
        {Jobs.F_DOC, "📄", "recibos y papeles"}, {Jobs.F_FACE, "🙂", "fotos con gente"},
        {Jobs.F_CHAIN, "🌸", "buenos días, flores, bendiciones"}, {Jobs.F_EXPIRE, "⌛", "códigos, boletos, pagos de hace +30 días"}, {Jobs.F_IMPORTANT, "🪪", "cédula, facturas, recibos"},
        {Jobs.F_EYES, "😑", "alguien con los ojos cerrados"}, {Jobs.F_BURST, "📸", "casi iguales: ya elegí la mejor"}, {Jobs.F_BIGVID, "🎬", "videos de +16 MB: se pueden comprimir"},
        {Jobs.F_PRIVATE, "🔒", "parecen privadas: pásalas a la bóveda"}, {Jobs.F_DESIGN, "🎨", "páginas, apps, afiches: tus referentes"}};
    private static final int[] FCOL = {0xff10a36a, 0xffe0479e, 0xffe8365d, 0xff2a7bff, 0xff3a3a46, 0xffff7a1a, 0xff5b4cf0, 0xffaf52de,
        0xffe0479e, 0xffff7a1a, 0xff2a7bff, 0xff5b4cf0, 0xff10a36a, 0xffff375f, 0xff3a3a46, 0xff9b4dff};
    private void found() { foundTiles(this, col, st, false); }
    /** «Lo que encontré» tiles (also on the home screen, with «Todas» first). */
    static void foundTiles(Ui a, LinearLayout col, Jobs.Stats st, boolean withAll) {
        List<Integer> show = new ArrayList<>(); if (withAll) show.add(-1); for (int i = 0; i < FOUND.length; i++) if (st.found.containsKey(FOUND[i][0])) show.add(i);
        if (show.isEmpty()) return;
        col.addView(a.caption("Lo que encontré"));
        LinearLayout row = null;
        for (int k = 0; k < show.size(); k++) {
            int i = show.get(k); boolean all = i < 0;
            String key = all ? "Todas" : FOUND[i][0]; List<Media.Item> l = all ? null : st.found.get(key); int color = all ? 0xff111111 : FCOL[i];
            if (k % 2 == 0) { row = new LinearLayout(a); col.addView(row, a.lp(-1, -2, k == 0 ? 0 : 10)); }
            LinearLayout t = new LinearLayout(a); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(a.dp(16), a.dp(14), a.dp(14), a.dp(14));
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.BL_TR, new int[]{0xffffffff, 0xffffffff, (color & 0x00ffffff) | 0x30000000}); bg.setCornerRadius(a.dp(24)); t.setBackground(bg); t.setElevation(a.dp(1));
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(a.display(n(all ? st.items : l.size()), 26, color, 800), new LinearLayout.LayoutParams(0, -2, 1)); top.addView(a.text(all ? "▦" : FOUND[i][1], 20, a.FG, false));
            t.addView(top);
            t.addView(a.display(Say.of(key), 16, a.FG, 800), a.lp(-2, -2, 4));
            t.addView(a.text(all ? "cuadrícula, filtros y orden" : FOUND[i][2] + " · " + Media.mb(st.bytes.get(key)), 12, a.MUTED, false), a.lp(-2, -2, 2));
            a.press(t, () -> { if (all) a.startActivity(new Intent(a, AllActivity.class)); else open(a, key, l); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); if (k % 2 == 1) lp.leftMargin = a.dp(10); row.addView(t, lp);
        }
        if (show.size() % 2 == 1) { LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, 1, 1); fl.leftMargin = a.dp(10); row.addView(new View(a), fl); }
    }
    private void open(String title, List<Media.Item> l) { open(this, title, l); }
    /** Same findings as a compact list (home screen). */
    static void foundList(Ui a, LinearLayout g, Jobs.Stats st) {
        boolean first = true;
        for (int i = 0; i < FOUND.length; i++) {
            String key = FOUND[i][0]; List<Media.Item> l = st.found.get(key); if (l == null || l.isEmpty()) continue;
            if (!first) { View sep = new View(a); sep.setBackgroundColor(a.SEP); LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 1); sl.leftMargin = a.dp(58); g.addView(sep, sl); }
            first = false;
            LinearLayout r = new LinearLayout(a); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(a.dp(16), a.dp(11), a.dp(14), a.dp(11));
            TextView ic = a.text(FOUND[i][1], 17, a.FG, false); ic.setGravity(Gravity.CENTER); ic.setBackground(a.round((FCOL[i] & 0x00ffffff) | 0x22000000, 10)); r.addView(ic, new LinearLayout.LayoutParams(a.dp(32), a.dp(32)));
            LinearLayout tx = new LinearLayout(a); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(a.dp(12), 0, 0, 0);
            tx.addView(a.text(Say.of(key), 15, a.FG, true)); tx.addView(a.text(FOUND[i][2] + " · " + Media.mb(st.bytes.getOrDefault(key, 0L)), 12, a.MUTED, false));
            r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(a.display(n(l.size()), 17, FCOL[i], 800));
            TextView chev = a.text("›", 20, a.MUTED, false); chev.setPadding(a.dp(8), 0, 0, a.dp(2)); r.addView(chev);
            r.setOnClickListener(v -> open(a, key, l)); g.addView(r);
        }
        if (first) g.addView(a.text("Todavía no hay nada. Toca «Analizar».", 14, a.MUTED, false));
    }
    static void open(Ui a, String title, List<Media.Item> l) {
        long[] ids = new long[l.size()]; for (int i = 0; i < ids.length; i++) ids[i] = l.get(i).id;
        a.startActivity(new Intent(a, AllActivity.class).putExtra("ids", ids).putExtra("title", title));
    }

    // ---------- recommendations ----------
    private void tips() {
        List<Object[]> t = new ArrayList<>();
        tip(t, Jobs.F_DUP, "Puedes borrar %d duplicados (%s) sin perder nada", "Siempre queda la primera copia.");
        tip(t, Jobs.F_MEME, "Hay %d memes y cadenas (%s)", "Saludos de buenos días, frases y afiches reenviados.");
        tip(t, Jobs.F_BLUR, "%d fotos salieron movidas o borrosas (%s)", "Revísalas rápido: casi nunca se guardan.");
        tip(t, Jobs.F_DARK, "%d fotos casi negras (%s)", "Suelen ser tomas accidentales.");
        tip(t, Jobs.F_BURN, "%d fotos casi blancas (%s)", "Quemadas o tomadas contra la luz.");
        tip(t, Jobs.F_CAP, "%d capturas de pantalla (%s)", "Muchas ya no sirven.");
        tip(t, Jobs.F_EXPIRE, "%d capturas que ya caducaron (%s)", "Códigos, boletos y comprobantes de hace más de un mes.");
        tip(t, Jobs.F_BURST, "%d fotos de ráfaga sobran (%s)", "De cada grupo de casi iguales ya dejé afuera la mejor.");
        tip(t, Jobs.F_BIGVID, "%d videos pesados (%s)", "Elígelos y toca Comprimir: quedan en 720p y el original va a la papelera.");
        tip(t, Jobs.F_PRIVATE, "%d fotos parecen privadas (%s)", "Revísalas y pásalas a la bóveda con candado.");
        if (t.isEmpty()) return;
        t.sort((a, b) -> Long.compare((long) b[3], (long) a[3]));
        col.addView(caption("Recomendaciones"));
        for (int i = 0; i < Math.min(3, t.size()); i++) {
            Object[] x = t.get(i);
            LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); c.setPadding(dp(16), dp(14), dp(12), dp(14)); c.setBackground(round(CARD, 22)); c.setElevation(dp(1));
            LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL);
            tx.addView(display((String) x[1], 15.5f, FG, 700)); tx.addView(text((String) x[2], 12.5f, MUTED, false), lp(-2, -2, 3));
            c.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            TextView b = display("Revisar", 13.5f, 0xffffffff, 800); b.setPadding(dp(14), dp(9), dp(14), dp(10)); b.setBackground(round(0xff111111, 99));
            @SuppressWarnings("unchecked") List<Media.Item> l = (List<Media.Item>) x[4]; String key = (String) x[0];
            press(b, () -> open(key, l)); c.addView(b);
            col.addView(c, lp(-1, -2, i == 0 ? 0 : 10));
        }
    }
    private void tip(List<Object[]> t, String key, String fmt, String sub) {
        List<Media.Item> l = st.found.get(key); if (l == null || l.size() < 3) return;
        long by = st.bytes.get(key);
        t.add(new Object[]{key, String.format(Locale.getDefault(), fmt, l.size(), Media.mb(by)), sub, by, l});
    }
}
