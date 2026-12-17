package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The new findings (closed eyes, chains, captures that expire, important documents, burst leftovers, heavy videos, photos for the vault)
 * and the automations: your rules («Catalina → guardar», «cadenas → papelera») and the weekly cleanup.
 */
class Auto {
    // ---------------- findings ----------------
    private static final Pattern EXPIRE = Pattern.compile("c[oó]digo|verificaci[oó]n|\\botp\\b|\\b\\d{6}\\b|boleto|ticket|entrada|\\bqr\\b|pase de abordar|check.?in|reserva|vuelo"
        + "|pago exitoso|transacci[oó]n exitosa|comprobante|transferencia|nequi|daviplata|pse|aprobad[ao]|referencia de pago|domicilio|pedido|rappi|tu orden");
    private static final Pattern IMPORTANT = Pattern.compile("c[eé]dula|ciudadan[ií]a|registradur[ií]a|rep[uú]blica de colombia|pasaporte|licencia de conducci[oó]n|tarjeta de identidad"
        + "|factura|\\bnit\\b|total a pagar|recibo|certificad|diploma|contrato|escritura|\\beps\\b|historia cl[ií]nica|f[oó]rmula m[eé]dica|incapacidad|declaraci[oó]n de renta|soat|tecnomec");
    /** Picture-meaning sets (computed with «Lo que encontré», kept in memory for the filters). */
    private static volatile Map<String, Set<String>> sem = new HashMap<>();
    static void tags(Context c, Media.Item it, JSONObject o, boolean cap, Set<String> t) {
        String txt = o.optString("t"), k = it.key();
        if (o.optInt("f") > 0 && o.has("eo") && o.optInt("eo") >= 0 && o.optInt("eo") < 25) t.add(Jobs.F_EYES);
        boolean chain = false; for (String w : Ai.CHAIN) if (txt.contains(w)) { chain = true; break; }
        if (chain || in(Jobs.F_CHAIN, k)) t.add(Jobs.F_CHAIN);
        boolean imp = IMPORTANT.matcher(txt).find() && !chain;
        if (imp) t.add(Jobs.F_IMPORTANT);
        if (cap && !imp && System.currentTimeMillis() - it.date > 30L * 86400_000 && EXPIRE.matcher(txt).find()) t.add(Jobs.F_EXPIRE);
        if (in(Jobs.F_BURST, k)) t.add(Jobs.F_BURST);
        if (it.video && it.wa() && it.size > 16_000_000) t.add(Jobs.F_BIGVID);
        if (in(Jobs.F_PRIVATE, k) && !cap) t.add(Jobs.F_PRIVATE);
        if (in(Jobs.F_DESIGN, k) && !chain) t.add(Jobs.F_DESIGN);
    }
    private static boolean in(String tag, String k) { Set<String> s = sem.get(tag); return s != null && s.contains(k); }
    static boolean important(Context c, Media.Item it) { JSONObject o = Ai.entry(c, it); return o != null && IMPORTANT.matcher(o.optString("t")).find(); }

