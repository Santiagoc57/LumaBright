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
        LinearLayout g0 = group(); col.addView(g0, lp(-1, -2, 16));
        row(g0, "⧉", 0xff10a36a, "Archivos repetidos", "Documentos, audios, Descargas…", () -> startActivity(new Intent(this, DupFilesActivity.class)));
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
        cur = c; query = ""; curFiles = new ArrayList<>(fs); curFiles.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified())); sel.clear(); copies = new HashSet<>(); list();
        new Thread(() -> { Set<File> x = new HashSet<>(); for (List<File> g : DupFilesActivity.find(new ArrayList<>(fs), () -> cur != c)) x.addAll(g.subList(1, g.size()));
            runOnUiThread(() -> { if (cur == c && !x.isEmpty()) { copies = x; list(); } }); }).start();
    }
    private boolean visual() { return cur[0].contains("Stickers") || cur[0].contains("Gifs") || cur[0].contains("Video"); }
    private Set<File> copies = new HashSet<>();
    /** Suggested junk: exact copies (same content), installers, and old stuff by type. */
    private Map<File, String> suggest() {
        Map<File, String> out = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        List<File> oldestFirst = new ArrayList<>(curFiles); oldestFirst.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : oldestFirst) {
            String n = f.getName().toLowerCase(Locale.ROOT); long age = (now - f.lastModified()) / 86400_000L;
            if (copies.contains(f)) out.put(f, "Duplicado");
            else if (n.endsWith(".apk") || n.endsWith(".exe") || n.endsWith(".xapk")) out.put(f, "Instalador");
            else if (cur[0].contains("Voice") && age > 90) out.put(f, "Nota de voz de hace " + age / 30 + " meses");
            else if (cur[0].contains("Stickers") && age > 60) out.put(f, "Sticker viejo");
            else if (cur[0].contains("Gifs") && age > 30) out.put(f, "GIF viejo");
            else if (cur[0].contains("Audio") && age > 180) out.put(f, "Audio viejo");
            else if (cur[0].contains("Documents") && age > 365 && f.length() > 1_000_000) out.put(f, "Documento pesado de hace más de un año");
        }
        return out;
    }
    private String query = ""; private volatile int readDone, readTotal; private volatile boolean reading;
    private boolean docs() { return cur[0].contains("Documents"); }
    private boolean audio() { return cur[0].contains("Audio") || cur[0].contains("Voice"); }
    /** Reads the text of the documents in the background (once; cached). */
    private void readDocs() {
        if (!docs() || reading) return; List<File> todo = new ArrayList<>(); for (File f : curFiles) if (DocText.readable(f) && DocText.cached(this, f) == null) todo.add(f);
        if (todo.isEmpty()) return; reading = true; readTotal = todo.size(); readDone = 0; String[] my = cur;
        new Thread(() -> { for (File f : todo) { if (cur != my) break; DocText.get(this, f); readDone++; if (readDone % 3 == 0) runOnUiThread(() -> { if (cur == my && query.isEmpty()) list(); }); }
            DocText.save(this); reading = false; runOnUiThread(() -> { if (cur == my) list(); }); }).start();
    }
    private List<File> visible() {
        if (query.length() < 2) return curFiles; String q = Ai.plain(query); List<File> o = new ArrayList<>();
        for (File f : curFiles) { String t = Ai.plain(f.getName() + " " + (DocText.cached(this, f) == null ? "" : DocText.cached(this, f))); boolean all = true; for (String w : q.split("\\s+")) if (!t.contains(w)) { all = false; break; } if (all) o.add(f); }
        return o;
    }
    private void list() {
        col.removeAllViews();
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.BOTTOM); top.addView(largeTitle(cur[1]));
        long tot = 0; for (File f : curFiles) tot += f.length();
        TextView cnt = display(curFiles.size() + " · " + Media.mb(tot), 15, MUTED, 700); cnt.setPadding(dp(10), dp(4), dp(10), dp(5)); cnt.setBackground(round(0xffe9e8f2, 99));
        LinearLayout.LayoutParams cpl = new LinearLayout.LayoutParams(-2, -2); cpl.leftMargin = dp(10); cpl.bottomMargin = dp(4); top.addView(cnt, cpl); col.addView(top);
        if (reading) col.addView(text("📖 Leyendo el texto de los documentos: " + readDone + " de " + readTotal, 13, ACC, true), lp(-1, -2, 6));
        EditText q = new EditText(this); q.setHint(docs() ? "🔍 Buscar dentro de los documentos: nombre, número, frase…" : "🔍 Buscar por nombre"); q.setSingleLine(true); q.setTextSize(15);
        q.setTextColor(FG); q.setHintTextColor(MUTED); q.setBackground(round(0xffe9e8f2, 99)); q.setPadding(dp(16), dp(10), dp(16), dp(10)); q.setText(query); q.setSelection(query.length());
        q.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence s, int a, int b2, int c) {} public void onTextChanged(CharSequence s, int a, int b2, int c) {}
            public void afterTextChanged(android.text.Editable e) { query = e.toString().trim(); col.removeCallbacks(relist); col.postDelayed(relist, 400); } });
        col.addView(q, lp(-1, -2, 10)); if (!query.isEmpty()) q.requestFocus();
        Map<File, String> sug = suggest();
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false); LinearLayout chips = new LinearLayout(this); hs.addView(chips);
        long sb = 0; for (File f : sug.keySet()) sb += f.length();
        TextView ai = chip("✨ Sugerir basura · " + sug.size() + " · " + Media.mb(sb), ACC2, ACC); ai.setOnClickListener(v -> { sel.clear(); sel.addAll(sug.keySet()); list(); }); chips.addView(ai);
        TextView age = chip("Por antigüedad", CARD, FG); age.setElevation(dp(1)); age.setOnClickListener(v -> clean(cur[1], curFiles));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2); cl.leftMargin = dp(8); chips.addView(age, cl);
        TextView none = chip(sel.isEmpty() ? "Elegir todo" : "Quitar selección", CARD, FG); none.setElevation(dp(1));
        none.setOnClickListener(v -> { if (sel.isEmpty()) sel.addAll(visible()); else sel.clear(); list(); }); LinearLayout.LayoutParams cl2 = new LinearLayout.LayoutParams(-2, -2); cl2.leftMargin = dp(8); chips.addView(none, cl2);
        col.addView(hs, lp(-1, -2, 12));
        if (!sel.isEmpty()) {
            long s = 0; for (File f : sel) s += f.length();
            LinearLayout acts = new LinearLayout(this);
            TextView del = button("Borrar " + sel.size() + " · " + Media.mb(s), RED, 0xffffffff);
            del.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("¿Borrar " + sel.size() + " para siempre?").setMessage("No pasan por la papelera.")
                .setPositiveButton("Borrar", (d, w) -> { long fr = 0; int n = 0; for (File f : new ArrayList<>(sel)) { long z = f.length(); if (f.delete()) { fr += z; n++; curFiles.remove(f); } }
                    android.content.SharedPreferences p = Media.prefs(this); p.edit().putLong("freed", p.getLong("freed", 0) + fr).apply();
                    Toast.makeText(this, n + " borrados · " + Media.mb(fr), Toast.LENGTH_SHORT).show(); sel.clear(); list(); })
                .setNegativeButton("Cancelar", null).show());
            acts.addView(del, new LinearLayout.LayoutParams(0, -2, 1));
            TextView send = button("↗ Enviar", 0xffdcf8e6, 0xff1fa855); send.setOnClickListener(v -> send(new ArrayList<>(sel)));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2); sl.leftMargin = dp(8); acts.addView(send, sl);
            col.addView(acts, lp(-1, -2, 12));
        }
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d MMM yyyy", new Locale("es"));
        List<File> vis = visible(); int shown = Math.min(vis.size(), 400);
        int per = visual() ? 4 : docs() ? 2 : 1, size = cellSize(per, 16); LinearLayout row = null;
        for (int i = 0; i < shown; i++) {
            File f = vis.get(i); boolean on = sel.contains(f); String why = sug.get(f);
            if (i % per == 0) { row = new LinearLayout(this); col.addView(row, lp(-1, -2, i == 0 ? 14 : 8)); }
            View card;
            if (visual()) {
                FrameLayout c = new FrameLayout(this); c.setBackground(round(0xffe4e4ec, 12)); c.setClipToOutline(true);
                ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); c.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                POOL.execute(() -> { android.graphics.Bitmap b = thumbOf(f, size); if (b != null) runOnUiThread(() -> iv.setImageBitmap(b)); });
                iv.setAlpha(on ? 0.5f : 1f); card = c; c.setLayoutParams(new LinearLayout.LayoutParams(size, size));
            } else if (docs()) {
                LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackground(round(CARD, 18)); c.setElevation(dp(1)); c.setClipToOutline(true);
                FrameLayout pv = new FrameLayout(this); pv.setBackgroundColor(0xfff3f3f8);
                String txt = DocText.cached(this, f);
                TextView snip = text(txt == null || txt.isEmpty() ? icon(f) : txt.substring(0, Math.min(220, txt.length())), txt == null || txt.isEmpty() ? 34 : 10.5f, 0xff55555f, false);
                snip.setGravity(txt == null || txt.isEmpty() ? Gravity.CENTER : Gravity.TOP); snip.setPadding(dp(10), dp(8), dp(10), dp(8)); pv.addView(snip, new FrameLayout.LayoutParams(-1, -1));
                ImageView iv = new ImageView(this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP); iv.setScaleType(ImageView.ScaleType.FIT_START); pv.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                if (f.getName().toLowerCase(Locale.ROOT).endsWith(".pdf")) POOL.execute(() -> { android.graphics.Bitmap b = DocText.preview(f, size); if (b != null) runOnUiThread(() -> { iv.setImageBitmap(b); snip.setVisibility(View.GONE); }); });
                c.addView(pv, new LinearLayout.LayoutParams(-1, (int) (size * 1.1f)));
                TextView nm = text(icon(f) + " " + f.getName(), 13, FG, true); nm.setMaxLines(2); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); nm.setPadding(dp(10), dp(8), dp(10), 0); c.addView(nm);
                TextView sb2 = text(Media.mb(f.length()).replace("0 MB", "<1 MB") + " · " + df.format(new Date(f.lastModified())) + (why != null ? " · ✨ " + why : ""), 11.5f, why != null ? RED : MUTED, false);
                sb2.setPadding(dp(10), dp(2), dp(10), dp(10)); c.addView(sb2);
                if (on) { c.setAlpha(0.6f); GradientDrawableHolder.ring(c, ACC, dp(3), dp(18)); }
                card = c; c.setLayoutParams(new LinearLayout.LayoutParams(size, -2));
            } else {
                LinearLayout c = new LinearLayout(this); c.setGravity(Gravity.CENTER_VERTICAL); c.setBackground(round(on ? ACC2 : CARD, 18)); c.setElevation(dp(1)); c.setPadding(dp(12), dp(12), dp(14), dp(12));
                TextView pl = text("▶", 16, 0xffffffff, true); pl.setGravity(Gravity.CENTER); pl.setBackground(round(android.graphics.Color.parseColor(cur[3]), 99));
                pl.setOnClickListener(v -> play(f)); c.addView(pl, new LinearLayout.LayoutParams(dp(42), dp(42)));
                LinearLayout tx = new LinearLayout(this); tx.setOrientation(LinearLayout.VERTICAL); tx.setPadding(dp(12), 0, 0, 0);
                TextView nm = text((on ? "✓ " : "") + f.getName(), 14, FG, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); tx.addView(nm);
                TextView du = text(df.format(new Date(f.lastModified())) + " · " + Media.mb(f.length()).replace("0 MB", "<1 MB") + (why != null ? " · ✨ " + why : ""), 12, why != null ? RED : MUTED, false); tx.addView(du);
                POOL.execute(() -> { String d = DocText.duration(f); if (!d.isEmpty()) runOnUiThread(() -> du.setText("⏱ " + d + " · " + du.getText())); });
                c.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
                card = c; c.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            }
            if (visual() && on) { TextView m = text("✓", 13, 0xffffffff, true); m.setGravity(Gravity.CENTER); m.setBackground(round(ACC, 99)); FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END); ml.topMargin = ml.rightMargin = dp(6); ((FrameLayout) card).addView(m, ml); }
            card.setOnClickListener(v -> { if (!sel.isEmpty()) { if (!sel.remove(f)) sel.add(f); list(); } else play(f); });
            card.setOnLongClickListener(v -> { if (!sel.remove(f)) sel.add(f); v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); list(); return true; });
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) card.getLayoutParams(); if (i % per > 0) l.leftMargin = dp(per == 2 ? 10 : 4); row.addView(card, l);
        }
        if (vis.isEmpty()) col.addView(text(query.isEmpty() ? "Vacío." : "Nada con «" + query + "».", 14, MUTED, false), lp(-1, -2, 14));
        col.addView(text("Toca para " + (docs() ? "abrir" : audio() ? "escuchar" : "ver") + " · mantén presionado para elegir", 13, MUTED, false), lp(-1, -2, 14));
        if (vis.size() > shown) col.addView(text("Mostrando " + shown + " de " + vis.size() + ".", 13, MUTED, false), lp(-1, -2, 6));
        readDocs();
    }
    private final Runnable relist = this::list;
    private void send(List<File> fs) {
        ArrayList<Uri> u = new ArrayList<>(); for (File f : fs) try { u.add(androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".files", f)); } catch (Exception ignored) {}
        if (u.isEmpty()) return;
        Intent i = u.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, u.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        i.setType("*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Enviar " + u.size()).setItems(new String[]{"💬 WhatsApp", "Otras apps…"}, (d, w) -> {
            try { startActivity(w == 0 ? new Intent(i).setPackage("com.whatsapp") : Intent.createChooser(i, "Enviar")); } catch (Exception e) { startActivity(Intent.createChooser(i, "Enviar")); } }).show();
    }
    static class GradientDrawableHolder { static void ring(View v, int color, int w, int r) { android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setColor(0xffffffff); d.setCornerRadius(r); d.setStroke(w, color); v.setBackground(d); } }
    private String icon(File f) {
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".pdf")) return "📕"; if (n.endsWith(".doc") || n.endsWith(".docx")) return "📘"; if (n.endsWith(".xls") || n.endsWith(".xlsx")) return "📗";
        if (n.endsWith(".apk")) return "📦"; if (n.endsWith(".opus") || n.endsWith(".mp3") || n.endsWith(".m4a") || n.endsWith(".ogg")) return "🎵"; return cur[2];
    }
    static android.graphics.Bitmap thumbOf(File f, int px) {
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
