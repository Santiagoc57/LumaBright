package com.lumacontrol.filtro;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * WhatsApp › chat › ⋮ › Más › Exportar chat › Incluir archivos › Luma Filtro.
 * Only the chat's .txt is read: it says which file (IMG-…-WA0001.jpg) came in this chat. The copies WhatsApp attaches are ignored.
 */
public class ImportActivity extends Ui {
    static final Pattern FILE = Pattern.compile("((?:IMG|VID|PTT|AUD|STK|DOC)-\\d{8}-WA\\d+\\.\\w+)");
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER); col.setPadding(dp(28), dp(52), dp(28), dp(40)); col.setBackgroundColor(BG);
        TextView t = largeTitle("Creando álbum…"); col.addView(t);
        TextView s = text("", 16, MUTED, false); col.addView(s, lp(-2, -2, 10));
        TextView ok = button("Listo", ACC, 0xffffffff); ok.setOnClickListener(v -> { startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)); finish(); });
        col.addView(ok, lp(-1, -2, 28)); ok.setVisibility(android.view.View.GONE);
        setContentView(col);
        Intent in = getIntent();
        List<Uri> uris = new ArrayList<>();
        Uri one = in.getParcelableExtra(Intent.EXTRA_STREAM); if (one != null) uris.add(one);
        ArrayList<Uri> many = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (many != null) uris.addAll(many);
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        new Thread(() -> {
            String chat = null; Set<String> files = new HashSet<>();
            for (Uri u : uris) {
                String name = name(u);
                try {
                    if (name.endsWith(".txt")) { chat = chatName(name, chat); read(getContentResolver().openInputStream(u), files); }
                    else if (name.endsWith(".zip")) try (ZipInputStream z = new ZipInputStream(getContentResolver().openInputStream(u))) {
                        ZipEntry e; while ((e = z.getNextEntry()) != null) if (e.getName().endsWith(".txt")) { chat = chatName(e.getName(), chat); read(z, files); } }
                } catch (Exception ignored) {}
            }
            if (subject != null) { String c = subject.replaceAll("(?i).*chat de whatsapp con ", "").replaceAll("(?i).*whatsapp chat with ", "").trim(); if (!c.isEmpty()) chat = c; }
            String fc = chat == null ? "Chat importado" : chat; int n = files.size();
            if (n > 0) save(this, files, fc);
            if (Media.prefs(this).getBoolean("autoRun", false)) { Media.prefs(this).edit().putLong("lastImport", System.currentTimeMillis()).apply(); runOnUiThread(this::finish); return; }
            runOnUiThread(() -> {
                t.setText(n > 0 ? "Álbum «" + fc + "»" : "No encontré fotos");
                s.setText(n > 0 ? n + " archivos de este chat. Ya aparece en «Álbumes por chat»." : "Al exportar el chat elige «Incluir archivos», si no WhatsApp no dice qué fotos son.");
                ok.setVisibility(android.view.View.VISIBLE);
            });
        }).start();
    }
    private String name(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) return c.getString(0); } catch (Exception ignored) {}
        String p = u.getLastPathSegment(); return p == null ? "" : p;
    }
    private static String chatName(String file, String cur) {
        String n = new File(file).getName().replaceAll("\\.txt$", "");
        n = n.replaceAll("(?i)^chat de whatsapp con ", "").replaceAll("(?i)^whatsapp chat with ", "").trim();
        return n.isEmpty() ? cur : n;
    }
    private static void read(InputStream in, Set<String> out) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8")); String l;
        while ((l = r.readLine()) != null) { Matcher m = FILE.matcher(l); while (m.find()) out.add(m.group(1)); }
    }
    // file name → chat
    private static Map<String, String> map;
    static synchronized Map<String, String> map(Context c) {
        if (map != null) return map;
        map = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "imported.tsv")))) { String l; while ((l = r.readLine()) != null) { int i = l.indexOf('\t'); if (i > 0) map.put(l.substring(0, i), l.substring(i + 1)); } } catch (Exception ignored) {}
        return map;
    }
    private static synchronized void save(Context c, Set<String> files, String chat) {
        Map<String, String> m = map(c); for (String f : files) m.put(f, chat);
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "imported.tsv"))) { for (Map.Entry<String, String> e : m.entrySet()) w.write(e.getKey() + "\t" + e.getValue() + "\n"); } catch (IOException ignored) {}
    }
}
