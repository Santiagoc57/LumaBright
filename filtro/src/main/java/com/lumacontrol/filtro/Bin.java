package com.lumacontrol.filtro;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import org.json.*;
import java.io.*;
import java.util.*;

/**
 * Luma Clean's own trash: files are moved (instant, same storage) to /LumaFiltro/.papelera (hidden from galleries)
 * and kept 30 days, so WhatsApp can't wipe them and they can be restored to the exact same place.
 */
class Bin {
    static final long KEEP = 30L * 86400_000;
    static File dir() { File d = new File(Environment.getExternalStorageDirectory(), "LumaFiltro/.papelera"); d.mkdirs(); try { new File(d, ".nomedia").createNewFile(); } catch (IOException ignored) {} return d; }
    static boolean usable() { return Environment.isExternalStorageManager(); }
    private static File index() { return new File(dir(), "index.json"); }
    private static synchronized JSONObject read() {
        try (FileInputStream in = new FileInputStream(index())) { return new JSONObject(new String(in.readAllBytes(), "UTF-8")); } catch (Exception e) { return new JSONObject(); }
    }
    /** Written aside and swapped in, so closing the app halfway never leaves a broken list. */
    private static synchronized boolean write(JSONObject o) {
        File t = new File(dir(), "index.tmp"); try (FileWriter w = new FileWriter(t)) { w.write(o.toString()); } catch (IOException e) { return false; }
        return t.renameTo(index());
    }

