package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/**
 * Exact copies among everything that is not a photo: WhatsApp documents, audios, voice notes, stickers, GIFs and videos,
 * plus Download, Documents and Music. Same content (whole file), whatever the name or folder. The oldest copy stays.
 */
public class DupFilesActivity extends Ui {
    private static final int MAX = 150;
    private LinearLayout col; private List<List<File>> groups; private final Set<File> sel = new HashSet<>(); private volatile boolean stop; private String status = "Buscando archivos repetidos…";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(40));
        sv.addView(col); setContentView(sv); build(); scan();
    }
    @Override protected void onDestroy() { stop = true; super.onDestroy(); }

    static List<File> everything() {
        List<File> l = new ArrayList<>(); for (String[] c : OtherActivity.CATS) l.addAll(OtherActivity.files(new File(OtherActivity.ROOT + c[0])));
        l.addAll(downloads()); return l;
    }
    static List<File> downloads() {
        List<File> l = new ArrayList<>(); File sd = Environment.getExternalStorageDirectory(); for (String d : new String[]{"Download", "Documents", "Music", "Audio"}) l.addAll(OtherActivity.files(new File(sd, d)));
        return l;
    }
    /** Groups of files with exactly the same content, oldest first inside each. Only reads files whose size repeats. */
    static List<List<File>> find(List<File> fs, java.util.function.BooleanSupplier stop) {
        Map<Long, List<File>> bySize = new HashMap<>(); for (File f : fs) { long n = f.length(); if (n > 0) bySize.computeIfAbsent(n, x -> new ArrayList<>()).add(f); }
        List<List<File>> out = new ArrayList<>();
        for (List<File> g : bySize.values()) { if (g.size() < 2) continue; Map<String, List<File>> same = new HashMap<>();
            for (File f : g) { if (stop.getAsBoolean()) return out; String h = hash(f); if (h != null) same.computeIfAbsent(h, x -> new ArrayList<>()).add(f); }
            for (List<File> s : same.values()) if (s.size() > 1) { s.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified())); out.add(s); } }
        out.sort((a, b) -> Long.compare(b.get(0).length() * (b.size() - 1), a.get(0).length() * (a.size() - 1)));
        return out;
    }
    private static String hash(File f) {
        try (InputStream in = new FileInputStream(f)) { java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256"); byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n);
            return new java.math.BigInteger(1, md.digest()).toString(16); } catch (Exception e) { return null; }
    }
    private void scan() {
        new Thread(() -> { List<List<File>> g = find(everything(), () -> stop);
            runOnUiThread(() -> { if (stop) return; groups = g; sel.clear(); for (List<File> x : g) sel.addAll(x.subList(1, x.size())); build(); }); }).start();
    }
    private void build() {
        col.removeAllViews(); col.addView(largeTitle("Archivos repetidos"));
        if (groups == null) { col.addView(text(status, 15, MUTED, false), lp(-1, -2, 8)); return; }
        if (groups.isEmpty()) { col.addView(text("No hay copias: cada archivo está una sola vez.", 15, MUTED, false), lp(-1, -2, 8)); return; }
        col.addView(text("Mismo contenido exacto, aunque cambie el nombre o la carpeta. Se queda la copia más antigua; toca un archivo para cambiarlo.", 13, MUTED, false), lp(-1, -2, 4));
        long s = 0; for (File f : sel) s += f.length();
        TextView del = button(sel.isEmpty() ? "Nada elegido" : "Borrar " + sel.size() + (sel.size() == 1 ? " copia · " : " copias · ") + Media.mb(s), sel.isEmpty() ? 0xffd9d8e3 : RED, 0xffffffff);
        if (!sel.isEmpty()) del.setOnClickListener(v -> confirm()); col.addView(del, lp(-1, -2, 14));
        TextView all = chip(sel.isEmpty() ? "Elegir todas las copias" : "Quitar selección", CARD, FG); all.setElevation(dp(1));
        all.setOnClickListener(v -> { if (sel.isEmpty()) for (List<File> g : groups) sel.addAll(g.subList(1, g.size())); else sel.clear(); build(); }); col.addView(all, lp(-2, -2, 10));
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM yyyy", new Locale("es")); String sd = Environment.getExternalStorageDirectory() + "/";
        int shown = Math.min(MAX, groups.size());
        for (int i = 0; i < shown; i++) { List<File> g = groups.get(i);
            LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setBackground(round(CARD, 18)); card.setElevation(dp(1)); card.setPadding(dp(12), dp(10), dp(12), dp(10)); col.addView(card, lp(-1, -2, 10));
            card.addView(text(g.size() + " iguales · " + size(g.get(0).length()) + " cada uno", 12, MUTED, true));
            for (File f : g) { boolean go = sel.contains(f);
                LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, dp(8), 0, dp(4));
                r.addView(preview(f), new LinearLayout.LayoutParams(dp(44), dp(44)));
                LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(10), 0, dp(8), 0);
                TextView nm = text(f.getName(), 14, go ? MUTED : FG, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); tx.addView(nm);
                String dir = String.valueOf(f.getParent()).replace(OtherActivity.ROOT, "").replace(sd, "").replace("/Sent", " · enviados").replace("/Private", " · privados");
                tx.addView(text(dir + " · " + df.format(new Date(f.lastModified())), 12, MUTED, false)); r.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                TextView st = text(go ? "Se borra" : "Se queda", 12, go ? RED : GREEN, true); st.setPadding(dp(10), dp(5), dp(10), dp(5)); st.setBackground(round(go ? RED2 : GREEN2, 99)); r.addView(st);
                r.setOnClickListener(v -> { if (!sel.remove(f)) sel.add(f); build(); }); card.addView(r); } }
        if (groups.size() > shown) col.addView(text("Mostrando los " + shown + " grupos más pesados de " + groups.size() + ". El botón de borrar incluye también los demás.", 13, MUTED, false), lp(-1, -2, 12));
        col.addView(text("Toca la miniatura para abrir el archivo.", 13, MUTED, false), lp(-1, -2, 12));
    }
    private static String size(long b) { return b >= 1 << 20 ? Media.mb(b) : Math.max(1, b >> 10) + " KB"; }
    private View preview(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT); FrameLayout c = new FrameLayout(this); c.setBackground(round(0xfff0f0f6, 10)); c.setClipToOutline(true);
        TextView e = text(n.endsWith(".pdf") ? "📕" : n.matches(".*\\.(opus|mp3|m4a|ogg|aac|wav|amr)") ? "🎵" : n.endsWith(".apk") ? "📦" : "📄", 20, FG, false); e.setGravity(Gravity.CENTER); c.addView(e, new FrameLayout.LayoutParams(-1, -1));
        if (n.matches(".*\\.(webp|jpe?g|png|gif|heic|mp4|3gp|mov)")) { ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); c.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            POOL.execute(() -> { android.graphics.Bitmap b = OtherActivity.thumbOf(f, dp(44)); if (b != null) runOnUiThread(() -> { iv.setImageBitmap(b); e.setVisibility(View.GONE); }); }); }
        c.setOnClickListener(v -> { try { Uri u = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, getContentResolver().getType(u)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); } catch (Exception x) { Toast.makeText(this, "No hay app para abrirlo", Toast.LENGTH_SHORT).show(); } });
        return c;
    }
    private void confirm() {
        int lost = 0; for (List<File> g : groups) if (sel.containsAll(g)) lost++;
        new AlertDialog.Builder(this).setTitle("¿Mandar " + sel.size() + " a la papelera?")
            .setMessage("Se pueden restaurar durante 30 días." + (lost > 0 ? "\n\n⚠ De " + lost + (lost == 1 ? " archivo" : " archivos") + " elegiste todas las copias: no quedará ninguna." : "\nDe cada archivo queda al menos una copia."))
            .setPositiveButton("A la papelera", (d, w) -> delete()).setNegativeButton("Cancelar", null).show();
    }
    private void delete() {
        Set<File> go = new HashSet<>(sel); List<List<File>> gs = groups; groups = null; status = "Moviendo a la papelera…"; build();
        new Thread(() -> { int skip = 0; List<File> move = new ArrayList<>(); Map<File, Long> size = new HashMap<>();
            for (List<File> g : gs) { boolean all = go.containsAll(g), safe = all; // the copy that stays must still be there
                for (File f : g) if (!go.contains(f) && f.exists()) safe = true;
                for (File f : g) { if (!go.contains(f)) continue; if (!safe) { skip++; continue; } move.add(f); size.put(f, f.length()); } }
            List<File> gone = Bin.putFiles(this, move); long fr = 0; for (File f : gone) fr += size.get(f); int n = gone.size(); skip += move.size() - n;
            android.content.SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", p.getLong("freed", 0) + fr).apply(); long b = fr; int k = n, s = skip;
            runOnUiThread(() -> { Toast.makeText(this, k + " a la papelera · " + Media.mb(b) + (s > 0 ? " · " + s + " sin tocar" : ""), Toast.LENGTH_LONG).show(); if (stop) return; status = "Buscando archivos repetidos…"; build(); scan(); }); }).start();
    }
}