    /** Chains and private photos by meaning (Gemma), and the leftovers of each burst. */
    static void compute(Context c, List<Media.Item> l) {
        Map<String, Set<String>> m = new HashMap<>();
        if (Find.smart(c)) try {
            float[] gen = Meaning.text(c, "una foto cualquiera");
            m.put(Jobs.F_CHAIN, near(c, l, Meaning.text(c, "imagen de saludo de buenos días con flores, frase de bendición o mensaje religioso con letras decoradas"), gen, 2.6f, 0.05f));
            m.put(Jobs.F_DESIGN, near(c, l, Meaning.text(c, "captura de pantalla de una página web, una app o un diseño de interfaz, tipografía, logo o afiche de diseño gráfico"), gen, 2.2f, 0.03f));
            m.put(Jobs.F_PRIVATE, near(c, l, Meaning.text(c, "foto íntima de una persona desnuda o en ropa interior"), gen, 3.0f, 0.06f));
        } catch (Throwable ignored) {}
        Set<String> burst = new HashSet<>();
        try { for (List<Media.Item> g : Similar.groups(c, l, null)) { Media.Item best = best(c, g); for (Media.Item it : g) if (it != best) burst.add(it.key()); } } catch (Throwable ignored) {}
        m.put(Jobs.F_BURST, burst);
        sem = m;
    }
    private static Set<String> near(Context c, List<Media.Item> l, float[] q, float[] gen, float z, float gap) {
        Map<String, Float> s = Meaning.scores(c, l, q), g = Meaning.scores(c, l, gen); Set<String> out = new HashSet<>();
        double sum = 0, sq = 0; for (float f : s.values()) { sum += f; sq += f * f; } int n = Math.max(1, s.size());
        double mean = sum / n, sd = Math.sqrt(Math.max(1e-6, sq / n - mean * mean));
        for (Map.Entry<String, Float> e : s.entrySet()) { Float b = g.get(e.getKey()); if ((e.getValue() - mean) / sd >= z && (b == null || e.getValue() - b >= gap)) out.add(e.getKey()); }
        return out;
    }
    /** The one to keep from a burst: eyes open, sharp, not dark/burnt, bigger. */
    static Media.Item best(Context c, List<Media.Item> g) {
        Media.Item best = null; double bs = -1e9;
        for (Media.Item it : g) { JSONObject o = Ai.entry(c, it); double s = Math.log(1 + it.size) * 10;
            if (o != null) { s += Math.min(800, o.optInt("qb")) / 4.0; int eo = o.optInt("eo", -1); if (eo >= 0) s += eo; if (o.optInt("qd") > 70 || o.optInt("qo") > 45) s -= 150; }
            if (s > bs) { bs = s; best = it; } }
        return best;
    }

    // ---------------- rules ----------------
    static final String[] DO = {"keep", "trash", "docs"};
    static final String[] DO_NAME = {"Guardar en Google Fotos", "Papelera (30 días para recuperar)", "Carpeta «Documentos importantes»"};
    static JSONArray rules(Context c) {
        String s = Media.prefs(c).getString("rules", null);
        try { if (s != null) return new JSONArray(s); return new JSONArray().put(new JSONObject().put("if", Jobs.F_IMPORTANT).put("do", "docs")); } catch (Exception e) { return new JSONArray(); }
    }
    static void saveRules(Context c, JSONArray a) { Media.prefs(c).edit().putString("rules", a.toString()).apply(); }
    static String label(JSONObject r) { int i = Arrays.asList(DO).indexOf(r.optString("do")); return r.optString("if") + "  →  " + (i < 0 ? "?" : DO_NAME[i]); }
    private static Set<String> ruled(Context c) { return new HashSet<>(Media.prefs(c).getStringSet("ruled", Collections.emptySet())); }

