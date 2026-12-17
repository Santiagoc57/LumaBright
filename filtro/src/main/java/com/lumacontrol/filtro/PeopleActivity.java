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
    private LinearLayout col, bar; private final List<Faces.Group> picked = new ArrayList<>();
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(120));
        sv.addView(col);
        FrameLayout root = new FrameLayout(this); root.addView(sv);
        bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(8), dp(8), dp(8), dp(8)); bar.setBackground(round(CARD, 99)); bar.setElevation(dp(10)); bar.setVisibility(View.GONE);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); bl.bottomMargin = dp(24); root.addView(bar, bl);
        setContentView(root);
    }
    private void paintBar() {
        bar.removeAllViews(); if (picked.isEmpty()) { bar.setVisibility(View.GONE); return; } bar.setVisibility(View.VISIBLE);
        TextView x = text("✕  " + picked.size(), 16, FG, true); x.setPadding(dp(12), dp(8), dp(10), dp(8)); x.setOnClickListener(v -> { picked.clear(); load(); }); bar.addView(x);
        if (picked.size() > 1) bact("👥 Son la misma persona", ACC, 0xffffffff, () -> askName(null, n -> { Faces.merge(this, new ArrayList<>(picked), n); picked.clear(); load(); undoBar("Juntadas como " + n); }));
        if (picked.size() == 1) bact("✎ Nombre", ACC2, ACC, () -> { rename(picked.get(0)); picked.clear(); });
        if (picked.size() == 1 && picked.get(0).name != null) { String pn = picked.get(0).name; bact("🔍 Buscar más", ACC2, ACC, () -> { picked.clear(); paintBar(); startActivity(new Intent(this, MatchActivity.class).putExtra("person", pn)); }); }
        if (picked.size() == 1 && picked.get(0).name != null) bact("✂ Separar", 0xfff0eff5, FG, () -> { Faces.Group g = picked.get(0); picked.clear(); Faces.split(this, g); load(); undoBar(g.name + " separado"); });
    }
    /** «Deshacer» for a few seconds after joining or separating. */
    private void undoBar(String msg) {
        bar.removeAllViews(); bar.setVisibility(View.VISIBLE);
        TextView m = text(msg, 14.5f, FG, true); m.setPadding(dp(14), dp(8), dp(8), dp(8)); bar.addView(m);
        bact("Deshacer", ACC2, ACC, () -> { Faces.undo(this); bar.setVisibility(View.GONE); load(); });
        bar.postDelayed(() -> { if (picked.isEmpty()) bar.setVisibility(View.GONE); }, 7000);
    }
    private void bact(String s, int bg, int fg, Runnable r) { TextView t = chip(s, bg, fg); t.setPadding(dp(14), dp(11), dp(14), dp(11)); t.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.leftMargin = dp(6); bar.addView(t, l); }
    private void askName(String cur, java.util.function.Consumer<String> done) {
        String suggestion = cur; for (Faces.Group g : picked) if (g.name != null) { suggestion = g.name; break; }
        EditText e = new EditText(this); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS); if (suggestion != null) e.setText(suggestion); e.setHint("Nombre");
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Quién es?").setView(f)
            .setPositiveButton("Guardar", (d, w) -> { String n = e.getText().toString().trim(); if (!n.isEmpty()) done.accept(n); }).setNegativeButton("Cancelar", null).show();
    }
    @Override protected void onResume() { super.onResume(); picked.clear(); paintBar(); load(); }
    @Override public void onBackPressed() { if (!picked.isEmpty()) { picked.clear(); load(); paintBar(); } else super.onBackPressed(); }
    private void load() {
        col.removeAllViews(); col.addView(largeTitle("Personas"));
        TextView st = text("Agrupando caras…", 14, MUTED, false); col.addView(st);
        new Thread(() -> {
            List<Media.Item> l = Media.pending(this, false); Map<String, Media.Item> byKey = new HashMap<>(); for (Media.Item it : l) byKey.put(it.key(), it);
            if (Media.prefs(this).getBoolean("rebuildNames", false) && Jobs.running != Jobs.FACES && !Jobs.queued().contains(Jobs.FACES)) { Faces.rebuildNames(this); Media.prefs(this).edit().remove("rebuildNames").apply(); }
            List<Faces.Group> g = Faces.groups(this, byKey.keySet());
            Map<String, Set<String>> pets = new LinkedHashMap<>(); for (String p : Find.pets(this)) try { pets.put(p, Find.pet(this, p, l)); } catch (Throwable ignored) {}
            lastPets = pets;
            int left = 0; for (Media.Item it : l) if (!it.video && !Faces.has(this, it)) left++; int lf = left;
            runOnUiThread(() -> { draw(g, byKey, st, lf); paintBar(); });
        }).start();
    }
    private void draw(List<Faces.Group> g, Map<String, Media.Item> byKey, TextView st, int left) {
        lastGroups = g; lastKeys = byKey;
        st.setText(g.isEmpty() && lastPets.isEmpty() ? "Todavía no hay grupos." : g.size() + " personas · mantén presionadas varias caras para juntarlas o ponerles nombre");
        if (left > 0) {
            TextView w = text("⚡ Faltan " + left + " fotos por revisar caras. Toca para hacerlo en «Analizar».", 13.5f, ACC, true); w.setPadding(dp(4), dp(10), dp(4), 0);
            w.setOnClickListener(v -> { Jobs.enqueue(this, Jobs.FACES); startActivity(new Intent(this, AnalyzeActivity.class)); }); col.addView(w);
        }
        int n = 3, size = cellSize(n, 30); LinearLayout row = null;
        if (!lastPets.isEmpty()) {
            col.addView(caption("Mascotas"), lp(-1, -2, 18)); int i = 0;
            for (Map.Entry<String, Set<String>> e : lastPets.entrySet()) {
                if (i % n == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 6 : 14)); }
                String name = e.getKey(); Set<String> ks = e.getValue();
                LinearLayout cell = new LinearLayout(this); cell.setOrientation(LinearLayout.VERTICAL); cell.setGravity(Gravity.CENTER_HORIZONTAL);
                ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(0xffffe9cf); iv.setBackground(d); iv.setClipToOutline(true);
                cell.addView(iv, new LinearLayout.LayoutParams(size - dp(14), size - dp(14)));
                Media.Item cover = null; for (String k : Find.petExamples(this, name)) if (byKey.containsKey(k)) { cover = byKey.get(k); break; }
                Media.Item cv = cover; if (cv != null) POOL.execute(() -> { android.graphics.Bitmap bm = Media.thumb(this, cv, 300); if (bm != null) runOnUiThread(() -> iv.setImageBitmap(bm)); });
                TextView nm = display("🐾 " + name, 15, FG, 700); nm.setGravity(Gravity.CENTER); nm.setSingleLine(true); cell.addView(nm, lp(-1, -2, 8));
                TextView ct = text(ks.size() + " fotos", 12, MUTED, false); ct.setGravity(Gravity.CENTER); cell.addView(ct);
                press(cell, () -> { List<Long> ids = new ArrayList<>(); for (String k : ks) if (byKey.containsKey(k)) ids.add(byKey.get(k).id);
                    long[] a = new long[ids.size()]; for (int j = 0; j < a.length; j++) a[j] = ids.get(j);
                    startActivity(new Intent(this, AllActivity.class).putExtra("ids", a).putExtra("title", "🐾 " + name).putExtra("pet", name)); });
                cell.setOnLongClickListener(v -> { petMenu(name); return true; });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, -2); if (i % n > 0) lp.leftMargin = dp(4); row.addView(cell, lp); i++;
            }
            col.addView(caption("Personas"), lp(-1, -2, 22)); row = null;
        }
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
            if (picked.contains(x)) { iv.setAlpha(0.55f); GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0xffe4e4ec); ring.setStroke(dp(4), ACC); iv.setBackground(ring); }
            press(cell, () -> { if (!picked.isEmpty()) toggle(x); else open(x, byKey); });
            cell.setOnLongClickListener(v -> { toggle(x); return true; });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, -2); if (i % n > 0) lp.leftMargin = dp(4); row.addView(cell, lp);
        }
        TextView info = text("Las caras se comparan en tu teléfono (MobileFaceNet). Cuando le pones nombre a alguien, sus fotos nuevas se juntan solas con ese nombre. Si un grupo mezcla dos personas, ponle nombre al correcto y vuelve a entrar.", 12.5f, MUTED, false);
        info.setPadding(dp(4), dp(24), dp(4), 0); col.addView(info);
    }
    private Map<String, Set<String>> lastPets = new LinkedHashMap<>();
    private void petMenu(String name) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("🐾 " + name).setItems(new String[]{"🔍 Buscar más fotos de " + name, "✎ Cambiar nombre", "🗑 Borrar mascota (las fotos no se tocan)"}, (d, w) -> {
            if (w == 0) { startActivity(new Intent(this, MatchActivity.class).putExtra("pet", name)); return; }
            if (w == 1) { EditText e = new EditText(this); e.setText(name); FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Nombre").setView(f)
                    .setPositiveButton("Guardar", (x, y) -> { String n = e.getText().toString().trim(); if (!n.isEmpty() && !n.equals(name)) { Find.renamePet(this, name, n); load(); } }).setNegativeButton("Cancelar", null).show(); }
            else { Find.deletePet(this, name); load(); }
        }).show();
    }
    private List<Faces.Group> lastGroups = new ArrayList<>(); private Map<String, Media.Item> lastKeys = new HashMap<>(); private TextView lastSt;
    private void toggle(Faces.Group x) {
        if (!picked.remove(x)) picked.add(x);
        col.removeAllViews(); col.addView(largeTitle("Personas")); TextView st = text("", 14, MUTED, false); col.addView(st); draw(lastGroups, lastKeys, st, 0); paintBar();
    }
    private void open(Faces.Group x, Map<String, Media.Item> byKey) {
        List<Long> ids = new ArrayList<>(); for (String k : x.photos) if (byKey.containsKey(k)) ids.add(byKey.get(k).id);
        long[] a = new long[ids.size()]; for (int i = 0; i < a.length; i++) a[i] = ids.get(i);
        Intent i = new Intent(this, AllActivity.class).putExtra("ids", a).putExtra("title", x.name == null ? "Sin nombre" : x.name); if (x.name != null) i.putExtra("person", x.name); startActivity(i);
    }
    private void rename(Faces.Group x) {
        EditText e = new EditText(this); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS); if (x.name != null) e.setText(x.name); e.setHint("Nombre");
        FrameLayout f = new FrameLayout(this); f.setPadding(dp(20), dp(8), dp(20), 0); f.addView(e);
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Quién es?").setView(f)
            .setPositiveButton("Guardar", (d, w) -> { Faces.setName(this, x, e.getText().toString()); load(); }).setNegativeButton("Cancelar", null);
        if (x.name != null) b.setNeutralButton("Separar", (d, w) -> { Faces.split(this, x); load(); undoBar(x.name + " separado"); });
        b.show();
    }
}
