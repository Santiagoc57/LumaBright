package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** Stickers, audios, voice notes, documents and GIFs from WhatsApp: size, and clean the old ones. */
public class OtherActivity extends Ui {
    static final String ROOT = Environment.getExternalStorageDirectory() + "/Android/media/com.whatsapp/WhatsApp/Media/";
    static final String[][] CATS = {{"WhatsApp Stickers", "Stickers", "😀", "#FF9F0A"}, {"WhatsApp Voice Notes", "Notas de voz", "🎙", "#FF375F"}, {"WhatsApp Audio", "Audios", "🎵", "#AF52DE"},
        {"WhatsApp Documents", "Documentos", "📄", "#0A84FF"}, {"WhatsApp Animated Gifs", "GIFs", "🎞", "#30B0C7"}, {"WhatsApp Video", "Videos (todos)", "🎬", "#5B4CF0"}};
    private LinearLayout col;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv);
    }
    @Override protected void onResume() { super.onResume(); if (cur == null) build(); }
    private void build() {
        col.removeAllViews(); col.addView(largeTitle("Otros archivos"));
        if (!Environment.isExternalStorageManager()) {
            col.addView(text("Para ver stickers, audios y documentos de WhatsApp, Android pide «Acceso a todos los archivos».", 15, MUTED, false), lp(-1, -2, 6));
            TextView g = button("Dar acceso", ACC, 0xffffffff);
            g.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))));
            col.addView(g, lp(-1, -2, 16)); return;
        }
        col.addView(text("Se borran directo (no van a la papelera). WhatsApp los vuelve a descargar si abres ese mensaje y aún está en el servidor.", 13, MUTED, false), lp(-1, -2, 4));
        LinearLayout g = group(); col.addView(g, lp(-1, -2, 16));
        TextView total = text("", 15, FG, true); col.addView(total, lp(-1, -2, 12));
        new Thread(() -> {
            long all = 0; List<Object[]> rows = new ArrayList<>();
            for (String[] c : CATS) { List<File> fs = files(new File(ROOT + c[0])); long s = 0; for (File f : fs) s += f.length(); all += s; rows.add(new Object[]{c, fs, s}); }
            long a = all;
            runOnUiThread(() -> {
                for (Object[] r : rows) { String[] c = (String[]) r[0]; @SuppressWarnings("unchecked") List<File> fs = (List<File>) r[1]; long s = (long) r[2];
                    row(g, c[2], android.graphics.Color.parseColor(c[3]), c[1], fs.size() + " · " + Media.mb(s), () -> open(c, fs)); }
                total.setText("Total: " + Media.mb(a));
            });
        }).start();
    }
    // ---------- one category: browse, AI-ish suggestions, select, delete ----------
    private final Set<File> sel = new HashSet<>();
    private android.media.MediaPlayer player;
    private String[] cur; private List<File> curFiles;
    @Override public void onBackPressed() { if (cur != null) { cur = null; stopPlay(); build(); } else super.onBackPressed(); }
    @Override protected void onPause() { super.onPause(); stopPlay(); }
    private void stopPlay() { if (player != null) { player.release(); player = null; } }
    private void open(String[] c, List<File> fs) {
        cur = c; curFiles = new ArrayList<>(fs); curFiles.sort((a, b) -> Long.compare(b.length(), a.length())); sel.clear(); list();
    }
    private boolean visual() { return cur[0].contains("Stickers") || cur[0].contains("Gifs") || cur[0].contains("Video"); }
    /** Suggested junk: duplicates (same size), installers, and old stuff by type. */
    private Map<File, String> suggest() {
        Map<File, String> out = new LinkedHashMap<>(); Map<Long, File> bySize = new HashMap<>();
        long now = System.currentTimeMillis();
        List<File> oldestFirst = new ArrayList<>(curFiles); oldestFirst.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : oldestFirst) {
            String n = f.getName().toLowerCase(Locale.ROOT); long age = (now - f.lastModified()) / 86400_000L;
            File twin = bySize.put(f.length(), f);
            if (twin != null && f.length() > 20_000) out.put(twin, "Duplicado");
            else if (n.endsWith(".apk") || n.endsWith(".exe") || n.endsWith(".xapk")) out.put(f, "Instalador");
            else if (cur[0].contains("Voice") && age > 90) out.put(f, "Nota de voz de hace " + age / 30 + " meses");
            else if (cur[0].contains("Stickers") && age > 60) out.put(f, "Sticker viejo");
            else if (cur[0].contains("Gifs") && age > 30) out.put(f, "GIF viejo");
            else if (cur[0].contains("Audio") && age > 180) out.put(f, "Audio viejo");
            else if (cur[0].contains("Documents") && age > 365 && f.length() > 1_000_000) out.put(f, "Documento pesado de hace más de un año");
        }
        return out;
    }
    private void list() {
        col.removeAllViews();
        col.addView(largeTitle(cur[1]));
        long tot = 0; for (File f : curFiles) tot += f.length();
        col.addView(text(curFiles.size() + " archivos · " + Media.mb(tot) + " · de mayor a menor", 14, MUTED, false));
        Map<File, String> sug = suggest();
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout chips = new LinearLayout(this); hs.addView(chips);
        long sb = 0; for (File f : sug.keySet()) sb += f.length();
        TextView ai = chip("✨ Sugerir basura · " + sug.size() + " · " + Media.mb(sb), ACC2, ACC); ai.setOnClickListener(v -> { sel.clear(); sel.addAll(sug.keySet()); list(); }); chips.addView(ai);
        TextView age = chip("Por antigüedad", CARD, FG); age.setElevation(dp(1)); age.setOnClickListener(v -> clean(cur[1], curFiles));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.leftMargin = dp(8); chips.addView(age, cl);
        TextView none = chip(sel.isEmpty() ? "Marcar todo" : "Desmarcar todo", CARD, FG); none.setElevation(dp(1));
        none.setOnClickListener(v -> { if (sel.isEmpty()) sel.addAll(curFiles); else sel.clear(); list(); }); LinearLayout.LayoutParams cl2 = new LinearLayout.LayoutParams(-2, -2); cl2.leftMargin = dp(8); chips.addView(none, cl2);
        col.addView(hs, lp(-1, -2, 12));
        if (!sel.isEmpty()) {
            long s = 0; for (File f : sel) s += f.length();
            TextView del = button("Borrar " + sel.size() + " · " + Media.mb(s), RED, 0xffffffff);
            del.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("¿Borrar " + sel.size() + " para siempre?").setMessage("No pasan por la papelera.")
                .setPositiveButton("Borrar", (d, w) -> { long fr = 0; int n = 0; for (File f : new ArrayList<>(sel)) { long z = f.length(); if (f.delete()) { fr += z; n++; curFiles.remove(f); } }
                    android.content.SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", p.getLong("freed", 0) + fr).apply();
                    Toast.makeText(this, n + " borrados · " + Media.mb(fr), Toast.LENGTH_SHORT).show(); sel.clear(); list(); })
                .setNegativeButton("Cancelar", null).show());
            col.addView(del, lp(-1, -2, 12));
        }
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM yyyy", new Locale("es"));
        int shown = Math.min(curFiles.size(), 400);
        if (visual()) {
            int per = 4, size = cellSize(per, 16); LinearLayout row = null;
            for (int i = 0; i < shown; i++) {
                File f = curFiles.get(i);
                if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 14 : 4)); }
                FrameLayout c = new FrameLayout(this); c.setBackground(round(0xffe4e4ec, 12)); c.setClipToOutline(true);
                ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); c.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                POOL.execute(() -> { android.graphics.Bitmap b = thumbOf(f, size); if (b != null) runOnUiThread(() -> iv.setImageBitmap(b)); });
                boolean on = sel.contains(f); iv.setAlpha(on ? 0.5f : 1f);
                if (on) { TextView m = text("✓", 13, 0xffffffff, true); m.setGravity(Gravity.CENTER); m.setBackground(round(ACC, 99)); FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END); ml.topMargin = ml.rightMargin = dp(5); c.addView(m, ml); }
                c.setOnClickListener(v -> { if (!sel.remove(f)) sel.add(f); list(); });
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size); if (i % per > 0) l.leftMargin = dp(4); row.addView(c, l);
            }
        } else {
            LinearLayout g = group(); col.addView(g, lp(-1, -2, 14));
            for (int i = 0; i < shown; i++) {
                File f = curFiles.get(i); boolean on = sel.contains(f);
                String why = sug.get(f);
                View r = row(g, on ? "✓" : icon(f), on ? ACC : android.graphics.Color.parseColor(cur[3]), f.getName(), Media.mb(f.length()).replace("0 MB", "<1 MB"), () -> { if (!sel.remove(f)) sel.add(f); list(); });
                TextView sub = text(df.format(new Date(f.lastModified())) + (why != null ? "  ·  ✨ " + why : ""), 12, why != null ? RED : MUTED, false);
                sub.setPadding(dp(61), 0, dp(14), dp(8)); g.addView(sub);
                r.setOnLongClickListener(v -> { play(f); return true; });
            }
            col.addView(text("Toca para marcar · mantén presionado para " + (cur[0].contains("Documents") ? "abrir" : "escuchar"), 13, MUTED, false), lp(-1, -2, 10));
        }
        if (curFiles.size() > shown) col.addView(text("Mostrando los " + shown + " más pesados.", 13, MUTED, false), lp(-1, -2, 10));
    }
    private String icon(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".pdf")) return "📕"; if (n.endsWith(".doc") || n.endsWith(".docx")) return "📘"; if (n.endsWith(".xls") || n.endsWith(".xlsx")) return "📗";
        if (n.endsWith(".apk")) return "📦"; if (n.endsWith(".opus") || n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".ogg")) return "🎵"; return cur[2];
    }
    private android.graphics.Bitmap thumbOf(File f, int px) {
        try {
            if (f.getName().endsWith(".mp4")) return android.media.ThumbnailUtils.createVideoThumbnail(f, new android.util.Size(px, px), null);
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f), (d, i, s) -> { d.setTargetSize(px, px * i.getSize().getHeight() / Math.max(1, i.getSize().getWidth())); });
        } catch (Exception e) { return null; }
    }
    private void play(File f) {
        stopPlay();
        if (cur[0].contains("Documents")) {
            try { Uri u = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", f);
                startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, getContentResolver().getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
            catch (Exception e) { Toast.makeText(this, "No hay app para abrirlo", Toast.LENGTH_SHORT).show(); }
            return;
        }
        try { player = new android.media.MediaPlayer(); player.setDataSource(f.getAbsolutePath()); player.prepare(); player.start(); Toast.makeText(this, "▶ " + f.getName(), Toast.LENGTH_SHORT).show(); }
        catch (Exception e) { Toast.makeText(this, "No se pudo reproducir", Toast.LENGTH_SHORT).show(); }
    }

    static List<File> files(File d) {
        List<File> out = new ArrayList<>(); File[] fs = d.listFiles(); if (fs == null) return out;
        for (File f : fs) { if (f.isDirectory()) out.addAll(files(f)); else if (!f.getName().startsWith(".")) out.add(f); }
        return out;
    }
    private void clean(String name, List<File> fs) {
        String[] opts = {"Más de 1 mes", "Más de 3 meses", "Más de 1 año", "Todos"};
        long[] age = {30, 90, 365, 0};
        String[] labels = new String[opts.length];
        for (int i = 0; i < opts.length; i++) { int n = 0; long s = 0; for (File f : fs) if (old(f, age[i])) { n++; s += f.length(); } labels[i] = opts[i] + " · " + n + " · " + Media.mb(s); }
        new AlertDialog.Builder(this).setTitle("Borrar " + name.toLowerCase()).setItems(labels, (d, w) ->
            new AlertDialog.Builder(this).setTitle("¿Borrar para siempre?").setMessage(labels[w] + "\nNo se puede deshacer.")
                .setPositiveButton("Borrar", (d2, w2) -> { long freed = 0; int n = 0; for (File f : fs) if (old(f, age[w])) { long s = f.length(); if (f.delete()) { freed += s; n++; } }
                    android.content.SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", p.getLong("freed", 0) + freed).apply();
                    Toast.makeText(this, n + " borrados · " + Media.mb(freed), Toast.LENGTH_SHORT).show(); build(); })
                .setNegativeButton("Cancelar", null).show()).show();
    }
    private static boolean old(File f, long days) { return days == 0 || System.currentTimeMillis() - f.lastModified() > days * 86400_000L; }
}
