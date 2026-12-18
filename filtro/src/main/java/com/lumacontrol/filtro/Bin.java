package com.lumacontrol.filtro;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import org.json.*;
import java.io.*;
import java.util.*;

/**
 * Luma Filtro's own trash: files are moved (instant, same storage) to /LumaFiltro/.papelera (hidden from galleries)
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
    private static synchronized void write(JSONObject o) { try (FileWriter w = new FileWriter(index())) { w.write(o.toString()); } catch (IOException ignored) {} }

    /** Moves the originals into the bin. Returns those moved. */
    static List<Media.Item> put(Context c, List<Media.Item> items) {
        JSONObject idx = read(); List<Media.Item> ok = new ArrayList<>(); List<String> scan = new ArrayList<>();
        for (Media.Item it : items) {
            File src = new File(Environment.getExternalStorageDirectory(), it.path + it.name);
            String key = System.currentTimeMillis() + "_" + it.id + "_" + it.name;
            File dst = new File(dir(), key);
            if (!src.renameTo(dst)) continue;
            try { idx.put(key, new JSONObject().put("orig", src.getAbsolutePath()).put("t", System.currentTimeMillis()).put("video", it.video).put("date", it.date).put("size", it.size).put("chat", it.chat == null ? "" : it.chat).put("id", it.id)); } catch (JSONException ignored) {}
            scan.add(src.getAbsolutePath()); ok.add(it);
        }
        write(idx);
        if (!scan.isEmpty()) MediaScannerConnection.scanFile(c, scan.toArray(new String[0]), null, null); // drops the gallery entries
        return ok;
    }
    /** Same trash for documents, audios, stickers… Returns those moved. */
    static List<File> putFiles(Context c, List<File> fs) {
        String sd = Environment.getExternalStorageDirectory().getPath() + "/"; Map<Media.Item, File> m = new IdentityHashMap<>(); List<Media.Item> l = new ArrayList<>();
        for (File f : fs) { if (!f.getPath().startsWith(sd)) continue; Media.Item it = new Media.Item(); it.name = f.getName(); it.path = f.getParent().substring(sd.length() - 1).substring(1) + "/"; it.id = (f.getPath().hashCode() & 0xffffffffL) | 1L << 40;
            it.size = f.length(); it.date = f.lastModified(); it.video = FilesActivity.type(it.name).equals("Videos"); m.put(it, f); l.add(it); }
        List<File> ok = new ArrayList<>(); for (Media.Item it : put(c, l)) ok.add(m.get(it)); return ok;
    }
    /** Name it had before the trash (keys are time_id_name). */
    static String original(String key) { return key.replaceFirst("^\\d+_-?\\d+_", ""); }
    static List<Media.Item> list() {
        JSONObject idx = read(); List<Media.Item> out = new ArrayList<>(); boolean dirty = false;
        for (Iterator<String> k = idx.keys(); k.hasNext(); ) {
            String key = k.next(); JSONObject o = idx.optJSONObject(key); File f = new File(dir(), key);
            if (o == null || !f.exists()) { k.remove(); dirty = true; continue; }
            long exp = o.optLong("t") + KEEP;
            if (exp < System.currentTimeMillis()) { f.delete(); k.remove(); dirty = true; continue; }
            Media.Item it = new Media.Item(); it.id = o.optLong("id", key.hashCode()); it.name = key; it.path = ""; it.uri = Uri.fromFile(f);
            it.video = o.optBoolean("video"); it.date = o.optLong("date"); it.size = o.optLong("size"); it.expires = exp; it.chat = o.optString("chat", null); it.binKey = key;
            out.add(it);
        }
        if (dirty) write(idx);
        out.sort((a, b) -> Long.compare(a.expires, b.expires));
        return out;
    }
    static int restore(Context c, List<Media.Item> items) {
        JSONObject idx = read(); int n = 0; List<String> scan = new ArrayList<>();
        for (Media.Item it : items) { JSONObject o = idx.optJSONObject(it.binKey); if (o == null) continue;
            File dst = new File(o.optString("orig")); dst.getParentFile().mkdirs();
            if (new File(dir(), it.binKey).renameTo(dst)) { idx.remove(it.binKey); scan.add(dst.getAbsolutePath()); n++; } }
        write(idx);
        if (!scan.isEmpty()) MediaScannerConnection.scanFile(c, scan.toArray(new String[0]), null, null);
        return n;
    }
    static int purge(List<Media.Item> items) {
        JSONObject idx = read(); int n = 0;
        for (Media.Item it : items) { if (new File(dir(), it.binKey).delete()) n++; idx.remove(it.binKey); }
        write(idx); return n;
    }
}