    /** Applies your rules to what is new (once per photo). Never throws away important documents nor photos of your people or pets. */
    static synchronized void applyRules(Context c, NotificationManager nm) {
        JSONArray rs = rules(c); if (rs.length() == 0) return;
        Set<String> seen = ruled(c); List<Media.Item> todo = new ArrayList<>();
        for (Media.Item it : Media.pending(c, false)) if (!seen.contains(it.key()) && Ai.analyzed(c, it)) todo.add(it);
        if (todo.isEmpty()) return;
        Map<String, Set<String>> who = who(c, todo);
        Set<String> dup = Jobs.dupExtras(c, todo), loved = new HashSet<>(); for (Set<String> s : who.values()) loved.addAll(s);
        List<Media.Item> keep = new ArrayList<>(), trash = new ArrayList<>(), docs = new ArrayList<>();
        for (Media.Item it : todo) {
            Set<String> t = Jobs.tags(c, it, dup); boolean imp = t.contains(Jobs.F_IMPORTANT);
            for (int i = 0; i < rs.length(); i++) { JSONObject r = rs.optJSONObject(i); if (r == null) continue; String cond = r.optString("if");
                boolean hit = t.contains(cond) || (who.containsKey(cond) && who.get(cond).contains(it.key())); if (!hit) continue;
                String d = r.optString("do");
                if ("trash".equals(d) && (imp || loved.contains(it.key()))) continue;
                if ("keep".equals(d)) keep.add(it); else if ("trash".equals(d)) trash.add(it); else docs.add(it);
                break; }
            seen.add(it.key());
        }
        int k = 0, dc = 0; List<Media.Item> waKept = new ArrayList<>();
        for (Media.Item it : keep) if (Media.keep(c, it)) { k++; if (it.wa()) waKept.add(it); }
        for (Media.Item it : docs) if (it.wa() && Media.keep(c, it, "Pictures/Documentos importantes")) dc++;
        Media.markDone(c, keep, true);
        List<Media.Item> gone = new ArrayList<>(); if (Bin.usable()) { List<Media.Item> all = new ArrayList<>(trash); all.addAll(waKept); gone = Bin.put(c, all); }
        Media.prefs(c).edit().putStringSet("ruled", seen).apply();
        int tr = 0; for (Media.Item it : gone) if (trash.contains(it)) tr++;
        if (k + dc + tr > 0 && nm != null) nm.notify(14, new Notification.Builder(c, chan(nm)).setSmallIcon(R.drawable.ic_filtro).setAutoCancel(true)
            .setContentTitle("Tus reglas").setContentText((k > 0 ? k + " guardadas · " : "") + (dc > 0 ? dc + " documentos a su carpeta · " : "") + (tr > 0 ? tr + " a la papelera (30 días para recuperar)" : "").replaceAll(" · $", ""))
            .setContentIntent(PendingIntent.getActivity(c, 5, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    }
    /** «👤 Catalina» / «🐾 Michi» → their photos among l. */
    private static Map<String, Set<String>> who(Context c, List<Media.Item> l) {
        Map<String, Set<String>> m = new HashMap<>(); Set<String> ks = new HashSet<>(); for (Media.Item it : l) ks.add(it.key());
        try { for (Faces.Group g : Faces.groups(c, ks)) if (g.name != null) m.put("👤 " + g.name, new HashSet<>(g.photos)); } catch (Throwable ignored) {}
        try { for (String p : Find.pets(c)) m.put("🐾 " + p, Find.pet(c, p, l)); } catch (Throwable ignored) {}
        return m;
    }
    /** Ajustes › Reglas automáticas. */
    static void edit(Ui a) {
        JSONArray rs = rules(a); LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); Dialog[] d = new Dialog[1];
        col.addView(a.sheetRow("＋ Nueva regla", null, false, () -> { d[0].dismiss(); newRule(a); }));
        if (rs.length() > 0) col.addView(a.sheetHeader("Toca una para borrarla"));
        for (int i = 0; i < rs.length(); i++) { int ix = i; JSONObject r = rs.optJSONObject(i); if (r == null) continue;
            col.addView(a.sheetRow(label(r), null, false, () -> { rs.remove(ix); saveRules(a, rs); d[0].dismiss(); edit(a); })); }
        col.addView(a.text("Se aplican solas a lo nuevo después de cada análisis. Nunca mandan a la papelera documentos importantes ni fotos de tus personas o mascotas.", 12, a.MUTED, false));
        d[0] = a.sheet("Reglas automáticas", col);
    }
    private static void newRule(Ui a) {
        List<String> ifs = new ArrayList<>(Arrays.asList(Jobs.F_DESIGN, Jobs.F_IMPORTANT, Jobs.F_CHAIN, Jobs.F_MEME, Jobs.F_EXPIRE, Jobs.F_DUP, Jobs.F_BURST, Jobs.F_BLUR, Jobs.F_DARK, Jobs.F_BURN, Jobs.F_EYES, Jobs.F_CAP));
        for (String n : Faces.named(a).keySet()) ifs.add("👤 " + n); for (String p : Find.pets(a)) ifs.add("🐾 " + p);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Si la foto es…").setItems(ifs.toArray(new String[0]), (x, w) ->
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(ifs.get(w) + " → …").setItems(DO_NAME, (y, h) -> {
                try { JSONArray rs = rules(a); rs.put(new JSONObject().put("if", ifs.get(w)).put("do", DO[h])); saveRules(a, rs);
                    Media.prefs(a).edit().remove("ruled").apply(); // the new rule also looks at what is already there
                    Toast.makeText(a, "Regla guardada · se aplica al terminar el próximo análisis", Toast.LENGTH_LONG).show(); Jobs.enqueue(a, Jobs.BASIC); } catch (Exception ignored) {}
            }).show()).show();
    }

    private static String chan(NotificationManager nm) { nm.createNotificationChannel(new NotificationChannel("daily", "Recordatorio diario", NotificationManager.IMPORTANCE_DEFAULT)); return "daily"; }
    // ---------------- weekly cleanup ----------------
    /** What came in the last 7 days that can go. Null if nothing. */
    static Object[] week(Context c) {
        long from = System.currentTimeMillis() - 7L * 86400_000; List<Media.Item> l = Media.pending(c, false), wk = new ArrayList<>();
        for (Media.Item it : l) if (it.date >= from) wk.add(it);
        if (wk.isEmpty()) return null;
        compute(c, l); Set<String> dup = Jobs.dupExtras(c, l);
        int chain = 0, cap = 0, rep = 0, bad = 0; List<Media.Item> go = new ArrayList<>();
        for (Media.Item it : wk) { Set<String> t = Jobs.tags(c, it, dup); if (t.contains(Jobs.F_IMPORTANT)) continue; boolean g = false;
            if (t.contains(Jobs.F_CHAIN) || t.contains(Jobs.F_MEME)) { chain++; g = true; }
            else if (t.contains(Jobs.F_DUP) || t.contains(Jobs.F_BURST)) { rep++; g = true; }
            else if (t.contains(Jobs.F_BLUR) || t.contains(Jobs.F_DARK) || t.contains(Jobs.F_BURN)) { bad++; g = true; }
            else if (t.contains(Jobs.F_EXPIRE)) { cap++; g = true; }
            if (g) go.add(it); }
        if (go.isEmpty()) return null;
        List<String> p = new ArrayList<>(); if (chain > 0) p.add(chain + " cadenas y memes"); if (rep > 0) p.add(rep + " repetidas"); if (bad > 0) p.add(bad + " movidas u oscuras"); if (cap > 0) p.add(cap + " capturas viejas");
        return new Object[]{wk.size(), String.join(", ", p), go};
    }
    @SuppressWarnings("unchecked")
    static void notifyWeek(Context c, NotificationManager nm) {
        Object[] w = week(c); if (w == null) return; List<Media.Item> go = (List<Media.Item>) w[2];
        long[] ids = new long[go.size()]; long b = 0; for (int i = 0; i < ids.length; i++) { ids[i] = go.get(i).id; b += go.get(i).size; }
        Intent open = new Intent(c, AllActivity.class).putExtra("ids", ids).putExtra("title", "Limpieza de la semana").putExtra("selectAll", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        nm.notify(15, new Notification.Builder(c, chan(nm)).setSmallIcon(R.drawable.ic_filtro).setAutoCancel(true)
            .setContentTitle("Esta semana entraron " + w[0] + " fotos y videos").setStyle(new Notification.BigTextStyle().bigText(w[1] + ". ¿Las borro? Libera " + Media.mb(b) + "."))
            .setContentText(w[1] + " · " + Media.mb(b))
            .setContentIntent(PendingIntent.getActivity(c, 6, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
    }
}
