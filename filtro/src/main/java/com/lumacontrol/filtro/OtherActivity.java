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
    @Override protected void onResume() { super.onResume(); build(); }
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
                    row(g, c[2], android.graphics.Color.parseColor(c[3]), c[1], fs.size() + " · " + Media.mb(s), () -> clean(c[1], fs)); }
                total.setText("Total: " + Media.mb(a));
            });
        }).start();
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
