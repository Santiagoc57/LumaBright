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
 * Exported «Sin archivos» (big chats), the .txt only says «<Multimedia omitido>» with the minute it was sent: each one is
 * matched to the WhatsApp file saved that minute (same day in its name, closest time). Name matches always win.
 */
public class ImportActivity extends Ui {
    static final Pattern FILE = Pattern.compile("((?:IMG|VID|PTT|AUD|STK|DOC)-\\d{8}-WA\\d+\\.\\w+)");
    /** "17/12/26, 4:19 p. m. - Ana: <Multimedia omitido>" · "[17/12/2026, 16:19:05] Ana: …" · "12/17/26, 4:19 PM - …" */
    static final Pattern WHEN = Pattern.compile("^[\\u200E\\u200F]?\\[?(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{2,4}),?\\s+(\\d{1,2}):(\\d{2})(?::\\d{2})?[\\s\\u202F\\u00A0]*([aApP])?");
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
            String chat = null; Set<String> files = new HashSet<>(); List<int[]> omitted = new ArrayList<>();
            for (Uri u : uris) {
                String name = name(u);
                try {
                    if (name.endsWith(".txt")) { chat = chatName(name, chat); read(getContentResolver().openInputStream(u), files, omitted); }
                    else if (name.endsWith(".zip")) try (ZipInputStream z = new ZipInputStream(getContentResolver().openInputStream(u))) {
                        ZipEntry e; while ((e = z.getNextEntry()) != null) if (e.getName().endsWith(".txt")) { chat = chatName(e.getName(), chat); read(z, files, omitted); } }
                } catch (Exception ignored) {}
            }
            if (subject != null) { String c = subject.replaceAll("(?i).*chat de whatsapp con ", "").replaceAll("(?i).*whatsapp chat with ", "").trim(); if (!c.isEmpty()) chat = c; }
            String fc = chat == null ? "Chat importado" : chat;
            if (!files.isEmpty()) save(this, files, fc, true);
            Set<String> timed = omitted.isEmpty() ? new HashSet<>() : byTime(this, omitted, files);
            if (!timed.isEmpty()) save(this, timed, fc, false);
            int n = files.size() + timed.size(), nt = timed.size();
            if (Media.prefs(this).getBoolean("autoRun", false)) { Media.prefs(this).edit().putLong("lastImport", System.currentTimeMillis()).apply(); runOnUiThread(this::finish); return; }
            runOnUiThread(() -> {
                t.setText(n > 0 ? "Álbum «" + fc + "»" : "No encontré fotos");
                s.setText(n > 0 ? n + " archivos de este chat" + (nt > 0 ? " (" + nt + " reconocidos por la hora)" : "") + ". Ya aparece en «Álbumes por chat»."
                    : omitted.isEmpty() ? "Al exportar el chat elige «Incluir archivos», si no WhatsApp no dice qué fotos son."
                    : "No encontré en el teléfono archivos guardados a la misma hora que las fotos de este chat.");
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
    private static void read(InputStream in, Set<String> out, List<int[]> omitted) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8")); String l;
        while ((l = r.readLine()) != null) {
            Matcher m = FILE.matcher(l); boolean named = false; while (m.find()) { out.add(m.group(1)); named = true; }
            String low = l.toLowerCase(Locale.ROOT);
            if (named || !(low.contains("omitid") || low.contains("omitted"))) continue;
            Matcher w = WHEN.matcher(l); if (!w.find()) continue;
            String ap = w.group(6);
            omitted.add(new int[]{Integer.parseInt(w.group(1)), Integer.parseInt(w.group(2)), Integer.parseInt(w.group(3)), Integer.parseInt(w.group(4)), Integer.parseInt(w.group(5)),
                ap == null ? 0 : Character.toLowerCase(ap.charAt(0)) == 'p' ? 2 : 1});
        }
    }
    private static final Pattern DAY8 = Pattern.compile("-(\\d{8})-WA");
    /** «<Multimedia omitido>» lines → the WhatsApp files saved in that minute (same day in the name, not already in an album). */
    static Set<String> byTime(Context c, List<int[]> raw, Set<String> named) {
        // Day/month order: anything over 12 decides it; otherwise day first (Spanish).
        boolean mdy = false; for (int[] e : raw) { if (e[0] > 12) { mdy = false; break; } if (e[1] > 12) mdy = true; }
        Map<Long, Integer> perMinute = new TreeMap<>(); Map<Long, String> dayOf = new HashMap<>();
        Calendar cal = Calendar.getInstance(); long lo = Long.MAX_VALUE, hi = 0;
        for (int[] e : raw) {
            int d = mdy ? e[1] : e[0], mo = mdy ? e[0] : e[1], y = e[2] < 100 ? 2000 + e[2] : e[2], h = e[3];
            if (e[5] == 2 && h < 12) h += 12; else if (e[5] == 1 && h == 12) h = 0;
            if (mo < 1 || mo > 12 || d < 1 || d > 31 || h > 23) continue;
            cal.clear(); cal.set(y, mo - 1, d, h, e[4], 0); long t = cal.getTimeInMillis();
            perMinute.merge(t, 1, Integer::sum); dayOf.put(t, String.format(Locale.ROOT, "%04d%02d%02d", y, mo, d));
            lo = Math.min(lo, t); hi = Math.max(hi, t);
        }
        Set<String> out = new HashSet<>(); if (perMinute.isEmpty()) return out;
        // WhatsApp media saved around those minutes. Files copied from another phone lost their time: use the original
        // one from files/wa_times.tsv (name → time on the old phone) when we have it.
        Map<String, Long> orig = origTimes(c);
        List<String> names = new ArrayList<>(); List<Long> times = new ArrayList<>();
        android.net.Uri files = android.provider.MediaStore.Files.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL);
        String rp = android.provider.MediaStore.Files.FileColumns.RELATIVE_PATH, da = android.provider.MediaStore.Files.FileColumns.DATE_ADDED;
        try (Cursor k = c.getContentResolver().query(files, new String[]{android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME, da},
                rp + " LIKE ?", new String[]{"Android/media/com.whatsapp/WhatsApp/Media/%"}, null)) {
            if (k != null) while (k.moveToNext()) {
                String nm = k.getString(0); Long o = nm == null ? null : orig.get(nm); long t = o != null ? o : k.getLong(1) * 1000;
                if (t < lo - 120_000 || t > hi + 300_000) continue;
                names.add(nm); times.add(t);
            }
        } catch (Exception ignored) {}
        Map<String, String> known = map(c);
        for (Map.Entry<Long, Integer> e : perMinute.entrySet()) {
            long t = e.getKey(), mid = t + 30_000; String day = dayOf.get(e.getKey());
            List<Integer> cand = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                long ft = times.get(i); if (ft < t - 60_000 || ft > t + 180_000) continue;
                String nm = names.get(i); if (nm == null || named.contains(nm) || out.contains(nm) || known.containsKey(nm)) continue;
                Matcher dm = DAY8.matcher(nm); if (!dm.find() || !dm.group(1).equals(day)) continue;
                cand.add(i);
            }
            cand.sort((a, b) -> Long.compare(Math.abs(times.get(a) - mid), Math.abs(times.get(b) - mid)));
            for (int i = 0; i < Math.min(e.getValue(), cand.size()); i++) out.add(names.get(cand.get(i)));
        }
        return out;
    }
    /** files/wa_times.tsv: "IMG-…-WA0001.jpg<TAB>epoch ms" with each file's time on the phone it came from. */
    private static Map<String, Long> orig; private static long origStamp = -1;
    static synchronized Map<String, Long> origTimes(Context c) {
        long stamp = new File(c.getFilesDir(), "wa_times.tsv").lastModified();
        if (orig != null && stamp == origStamp) return orig;
        orig = new HashMap<>(); origStamp = stamp;
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "wa_times.tsv")))) { String l; while ((l = r.readLine()) != null) { int i = l.indexOf('\t'); if (i > 0) try { orig.put(l.substring(0, i), Long.parseLong(l.substring(i + 1).trim())); } catch (NumberFormatException ignored) {} } } catch (Exception ignored) {}
        return orig;
    }
    // file name → chat
    private static Map<String, String> map;
    static synchronized Map<String, String> map(Context c) {
        if (map != null) return map;
        map = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "imported.tsv")))) { String l; while ((l = r.readLine()) != null) { int i = l.indexOf('\t'); if (i > 0) map.put(l.substring(0, i), l.substring(i + 1)); } } catch (Exception ignored) {}
        return map;
    }
    private static synchronized void save(Context c, Set<String> files, String chat, boolean overwrite) {
        Map<String, String> m = map(c); for (String f : files) if (overwrite || !m.containsKey(f)) m.put(f, chat);
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "imported.tsv"))) { for (Map.Entry<String, String> e : m.entrySet()) w.write(e.getKey() + "\t" + e.getValue() + "\n"); } catch (IOException ignored) {}
    }
}
