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
    static class Result { final List<Media.Item> items = new ArrayList<>(); final Set<String> exact = new HashSet<>(); boolean meaning; }
    private static String lastQ = ""; private static float[] lastV;

    static boolean active() { return q.trim().length() > 1; }
    static boolean smart(Context c) { return Meaning.ready(c) && Meaning.count(c) > 0; }
    /** Blocking: call off the main thread. */
    static Result run(Context c, List<Media.Item> l, String query) {
        Result r = new Result(); String s = query == null ? "" : query.trim();
        if (s.length() < 2) { r.items.addAll(l); return r; }
        String[] words = Ai.plain(s).split("\\s+");
        Map<String, Float> sem = Collections.emptyMap();
        if (smart(c)) try {
            float[] v; synchronized (Find.class) { if (!s.equals(lastQ)) { lastV = Meaning.text(c, s); lastQ = s; } v = lastV; }
            sem = Meaning.scores(c, l, v); r.meaning = true;
        } catch (Throwable e) { Meaning.error = String.valueOf(e.getMessage()); }
        float best = -9; for (float f : sem.values()) best = Math.max(best, f);
        List<Object[]> hits = new ArrayList<>(); int i = 0;
        for (Media.Item it : l) {
            String t = Ai.searchable(c, it); if (t == null) t = "";
            t += " " + Ai.plain((it.chat == null ? "" : it.chat) + " " + (it.name == null ? "" : it.name));
            boolean exact = true; for (String w : words) if (!t.contains(w)) { exact = false; break; }
            Float m = sem.get(it.key());
            boolean close = m != null && m >= best - 0.12f;
            if (!exact && !close) { i++; continue; }
            if (exact) r.exact.add(it.key());
            hits.add(new Object[]{it, (m == null ? 0 : m) + (exact ? 0.2f : 0), i++});
        }
        if (r.meaning) hits.sort((a, b) -> Float.compare((float) b[1], (float) a[1]));
        for (Object[] h : hits) r.items.add((Media.Item) h[0]);
        return r;
    }
}
