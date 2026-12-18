package com.lumacontrol.filtro;

import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Opens only after fingerprint/face/PIN. Leaving the screen locks it again. */
public class VaultActivity extends Ui {
    static final String RISK = "Se pierden para siempre si desinstalas Luma Filtro, borras sus datos, quitas el bloqueo de pantalla o se daña el celular.";
    private LinearLayout col; private boolean open;
    private final Set<String> sel = new HashSet<>();
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // no screenshots, hidden in recents
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); if (!open) locked(); }
    private boolean viewing;
    @Override protected void onStop() { super.onStop(); if (viewing) { viewing = false; return; } if (!isChangingConfigurations()) { open = false; for (File f : getCacheDir().listFiles((d, n) -> n.startsWith("v_"))) f.delete(); } }
    private void locked() {
        col.removeAllViews(); col.addView(largeTitle("Bóveda"));
        col.addView(text("Cifrada en tu teléfono. Solo se abre con tu huella, cara o PIN.", 15, MUTED, false));
        TextView u = button("🔒  Abrir", ACC, 0xffffffff); u.setOnClickListener(v -> Vault.unlock(this, "Abrir la bóveda", () -> { open = true; show(); }));
        col.addView(u, lp(-1, -2, 24));
        Vault.unlock(this, "Abrir la bóveda", () -> { open = true; show(); });
    }
    private void show() {
        col.removeAllViews();
        LinearLayout h = new LinearLayout(this); h.setGravity(Gravity.CENTER_VERTICAL);
        h.addView(largeTitle("Bóveda"), new LinearLayout.LayoutParams(0, -2, 1));
        TextView lock = chip("🔒 Cerrar", CARD, FG); lock.setElevation(dp(1)); lock.setOnClickListener(v -> finish()); h.addView(lock);
        col.addView(h);
        List<Vault.Entry> l = Vault.list(this);
        col.addView(text(l.isEmpty() ? "Vacía. Desde «Ver todas» selecciona fotos y toca 🔒 Bóveda." : l.size() + " ocultas", 15, MUTED, false));
        int risk = Backup.vaultAtRisk(this); if (risk > 0 && sel.isEmpty()) {
            LinearLayout w = new LinearLayout(this); w.setOrientation(LinearLayout.VERTICAL); w.setPadding(dp(16), dp(14), dp(16), dp(14)); w.setBackground(round(RED2, 20));
            w.addView(text(risk == 1 ? "1 elemento solo existe aquí" : risk + " elementos solo existen aquí", 15.5f, RED, true)); w.addView(text(RISK, 13.5f, FG, false), lp(-1, -2, 4));
            TextView go = chip("Hacer copia", RED, 0xffffffff); go.setOnClickListener(v -> startActivity(new Intent(this, BackupActivity.class))); w.addView(go, lp(-2, -2, 10)); col.addView(w, lp(-1, -2, 12));
        }
        if (!sel.isEmpty()) {
            LinearLayout acts = new LinearLayout(this);
            TextView out = chip("Sacar " + sel.size() + " a la galería", GREEN2, GREEN); out.setOnClickListener(v -> { int bad = 0; for (Vault.Entry e : l) if (sel.contains(e.id) && !Vault.export(this, e)) bad++; if (bad > 0) Toast.makeText(this, bad + " no se pudieron sacar: siguen en la bóveda", Toast.LENGTH_LONG).show(); sel.clear(); show(); });
            TextView del = chip("Borrar " + sel.size(), RED2, RED); del.setOnClickListener(v -> new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Borrar " + sel.size() + " para siempre?").setMessage("Los originales ya no están en WhatsApp. Esto no se puede deshacer.")
                .setPositiveButton("Borrar", (d, w) -> { for (String id : new ArrayList<>(sel)) Vault.remove(this, id); sel.clear(); show(); }).setNegativeButton("Cancelar", null).show());
            acts.addView(out); LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2); dl.leftMargin = dp(8); acts.addView(del, dl);
            col.addView(acts, lp(-1, -2, 12));
        }
        int per = 3, size = cellSize(per, 16); LinearLayout row = null;
        for (int i = 0; i < l.size(); i++) {
            Vault.Entry e = l.get(i);
            if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 14 : 4)); }
            FrameLayout c = new FrameLayout(this); c.setBackground(round(0xffe4e4ec, 12)); c.setClipToOutline(true);
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); c.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            if (sel.contains(e.id)) { iv.setAlpha(0.55f); TextView m = text("✓", 13, 0xffffffff, true); m.setGravity(Gravity.CENTER); m.setBackground(round(ACC, 99));
                FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END); ml.topMargin = ml.rightMargin = dp(6); c.addView(m, ml); }
            if (e.video) { TextView pv = text("▶", 12, 0xffffffff, true); pv.setPadding(dp(7), dp(2), dp(7), dp(2)); pv.setBackground(round(0x88000000, 99));
                FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START); pl.leftMargin = pl.bottomMargin = dp(6); c.addView(pv, pl); }
            POOL.execute(() -> { try { byte[] d = Vault.decrypt(new File(Vault.dir(this), e.id + ".th")); Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length); runOnUiThread(() -> iv.setImageBitmap(bm)); } catch (Exception ignored) {} });
            c.setOnClickListener(v -> { if (!sel.isEmpty()) { if (!sel.remove(e.id)) sel.add(e.id); show(); } else view(e); });
            c.setOnLongClickListener(v -> { if (!sel.remove(e.id)) sel.add(e.id); show(); return true; });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(size, size); if (i % per > 0) cl.leftMargin = dp(4); row.addView(c, cl);
        }
        col.addView(text("Toca para ver · mantén presionada para seleccionar", 13, MUTED, false), lp(-1, -2, 14));
    }
    private void view(Vault.Entry e) {
        POOL.execute(() -> {
            try {
                File tmp = new File(getCacheDir(), "v_" + e.id + (e.video ? ".mp4" : ".jpg"));
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(Vault.decrypt(new File(Vault.dir(this), e.id + ".bin"))); }
                runOnUiThread(() -> { open = true; viewing = true; startActivity(new Intent(this, ViewerActivity.class).putExtra("uri", Uri.fromFile(tmp).toString()).putExtra("video", e.video).putExtra("secure", true)); });
            } catch (Exception ex) { runOnUiThread(() -> { open = false; locked(); }); }
        });
    }
}
