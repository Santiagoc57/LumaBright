package com.lumacontrol.android;

import java.util.*;
import java.util.function.Predicate;
import org.json.*;

/** The backup file: your options and lists as text, with the name of the app they belong to. Only the format; saving and asking is in Help. */
final class Copia {
    static final int FORMAT = 1, MAX = 4 << 20;
    /** Not a backup, or not one for this app. The message is for the person. */
    static class Bad extends Exception { Bad(String m) { super(m); } }
    final Map<String, Object> values = new HashMap<>();
    long made;

    static String write(String app, long made, Map<String, ?> all, Predicate<String> keep) throws JSONException {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            Object v = e.getValue();
            if (v == null || !keep.test(e.getKey())) continue;
            JSONObject t = new JSONObject();
            if (v instanceof Boolean) t.put("b", v);
            else if (v instanceof Integer) t.put("i", v);
            else if (v instanceof Long) t.put("l", v);
            else if (v instanceof Float) t.put("f", ((Float) v).doubleValue());
            else if (v instanceof String) t.put("s", v);
            else if (v instanceof Set) { JSONArray a = new JSONArray(); for (Object x : (Set<?>) v) a.put(String.valueOf(x)); t.put("set", a); }
            else continue;
            o.put(e.getKey(), t);
        }
        return new JSONObject().put("luma", FORMAT).put("app", app).put("made", made).put("prefs", o).toString(1);
    }

    /** Luma Control already exported before the file said whose it was: without a name it's Control's. */
    static Copia read(String text, String app, Predicate<String> keep) throws Bad {
        try {
            JSONObject root = new JSONObject(text);
            int f = root.optInt("luma");
            if (f < 1) throw new Bad("Ese archivo no es una copia de Luma");
            if (!app.equals(root.optString("app", "control"))) throw new Bad("Esa copia es de otra app de Luma");
            if (f > FORMAT) throw new Bad("Esa copia es de una versión más nueva. Actualiza la app primero");
            Copia c = new Copia();
            c.made = root.optLong("made");
            JSONObject o = root.getJSONObject("prefs");
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next();
                if (!keep.test(k)) continue;
                JSONObject t = o.getJSONObject(k);
                if (t.has("b")) c.values.put(k, t.getBoolean("b"));
                else if (t.has("i")) c.values.put(k, t.getInt("i"));
                else if (t.has("l")) c.values.put(k, t.getLong("l"));
                else if (t.has("f")) c.values.put(k, (float) t.getDouble("f"));
                else if (t.has("s")) c.values.put(k, t.getString("s"));
                else if (t.has("set")) { Set<String> s = new HashSet<>(); JSONArray a = t.getJSONArray("set"); for (int n = 0; n < a.length(); n++) s.add(a.getString(n)); c.values.put(k, s); }
            }
            if (c.values.isEmpty()) throw new Bad("Esa copia está vacía");
            return c;
        } catch (JSONException e) { throw new Bad("Ese archivo no es una copia de Luma, o está dañado"); }
    }

    /** Two lists of things that carry their own number «id»: nothing is lost and nothing appears twice, in order. */
    static String union(Object a, Object b, String id) {
        TreeMap<Long, JSONObject> m = new TreeMap<>();
        for (Object s : new Object[]{a, b}) if (s instanceof String) try { JSONArray l = new JSONArray((String) s); for (int i = 0; i < l.length(); i++) { JSONObject o = l.getJSONObject(i); m.put(o.getLong(id), o); } } catch (JSONException ignored) { }
        JSONArray out = new JSONArray();
        for (JSONObject o : m.values()) out.put(o);
        return out.toString();
    }

    /** How many things a saved list has. */
    static int count(Object list) { if (list instanceof Set) return ((Set<?>) list).size(); try { return list instanceof String ? new JSONArray((String) list).length() : 0; } catch (JSONException e) { return 0; } }
    /** «40 viajes», «1 viaje», or nothing when there are none. */
    static void say(List<String> to, int n, String one, String many) { if (n > 0) to.add(n + " " + (n == 1 ? one : many)); }
    static String join(List<String> l) { return l.size() < 2 ? String.join("", l) : String.join(", ", l.subList(0, l.size() - 1)) + " y " + l.get(l.size() - 1); }
}
