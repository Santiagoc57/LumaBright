package com.lumacontrol.filtro;

import android.content.*;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Size;
import java.io.*;
import java.util.*;

/** WhatsApp photos/videos/GIFs received (not sent, not stickers), what was already decided, keep = copy to a folder Google Photos backs up. */
class Media {
    static final String KEEP_DIR = "Pictures/WhatsApp guardadas";
    /** Saved copies whose WhatsApp original is then sent to the trash (move, not copy). Not counted as "freed"/"trashed". */
    static final Set<String> MOVED = new HashSet<>();
    static class Item {
        long id; Uri uri; boolean video; long size, date, taken; String name, path, chat, binKey; long expires;
        String key() { return String.valueOf(id); }
        boolean wa() { return path == null || path.contains("com.whatsapp"); }
    }
    /** Where to look: 0 WhatsApp · 1 phone camera / screenshots / downloads · 2 both. */
    static int source(Context c) { return prefs(c).getInt("source", 0); }
    static final String[] SOURCES = {"WhatsApp", "Cámara", "Todo el teléfono"};
    /** Real day of a WhatsApp file from its name (IMG-20240512-WA0001.jpg); the file date is when it was copied. */
    private static final java.util.regex.Pattern DAY = java.util.regex.Pattern.compile("(20\\d{2})(\\d{2})(\\d{2})");
    static long taken(String name, long fallback) {
        if (name == null) return fallback;
        java.util.regex.Matcher m = DAY.matcher(name); if (!m.find()) return fallback;
        int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
        if (mo < 1 || mo > 12 || d < 1 || d > 31) return fallback;
        java.util.Calendar c = java.util.Calendar.getInstance(); c.set(y, mo - 1, d, 12, 0, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        long t = c.getTimeInMillis(); return t > fallback + 86400_000L ? fallback : t;
    }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("filtro", Context.MODE_PRIVATE); }

