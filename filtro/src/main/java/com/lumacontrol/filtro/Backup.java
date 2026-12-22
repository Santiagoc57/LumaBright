package com.lumacontrol.filtro;

import android.content.*;
import android.database.Cursor;
import android.provider.MediaStore;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * Everything Luma Clean knows (faces and names, pets, rules, what it learned, the analysis) and, if you want, the vault, in one file locked with your password.
 * Photos outside the vault are not included. On another phone the photos are found again by name and size (see Keys).
 */
class Backup {
    static final int FORMAT = 1;
    private static final String[] AS_IS = {"imported.tsv", "senders.tsv", "wa_times.tsv", "doctext.json", "vec_learn.bin"}, LINES = {"done.txt", "dhash.txt", "vid3.txt", "hq.txt"};
    private static final Object[][] RECORDS = {{"vec.bin", Meaning.DIM * 4}, {"tvec.bin", Meaning.DIM * 4}, {"faces.bin", 8 + Faces.D * 4}, {"pets.bin", -Meaning.DIM * 4}};
    private static final String[] PEOPLE = {"pk_", "pin_", "pex_", "pet_", "fb_"}; private static final Set<String> OTHER = new HashSet<>(Arrays.asList("ruled", "vecFail")), SKIP = new HashSet<>(Arrays.asList("peopleUndo", "rulesReady", "lastBackup", "lastVaultBackup", "restoreMsg", "reviewAt", "othersSay", "toPhotos", "autoRun", "waChats"));
    interface Progress { void at(String s); }
    /** Asks for the fingerprint / PIN again and waits. */
    interface Auth { boolean again(); }
    private static List<String> files() { List<String> l = new ArrayList<>(Arrays.asList(AS_IS)); l.addAll(Arrays.asList(LINES)); for (Object[] r : RECORDS) l.add((String) r[0]); l.add("ai.json"); return l; }
    private static boolean people(String k) { for (String p : PEOPLE) if (k.startsWith(p)) return true; return false; }

