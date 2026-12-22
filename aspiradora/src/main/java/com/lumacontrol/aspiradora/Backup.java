package com.lumacontrol.aspiradora;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Backup file, like the other Luma apps: settings, token, zones, walls, schedules, history, battery notebook and the drawn map. */
final class Backup {
    static final String[] FILES = {"robot", "bateria"};

    static String write(Context c) throws Exception {
        JSONObject prefs = new JSONObject();
        for (String f : FILES) {
            JSONObject o = new JSONObject();
            for (Map.Entry<String, ?> e : c.getSharedPreferences(f, Context.MODE_PRIVATE).getAll().entrySet()) {
                Object v = e.getValue(); JSONObject t = new JSONObject();
                if (v instanceof Boolean) t.put("b", v); else if (v instanceof Integer) t.put("i", v); else if (v instanceof Long) t.put("l", v);
                else if (v instanceof Float) t.put("f", ((Float) v).doubleValue()); else if (v instanceof String) t.put("s", v);
                else if (v instanceof java.util.Set) t.put("set", new JSONArray((java.util.Set<?>) v)); else continue;
                o.put(e.getKey(), t);
            }
            prefs.put(f, o);
        }
        Trail.of(c).save();
        File map = new File(c.getFilesDir(), "mapa.json");
        JSONObject root = new JSONObject().put("luma", 1).put("app", "aspiradora").put("made", System.currentTimeMillis()).put("prefs", prefs);
        if (map.exists()) root.put("mapa", new String(Files.readAllBytes(map.toPath()), StandardCharsets.UTF_8));
        return root.toString(1);
    }

    /** Returns a short line of what came back. Throws with a message for the person. */
    static String read(Context c, String text) throws Exception {
        JSONObject root;
        try { root = new JSONObject(text); } catch (Exception e) { throw new Exception("Ese archivo no es una copia de Luma, o está dañado"); }
        if (root.optInt("luma") < 1) throw new Exception("Ese archivo no es una copia de Luma");
        if (!"aspiradora".equals(root.optString("app"))) throw new Exception("Esa copia es de otra app de Luma");
        JSONObject prefs = root.getJSONObject("prefs");
        for (String f : FILES) {
            JSONObject o = prefs.optJSONObject(f); if (o == null) continue;
            SharedPreferences.Editor ed = c.getSharedPreferences(f, Context.MODE_PRIVATE).edit().clear();
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String k = i.next(); JSONObject t = o.getJSONObject(k);
                if (t.has("b")) ed.putBoolean(k, t.getBoolean("b")); else if (t.has("i")) ed.putInt(k, t.getInt("i"));
                else if (t.has("l")) ed.putLong(k, t.getLong("l")); else if (t.has("f")) ed.putFloat(k, (float) t.getDouble("f"));
                else if (t.has("s")) ed.putString(k, t.getString("s"));
                else if (t.has("set")) { java.util.Set<String> s = new java.util.HashSet<>(); JSONArray a = t.getJSONArray("set"); for (int n = 0; n < a.length(); n++) s.add(a.getString(n)); ed.putStringSet(k, s); }
            }
            ed.apply();
        }
        if (root.has("mapa")) {
            Files.write(new File(c.getFilesDir(), "mapa.json").toPath(), root.getString("mapa").getBytes(StandardCharsets.UTF_8));
            Trail.reload(c);
        }
        Sched.arm(c);
        return Home.zones(c).length() + " zonas, " + Sched.all(c).length() + " programaciones y " + Home.history(c).length() + " limpiezas";
    }
}