    /** Received WhatsApp media not yet decided, newest first (or oldest first). */
    static final String NO_CHAT = "Antes de activar álbumes";
    /** Chats chosen as "today's albums" (empty = all). */
    static Set<String> albums(Context c) { Set<String> o = new HashSet<>(); for (String x : prefs(c).getStringSet("albums", new HashSet<>())) o.add(album(x)); return o; }
    private static String album(String x) { switch (x) { case "Antes de activar álbumes": return NO_CHAT; default: return x; } } // chosen in either language
    static List<Item> pending(Context c, boolean oldestFirst) {
        Set<String> want = albums(c);
        List<Item> all = pendingAll(c, oldestFirst);
        if (want.isEmpty()) return all;
        List<Item> out = new ArrayList<>(); for (Item it : all) if (want.contains(it.chat)) out.add(it);
        return out;
    }
    static List<Item> pendingAll(Context c, boolean oldestFirst) {
        Set<String> done = new HashSet<>(done(c)); done.addAll(Decided.keys(c));
        List<Item> out = new ArrayList<>();
        Uri files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        String sel = "(" + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ?)"
            + " AND " + MediaStore.Files.FileColumns.RELATIVE_PATH + " NOT LIKE ? AND " + MediaStore.Files.FileColumns.RELATIVE_PATH + " NOT LIKE ?"
            + " AND (" + MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (1,3) OR (" + MediaStore.Files.FileColumns.MEDIA_TYPE + " = 0 AND (" + MediaStore.Files.FileColumns.MIME_TYPE + " LIKE 'image/%' OR " + MediaStore.Files.FileColumns.MIME_TYPE + " LIKE 'video/%')))";
        String base = "Android/media/com.whatsapp/WhatsApp/Media/";
        String[] args = {base + "WhatsApp Images/%", base + "WhatsApp Video/%", base + "WhatsApp Animated Gifs/%", "%/.no-excluir/%", "%/.no-excluir/%"}; // Private (chats hidden from the gallery) and Sent (what you sent) are included
        int src = source(c);
        if (src == 1) { args = new String[]{"DCIM/%", "Pictures/Screenshots/%", "Download/%", "Pictures/WhatsApp guardadas/%", "Pictures/.thumbnails/%"}; }
        else if (src == 2) { sel = sel.replace(" OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ?)", " OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? OR " + MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ?)");
            args = new String[]{base + "WhatsApp Images/%", base + "WhatsApp Video/%", base + "WhatsApp Animated Gifs/%", "DCIM/%", "Pictures/Screenshots/%", "Download/%", "%/.no-excluir/%", "Pictures/WhatsApp guardadas/%"}; }
        String[] cols = {MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.RELATIVE_PATH, MediaStore.Files.FileColumns.MIME_TYPE};
        try (Cursor k = c.getContentResolver().query(files, cols, sel, args, MediaStore.Files.FileColumns.DATE_ADDED + (oldestFirst ? " ASC" : " DESC"))) {
            if (k != null) while (k.moveToNext()) {
                Item it = new Item(); it.id = k.getLong(0); int mt = k.getInt(1); String mime = String.valueOf(k.getString(6));
                it.video = mt == 3 || mime.startsWith("video/"); it.size = k.getLong(2); it.date = k.getLong(3) * 1000; it.name = k.getString(4); it.path = k.getString(5); it.taken = taken(it.name, it.date);
                if (done.contains(it.key())) continue;
                String ch = ImportActivity.map(c).get(it.name); if (ch == null) ch = Senders.chatFor(c, it.date); it.chat = ch == null ? NO_CHAT : ch;
                // Private folder (.nomedia) isn't in the gallery index → read the file directly
                it.uri = mt == 0 ? Uri.fromFile(new File(android.os.Environment.getExternalStorageDirectory(), it.path + it.name))
                    : ContentUris.withAppendedId(it.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id);
                out.add(it);
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** WhatsApp media currently in the system trash (recoverable). */
    static List<Item> trashed(Context c) {
        List<Item> out = new ArrayList<>();
        android.os.Bundle q = new android.os.Bundle();
        q.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (1,3)");
        q.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, new String[]{"Android/media/com.whatsapp/WhatsApp/Media/%"});
        q.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY);
        q.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, MediaStore.Files.FileColumns.DATE_EXPIRES + " ASC");
        String[] cols = {MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE, MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.RELATIVE_PATH, MediaStore.Files.FileColumns.DATE_EXPIRES};
        try (Cursor k = c.getContentResolver().query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), cols, q, null)) {
            if (k != null) while (k.moveToNext()) {
                Item it = new Item(); it.id = k.getLong(0); it.video = k.getInt(1) == 3; it.size = k.getLong(2); it.date = k.getLong(3) * 1000; it.name = k.getString(4); it.path = k.getString(5); it.taken = taken(it.name, it.date);
                it.expires = k.getLong(6) * 1000;
                it.uri = ContentUris.withAppendedId(it.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, it.id);
                out.add(it);
            }
        } catch (Exception ignored) {}
        return out;
    }

    // Decisions are stored in a small file (thousands of ids).
    private static Set<String> doneCache;
    static synchronized Set<String> done(Context c) {
        if (doneCache != null) return doneCache;
        doneCache = new HashSet<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "done.txt")))) { String l; while ((l = r.readLine()) != null) doneCache.add(l.trim()); } catch (IOException ignored) {}
        return doneCache;
    }
    static List<Item> doneFilter(Context c, List<Item> l) { Set<String> d = done(c); List<Item> o = new ArrayList<>(); for (Item it : l) if (d.contains(it.key())) o.add(it); return o; }
    static synchronized void markDone(Context c, Collection<Item> items, boolean on) {
        Set<String> d = done(c);
        for (Item it : items) { if (on) d.add(it.key()); else d.remove(it.key()); }
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "done.txt"))) { for (String s : d) w.write(s + "\n"); } catch (IOException ignored) {}
    }

    /** What is really in «WhatsApp guardadas» right now: name → sizes. Asked every time, so a copy you deleted later stops counting. */
    static Map<String, Set<Long>> savedCopies(Context c) {
        Map<String, Set<Long>> m = new HashMap<>();
        try (Cursor k = c.getContentResolver().query(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), new String[]{MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE},
                MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND " + MediaStore.MediaColumns.IS_PENDING + " = 0", new String[]{KEEP_DIR + "/%"}, null)) {
            if (k != null) while (k.moveToNext()) if (k.getString(0) != null && k.getLong(1) > 0) m.computeIfAbsent(plainName(k.getString(0)), x -> new HashSet<>()).add(k.getLong(1));
        } catch (Exception ignored) {}
        return m;
    }
    /** Originals you sent to the trash right after handing them to Google Fotos. */
    static Set<String> toPhotos(Context c) { return new HashSet<>(prefs(c).getStringSet("toPhotos", new HashSet<>())); }
    static void toPhotos(Context c, Collection<Item> l) { Set<String> s = toPhotos(c); for (Item it : l) s.add(it.key()); prefs(c).edit().putStringSet("toPhotos", s).apply(); }
    /** Android adds « (1)» when the name was taken. */
    static String plainName(String n) { return n.replaceFirst(" \\(\\d+\\)(\\.[^.]+)$", "$1").toLowerCase(Locale.ROOT); }
    /** Photos must be the same size as the copy; videos may have been compressed on the way. */
    static boolean hasCopy(Map<String, Set<Long>> saved, String name, long size, boolean video) { Set<Long> z = saved.get(plainName(name)); return z != null && (video || z.contains(size)); }

    /** Copies any photo / video into a folder of the phone (it shows up in the gallery). */
    static boolean copyTo(Context c, Item it, String rel) {
        ContentResolver cr = c.getContentResolver(); ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, it.name); v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel); v.put(MediaStore.MediaColumns.DATE_TAKEN, it.date); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri dst = cr.insert(it.video ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        if (dst == null) return false;
        try (InputStream in = cr.openInputStream(it.uri); OutputStream out = cr.openOutputStream(dst)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
        catch (Exception e) { cr.delete(dst, null, null); return false; }
        ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0); cr.update(dst, done, null, null); return true;
    }
    /** Moves files (all-files access) to another folder of the phone, e.g. Pictures/Enviados. */
    static int moveTo(Context c, List<Item> items, String rel) {
        if (!Environment.isExternalStorageManager()) return 0;
        File dir = new File(Environment.getExternalStorageDirectory(), rel); dir.mkdirs(); int ok = 0; List<String> scan = new ArrayList<>();
        for (Item it : items) { File src = new File(Environment.getExternalStorageDirectory(), it.path + it.name), dst = new File(dir, it.name);
            if (dst.exists()) dst = new File(dir, System.currentTimeMillis() + "_" + it.name);
            if (src.renameTo(dst)) { ok++; scan.add(src.getAbsolutePath()); scan.add(dst.getAbsolutePath()); } }
        if (!scan.isEmpty()) android.media.MediaScannerConnection.scanFile(c, scan.toArray(new String[0]), null, null);
        markDone(c, items, true); return ok;
    }
    /** Copies to Pictures/WhatsApp guardadas (Google Photos backs that folder up once you turn it on). */
    static boolean keep(Context c, Item it) { return keep(c, it, KEEP_DIR); }
    static boolean keep(Context c, Item it, String dir) {
        if (!it.wa()) { Tally.add(c, 0, 1, 0); Learn.record(c, it, Ai.KEEP); return true; } // already in the gallery (and Google Photos): just mark it reviewed
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, it.name);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir);
        v.put(MediaStore.MediaColumns.DATE_TAKEN, it.date);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri col = it.video ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri dst = cr.insert(col, v);
        if (dst == null) return false;
        File small = it.video && prefs(c).getBoolean("compress", true) && it.size > 8_000_000 ? Compress.to720(c, it.uri) : null;
        try (InputStream in = small != null ? new FileInputStream(small) : cr.openInputStream(it.uri); OutputStream out = cr.openOutputStream(dst)) {
            copyWhole(in, out, small != null ? small.length() : new File(Environment.getExternalStorageDirectory(), it.path + it.name).length());
        } catch (Exception e) { cr.delete(dst, null, null); return false; }
        finally { if (small != null) small.delete(); }
        v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0); cr.update(dst, v, null, null);
        Tally.add(c, 0, 1, 0); COPIES.put(it.key(), dst);
        synchronized (MOVED) { MOVED.add(it.key()); }
        Learn.record(c, it, Ai.KEEP);
        return true;
    }
    private static final Map<String, Uri> COPIES = new java.util.concurrent.ConcurrentHashMap<>();
    /** Undo of keep: takes away the copy just made (only while the original is still in its place) and the photo is pending again. */
    static void unkeep(Context c, Item it) {
        synchronized (MOVED) { MOVED.remove(it.key()); }
        Uri u = COPIES.remove(it.key()); if (u != null && it.path != null && new File(Environment.getExternalStorageDirectory(), it.path + it.name).exists()) try { c.getContentResolver().delete(u, null, null); } catch (Exception ignored) {}
        Tally.add(c, 0, -1, 0); markDone(c, Collections.singletonList(it), false);
    }
    /** Accounts for what just went to the trash. Originals of saved copies don't count as freed. Returns {to the trash, bytes}. */
    static long[] trashedNow(Context c, List<Item> l) {
        long freed = 0; int junk = 0; for (Item it : l) { boolean moved; synchronized (MOVED) { moved = MOVED.remove(it.key()); } COPIES.remove(it.key()); if (!moved) { freed += it.size; junk++; Learn.record(c, it, Ai.TRASH); } }
        markDone(c, l, true); Tally.add(c, junk, 0, freed); return new long[]{junk, freed};
    }
    /** Copies and makes sure it is all there (full = 0: size unknown). */
    static void copyWhole(InputStream in, OutputStream out, long full) throws IOException {
        byte[] b = new byte[64 * 1024]; int n; long sum = 0; while ((n = in.read(b)) > 0) { out.write(b, 0, n); sum += n; } if (sum == 0 || (full > 0 && sum != full)) throw new IOException("incomplete copy");
    }
    static Bitmap thumb(Context c, Item it, int px) {
        try {
            if ("file".equals(it.uri.getScheme())) {
                File f = new File(it.uri.getPath());
                if (it.video) return android.media.ThumbnailUtils.createVideoThumbnail(f, new Size(px, px), null);
                return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f), (d, i, s) -> { d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE); int m = Math.max(i.getSize().getWidth(), i.getSize().getHeight()); if (m > px) d.setTargetSampleSize(Math.max(1, m / px)); });
            }
            return c.getContentResolver().loadThumbnail(it.uri, new Size(px, px), null);
        } catch (Exception e) { return null; }
    }
    static String mb(long bytes) { return bytes >= 1 << 30 ? String.format(Locale.getDefault(), "%.1f GB", bytes / 1073741824.0) : String.format(Locale.getDefault(), "%.0f MB", bytes / 1048576.0); }
}
