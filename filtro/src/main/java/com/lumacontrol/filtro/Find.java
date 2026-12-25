package com.lumacontrol.filtro;

import android.content.Context;
import java.util.*;
import java.util.regex.*;

/**
 * The one search engine every screen uses: meaning (EmbeddingGemma on the phone, picture + its written text) + exact words
 * (text in the photo, labels, chat, file name), in one order. Understands people, dates, chats and «videos» in the words,
 * and learns from «Sí era / No era».
 */
class Find {
    static volatile String q = "";
    static class Result { final List<Media.Item> items = new ArrayList<>(); final Set<String> exact = new HashSet<>(); final Map<String, Integer> conf = new HashMap<>(); boolean meaning; final List<String> parsed = new ArrayList<>(); }
    static final String[] LEVELS = {"Exacta", "Normal", "Amplia"};
    static int precision(Context c) { return Media.prefs(c).getInt("prec", 1); }
    static void setPrecision(Context c, int p) { Media.prefs(c).edit().putInt("prec", p).apply(); }
    private static final Map<String, float[]> cache = new HashMap<>(); private static float[] generic, genericT;

    static boolean active() { return q.trim().length() > 1; }
    static boolean smart(Context c) { return Meaning.ready(c) && Meaning.count(c) > 0; }
    static Result run(Context c, List<Media.Item> l, String query) { return run(c, l, query, null); }

    private static final String[] MONTHS = {"enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"};
    private static final Set<String> STOP = new HashSet<>(Arrays.asList("de", "del", "en", "la", "el", "los", "las", "con", "y", "a", "mis", "mi", "fotos", "foto", "que", "por", "un", "una"));

    private static final Pattern NOT = Pattern.compile("(?iu)(?:(?:^|[\\s,]+)(?:(?:pero\\s+|y\\s+)?(?:sin|excepto|menos|without|except)|(?:but\\s+|and\\s+)no(?:t)?|(?:pero|y)\\s+(?:que\\s+)?no(?:\\s+(?:haya|tenga|salga|sea|con))?)|\\s*,\\s*no)\\s+"), MINUS = Pattern.compile("(^|\\s)-(\\p{L}[\\p{L}\\p{N}]*)");
    /** «gatos sin carro y perro», «gatos pero no carro», «gatos -carro» → returns «gatos»; what you don't want goes to no. */
    static String split(String q, List<String> no) {
        Matcher m = MINUS.matcher(q); StringBuffer b = new StringBuffer(); while (m.find()) { no.add(m.group(2)); m.appendReplacement(b, " "); } m.appendTail(b); String s = b.toString().trim();
        Matcher n = NOT.matcher(s); if (!n.find()) return s; String yes = s.substring(0, n.start()).trim(), rest = s.substring(n.end());
        for (String x : NOT.matcher(rest).replaceAll(",").split("(?iu)\\s*,\\s*|\\s+(?:y|ni|o|e|and|or|nor)\\s+")) { x = x.trim(); if (x.length() > 1) no.add(x); }
        return yes;
    }

