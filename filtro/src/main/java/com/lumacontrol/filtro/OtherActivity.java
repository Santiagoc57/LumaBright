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
        col.addView(text("Busca, filtra por tipo y limpia lo que no son fotos. Lo que borres queda 30 días en la Papelera.", 13, MUTED, false), lp(-1, -2, 4));
        LinearLayout g0 = group(); col.addView(g0, lp(-1, -2, 16));
        row(g0, "⧉", 0xff10a36a, "Archivos repetidos", "Documentos, audios, Descargas…", () -> startActivity(new Intent(this, DupFilesActivity.class)));
        row(g0, "🗂", ACC, "Todos los archivos", "PDF, Excel, zip, psd…", () -> go(FilesActivity.ALL));
        row(g0, "🃏", 0xff2a7bff, "Una por una", "Borra o conserva", () -> startActivity(new Intent(this, FilesActivity.class).putExtra("cat", FilesActivity.ALL).putExtra("one", true)));
        row(g0, "⬇", 0xff30b0c7, "Descargas", null, () -> go(FilesActivity.DOWNLOADS));
        LinearLayout g = group(); col.addView(g, lp(-1, -2, 16));
        TextView total = text("", 15, FG, true); col.addView(total, lp(-1, -2, 12));
        new Thread(() -> {
            long all = 0; List<Object[]> rows = new ArrayList<>();
            for (String[] c : CATS) { List<File> fs = files(new File(ROOT + c[0])); long s = 0; for (File f : fs) s += f.length(); all += s; rows.add(new Object[]{c, fs, s}); }
            long a = all;
            runOnUiThread(() -> {
                for (Object[] r : rows) { String[] c = (String[]) r[0]; @SuppressWarnings("unchecked") List<File> fs = (List<File>) r[1]; long s = (long) r[2];
                    row(g, c[2], android.graphics.Color.parseColor(c[3]), c[1], fs.size() + " · " + Media.mb(s), () -> go(Arrays.asList(CATS).indexOf(c))); }
                total.setText("Total: " + Media.mb(a));
            });
        }).start();
    }
    private void go(int cat) { startActivity(new Intent(this, FilesActivity.class).putExtra("cat", cat)); }
    static android.graphics.Bitmap thumbOf(File f, int px) {
        try {
            if (FilesActivity.type(f.getName()).equals("Videos")) return android.media.ThumbnailUtils.createVideoThumbnail(f, new android.util.Size(px, px), null);
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f), (d, i, s) -> { d.setTargetSize(px, px * i.getSize().getHeight() / Math.max(1, i.getSize().getWidth())); });
        } catch (Exception e) { return null; }
    }
    static List<File> files(File d) {
        List<File> out = new ArrayList<>(); File[] fs = d.listFiles(); if (fs == null) return out;
        for (File f : fs) { if (f.isDirectory()) out.addAll(files(f)); else if (!f.getName().startsWith(".")) out.add(f); }
        return out;
    }
}
