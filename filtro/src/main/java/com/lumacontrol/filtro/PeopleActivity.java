package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

/** «Personas»: one round face per person, like Google Fotos. Tap = their photos; hold = give / change the name. */
public class PeopleActivity extends Ui {
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(48));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); load(); }
    private void load() {
        col.removeAllViews(); col.addView(largeTitle("Personas"));
        TextView st = text("Agrupando caras…", 14, MUTED, false); col.addView(st);
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false); Map<String, Media.Item> byKey = new HashMap<>(); for (Media.Item it : l) byKey.put(it.key(), it);
            List<Faces.Group> g = Faces.groups(this, byKey.keySet());
            int left = 0; for (Media.Item it : l) if (!it.video && !Faces.has(this, it)) left++; int lf = left;
            runOnUiThread(() -> draw(g, byKey, st, lf));
        }).start();
    }
    private void draw(List<Faces.Group> g, Map<String, Media.Item> byKey, TextView st, int left) {
        st.setText(g.isEmpty() ? "Todavía no hay grupos." : g.size() + " personas · mantén presionada una cara para ponerle nombre");
        if (left > 0) {
            TextView w = text("⚡ Faltan " + left + " fotos por revisar caras. Toca para hacerlo en «Analizar».", 13.5f, ACC, true); w.setPadding(dp(4), dp(10), dp(4), 0);
            w.setOnClickListener(v -> { Jobs.enqueue(this, Jobs.FACES); startActivity(new Intent(this, AnalyzeActivity.class)); }); col.addView(w);
        }
        int n = 3, size = cellSize(n, 30); LinearLayout row = null;
        for (int i = 0; i < g.size(); i++) {
            Faces.Group x = g.get(i);
            if (i % n == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 18 : 14)); }
            LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(0xffe4e4ec); iv.setBackground(d); iv.setClipToOutline(true);
            cell.addView(iv, new LinearLayout.LayoutParams(size - dp(14), size - dp(14)));
            Faces.Face f0 = x.faces.isEmpty() ? null : x.faces.get(0); Media.Item it0 = f0 == null ? null : byKey.get(f0.key);
            if (it0 != null) POOL.execute(() -> { android.graphics.Bitmap bm = Faces.crop(this, it0, f0.box, 240); if (bm != null) runOnUiThread(() -> iv.setImageBitmap(bm)); });
            TextView nm = display(x.name == null ? "Sin nombre" : x.name, 15, x.name == null ? MUTED : FG, 700); nm.setGravity(Gravity.CENTER); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            cell.addView(nm, lp(-1, -2, 8));
            TextView ct = text(x.photos.size() + " fotos", 12, MUTED, false); ct.setGravity(Gravity.CENTER); cell.addView(ct);
            press(cell, () -> open(x, byKey));
            cell.setOnLongClickListener(v -> { rename(x); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, -2); if (i % n > 0) lp.leftMargin = dp(4); row.addView(cell, lp);
        }
        TextView info = text("Las caras se comparan en tu teléfono (MobileFaceNet). Cuando le pones nombre a alguien, sus fotos nuevas se juntan solas con ese nombre. Si un grupo mezcla dos personas, ponle nombre al correcto y vuelve a entrar.", 12.5f, MUTED, false);
        info.setPadding(dp(4), dp(24), dp(4), 0); col.addView(info);
    }
    private void open(Faces.Group x, Map<String, Media.Item> byKey) {
        List<Long> ids = new ArrayList<>(); for (String k : x.photos) if (byKey.containsKey(k)) ids.add(byKey.get(k).id);
        long[] a = new long[ids.size()]; for (int i = 0; i < a.length; i++) a[i] = ids.get(i);
        startActivity(new Intent(this, AllActivity.class).putExtra("ids", a).putExtra("title", x.name == null ? "Sin nombre" : x.name));
    }
    private void rename(Faces.Group x) {
        EditText e = new EditText(this); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS); if (x.name != null) e.setText(x.name); e.setHint("Nombre");
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Quién es?").setView(f)
            .setPositiveButton("Guardar", (d, w) -> { Faces.setName(this, x, e.getText().toString()); load(); }).setNegativeButton("Cancelar", null);
        if (x.name != null) b.setNeutralButton("Quitar nombre", (d, w) -> { Faces.setName(this, x, null); load(); });
        b.show();
    }
}