    /** Blocking: call off the main thread. people = name → photo keys (optional). */
    static Result run(Context c, List<Media.Item> all, String query, Map<String, Set<String>> people) {
        Result r = new Result(); String s = query == null ? "" : query.trim();
        if (s.length() < 2) { r.items.addAll(all); return r; }
        // ---- 1) the structured parts: person, date, chat, videos ----
        String p0 = " " + Ai.plain(s).replaceAll("[^\\p{L}\\p{N} ]", " ") + " ";
        List<Media.Item> l = new ArrayList<>(all);
        Map<String, float[]> named = Faces.named(c);
        for (String name : named.keySet()) { String pn = " " + Ai.plain(name) + " "; if (!p0.contains(pn)) continue;
            if (people == null) { Set<String> ks = new HashSet<>(); for (Media.Item it : all) ks.add(it.key()); people = new HashMap<>(); for (Faces.Group g : Faces.groups(c, ks)) if (g.name != null) people.put(g.name, new HashSet<>(g.photos)); }
            Set<String> ks = people.getOrDefault(name, Collections.emptySet()); l.removeIf(it -> !ks.contains(it.key())); p0 = p0.replace(pn, " "); r.parsed.add("👤 " + name); }
        for (String name : pets(c)) { String pn = " " + Ai.plain(name) + " "; if (!p0.contains(pn)) continue;
            Set<String> ks = pet(c, name, l); l.removeIf(it -> !ks.contains(it.key())); p0 = p0.replace(pn, " "); r.parsed.add("🐾 " + name); }
        Set<String> chats = new TreeSet<>((a, b) -> b.length() - a.length() != 0 ? b.length() - a.length() : a.compareTo(b));
        for (Media.Item it : all) if (it.chat != null && !Media.NO_CHAT.equals(it.chat) && it.chat.length() >= 3) chats.add(it.chat);
        for (String ch : chats) { String pc = " " + Ai.plain(ch).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim() + " "; if (pc.trim().length() < 3 || !p0.contains(pc)) continue;
            l.removeIf(it -> !ch.equals(it.chat)); p0 = p0.replace(pc, " "); r.parsed.add("💬 " + ch); break; }
        if (p0.matches(".* videos? .*")) { l.removeIf(it -> !it.video); p0 = p0.replaceAll(" videos? ", " "); r.parsed.add("🎬 videos"); }
        Calendar cal = Calendar.getInstance(); long now = System.currentTimeMillis(); long[] range = null; String when = null;
        Matcher ym = Pattern.compile(" (19|20)(\\d\\d) ").matcher(p0); int year = -1;
        if (ym.find()) { year = Integer.parseInt(ym.group(1) + ym.group(2)); p0 = p0.replace(ym.group(), " "); }
        int month = -1; for (int i = 0; i < 12; i++) if (p0.contains(" " + MONTHS[i] + " ")) { month = i; p0 = p0.replace(" " + MONTHS[i] + " ", " "); break; }
        if (p0.contains(" hoy ")) { range = day(0); when = "hoy"; p0 = p0.replace(" hoy ", " "); }
        else if (p0.contains(" ayer ")) { range = day(-1); when = "ayer"; p0 = p0.replace(" ayer ", " "); }
        else if (p0.contains(" esta semana ")) { range = new long[]{now - 7 * 86400_000L, now + 1}; when = "esta semana"; p0 = p0.replace(" esta semana ", " "); }
        else if (p0.contains(" este mes ")) { cal.set(Calendar.DAY_OF_MONTH, 1); zero(cal); range = new long[]{cal.getTimeInMillis(), now + 1}; when = "este mes"; p0 = p0.replace(" este mes ", " "); }
        else if (p0.contains(" mes pasado ")) { cal.set(Calendar.DAY_OF_MONTH, 1); zero(cal); long e = cal.getTimeInMillis(); cal.add(Calendar.MONTH, -1); range = new long[]{cal.getTimeInMillis(), e}; when = "el mes pasado"; p0 = p0.replace(" mes pasado ", " "); }
        else if (p0.contains(" este ano ")) { year = cal.get(Calendar.YEAR); p0 = p0.replace(" este ano ", " "); }
        else if (p0.contains(" ano pasado ")) { year = cal.get(Calendar.YEAR) - 1; p0 = p0.replace(" ano pasado ", " "); }
        if (range == null && (year > 0 || month >= 0)) {
            Calendar a = Calendar.getInstance(); zero(a); int y = year > 0 ? year : (month > cal.get(Calendar.MONTH) ? cal.get(Calendar.YEAR) - 1 : cal.get(Calendar.YEAR));
            a.set(y, month >= 0 ? month : 0, 1); long from = a.getTimeInMillis(); a.add(month >= 0 ? Calendar.MONTH : Calendar.YEAR, 1);
            range = new long[]{from, a.getTimeInMillis()}; when = (month >= 0 ? MONTHS[month] + " " : "") + y;
        }
        if (range != null) { long[] rg = range; l.removeIf(it -> it.taken < rg[0] || it.taken >= rg[1]); r.parsed.add("📅 " + when); }
        StringBuilder rest = new StringBuilder(); for (String w : p0.trim().split("\\s+")) if (!w.isEmpty() && !STOP.contains(w)) rest.append(rest.length() == 0 ? "" : " ").append(w);
        String sq = r.parsed.isEmpty() ? s : rest.toString();
        if (sq.length() < 2) { l.sort((a, b) -> Long.compare(b.taken, a.taken)); r.items.addAll(l); return r; } // only people / dates / chats: newest first
        if (!r.parsed.isEmpty()) r.parsed.add("«" + sq + "»");

        // ---- 2) meaning: the picture (several phrasings averaged) + its written text ----
        String[] words = Ai.plain(sq).split("\\s+");
        Map<String, Float> sem = Collections.emptyMap(), base = Collections.emptyMap(), tsem = Collections.emptyMap(), tbase = Collections.emptyMap();
        Set<String> pos = feedback(c, sq, true), neg = feedback(c, sq, false);
        if (smart(c)) try {
            float[] v = imageQuery(c, sq), vt = vec(c, sq);
            v = refine(c, v, pos, neg);
            sem = Meaning.scores(c, l, v); r.meaning = true;
            synchronized (Find.class) { if (generic == null) generic = Meaning.phrase(c, "una foto cualquiera"); if (genericT == null) genericT = Meaning.phrase(c, "un texto cualquiera"); }
            base = Meaning.scores(c, l, generic);
            tsem = Meaning.textScores(c, l, vt); tbase = Meaning.textScores(c, l, genericT);
        } catch (Throwable e) { Meaning.error = String.valueOf(e.getMessage()); }
        int p = precision(c); float[] drop = {0.05f, 0.10f, 0.16f}, zmin = {2.8f, 2.0f, 1.3f}, gap = {0.04f, 0.025f, 0.01f};
        float[] si = stats(sem), st = stats(tsem); // best, mean, sd
        float cutI = Math.max(si[0] - drop[p], si[1] + zmin[p] * si[2]), cutT = Math.max(st[0] - drop[p], st[1] + zmin[p] * st[2]);
        List<Object[]> hits = new ArrayList<>(); int i = 0;
        for (Media.Item it : l) {
            String k = it.key(); if (neg.contains(k)) { i++; continue; }
            String t = Ai.searchable(c, it); if (t == null) t = "";
            t += " " + Ai.plain((it.chat == null ? "" : it.chat) + " " + (it.name == null ? "" : it.name));
            boolean exact = true; for (String w : words) if (!t.contains(w)) { exact = false; break; }
            Float m = sem.get(k), g0 = base.get(k), mt = tsem.get(k), gt = tbase.get(k);
            boolean closeI = m != null && m >= cutI && (g0 == null || m - g0 >= gap[p]);
            boolean closeT = mt != null && mt >= cutT && (gt == null || mt - gt >= gap[p]);
            float zi = m == null ? -9 : (m - si[1]) / si[2], zt = mt == null ? -9 : (mt - st[1]) / st[2], z = Math.max(zi, zt);
            if (z > -9) r.conf.put(k, z >= 3.2f ? 3 : z >= 2.2f ? 2 : 1);
            boolean liked = pos.contains(k); if (liked) r.conf.put(k, 3);
            if (!exact && !closeI && !closeT && !liked) { i++; continue; }
            if (exact) r.exact.add(k);
            hits.add(new Object[]{it, z + (exact ? 3f : 0) + (liked ? 6f : 0), i++});
        }
        if (r.meaning) hits.sort((a, b) -> Float.compare((float) b[1], (float) a[1]));
        for (Object[] h : hits) r.items.add((Media.Item) h[0]);
        return r;
    }
    private static float[] stats(Map<String, Float> m) {
        float best = -9; double sum = 0, sq = 0; for (float f : m.values()) { best = Math.max(best, f); sum += f; sq += f * f; }
        int n = Math.max(1, m.size()); return new float[]{best, (float) (sum / n), (float) Math.sqrt(Math.max(1e-6, sq / n - (sum / n) * (sum / n)))};
    }
    static synchronized float[] vec(Context c, String s) { float[] v = cache.get(s); if (v == null) { v = Meaning.text(c, s); cache.put(s, v); } return v; }
    /** «gato», «una foto de gato», «una imagen que muestra gato»: averaged (the model matches pictures better with full phrases). */
    private static float[] imageQuery(Context c, String s) {
        String[] ph = s.split("\\s+").length <= 4 ? new String[]{s, "una foto de " + s, "una imagen que muestra " + s} : new String[]{s};
        float[] sum = new float[Meaning.DIM]; for (String x : ph) { float[] v = vec(c, x); for (int i = 0; i < sum.length; i++) sum[i] += v[i]; }
        return unit(sum);
    }
    /** Moves the search towards the photos you said «Sí era» and away from «No era». */
    private static float[] refine(Context c, float[] q, Set<String> pos, Set<String> neg) {
        if (pos.isEmpty() && neg.isEmpty()) return q; float[] o = q.clone();
        for (Object[] x : new Object[][]{{pos, 0.6f}, {neg, -0.3f}}) { @SuppressWarnings("unchecked") Set<String> ks = (Set<String>) x[0]; float w = (float) x[1]; int n = 0; float[] s = new float[o.length];
            for (String k : ks) { float[] v = Meaning.vec(c, k); if (v == null) continue; n++; for (int i = 0; i < s.length; i++) s[i] += v[i]; }
            if (n > 0) for (int i = 0; i < o.length; i++) o[i] += w * s[i] / n; }
        return unit(o);
    }
    // ---- pets: no face detector for animals, so a pet is «pictures that look like these examples» (Gemma vectors) ----
    static List<String> pets(Context c) { return new ArrayList<>(new TreeSet<>(Media.prefs(c).getStringSet("pets", Collections.emptySet()))); }
    static Set<String> petExamples(Context c, String name) {
        Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("pet_" + name, Collections.emptySet())); s.addAll(feedback(c, name, true)); return s; }
    static void addPet(Context c, String name, Collection<String> keys) {
        Set<String> names = new HashSet<>(Media.prefs(c).getStringSet("pets", new HashSet<>())); names.add(name);
        Set<String> ex = new HashSet<>(Media.prefs(c).getStringSet("pet_" + name, new HashSet<>())); ex.addAll(keys);
        Media.prefs(c).edit().putStringSet("pets", names).putStringSet("pet_" + name, ex).apply();
        teach(c, name, keys, true); Pets.marked = null;
        Jobs.enqueue(c, Jobs.PETS);
    }
    /** {centroid of the examples' animal cut-outs, how far the farthest example is}; null until «Mascotas» cut them out. */
    private static float[][] petModel(Context c, String name) {
        Set<String> ex = petExamples(c, name), neg = feedback(c, name, false);
        List<float[]> all = new ArrayList<>(); for (String k : ex) { List<float[]> v = Pets.of(c, k); if (v != null) all.addAll(v); }
        if (all.isEmpty()) return null;
        float[] cen = mean(all); List<float[]> best = new ArrayList<>();
        for (String k : ex) { List<float[]> v = Pets.of(c, k); if (v == null || v.isEmpty()) continue; float[] bv = null; float bs = -9; for (float[] x : v) { float d = Pets.dot(x, cen); if (d > bs) { bs = d; bv = x; } } best.add(bv); }
        cen = mean(best);
        List<float[]> nv = new ArrayList<>(); for (String k : neg) { List<float[]> v = Pets.of(c, k); if (v != null) nv.addAll(v); }
        if (!nv.isEmpty()) { float[] nm = mean(nv); for (int i = 0; i < cen.length; i++) cen[i] -= 0.3f * nm[i]; cen = unit(cen); }
        float minEx = 9; for (float[] v : best) minEx = Math.min(minEx, Pets.dot(v, cen));
        return new float[][]{cen, {minEx}};
    }
    private static Map<String, Float> petScores(Context c, float[] cen, List<Media.Item> l) {
        Map<String, Float> sc = new HashMap<>();
        for (Media.Item it : l) { List<float[]> v = Pets.of(c, it.key()); if (v == null || v.isEmpty()) continue; float bs = -9; for (float[] x : v) bs = Math.max(bs, Pets.dot(x, cen)); sc.put(it.key(), bs); }
        return sc;
    }
    private static float petCut(Context c, float minEx, Map<String, Float> sc) { float[] st = stats(sc); return Math.max(minEx - new float[]{0.03f, 0.06f, 0.10f}[precision(c)], st[1] + 0.5f * st[2]); }
    /** The photos of this pet among l: the examples + photos with an animal cut-out very close to theirs (whole photo only as a fallback). */
    static Set<String> pet(Context c, String name, List<Media.Item> l) {
        Set<String> ex = petExamples(c, name), neg = feedback(c, name, false), out = new HashSet<>(ex);
        int p = precision(c); float[][] m = petModel(c, name);
        if (m != null) {
            Map<String, Float> sc = petScores(c, m[0], l); float cut = petCut(c, m[1][0], sc);
            for (Map.Entry<String, Float> e : sc.entrySet()) if (e.getValue() >= cut) out.add(e.getKey());
            out.removeAll(neg); return out;
        }
        float[] sum = new float[Meaning.DIM]; List<float[]> vs = new ArrayList<>();
        for (String k : ex) { float[] v = Meaning.vec(c, k); if (v == null) continue; vs.add(v); for (int i = 0; i < sum.length; i++) sum[i] += v[i]; }
        if (vs.isEmpty()) return out; float[] cen = unit(sum);
        float minEx = 9; for (float[] v : vs) minEx = Math.min(minEx, Pets.dot(v, cen));
        Map<String, Float> sc = Meaning.scores(c, l, cen); float[] st = stats(sc);
        float cut = Math.max(st[1] + new float[]{3.0f, 2.3f, 1.7f}[p] * st[2], minEx - new float[]{0.02f, 0.05f, 0.09f}[p]);
        for (Map.Entry<String, Float> e : sc.entrySet()) if (e.getValue() >= cut) out.add(e.getKey());
        out.removeAll(neg); return out;
    }
    /** «Buscar más»: animals that are close but didn't make the cut, closest first. */
    static List<String> petCandidates(Context c, String name, List<Media.Item> l, int max) {
        Set<String> have = pet(c, name, l), neg = feedback(c, name, false); List<Map.Entry<String, Float>> r = new ArrayList<>();
        float[][] m = petModel(c, name);
        Map<String, Float> sc = m != null ? petScores(c, m[0], l) : new HashMap<>();
        if (m == null) { float[] sum = new float[Meaning.DIM]; int n = 0; for (String k : petExamples(c, name)) { float[] v = Meaning.vec(c, k); if (v != null) { n++; for (int i = 0; i < sum.length; i++) sum[i] += v[i]; } }
            if (n > 0) { List<Media.Item> an = new ArrayList<>(); for (Media.Item it : l) if (Pets.candidate(c, it)) an.add(it); sc = Meaning.scores(c, an, unit(sum)); } }
        for (Map.Entry<String, Float> e : sc.entrySet()) if (!have.contains(e.getKey()) && !neg.contains(e.getKey())) r.add(e);
        r.sort((x, y) -> Float.compare(y.getValue(), x.getValue()));
        List<String> out = new ArrayList<>(); for (Map.Entry<String, Float> e : r) { if (out.size() >= max) break; out.add(e.getKey()); } return out;
    }
    private static float[] mean(List<float[]> l) { float[] s = new float[Meaning.DIM]; for (float[] v : l) for (int i = 0; i < s.length; i++) s[i] += v[i]; return unit(s); }
    static void renamePet(Context c, String from, String to) {
        Set<String> names = new HashSet<>(Media.prefs(c).getStringSet("pets", new HashSet<>())); names.remove(from); names.add(to);
        Set<String> ex = petExamples(c, from), neg = feedback(c, from, false);
        Media.prefs(c).edit().putStringSet("pets", names).putStringSet("pet_" + to, ex).remove("pet_" + from).apply();
        teach(c, to, ex, true); if (!neg.isEmpty()) teach(c, to, neg, false);
    }
    static void deletePet(Context c, String name) {
        Set<String> names = new HashSet<>(Media.prefs(c).getStringSet("pets", new HashSet<>())); names.remove(name);
        Media.prefs(c).edit().putStringSet("pets", names).remove("pet_" + name).remove(fbKey(name) + "+").remove(fbKey(name) + "-").apply();
    }
    private static String fbKey(String q) { return "fb_" + Ai.plain(q.trim()); }
    static Set<String> feedback(Context c, String q, boolean pos) { return Media.prefs(c).getStringSet(fbKey(q) + (pos ? "+" : "-"), Collections.emptySet()); }
    /** «Sí era» / «No era» for this search. */
    static void teach(Context c, String q, Collection<String> keys, boolean pos) {
        String a = fbKey(q) + (pos ? "+" : "-"), b = fbKey(q) + (pos ? "-" : "+");
        Set<String> s1 = new HashSet<>(Media.prefs(c).getStringSet(a, new HashSet<>())), s2 = new HashSet<>(Media.prefs(c).getStringSet(b, new HashSet<>()));
        s1.addAll(keys); s2.removeAll(keys); Media.prefs(c).edit().putStringSet(a, s1).putStringSet(b, s2).apply(); Pets.marked = null;
    }
    private static float[] unit(float[] v) { double n = 0; for (float x : v) n += x * x; n = Math.sqrt(n) + 1e-9; float[] o = new float[v.length]; for (int i = 0; i < v.length; i++) o[i] = (float) (v[i] / n); return o; }
    private static long[] day(int d) { Calendar a = Calendar.getInstance(); zero(a); a.add(Calendar.DAY_OF_MONTH, d); long s = a.getTimeInMillis(); return new long[]{s, s + 86400_000L}; }
    private static void zero(Calendar a) { a.set(Calendar.HOUR_OF_DAY, 0); a.set(Calendar.MINUTE, 0); a.set(Calendar.SECOND, 0); a.set(Calendar.MILLISECOND, 0); }
}
