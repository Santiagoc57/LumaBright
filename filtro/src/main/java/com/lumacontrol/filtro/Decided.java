package com.lumacontrol.filtro;

import android.content.*;
import android.net.Uri;
import org.json.*;
import java.util.*;

/**
 * What you already decided one by one and hasn't been moved yet: written down at every swipe, so closing the app loses nothing.
 * TRASH: goes to the trash. KEPT: its copy is complete and the WhatsApp original goes to the trash. Nothing here comes up as pending.
 */
class Decided {
    static final int TRASH = -1, KEPT = 1;
    private static LinkedHashMap<String, Object[]> all; // key → {item, kind}

    private static Map<String, Object[]> map(Context c) {
        if (all != null) return all; all = new LinkedHashMap<>();
        try { JSONArray a = new JSONArray(Media.prefs(c).getString("decided", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Media.Item it = new Media.Item(); it.id = o.getLong("id"); it.uri = Uri.parse(o.getString("u")); it.video = o.optBoolean("v"); it.size = o.optLong("s"); it.date = o.optLong("d"); it.taken = o.optLong("t"); it.name = o.getString("n"); it.path = o.getString("p"); it.chat = o.isNull("c") ? null : o.optString("c");
                int k = o.getInt("k"); all.put(it.key(), new Object[]{it, k}); if (k == KEPT) synchronized (Media.MOVED) { Media.MOVED.add(it.key()); } }
        } catch (Exception ignored) {}
        return all;
    }
    private static void save(Context c) {
        JSONArray a = new JSONArray(); for (Object[] x : all.values()) { Media.Item it = (Media.Item) x[0];
            try { a.put(new JSONObject().put("id", it.id).put("u", String.valueOf(it.uri)).put("v", it.video).put("s", it.size).put("d", it.date).put("t", it.taken).put("n", String.valueOf(it.name)).put("p", it.path == null ? "" : it.path).put("c", it.chat == null ? JSONObject.NULL : it.chat).put("k", x[1])); } catch (JSONException ignored) {} }
        Media.prefs(c).edit().putString("decided", a.toString()).apply();
    }
    static synchronized void add(Context c, Media.Item it, int kind) { map(c).put(it.key(), new Object[]{it, kind}); save(c); }
    /** kind 0: whatever it was. */
    static synchronized void remove(Context c, Collection<Media.Item> l, int kind) { boolean any = false; for (Media.Item it : l) { Object[] x = map(c).get(it.key()); if (x != null && (kind == 0 || (int) x[1] == kind)) { all.remove(it.key()); any = true; } } if (any) save(c); }
    static synchronized Set<String> keys(Context c) { return new HashSet<>(map(c).keySet()); }
    static synchronized List<Media.Item> list(Context c, int kind) { List<Media.Item> l = new ArrayList<>(); for (Object[] x : map(c).values()) if (kind == 0 || (int) x[1] == kind) l.add((Media.Item) x[0]); return l; }
    /** Reads it again from what was written down (tests). */
    static synchronized void forget() { all = null; }

    /** Moves everything without a screen (only with our own trash). Returns {to the trash, bytes}. */
    static long[] settle(Context c) {
        List<Media.Item> l = list(c, 0); if (l.isEmpty() || !Bin.usable()) return new long[2];
        long[] r = Media.trashedNow(c, Bin.put(c, l)); remove(c, l, 0); return r;
    }
}