    // ---------- save ----------
    /** Returns {photos known, vault items saved, vault items that could not be read}. */
    static int[] write(Context c, OutputStream raw, char[] pass, boolean vault, Auth auth, Progress pr) throws IOException, JSONException {
        Ai.save(c); DocText.save(c); Similar.save(c); int known = 0, ok = 0, bad = 0;
        try (Box.Out box = new Box.Out(raw, pass); ZipOutputStream z = new ZipOutputStream(box)) {
            put(z, "manifest.json", new JSONObject().put("app", "luma-filtro").put("format", FORMAT).put("made", System.currentTimeMillis()).toString().getBytes("UTF-8"));
            pr.at("Guardando tus ajustes, personas y mascotas…"); put(z, "prefs.json", prefs(c).toString().getBytes("UTF-8"));
            StringBuilder ids = new StringBuilder(); for (Map.Entry<String, String> e : library(c).entrySet()) { ids.append(e.getKey()).append('\t').append(e.getValue()).append('\n'); known++; } put(z, "ids.tsv", ids.toString().getBytes("UTF-8"));
            for (String n : files()) { File f = new File(c.getFilesDir(), n); if (!f.exists()) continue; pr.at("Guardando el análisis…"); z.putNextEntry(new ZipEntry("files/" + n)); try (InputStream in = new FileInputStream(f)) { copy(in, z); } z.closeEntry(); }
            if (vault) { List<Vault.Entry> l = Vault.list(c); for (int i = 0; i < l.size(); i++) { Vault.Entry e = l.get(i); pr.at("Bóveda: " + (i + 1) + " de " + l.size()); File d = Vault.dir(c), th = new File(d, e.id + ".th");
                byte[] data, thumb = null; try { data = open(new File(d, e.id + ".bin"), auth); if (th.exists()) thumb = open(th, auth); } catch (Stop s) { throw s; } catch (Throwable t) { bad++; continue; }
                put(z, "vault/" + e.id + ".bin", data); if (thumb != null) put(z, "vault/" + e.id + ".th", thumb); put(z, "vault/" + e.id + ".json", java.nio.file.Files.readAllBytes(new File(d, e.id + ".json").toPath())); ok++; } } // .json last: without it the item doesn't count
        }
        return new int[]{known, ok, bad};
    }
    static class Stop extends IOException { Stop() { super("Hace falta tu huella o PIN para la bóveda"); } }
    private static byte[] open(File f, Auth auth) throws Exception { try { return Vault.decrypt(f); } catch (android.security.keystore.UserNotAuthenticatedException e) { if (!auth.again()) throw new Stop(); return Vault.decrypt(f); } }
    private static void put(ZipOutputStream z, String n, byte[] b) throws IOException { z.putNextEntry(new ZipEntry(n)); z.write(b); z.closeEntry(); }
    private static void copy(InputStream in, OutputStream out) throws IOException { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
    /** Reads the saved file from start to end with the password: a copy you can't open is not a copy. */
    static void check(InputStream raw, char[] pass, int vault) throws IOException {
        int v = 0; boolean prefs = false; try (Box.In b = new Box.In(raw, pass)) { ZipInputStream z = new ZipInputStream(b); for (ZipEntry e; (e = z.getNextEntry()) != null; ) { String n = e.getName(); copy(z, new OutputStream() { public void write(int x) {} public void write(byte[] x, int o, int l) {} }); if (n.equals("prefs.json")) prefs = true; if (n.startsWith("vault/") && n.endsWith(".json")) v++; } b.finish(); }
        if (!prefs || v != vault) throw new Box.Bad("La copia quedó incompleta");
    }
    private static JSONObject prefs(Context c) throws JSONException {
        JSONObject o = new JSONObject(); for (Map.Entry<String, ?> e : Media.prefs(c).getAll().entrySet()) { Object v = e.getValue(); if (SKIP.contains(e.getKey()) || v == null) continue;
            String t = v instanceof Set ? "set" : v instanceof Integer ? "int" : v instanceof Long ? "long" : v instanceof Boolean ? "bool" : v instanceof Float ? "float" : "str"; o.put(e.getKey(), new JSONObject().put("t", t).put("v", v instanceof Set ? new JSONArray((Set<?>) v) : v instanceof Float ? (Object) v.toString() : v)); }
        return o;
    }
    /** Every file Android knows: number → «name|size». */
    static Map<String, String> library(Context c) {
        Map<String, String> m = new LinkedHashMap<>(); try (Cursor k = c.getContentResolver().query(MediaStore.Files.getContentUri("external"), new String[]{"_id", "_display_name", "_size"}, null, null, null)) { if (k != null) while (k.moveToNext()) { String n = k.getString(1); long s = k.getLong(2); if (n != null && s > 0) m.put(k.getString(0), n.replaceAll("[\\t\\r\\n]", " ") + "|" + s); } } return m;
    }

    // ---------- bring back ----------
    private static final java.util.regex.Pattern ITEM = java.util.regex.Pattern.compile("vault/([0-9a-f-]{36})\\.(bin|th|json)");
    /**
     * Reads and checks the whole file first, and only then replaces the analysis (if something fails midway, what was there comes back).
     * The vault only adds. The app must restart afterwards. Returns {photos recognized, photos in the copy, vault items added}.
     */
    static int[] restore(Context c, InputStream raw, char[] pass, Auth auth, Progress pr) throws Exception {
        File st = new File(c.getFilesDir(), "restore_tmp"); wipe(st); st.mkdirs(); int vaultN = 0; List<File> added = new ArrayList<>(); boolean whole = false;
        try {
            Set<String> have = new HashSet<>(), fs = new HashSet<>(files()); for (Vault.Entry e : Vault.list(c)) have.add(e.id); boolean good = false;
            try (Box.In box = new Box.In(raw, pass)) { ZipInputStream z = new ZipInputStream(box);
                for (ZipEntry e; (e = z.getNextEntry()) != null; ) { String n = e.getName(); java.util.regex.Matcher m = ITEM.matcher(n);
                    if (n.equals("manifest.json")) { ByteArrayOutputStream b = new ByteArrayOutputStream(); copy(z, b); JSONObject o = new JSONObject(b.toString("UTF-8")); if (!"luma-filtro".equals(o.optString("app"))) throw new Box.Bad("No es una copia de Luma Clean"); if (o.optInt("format") > FORMAT) throw new Box.Bad("Esta copia es de una versión más nueva: actualiza Luma Clean"); good = true; }
                    else if (n.equals("prefs.json") || n.equals("ids.tsv") || (n.startsWith("files/") && fs.contains(n.substring(6)))) { pr.at("Leyendo la copia…"); try (OutputStream o = new FileOutputStream(new File(st, n.replace("files/", "")))) { copy(z, o); } }
                    else if (m.matches() && !have.contains(m.group(1))) { pr.at("Bóveda: " + (vaultN + 1)); File f = new File(Vault.dir(c), m.group(1) + "." + m.group(2)); added.add(f);
                        if (m.group(2).equals("json")) { try (OutputStream o = new FileOutputStream(f)) { copy(z, o); } vaultN++; }
                        else try { Vault.encrypt(z, f); } catch (android.security.keystore.UserNotAuthenticatedException x) { if (!auth.again()) throw new Stop(); Vault.encrypt(z, f); } }
                }
                box.finish(); }
            if (!good || !new File(st, "prefs.json").exists()) throw new Box.Bad("No es una copia de Luma Clean");
            pr.at("Buscando tus fotos en este celular…"); int[] r = apply(c, st); whole = true; return new int[]{r[0], r[1], vaultN};
        } finally { if (!whole) for (File f : added) f.delete(); wipe(st); }
    }
    private static int[] apply(Context c, File st) throws Exception {
        Map<String, String> was = new HashMap<>(), now = library(c); File idf = new File(st, "ids.tsv");
        if (idf.exists()) for (String l : java.nio.file.Files.readAllLines(idf.toPath())) { int i = l.indexOf('\t'); if (i > 0) was.put(l.substring(0, i), l.substring(i + 1)); }
        JSONObject p = new JSONObject(text(new File(st, "prefs.json"))); Set<String> dear = new HashSet<>(), bin = new HashSet<>();
        for (Iterator<String> i = p.keys(); i.hasNext(); ) { String k = i.next(); JSONObject e = p.getJSONObject(k); if (people(k) && "set".equals(e.optString("t"))) { JSONArray a = e.getJSONArray("v"); for (int j = 0; j < a.length(); j++) dear.add(a.getString(j)); } }
        for (Media.Item it : Bin.list()) bin.add(it.key());
        Keys ks = new Keys(was, now, bin, dear); File out = new File(st, "out"), prev = new File(st, "prev"); out.mkdirs(); prev.mkdirs();
        // 1) everything rewritten aside
        for (String n : AS_IS) { File f = new File(st, n); if (f.exists()) java.nio.file.Files.copy(f.toPath(), new File(out, n).toPath()); }
        for (String n : LINES) { File f = new File(st, n); if (f.exists()) try (InputStream in = new FileInputStream(f); OutputStream o = new FileOutputStream(new File(out, n))) { ks.lines(in, o); } }
        for (Object[] r : RECORDS) { File f = new File(st, (String) r[0]); if (f.exists()) try (InputStream in = new FileInputStream(f); OutputStream o = new FileOutputStream(new File(out, (String) r[0]))) { ks.records(in, o, (int) r[1]); } }
        int total = 0, seen = 0; File ai = new File(st, "ai.json"); if (ai.exists()) { JSONObject a = new JSONObject(text(ai)), b = new JSONObject(); for (Iterator<String> i = a.keys(); i.hasNext(); ) { String k = i.next(), n = ks.apply(k); if (was.containsKey(k)) total++; if (n == null) continue; b.put(n, a.get(k)); if (was.containsKey(k) && !n.startsWith("b")) seen++; }
            try (OutputStream o = new FileOutputStream(new File(out, "ai.json"))) { o.write(b.toString().getBytes("UTF-8")); } }
        // 2) swap, with a way back
        List<String> moved = new ArrayList<>(), placed = new ArrayList<>(); boolean ok = false;
        try {
            for (String n : files()) { File cur = new File(c.getFilesDir(), n); if (cur.exists()) { if (!cur.renameTo(new File(prev, n))) throw new IOException("No se pudo reemplazar " + n); moved.add(n); } File nu = new File(out, n); if (nu.exists()) { if (!nu.renameTo(cur)) throw new IOException("No se pudo escribir " + n); placed.add(n); } }
            SharedPreferences.Editor e = Media.prefs(c).edit().clear();
            for (Iterator<String> i = p.keys(); i.hasNext(); ) { String k = i.next(); if (SKIP.contains(k)) continue; JSONObject o = p.getJSONObject(k);
                switch (o.getString("t")) { case "set": { Set<String> s = new HashSet<>(); JSONArray a = o.getJSONArray("v"); for (int j = 0; j < a.length(); j++) s.add(a.getString(j)); e.putStringSet(k, people(k) || OTHER.contains(k) ? ks.set(s) : s); break; }
                    case "int": e.putInt(k, o.getInt("v")); break; case "long": e.putLong(k, o.getLong("v")); break; case "bool": e.putBoolean(k, o.getBoolean("v")); break; case "float": e.putFloat(k, Float.parseFloat(o.getString("v"))); break; default: e.putString(k, o.getString("v")); } }
            if (!e.commit()) throw new IOException("No se pudieron guardar los ajustes"); ok = true; new File(c.getFilesDir(), "found.json").delete();
        } finally { if (!ok) { for (String n : placed) new File(c.getFilesDir(), n).delete(); for (String n : moved) new File(prev, n).renameTo(new File(c.getFilesDir(), n)); } }
        return new int[]{seen, total};
    }
    private static String text(File f) throws IOException { return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"); }
    private static void wipe(File f) { File[] l = f.listFiles(); if (l != null) for (File x : l) wipe(x); f.delete(); }
    /** Vault items that are in no backup yet. */
    static int vaultAtRisk(Context c) { long t = Media.prefs(c).getLong("lastVaultBackup", 0); int n = 0; for (Vault.Entry e : Vault.list(c)) if (new File(Vault.dir(c), e.id + ".json").lastModified() > t) n++; return n; }
}
