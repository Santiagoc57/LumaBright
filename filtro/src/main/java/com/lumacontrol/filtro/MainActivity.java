package com.lumacontrol.filtro;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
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
        Daily.schedule(this);
    }
    @Override protected void onResume() { super.onResume(); build(); pickChats(); if (Cloud.on(this)) CloudBatch.poll(this); }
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
        Object[][] it = {{R.drawable.ic_shuffle, "Aleatorio", "random"}, {R.drawable.ic_recent, "Recientes", "recent"}, {R.drawable.ic_capture, "Capturas", "captures"}};
        for (Object[] x : it) {
            LinearLayout b = new LinearLayout(this); b.setOrientation(LinearLayout.VERTICAL); b.setGravity(Gravity.CENTER); b.setPadding(0, dp(4), 0, dp(2));
            ImageView ic = new ImageView(this); ic.setImageResource((int) x[0]); ic.setColorFilter(0xff3a3a48); b.addView(ic, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView l = text((String) x[1], 11, MUTED, false); b.addView(l, lp(-2, -2, 3));
            b.setOnClickListener(v -> startActivity(new Intent(this, ReviewActivity.class).putExtra("mode", (String) x[2])));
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
        LinearLayout hr = new LinearLayout(this); hr.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ht = new LinearLayout(this); ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(text("LUMA", 12, ACC, true)); ht.addView(largeTitle("Filtro"));
        hr.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
        TextView find = chip("🔍 Buscar", CARD, FG); find.setElevation(dp(1)); find.setOnClickListener(v -> startActivity(new Intent(this, SearchActivity.class))); hr.addView(find);
        col.addView(hr);
        TextView sub = text("Lo que llegó por WhatsApp", 15, MUTED, false); col.addView(sub);

        // Hero: progress ring + numbers (like PhotoClean's stats panel)
        LinearLayout hero = new LinearLayout(this); hero.setGravity(Gravity.CENTER_VERTICAL); hero.setBackground(round(CARD, 28)); hero.setElevation(dp(2)); hero.setPadding(dp(20), dp(20), dp(20), dp(20));
        Ring ring = new Ring(this); hero.addView(ring, new LinearLayout.LayoutParams(dp(104), dp(104)));
        LinearLayout hn = new LinearLayout(this); hn.setOrientation(LinearLayout.VERTICAL); hn.setPadding(dp(18), 0, 0, 0);
        TextView big = text("–", 36, FG, true); big.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)); hn.addView(big);
        TextView what = text("por revisar", 14, MUTED, false); hn.addView(what);
        TextView freed = text(Media.mb(p.getLong("freed", 0)) + " liberados", 14, ACC, true); freed.setPadding(dp(10), dp(4), dp(10), dp(4)); freed.setBackground(round(ACC2, 99));
        hn.addView(freed, lp(-2, -2, 10));
        hero.addView(hn, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(hero, lp(-1, -2, 18));
        LinearLayout st = new LinearLayout(this);
        stat(st, String.valueOf(p.getInt("kept", 0)), "guardadas", GREEN, GREEN2); stat(st, String.valueOf(p.getInt("trashed", 0)), "a la papelera", RED, RED2);
        TextView trashCount = stat(st, "…", "en papelera", FG, 0xffe9e8f2);
        col.addView(st, lp(-1, -2, 10));
        TextView t1 = new TextView(this), t2 = new TextView(this), t3 = new TextView(this);
        new Thread(() -> {
            List<Media.Item> pend = Media.pending(this, false);
            long bytes = 0; int vids = 0, big2 = 0; for (Media.Item it : pend) { bytes += it.size; if (it.video) vids++; if (it.size > 2_000_000) big2++; }
            int n = pend.size(), v = vids, bg = big2; long by = bytes;
            int tr = Media.trashed(this).size() + (Bin.usable() ? Bin.list().size() : 0);
            int done = Media.done(this).size();
            runOnUiThread(() -> {
                big.setText(String.format(Locale.getDefault(), "%,d", n).replace(',', '.'));
                what.setText(n == 0 ? "Todo revisado ✓" : "por revisar · " + Media.mb(by));
                ring.set(done + n == 0 ? 1f : done / (float) (done + n));
                trashCount.setText(String.valueOf(tr));
                t1.setText(n + " fotos y videos"); t2.setText(v + " videos · " + bg + " pesadas"); t3.setText(tr + " recuperables");
            });
        }).start();

        // Tiles
        LinearLayout r1 = new LinearLayout(this), r2 = new LinearLayout(this);
        tile(r1, "✨", "Limpieza con IA", "La IA separa guardar y basura", ACC, true, null, () -> startActivity(new Intent(this, GridActivity.class)));
        tile(r1, "👆", "Una por una", "Desliza → guardar, ← basura", 0xffff9f0a, false, null, () -> startActivity(new Intent(this, ReviewActivity.class)));
        tile(r2, "▦", "Ver todas", "Miniaturas, filtros y tamaño", 0xff0a84ff, false, t2, () -> startActivity(new Intent(this, AllActivity.class)));
        tile(r2, "🗑", "Papelera", "Restaura o borra del todo", RED, false, t3, () -> startActivity(new Intent(this, AllActivity.class).putExtra("mode", "trash")));
        LinearLayout r3 = new LinearLayout(this), r4 = new LinearLayout(this);
        tile(r3, "◐", "Similares", "Casi iguales: queda la mejor", 0xff32ade6, false, null, () -> startActivity(new Intent(this, SimilarActivity.class)));
        tile(r3, "🗓", "Por mes", "Cápsula del tiempo", 0xff30b0c7, false, null, () -> startActivity(new Intent(this, MonthsActivity.class)));
        tile(r4, "🔒", "Bóveda", "Privadas, con tu huella", FG, false, null, () -> startActivity(new Intent(this, VaultActivity.class)));
        tile(r4, "📁", "Otros archivos", "Stickers, audios, documentos", 0xffaf52de, false, null, () -> startActivity(new Intent(this, OtherActivity.class)));
        TextView idx = button(Indexer.running ? "✨ Analizando… " + Indexer.done + " de " + Indexer.total + " (toca para detener)" : "✨ Analizar todas ahora", ACC2, ACC);
        idx.setOnClickListener(v -> { if (Indexer.running) Indexer.running = false; else Indexer.start(this); col.postDelayed(this::build, 600); });
        col.addView(idx, lp(-1, -2, 16));
        TextView idxInfo = text("Lee todas las fotos con la IA en el teléfono: clasifica, guarda el texto para buscar y busca similares. Con miles de fotos tarda un rato; sigue aunque salgas.", 12.5f, MUTED, false);
        idxInfo.setPadding(dp(8), dp(6), dp(8), 0); col.addView(idxInfo);
        col.addView(r1, lp(-1, -2, 14)); col.addView(r2, lp(-1, -2, 10)); col.addView(r3, lp(-1, -2, 10)); col.addView(r4, lp(-1, -2, 10));

        albums(p);
        col.addView(caption("Revisión"));
        LinearLayout g1 = group();
        boolean old = p.getBoolean("oldest", false);
        row(g1, "🧠", 0xffaf52de, "Criterios de la IA", "Editar", () -> startActivity(new Intent(this, CriteriaActivity.class)));
        row(g1, "↕", ACC, "Orden", old ? "Más viejas primero" : "Más nuevas primero", () -> { p.edit().putBoolean("oldest", !old).apply(); build(); });
        boolean daily = p.getBoolean("daily", true);
        boolean comp = p.getBoolean("compress", true);
        row(g1, "🎬", 0xffff375f, "Comprimir videos al guardar", comp ? "720p" : "Original", () -> { p.edit().putBoolean("compress", !comp).apply(); build(); });
        row(g1, "🔔", 0xffff9f0a, "Aviso cada noche", daily ? "9:00 p. m." : "Apagado", () -> { p.edit().putBoolean("daily", !daily).apply(); Daily.schedule(this); build(); });
        col.addView(g1);

        col.addView(caption("Búsqueda inteligente · en el teléfono"));
        LinearLayout gm = group();
        String ms = Meaning.downloading ? "Descargando " + (Meaning.got * 100 / Meaning.SIZE) + " %" : !Meaning.ready(this) ? "Descargar (388 MB)"
            : Meaning.indexing ? Meaning.done + " de " + Meaning.total + (Meaning.speed.isEmpty() ? "" : " · " + Meaning.speed) : Meaning.count(this) + " fotos listas";
        row(gm, "🧠", 0xff5856d6, "Buscar por significado", ms, () -> {
            if (Meaning.downloading || Meaning.indexing) { if (Meaning.indexing) { Meaning.indexing = false; Toast.makeText(this, "Pausado; sigue donde quedó", Toast.LENGTH_SHORT).show(); } build(); return; }
            if (!Meaning.ready(this)) new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Descargar EmbeddingGemma 2")
                .setMessage("Modelo de Google (388 MB) que entiende fotos y palabras, como DigUp. Corre en tu teléfono: las fotos no salen del celular. Usa Wi-Fi.")
                .setPositiveButton("Descargar", (d, w) -> { Meaning.download(this); build(); }).setNegativeButton("Cancelar", null).show();
            else { Meaning.index(this); build(); } });
        col.addView(gm);
        TextView mi = text((Meaning.error.isEmpty() ? "" : "⚠️ " + Meaning.error + "\n") + "Escribe «perro en la playa», «cumpleaños» o «recibo del banco» en 🔍 Buscar o en la Limpieza. Toca para leer las fotos (o pausar). Experimental.", 12.5f, Meaning.error.isEmpty() ? MUTED : RED, false);
        mi.setPadding(dp(8), dp(6), dp(8), 0); col.addView(mi);
        if (Meaning.downloading || Meaning.indexing) col.postDelayed(() -> { if (!isFinishing()) build(); }, 3000);

        col.addView(caption("IA en la nube · OpenAI"));
        LinearLayout g2 = group();
        boolean cloud = p.getBoolean("cloud", false);
        String key = p.getString("apiKey", "");
        row(g2, "☁️", 0xff32ade6, "Modo híbrido", cloud ? (key.isEmpty() ? "Falta la clave" : "Activo") : "Apagado", () -> {
            if (!cloud && key.isEmpty()) { askKey(); return; }
            p.edit().putBoolean("cloud", !cloud).apply(); build(); });
        row(g2, "🔑", 0xff8e8e93, "Clave de API", key.isEmpty() ? "Agregar" : "••••" + key.substring(Math.max(0, key.length() - 4)), this::askKey);
        row(g2, "📝", 0xff30d158, "Tus reglas", "Editar", this::askRules);
        row(g2, "⚙", 0xff636366, "Modelo", Cloud.model(this), this::askModel);
        boolean rev2 = p.getBoolean("review2", true);
        row(g2, "🔍", 0xff5856d6, "Segunda revisión (dudosas)", rev2 ? Cloud.model2(this) : "Apagada", () -> {
            String[] o = {"Usar " + Cloud.model2(this), "Cambiar modelo…", "Apagar"};
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Segunda revisión").setItems(o, (d, w) -> {
                if (w == 0) { p.edit().putBoolean("review2", true).apply(); build(); }
                else if (w == 1) edit("Modelo de segunda revisión", "Uno más fuerte, solo para las dudosas.", Cloud.model2(this), false, false, m -> p.edit().putString("model2", m.isEmpty() ? Cloud.DEF_MODEL2 : m).putBoolean("review2", true).apply());
                else { p.edit().putBoolean("review2", false).apply(); build(); } }).show(); });
        boolean all = p.getBoolean("cloudAll", false);
        row(g2, "✨", ACC, "Usar OpenAI para todas", all ? "Sí" : "Solo dudosas", () -> { p.edit().putBoolean("cloudAll", !all).apply(); build(); });
        int nb = CloudBatch.pending(this);
        row(g2, "📦", 0xffff9f0a, "Enviar en lote (−50 %)", CloudBatch.sending ? "Enviando…" : nb > 0 ? nb + " en proceso" : "Ver", () -> startActivity(new Intent(this, BatchActivity.class)));
        col.addView(g2);
        String err = p.getString("cloudError", null);
        TextView foot = text(err != null ? "⚠️ " + err : (CloudBatch.status.isEmpty() ? "" : CloudBatch.status + "\n") + (p.getBoolean("cloudAll", false) ? "Todas las fotos" : "Solo las dudosas") + " se envían a OpenAI pequeñas (512 px, JPEG 75 %, sin datos de ubicación). Consultas hechas: " + p.getInt("cloudCount", 0) + ".", 13, err != null ? RED : MUTED, false);
        foot.setPadding(dp(16), dp(7), dp(16), 0); col.addView(foot);

        col.addView(caption("Google Fotos"));
        LinearLayout g3 = group();
        row(g3, "☁", 0xff0a84ff, "Abrir Google Fotos", null, () -> { Intent i = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.photos"); if (i != null) startActivity(i); });
        col.addView(g3);
        TextView f3 = text("Una sola vez: Biblioteca › Fotos del dispositivo › «WhatsApp guardadas» › activa Copia de seguridad. Deja apagada la de «WhatsApp Images». Lo que mandas a la papelera se recupera durante 30 días.", 13, MUTED, false);
        f3.setPadding(dp(16), dp(7), dp(16), 0); col.addView(f3);
    }
    /** Albums by chat: pick today's (your girlfriend, a friend, a group…); the cleanup and review only show those. */
    private void albums(SharedPreferences p) {
        Set<String> sel = Media.albums(this);
        col.addView(caption("Álbumes por chat" + (sel.isEmpty() ? "" : " · " + sel.size() + " elegidos")));
        LinearLayout g = group(); col.addView(g);
        if (!Senders.enabled(this)) {
            row(g, "💬", 0xff30d158, "Activar álbumes", "Permiso", () -> startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
            TextView t = text("Luma Filtro lee las notificaciones de WhatsApp para saber quién mandó cada foto y en qué chat. Solo WhatsApp, y queda en el teléfono. Sirve para lo que llegue desde que lo actives.", 13, MUTED, false);
            t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t); return;
        }
        row(g, "⇪", ACC, "Exportar mis chats", "Automático", () -> {
            if (!ExportService.enabled(this)) { Toast.makeText(this, "Activa «Luma Filtro · exportar chats» en Accesibilidad", Toast.LENGTH_LONG).show(); startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; }
            String[] o = {"Elegir cuáles…", "Los 10 más recientes", "Los 25 más recientes", "Los 60 más recientes", "Todos"}; int[] n = {0, 10, 25, 60, 999};
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Exportar chats a Luma Filtro")
                .setItems(o, (d, w) -> { if (w == 0) { ExportService.collect(this); return; } new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Antes de empezar")
                    .setMessage("Se abre WhatsApp y Luma Filtro va chat por chat: ⋮ › Más › Exportar chat › Incluir archivos. Cada chat tarda de segundos a un par de minutos. No toques WhatsApp mientras tanto; puedes detenerlo desde la notificación.")
                    .setPositiveButton("Empezar", (d2, w2) -> ExportService.start(this, n[w], null)).setNegativeButton("Cancelar", null).show(); }).show();
        });
        TextView loading = text("Cargando chats…", 15, MUTED, false); loading.setPadding(dp(16), dp(14), dp(16), dp(14)); g.addView(loading);
        new Thread(() -> {
            Map<String, Integer> n = new LinkedHashMap<>();
            for (Media.Item it : Media.pendingAll(this, false)) n.merge(it.chat, 1, Integer::sum);
            List<Map.Entry<String, Integer>> l = new ArrayList<>(n.entrySet());
            l.sort((a, b) -> a.getKey().equals(Media.NO_CHAT) ? 1 : b.getKey().equals(Media.NO_CHAT) ? -1 : b.getValue() - a.getValue());
            runOnUiThread(() -> {
                g.removeAllViews();
                row(g, sel.isEmpty() ? "✓" : " ", sel.isEmpty() ? ACC : 0xffd9d8e3, "Todos los chats", null, () -> { p.edit().remove("albums").apply(); build(); });
                for (Map.Entry<String, Integer> e : l) {
                    String chat = e.getKey(); if (chat.equals(Media.NO_CHAT)) continue; boolean on = sel.contains(chat);
                    String rl = Learn.rule(this, chat);
                    View rv = row(g, on ? "✓" : " ", on ? ACC : 0xffd9d8e3, chat, (rl.isEmpty() ? "" : (rl.equals("keep") ? "♥ " : "🗑 ")) + e.getValue(), () -> {
                        Set<String> s2 = Media.albums(this); if (!s2.remove(chat)) s2.add(chat); p.edit().putStringSet("albums", s2).apply(); build(); });
                    rv.setOnLongClickListener(x -> { CriteriaActivity.pickRule(this, chat, this::build); return true; });
                }
            });
        }).start();
        TextView t = text("Elige uno o varios: todo (limpieza, similares, buscar…) trabaja solo con esos. Mantén presionado un chat para ponerle una regla (guardar todo, todo basura…).\n\nPara las fotos que ya tenías: en WhatsApp abre el chat (tu novia, un amigo, un grupo) › ⋮ › Más › Exportar chat › Incluir archivos › Luma Filtro. Se crea su álbum al instante.", 13, MUTED, false);
        t.setPadding(dp(16), dp(7), dp(16), 0); col.addView(t);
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
    private void askKey() {
        edit("Clave de API de OpenAI", "Créala en platform.openai.com › API keys. Se guarda solo en este teléfono.", Media.prefs(this).getString("apiKey", ""), true, false,
            k -> Media.prefs(this).edit().putString("apiKey", k).putBoolean("cloud", !k.isEmpty()).remove("cloudError").apply());
    }
    private void askRules() {
        edit("Tus reglas", "Dile a la IA qué guardar y qué es basura, con tus palabras.", Media.prefs(this).getString("rules", Cloud.DEF_RULES), false, true,
            r -> Media.prefs(this).edit().putString("rules", r.isEmpty() ? Cloud.DEF_RULES : r).apply());
    }
    private void askModel() {
        edit("Modelo", "Un modelo de OpenAI con visión.", Media.prefs(this).getString("model", Cloud.DEF_MODEL), false, false,
            m -> Media.prefs(this).edit().putString("model", m.isEmpty() ? Cloud.DEF_MODEL : m).apply());
    }
}
