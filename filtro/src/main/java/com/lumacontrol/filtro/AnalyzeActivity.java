package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** «Analizar todo»: what is done, what is left, what failed, speed and time left. Never re-reads what was already read. */
public class AnalyzeActivity extends Ui {
    private LinearLayout col; private int[] st; private boolean live = true;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv); build();
    }
    @Override protected void onResume() { super.onResume(); live = true; tick(); }
    @Override protected void onPause() { super.onPause(); live = false; }
    private volatile boolean counting; private final Runnable loop = () -> { if (live && !isFinishing()) tick(); };
    private void tick() {
        Context c = getApplicationContext();
        if (!counting) { counting = true; new Thread(() -> { try { int[] s = Indexer.stats(c); runOnUiThread(() -> { st = s; if (!isFinishing()) build(); }); } finally { counting = false; } }).start(); }
        else build();
        col.removeCallbacks(loop); if (live) col.postDelayed(loop, 2500);
    }
    private static String pct(int a, int n) { return n == 0 ? "—" : (a * 100 / n) + " %"; }
    private void build() {
        col.removeAllViews();
        col.addView(largeTitle("Analizar"));
        boolean r1 = Indexer.running, r2 = Meaning.indexing, busy = r1 || r2;
        BatteryManager bm = getSystemService(BatteryManager.class); boolean charging = bm != null && bm.isCharging();
        String state = r1 ? "▶ Trabajando: paso 1" : r2 ? "▶ Trabajando: paso 2" : Meaning.downloading ? "⬇️ Descargando el modelo " + (Meaning.got * 100 / Meaning.SIZE) + " %" : "⏸ En pausa";
        col.addView(text(state + (charging ? " · 🔌 cargando" : " · 🔋 sin cargar"), 15, busy ? ACC : MUTED, true));
        if (st == null) { col.addView(text("Contando tus fotos…", 14, MUTED, false)); return; }
        int n = st[0], a = st[1], f1 = st[2], v = st[3], vp = st[4], vf = st[5], left1 = n - a - f1;

        TextView go = button(busy ? "⏸ Pausar" : (left1 + vp == 0 ? "✓ Todo al día" : "▶ Analizar lo que falta (" + (left1 + vp) + ")"), busy ? RED2 : ACC2, busy ? RED : ACC);
        go.setOnClickListener(x -> {
            if (busy) { Indexer.stop(); Toast.makeText(this, "Pausado. Lo ya hecho queda guardado.", Toast.LENGTH_SHORT).show(); }
            else if (left1 + vp == 0) return;
            else if (!Meaning.ready(this) && !Meaning.downloading) new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Paso 2 necesita un modelo")
                .setMessage("Para buscar por significado hay que descargar un modelo de 388 MB (usa Wi-Fi). El paso 1 funciona sin él.")
                .setPositiveButton("Descargar y analizar", (d, w) -> { Indexer.start(this); Meaning.download(this); })
                .setNegativeButton("Solo paso 1", (d, w) -> Indexer.start(this)).show();
            else Indexer.start(this);
            col.postDelayed(this::tick, 700);
        });
        col.addView(go, lp(-1, -2, 14));

        col.addView(caption("Paso 1 · Leer (rápido)"));
        LinearLayout g1 = group(); col.addView(g1);
        card(g1, "Clasifica, lee el texto y busca similares.", a, n, left1, f1,
            r1 ? "Leyendo " + Indexer.done + " de " + Indexer.total + (Indexer.speed.isEmpty() ? "" : " · " + Indexer.speed + " · faltan ≈ " + Indexer.eta) : null);

        col.addView(caption("Paso 2 · Entender (lento, solo fotos)"));
        LinearLayout g2 = group(); col.addView(g2);
        int photos = v + vp + vf;
        if (!Meaning.ready(this)) { TextView t = text(Meaning.downloading ? "Descargando el modelo…" : "Falta descargar el modelo (388 MB).", 14, MUTED, false); t.setPadding(dp(16), dp(14), dp(16), dp(14)); g2.addView(t); }
        else card(g2, "Para buscar por significado y decidir las dudosas.", v, photos, vp, vf,
            r2 ? "Entendiendo " + Meaning.done + " de " + Meaning.total + (Meaning.speed.isEmpty() ? "" : " · " + Meaning.speed + " · faltan ≈ " + Meaning.left(estimate(vp))) : null);
        if (!Meaning.error.isEmpty()) col.addView(text("⚠️ " + Meaning.error, 12.5f, RED, false));

        if (f1 + vf > 0) {
            LinearLayout g3 = group(); col.addView(g3, lp(-1, -2, 14));
            row(g3, "↻", ACC, "Reintentar las que fallaron", (f1 + vf) + " no se pudieron leer", () -> {
                new Thread(() -> { Ai.retryFailed(this); Meaning.retryFailed(this); runOnUiThread(this::tick); }).start(); });
        }
        TextView info = text("• Lo que ya se leyó nunca se vuelve a leer: si se corta o lo pausas, sigue con lo que falta.\n"
            + "• Sigue aunque cierres la app o apagues la pantalla.\n"
            + "• Con el teléfono cargando, el paso 2 sigue solo cada hora.\n"
            + "• Para que Android no lo corte: Ajustes › Apps › Luma Filtro › Batería › Sin restricciones.", 12.5f, MUTED, false);
        info.setPadding(0, dp(14), 0, 0); col.addView(info);
    }
    private long estimate(int left) {
        try { float s = Float.parseFloat(Meaning.speed.split(" ")[0]); return (long) (s * 1000 * left); } catch (Exception e) { return 0; }
    }
    private void card(LinearLayout g, String what, int ok, int all, int left, int fail, String now) {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(16), dp(14), dp(16), dp(14));
        box.addView(text(what, 13, MUTED, false));
        TextView nb = display(ok + " de " + all + " · " + pct(ok, all), 26, FG, 800); nb.setLetterSpacing(-0.02f); box.addView(nb, lp(-2, -2, 6));
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); pb.setMax(Math.max(1, all)); pb.setProgress(ok);
        box.addView(pb, lp(-1, dp(14), 6));
        box.addView(text("✓ Hechas: " + ok + "     ⏳ Faltan: " + left + (fail > 0 ? "     ⚠️ Fallaron: " + fail : ""), 14, FG, false));
        if (now != null) box.addView(text("▶ " + now, 13.5f, ACC, true));
        g.addView(box);
    }
}