    /** Moves the originals into the bin. Returns those moved. */
    static synchronized List<Media.Item> put(Context c, List<Media.Item> items) {
        JSONObject idx = read(); List<Media.Item> ok = new ArrayList<>(); List<String> scan = new ArrayList<>();
        for (int from = 0; from < items.size(); from += 100) { // first on the list, then moved: a file is never in the trash without being listed
            List<Media.Item> part = items.subList(from, Math.min(items.size(), from + 100)); List<String> keys = new ArrayList<>();
            for (Media.Item it : part) { File src = new File(Environment.getExternalStorageDirectory(), it.path + it.name); String key = System.currentTimeMillis() + "_" + it.id + "_" + it.name; keys.add(key);
                try { idx.put(key, new JSONObject().put("orig", src.getAbsolutePath()).put("t", System.currentTimeMillis()).put("video", it.video).put("date", it.date).put("size", it.size).put("chat", it.chat == null ? "" : it.chat).put("id", it.id)); } catch (JSONException ignored) {} }
            if (!write(idx)) break;
            for (int i = 0; i < part.size(); i++) { Media.Item it = part.get(i); File src = new File(Environment.getExternalStorageDirectory(), it.path + it.name);
                if (src.renameTo(new File(dir(), keys.get(i)))) { scan.add(src.getAbsolutePath()); ok.add(it); } else idx.remove(keys.get(i)); }
        }
        write(idx);
        if (!scan.isEmpty()) MediaScannerConnection.scanFile(c, scan.toArray(new String[0]), null, null); // drops the gallery entries
        return ok;
    }
    /** Same trash for documents, audios, stickers… Returns those moved. */
    static List<File> putFiles(Context c, List<File> fs) {
        String sd = Environment.getExternalStorageDirectory().getPath() + "/"; Map<Media.Item, File> m = new IdentityHashMap<>(); List<Media.Item> l = new ArrayList<>();
        for (File f : fs) { if (!f.getPath().startsWith(sd)) continue; Media.Item it = new Media.Item(); it.name = f.getName(); it.path = f.getParent().substring(sd.length() - 1).substring(1) + "/"; it.id = idOf(f);
            it.size = f.length(); it.date = f.lastModified(); it.video = FilesActivity.type(it.name).equals("Videos"); m.put(it, f); l.add(it); }
        List<File> ok = new ArrayList<>(); for (Media.Item it : put(c, l)) ok.add(m.get(it)); return ok;
    }
    private static long idOf(File f) { return (f.getPath().hashCode() & 0xffffffffL) | 1L << 40; }
    /** Undo of putFiles for one file: the newest one that left from that exact place. */
    static synchronized boolean back(Context c, File f) {
        JSONObject idx = read(); String key = null; long at = -1;
        for (Iterator<String> k = idx.keys(); k.hasNext(); ) { String x = k.next(); JSONObject o = idx.optJSONObject(x); if (o != null && o.optLong("t") > at && f.getPath().equals(o.optString("orig"))) { key = x; at = o.optLong("t"); } }
        if (key == null || f.exists() || !new File(dir(), key).renameTo(f)) return false;
        idx.remove(key); write(idx); MediaScannerConnection.scanFile(c, new String[]{f.getPath()}, null, null); return true;
    }
    /** Name it had before the trash (keys are time_id_name). */
    static String original(String key) { return key.replaceFirst("^\\d+_-?\\d+_", ""); }
    static synchronized List<Media.Item> list() {
        JSONObject idx = read(); List<Media.Item> out = new ArrayList<>(); File home = dir(); String[] fs = home.list(); Set<String> here = fs == null ? null : new HashSet<>(Arrays.asList(fs)); boolean dirty = adopt(idx, fs); // the folder read once: asking file by file took seconds with thousands
        for (Iterator<String> k = idx.keys(); k.hasNext(); ) {
            String key = k.next(); JSONObject o = idx.optJSONObject(key); File f = new File(home, key); // not dir(): it touches the disk twice each time
            if (o == null || (here == null || !here.contains(key)) && !f.exists()) { k.remove(); dirty = true; continue; }
            long exp = o.optLong("t") + KEEP;
            if (exp < System.currentTimeMillis()) { f.delete(); k.remove(); dirty = true; continue; }
            Media.Item it = new Media.Item(); it.id = o.optLong("id", key.hashCode()); it.name = key; it.path = ""; it.uri = Uri.fromFile(f);
            it.video = o.optBoolean("video"); it.date = o.optLong("date"); it.size = o.optLong("size"); it.expires = exp; it.chat = o.optString("chat", null); it.binKey = key; it.taken = Media.taken(original(key), it.date); // the photo's own day, for «Fecha»
            out.add(it);
        }
        if (dirty) write(idx);
        out.sort((a, b) -> Long.compare(a.expires, b.expires));
        return out;
    }
    private static final java.util.regex.Pattern KEY = java.util.regex.Pattern.compile("^\\d+_(-?\\d+)_(.+)$");
    /** Files in the trash folder that the list forgot (the app was closed while moving them): back on the list, 30 full days from now. */
    private static boolean adopt(JSONObject idx, String[] fs) {
        if (fs == null) return false; boolean any = false; String wa = Environment.getExternalStorageDirectory() + "/Android/media/com.whatsapp/WhatsApp/Media/";
        for (String n : fs) { if (idx.has(n)) continue; java.util.regex.Matcher m = KEY.matcher(n); if (!m.matches()) continue; File f = new File(dir(), n); String was = m.group(2), ty = FilesActivity.type(was);
            boolean video = ty.equals("Videos"), fromWa = was.matches("(IMG|VID)-\\d{8}-WA.*");
            String to = fromWa ? wa + (video ? "WhatsApp Video/" : "WhatsApp Images/") : Environment.getExternalStorageDirectory() + (ty.equals("Imágenes") || video ? "/Pictures/Restauradas/" : "/Download/Restaurados/");
            try { idx.put(n, new JSONObject().put("orig", to + was).put("t", System.currentTimeMillis()).put("video", video).put("date", f.lastModified()).put("size", f.length()).put("chat", "").put("id", Long.parseLong(m.group(1)))); any = true; } catch (Exception ignored) {} }
        return any;
    }
    static synchronized int restore(Context c, List<Media.Item> items) {
        JSONObject idx = read(); int n = 0; List<String> scan = new ArrayList<>();
        for (Media.Item it : items) { JSONObject o = idx.optJSONObject(it.binKey); if (o == null) continue;
            File dst = new File(o.optString("orig")); dst.getParentFile().mkdirs(); if (dst.exists()) dst = new File(dst.getParentFile(), System.currentTimeMillis() + "_" + dst.getName());
            if (new File(dir(), it.binKey).renameTo(dst)) { idx.remove(it.binKey); scan.add(dst.getAbsolutePath()); n++; } }
        write(idx);
        if (!scan.isEmpty()) MediaScannerConnection.scanFile(c, scan.toArray(new String[0]), null, null);
        return n;
    }
    static synchronized int purge(List<Media.Item> items) {
        JSONObject idx = read(); int n = 0;
        for (Media.Item it : items) { if (new File(dir(), it.binKey).delete()) n++; idx.remove(it.binKey); }
        write(idx); return n;
    }
}
