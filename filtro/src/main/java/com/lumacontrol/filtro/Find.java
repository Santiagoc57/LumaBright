package com.lumacontrol.filtro;

import android.content.Context;
import java.util.*;

/**
 * The one search engine every screen uses (Buscar, Limpieza, Ver todas, Papelera, Una por una):
 * meaning (EmbeddingGemma on the phone) + exact words (text in the photo, labels, chat, file name), in one order.
 * The active search is shared: what you search in one screen follows you to the others until you clear it.
 */
class Find {
    static volatile String q = "";
    static class Result { final List<Media.Item> items = new ArrayList<>(); final Set<String> exact = new HashSet<>(); final Map<String, Integer> conf = new HashMap<>(); boolean meaning; }
    static final String[] LEVELS = {"Exacta", "Normal", "Amplia"};
    static int precision(Context c) { return Media.prefs(c).getInt("prec", 1); }
    static void setPrecision(Context c, int p) { Media.prefs(c).edit().putInt("prec", p).apply(); }
    private static String lastQ = ""; private static float[] lastV, generic;

    static boolean active() { return q.trim().length() > 1; }
    static boolean smart(Context c) { return Meaning.ready(c) && Meaning.count(c) > 0; }
    /** Blocking: call off the main thread. */
    static Result run(Context c, List<Media.Item> l, String query) {
        Result r = new Result(); String s = query == null ? "" : query.trim();
        if (s.length() < 2) { r.items.addAll(l); return r; }
        String[] words = Ai.plain(s).split("\\s+");
        Map<String, Float> sem = Collections.emptyMap(), base = Collections.emptyMap();
        if (smart(c)) try {
            float[] v; synchronized (Find.class) { if (!s.equals(lastQ)) { lastV = Meaning.text(c, s); lastQ = s; } v = lastV; }
            sem = Meaning.scores(c, l, v); r.meaning = true;
            float[] g; synchronized (Find.class) { if (generic == null) generic = Meaning.text(c, "una foto cualquiera"); g = generic; }
            base = Meaning.scores(c, l, g);
        } catch (Throwable e) { Meaning.error = String.valueOf(e.getMessage()); }
        // How far above the crowd a photo must be: fixed per level, so «no cats» gives (almost) nothing instead of «the least bad».
        float best = -9; double sum = 0, sq = 0; for (float f : sem.values()) { best = Math.max(best, f); sum += f; sq += f * f; }
        int n = Math.max(1, sem.size()); float mean = (float) (sum / n), sd = (float) Math.sqrt(Math.max(1e-6, sq / n - (sum / n) * (sum / n)));
        int p = precision(c); float[] drop = {0.05f, 0.10f, 0.16f}, zmin = {2.8f, 2.0f, 1.3f};
        float cut = Math.max(best - drop[p], mean + zmin[p] * sd);
        List<Object[]> hits = new ArrayList<>(); int i = 0;
        for (Media.Item it : l) {
            String t = Ai.searchable(c, it); if (t == null) t = "";
            t += " " + Ai.plain((it.chat == null ? "" : it.chat) + " " + (it.name == null ? "" : it.name));
            boolean exact = true; for (String w : words) if (!t.contains(w)) { exact = false; break; }
            Float m = sem.get(it.key());
            Float g0 = base.get(it.key());
            boolean close = m != null && m >= cut && (g0 == null || m - g0 >= new float[]{0.04f, 0.025f, 0.01f}[p]); // must look more like the words than like «any photo»
            if (m != null) { float z = (m - mean) / sd; r.conf.put(it.key(), z >= 3.2f ? 3 : z >= 2.2f ? 2 : 1); }
            if (!exact && !close) { i++; continue; }
            if (exact) r.exact.add(it.key());
            hits.add(new Object[]{it, (m == null ? 0 : m) + (exact ? 0.2f : 0), i++});
        }
        if (r.meaning) hits.sort((a, b) -> Float.compare((float) b[1], (float) a[1]));
        for (Object[] h : hits) r.items.add((Media.Item) h[0]);
        return r;
    }
}
