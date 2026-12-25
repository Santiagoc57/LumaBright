package com.lumacontrol.filtro;

import android.content.*;
import org.json.*;
import java.util.*;

/**
 * Chat rules («todo de X se guarda») and learning from your corrections:
 * for each kind of photo («Meme / afiche», «Foto: perro»…) per chat and overall it counts what YOU did.
 * After 3+ decisions with 75 %+ the same way, that becomes the suggestion.
 */
class Learn {
    static final String[] RULES = {"", "keep", "trash", "trashNoFaces"};
    static final String[] RULE_NAMES = {"Sin regla (la IA decide)", "Guardar todo", "Todo es basura", "Basura salvo fotos con personas"};
    static String rule(Context c, String chat) { return chat == null ? "" : Media.prefs(c).getString("rule|" + chat, ""); }
    static void setRule(Context c, String chat, String r) { Media.prefs(c).edit().putString("rule|" + chat, r).apply(); }
    static String ruleName(String r) { for (int i = 0; i < RULES.length; i++) if (RULES[i].equals(r)) return RULE_NAMES[i]; return RULE_NAMES[0]; }

    static String kindKey(String why) {
        String k = why.replaceAll("\\s*[(«“].*$", "").trim();
        if (k.endsWith("personas") || k.equals("Una persona")) return "Personas";
        return k.isEmpty() ? "?" : k;
    }
    private static JSONObject stats;
    private static synchronized JSONObject stats(Context c) {
        if (stats == null) try { stats = new JSONObject(Media.prefs(c).getString("learn", "{}")); } catch (JSONException e) { stats = new JSONObject(); }
        return stats;
    }
    static synchronized void reset(Context c) { stats = new JSONObject(); Meaning.forget(c); Media.prefs(c).edit().remove("learn").apply(); }

    /** You decided: kind = Ai.KEEP or Ai.TRASH. */
    static synchronized void record(Context c, Media.Item it, int kind) {
        Meaning.learn(c, it, kind);
        Ai.Verdict v = Ai.cachedRaw(c, it); if (v == null) return;
        String k = kindKey(v.why);
        try {
            for (String key : new String[]{"*|" + k, (it.chat == null ? "?" : it.chat) + "|" + k}) {
                JSONArray a = stats(c).optJSONArray(key); if (a == null) a = new JSONArray().put(0).put(0);
                a.put(kind == Ai.KEEP ? 0 : 1, a.getInt(kind == Ai.KEEP ? 0 : 1) + 1); stats(c).put(key, a);
            }
            Media.prefs(c).edit().putString("learn", stats(c).toString()).apply();
        } catch (JSONException ignored) {}
    }
    static synchronized int[] counts(Context c, String kind) { JSONArray a = stats(c).optJSONArray("*|" + kind); return a == null ? new int[2] : new int[]{a.optInt(0), a.optInt(1)}; }
    static Ai.Verdict adjust(Context c, Media.Item it, Ai.Verdict v, int faces) {
        String r = rule(c, it.chat);
        if (r.equals("keep")) return new Ai.Verdict(Ai.KEEP, "Regla: todo de " + it.chat + " se guarda");
        if (r.equals("trash")) return new Ai.Verdict(Ai.TRASH, "Regla: " + it.chat + " es basura");
        if (r.equals("trashNoFaces")) return faces > 0 ? new Ai.Verdict(Ai.KEEP, "Regla: personas de " + it.chat) : new Ai.Verdict(Ai.TRASH, "Regla: " + it.chat + " sin personas es basura");
        if (v.why.startsWith("Duplicado") || v.why.startsWith("Tu palabra")) return v;
        String k = kindKey(v.why);
        for (String key : new String[]{(it.chat == null ? "?" : it.chat) + "|" + k, "*|" + k}) {
            JSONArray a; synchronized (Learn.class) { a = stats(c).optJSONArray(key); }
            if (a == null) continue;
            int keep = a.optInt(0), trash = a.optInt(1), n = keep + trash;
            if (n < 3) continue;
            if (keep >= n * 0.75 && v.kind != Ai.KEEP) return new Ai.Verdict(Ai.KEEP, "🧠 Aprendido: «" + k + "» sueles guardarla");
            if (trash >= n * 0.75 && v.kind != Ai.TRASH) return new Ai.Verdict(Ai.TRASH, "🧠 Aprendido: «" + k + "» sueles borrarla");
            if (keep >= n * 0.75 || trash >= n * 0.75) return v;
        }
        return v;
    }
    /** Lines for the criteria screen. */
    static List<String> summary(Context c) {
        List<String> out = new ArrayList<>(); JSONObject s = stats(c);
        for (Iterator<String> i = s.keys(); i.hasNext(); ) { String key = i.next(); JSONArray a = s.optJSONArray(key); if (a == null) continue;
            int keep = a.optInt(0), trash = a.optInt(1), n = keep + trash; if (n < 3) continue;
            String who = key.startsWith("*|") ? "En general" : key.substring(0, key.indexOf('|'));
            String what = key.substring(key.indexOf('|') + 1);
            String dec = keep >= n * 0.75 ? "guardas" : trash >= n * 0.75 ? "borras" : "a veces sí, a veces no";
            out.add(who + " · «" + what + "»: " + dec + " (" + keep + " guardadas, " + trash + " borradas)"); }
        Collections.sort(out); return out;
    }
}
