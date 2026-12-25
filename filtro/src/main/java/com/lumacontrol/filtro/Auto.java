package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * The new findings (closed eyes, chains, captures that expire, important documents, burst leftovers, heavy videos, photos for the vault)
 * and the automations: your rules («Ana → guardar», «cadenas → papelera») and the weekly cleanup.
 */
class Auto {
    // ---------------- findings ----------------
    private static final Pattern EXPIRE = Pattern.compile("c[oó]digo|verificaci[oó]n|\\botp\\b|\\b\\d{6}\\b|boleto|ticket|entrada|\\bqr\\b|pase de abordar|check.?in|reserva|vuelo"
        + "|pago exitoso|transacci[oó]n exitosa|comprobante|transferencia|nequi|daviplata|pse|aprobad[ao]|boarding pass|verification code|security code|tracking number|payment successful|referencia de pago|domicilio|pedido|rappi|tu orden");
    private static final Pattern IMPORTANT = Pattern.compile("c[eé]dula|ciudadan[ií]a|registradur[ií]a|rep[uú]blica de colombia|pasaporte|licencia de conducci[oó]n|tarjeta de identidad"
        + "|passport|driver.?s licen[cs]e|social security|birth certificate|invoice|receipt|total due|tax return|medical record|factura|\\bnit\\b|total a pagar|recibo|certificad|diploma|contrato|escritura|\\beps\\b|historia cl[ií]nica|f[oó]rmula m[eé]dica|incapacidad|declaraci[oó]n de renta|soat|tecnomec");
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

    /** Chains and private photos by meaning (Gemma), and the leftovers of each burst. */
    static void compute(Context c, List<Media.Item> l) {
        Map<String, Set<String>> m = new HashMap<>();
        if (Find.smart(c)) try {
            float[] gen = Meaning.phrase(c, "una foto cualquiera");
            m.put(Jobs.F_CHAIN, near(c, l, Meaning.phrase(c, "imagen de saludo de buenos días con flores, frase de bendición o mensaje religioso con letras decoradas"), gen, 2.6f, 0.05f));
            m.put(Jobs.F_DESIGN, near(c, l, Meaning.phrase(c, "captura de pantalla de una página web, una app o un diseño de interfaz, tipografía, logo o afiche de diseño gráfico"), gen, 2.2f, 0.03f));
            m.put(Jobs.F_PRIVATE, near(c, l, Meaning.phrase(c, "foto íntima de una persona desnuda o en ropa interior"), gen, 3.0f, 0.06f));
        } catch (Throwable ignored) {}
        Set<String> burst = new HashSet<>();
        try { for (List<Media.Item> g : Similar.groups(c, l, null)) { Media.Item best = best(c, g); for (Media.Item it : g) if (it != best) burst.add(it.key()); } } catch (Throwable ignored) {}
        m.put(Jobs.F_BURST, burst);
        sem = m; computedAt = System.currentTimeMillis();
    }
    private static volatile long computedAt;
    /** Only when an analysis finished since, or every 15 minutes. */
    static synchronized void refresh(Context c, List<Media.Item> l) { if (computedAt < Jobs.finishedAt || System.currentTimeMillis() - computedAt > 15 * 60_000) compute(c, l); }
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
    static final String[] DO_NAME = {"Guardar copia y sacarla de WhatsApp", "Papelera (30 días para recuperar)", "Carpeta «Documentos importantes»"};
    static JSONArray rules(Context c) {
        String s = Media.prefs(c).getString("rules", null);
        try { if (s != null) return new JSONArray(s); return new JSONArray().put(new JSONObject().put("if", Jobs.F_IMPORTANT).put("do", "docs")); } catch (Exception e) { return new JSONArray(); }
    }
    static void saveRules(Context c, JSONArray a) { Media.prefs(c).edit().putString("rules", a.toString()).apply(); }
    static String label(JSONObject r) { int i = Arrays.asList(DO).indexOf(r.optString("do")); return Say.of(r.optString("if")) + "  →  " + (i < 0 ? "?" : DO_NAME[i]); }
    private static Set<String> ruled(Context c) { return new HashSet<>(Media.prefs(c).getStringSet("ruled", Collections.emptySet())); }

    /** What your rules want to do, before doing it. */
    static class Plan { final List<JSONObject> rule = new ArrayList<>(); final List<List<Media.Item>> items = new ArrayList<>(); final List<Integer> yours = new ArrayList<>(); int size() { int n = 0; for (List<Media.Item> l : items) n += l.size(); return n; } }
    static boolean ask(Context c) { return Media.prefs(c).getBoolean("rulesAsk", true); }
    private static boolean isWho(String cond) { return cond.startsWith("👤 ") || cond.startsWith("🐾 "); }
    private static String mark(String key, String cond) { return isWho(cond) ? key + "|" + cond : key; } // a person or pet can be recognized later: remembered per rule
    /** Which rule takes this photo (−1: none). t: its tags plus «👤 Ana» / «🐾 Michi» for who is in it. */
    static int decide(JSONArray rs, String key, Set<String> t, boolean loved, Set<String> seen) {
        for (int i = 0; i < rs.length(); i++) { JSONObject r = rs.optJSONObject(i); if (r == null) continue; String cond = r.optString("if");
            if (!t.contains(cond) || seen.contains(mark(key, cond))) continue;
            if ("trash".equals(r.optString("do")) && (t.contains(Jobs.F_IMPORTANT) || loved)) continue; return i; }
        return -1;
    }
    /** New photos that match a rule (the first one wins). Never trashes important documents nor photos of your people or pets. */
    static Plan plan(Context c) {
        Plan p = new Plan(); JSONArray rs = rules(c); if (rs.length() == 0) return p;
        Set<String> seen = ruled(c); List<Media.Item> todo = new ArrayList<>(); for (Media.Item it : Media.pending(c, false)) if (Ai.analyzed(c, it)) todo.add(it);
        if (todo.isEmpty()) return p;
        Map<String, Set<String>> who = who(c, todo); Set<String> dup = Jobs.dupExtras(c, todo), loved = new HashSet<>(); for (Set<String> s : who.values()) loved.addAll(s);
        for (int i = 0; i < rs.length(); i++) { p.rule.add(rs.optJSONObject(i)); p.items.add(new ArrayList<>()); }
        for (Media.Item it : todo) { Set<String> t = Jobs.tags(c, it, dup);
            for (Map.Entry<String, Set<String>> e : who.entrySet()) if (e.getValue().contains(it.key())) t.add(e.getKey());
            int i = decide(rs, it.key(), t, loved.contains(it.key()), seen); if (i >= 0) p.items.get(i).add(it); }
        for (int i = p.items.size() - 1; i >= 0; i--) if (p.items.get(i).isEmpty()) { p.items.remove(i); p.rule.remove(i); }
        for (int i = 0; i < p.items.size(); i++) { String cond = p.rule.get(i).optString("if"); Set<String> mine = !isWho(cond) ? Collections.emptySet() : cond.startsWith("🐾") ? Find.petExamples(c, cond.substring(3)) : Media.prefs(c).getStringSet("pk_" + cond.substring(3), Collections.emptySet());
            int n = 0; for (Media.Item it : p.items.get(i)) if (mine.contains(it.key())) n++; p.yours.add(n); }
        return p;
    }
    /** Remembers these so the rules don't bring them up again. */
    static synchronized void skip(Context c, Plan p) { Set<String> seen = ruled(c); for (int i = 0; i < p.items.size(); i++) for (Media.Item it : p.items.get(i)) seen.add(mark(it.key(), p.rule.get(i).optString("if"))); Media.prefs(c).edit().putStringSet("ruled", seen).putInt("rulesReady", 0).apply(); }
    /** Does it. Returns what happened in plain words. An original only leaves WhatsApp when its copy is complete. */
    static synchronized String run(Context c, Plan p) {
        int copies = 0, already = 0, docs = 0, bad = 0; List<Media.Item> kept = new ArrayList<>(), move = new ArrayList<>(), trash = new ArrayList<>();
        for (int i = 0; i < p.items.size(); i++) { String d = p.rule.get(i).optString("do"); for (Media.Item it : p.items.get(i)) {
            if ("trash".equals(d)) { trash.add(it); continue; }
            if ("keep".equals(d)) { if (!Media.keep(c, it)) { bad++; continue; } kept.add(it); if (it.wa()) { copies++; move.add(it); } else already++; }
            else if (it.wa()) { if (Media.keep(c, it, "Pictures/Documentos importantes")) docs++; else bad++; } } }
        Media.markDone(c, kept, true); int gone = 0, tr = 0;
        if (Bin.usable()) { gone = Bin.put(c, move).size(); tr = Bin.put(c, trash).size(); }
        skip(c, p); List<String> s = new ArrayList<>();
        if (copies > 0) s.add(copies + (copies == 1 ? " copia guardada" : " copias guardadas") + " en «WhatsApp guardadas»"); if (gone > 0) s.add(gone + (gone == 1 ? " original" : " originales") + " a la papelera (30 días)");
        if (already > 0) s.add(already + " ya estaban en tu galería: no se movieron"); if (docs > 0) s.add(docs + " a «Documentos importantes»"); if (tr > 0) s.add(tr + " a la papelera por regla (30 días)");
        if (bad > 0) s.add(bad + " no se pudieron copiar: siguen donde estaban"); String out = s.isEmpty() ? "No hubo cambios" : String.join("\n", s);
        try { JSONArray old = new JSONArray(Media.prefs(c).getString("ruleLog", "[]")), now = new JSONArray().put(new java.text.SimpleDateFormat("d MMM, h:mm a", new Locale("es")).format(new Date()) + "\n" + out); for (int i = 0; i < Math.min(14, old.length()); i++) now.put(old.get(i)); Media.prefs(c).edit().putString("ruleLog", now.toString()).apply(); } catch (Exception ignored) {}
        return out;
    }
    /** After each analysis: asks first (or does it, if you turned the question off). */
    static void applyRules(Context c, NotificationManager nm) {
        Plan p = plan(c); int n = p.size(); if (n == 0) { Media.prefs(c).edit().putInt("rulesReady", 0).apply(); return; }
        boolean ask = ask(c); String txt; if (ask) { Media.prefs(c).edit().putInt("rulesReady", n).apply(); txt = "Todavía no moví nada. Toca para ver cuáles son y decidir."; } else txt = run(c, p);
        if (nm != null) nm.notify(14, new Notification.Builder(c, chan(nm)).setSmallIcon(R.drawable.ic_filtro).setAutoCancel(true).setContentTitle(ask ? "Tus reglas: " + n + (n == 1 ? " foto espera tu visto bueno" : " fotos esperan tu visto bueno") : "Tus reglas ya actuaron")
            .setContentText(txt.replace("\n", " · ")).setStyle(new Notification.BigTextStyle().bigText(txt)).setContentIntent(PendingIntent.getActivity(c, 5, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)).build());
    }
    static String what(Context c, String d) {
        if ("trash".equals(d)) return "van a la papelera de Luma Clean (30 días para recuperarlas)"; if ("docs".equals(d)) return "copio en «Documentos importantes»; el original no se toca";
        return "copio en la carpeta «WhatsApp guardadas» y el original pasa a la papelera (30 días)" + (Media.prefs(c).getBoolean("compress", true) ? ". Los videos de más de 8 MB se copian en 720p" : "");
    }
    static final String PHOTOS = "Google Fotos sube esa carpeta solo si la activaste en Google Fotos › Ajustes › Copia de seguridad › Carpetas del dispositivo.";
    private static boolean open;
    /** «Tus reglas encontraron…»: what, how many, what will happen. Nothing moves until you say so. */
    static void confirm(Ui a, boolean manual) {
        if (open) return; open = true;
        new Thread(() -> { Plan p; try { p = plan(a); } catch (Throwable e) { p = new Plan(); } Plan q = p; a.runOnUiThread(() -> {
            if (a.isFinishing() || a.isDestroyed()) { open = false; return; }
            if (q.size() == 0) { open = false; Media.prefs(a).edit().putInt("rulesReady", 0).apply(); if (manual) Toast.makeText(a, "Tus reglas no tienen nada pendiente", Toast.LENGTH_SHORT).show(); return; }
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); Dialog[] d = new Dialog[1]; boolean keep = false;
            col.addView(a.text("Todavía no moví nada. Toca un grupo para ver las fotos.", 14, a.MUTED, false));
            for (int i = 0; i < q.items.size(); i++) { JSONObject r = q.rule.get(i); String cond = r.optString("if"), dd = r.optString("do"); List<Media.Item> l = q.items.get(i); int y = q.yours.get(i); if ("keep".equals(dd)) keep = true;
                col.addView(a.sheetRow(Say.of(cond) + (isWho(cond) ? "\n" + y + (y == 1 ? " la marcaste tú · " : " las marcaste tú · ") + (l.size() - y) + (l.size() - y == 1 ? " la reconocí yo" : " las reconocí yo") : ""), l.size() + "  ›", true, () -> { d[0].dismiss();
                    long[] ids = new long[l.size()]; for (int j = 0; j < ids.length; j++) ids[j] = l.get(j).id; Intent in = new Intent(a, AllActivity.class).putExtra("ids", ids).putExtra("title", Say.of(cond));
                    if (cond.startsWith("🐾 ")) in.putExtra("pet", cond.substring(3)); if (cond.startsWith("👤 ")) in.putExtra("person", cond.substring(3)); a.startActivity(in); }), a.lp(-1, -2, 8));
                col.addView(a.text("Las " + what(a, dd) + ".", 13, a.MUTED, false), a.lp(-1, -2, 4)); }
            if (keep) col.addView(a.text(PHOTOS, 13, a.MUTED, false), a.lp(-1, -2, 10));
            col.addView(a.sheetRow("No hacer nada con estas y no volver a preguntar", null, false, () -> { d[0].dismiss(); skip(a, q); }), a.lp(-1, -2, 8));
            LinearLayout f = new LinearLayout(a); TextView no = a.button("Ahora no", 0xffe9e8f2, a.FG), yes = a.button("Hacerlo · " + q.size(), a.ACC, 0xffffffff); f.addView(no, new LinearLayout.LayoutParams(0, -2, 1)); LinearLayout.LayoutParams yl = new LinearLayout.LayoutParams(0, -2, 1.4f); yl.leftMargin = a.dp(8); f.addView(yes, yl);
            no.setOnClickListener(v -> { Media.prefs(a).edit().putInt("rulesReady", 0).apply(); d[0].dismiss(); });
            yes.setOnClickListener(v -> { Media.prefs(a).edit().putInt("rulesReady", 0).apply(); d[0].dismiss(); Toast.makeText(a, "Copiando y comprobando " + q.size() + "…", Toast.LENGTH_LONG).show();
                Context app = a.getApplicationContext(); new Thread(() -> { String s = run(app, q); a.runOnUiThread(() -> { if (a.isFinishing() || a.isDestroyed()) Toast.makeText(app, s, Toast.LENGTH_LONG).show(); else
                    new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Listo").setMessage(s).setPositiveButton("Entendido", null).show(); }); }).start(); });
            d[0] = a.sheet("Tus reglas encontraron " + q.size() + (q.size() == 1 ? " foto" : " fotos"), col, f); d[0].setOnDismissListener(x -> open = false); d[0].setOnCancelListener(x -> Media.prefs(a).edit().putInt("rulesReady", 0).apply());
        }); }).start();
    }
    /** Right after «es Michi»: says what the rule will do with those photos. */
    static void explain(Ui a, String cond) {
        if (Media.prefs(a).getBoolean("ruleHintOff", false) || a.isFinishing()) return; JSONArray rs = rules(a);
        for (int i = 0; i < rs.length(); i++) { JSONObject r = rs.optJSONObject(i); if (r == null || !cond.equals(r.optString("if"))) continue; String d = r.optString("do");
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Tienes una regla para " + cond).setMessage("Estas fotos, y las que reconozca parecidas, las " + what(a, d) + ".\n\n" + ("keep".equals(d) ? PHOTOS + "\n\n" : "") + (ask(a) ? "Te preguntaré antes de mover algo." : "Lo hago solo, sin preguntar, al terminar el análisis."))
                .setPositiveButton("Entendido", null).setNeutralButton("Ver reglas", (x, w) -> edit(a)).setNegativeButton("No mostrar más", (x, w) -> Media.prefs(a).edit().putBoolean("ruleHintOff", true).apply()).show(); return; }
    }
    /** «👤 Ana» / «🐾 Michi» → their photos among l. */
    static Map<String, Set<String>> who(Context c, List<Media.Item> l) {
        Map<String, Set<String>> m = new HashMap<>(); Set<String> ks = new HashSet<>(); for (Media.Item it : l) ks.add(it.key());
        try { for (Faces.Group g : Faces.groups(c, ks)) if (g.name != null) m.put("👤 " + g.name, new HashSet<>(g.photos)); } catch (Throwable ignored) {}
        try { for (String p : Find.pets(c)) m.put("🐾 " + p, Find.pet(c, p, l)); } catch (Throwable ignored) {}
        return m;
    }
    /** Ajustes › Reglas automáticas. */
    static void edit(Ui a) {
        JSONArray rs = rules(a); LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); Dialog[] d = new Dialog[1];
        col.addView(a.sheetRow("＋ Nueva regla", null, false, () -> { d[0].dismiss(); newRule(a); }));
        col.addView(a.sheetRow("Preguntarme antes de mover algo", ask(a) ? "Sí" : "No", ask(a), () -> { Media.prefs(a).edit().putBoolean("rulesAsk", !ask(a)).apply(); d[0].dismiss(); edit(a); }));
        if (rs.length() > 0) col.addView(a.sheetRow("Ver qué harían ahora", null, false, () -> { d[0].dismiss(); confirm(a, true); }));
        if (rs.length() > 0) col.addView(a.sheetHeader("Toca una para borrarla"));
        for (int i = 0; i < rs.length(); i++) { int ix = i; JSONObject r = rs.optJSONObject(i); if (r == null) continue;
            col.addView(a.sheetRow(label(r), null, false, () -> { rs.remove(ix); saveRules(a, rs); d[0].dismiss(); edit(a); })); }
        col.addView(a.text("Se revisan después de cada análisis. Nunca mandan a la papelera documentos importantes ni fotos de tus personas o mascotas.", 12, a.MUTED, false));
        try { JSONArray log = new JSONArray(Media.prefs(a).getString("ruleLog", "[]")); if (log.length() > 0) col.addView(a.sheetHeader("Lo que han hecho")); for (int i = 0; i < log.length(); i++) col.addView(a.text(log.getString(i), 13, a.MUTED, false), a.lp(-1, -2, 8)); } catch (Exception ignored) {}
        d[0] = a.sheet("Reglas automáticas", col);
    }
    private static void newRule(Ui a) {
        List<String> ifs = new ArrayList<>(Arrays.asList(Jobs.F_DESIGN, Jobs.F_IMPORTANT, Jobs.F_CHAIN, Jobs.F_MEME, Jobs.F_EXPIRE, Jobs.F_DUP, Jobs.F_BURST, Jobs.F_BLUR, Jobs.F_DARK, Jobs.F_BURN, Jobs.F_EYES, Jobs.F_CAP));
        for (String n : Faces.named(a).keySet()) ifs.add("👤 " + n); for (String p : Find.pets(a)) ifs.add("🐾 " + p);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Si la foto es…").setItems(ifs.stream().map(Say::of).toArray(String[]::new), (x, w) ->
            new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(Say.of(ifs.get(w)) + " → …").setItems(DO_NAME, (y, h) -> {
                try { JSONArray rs = rules(a); rs.put(new JSONObject().put("if", ifs.get(w)).put("do", DO[h])); saveRules(a, rs);
                    Media.prefs(a).edit().remove("ruled").apply(); // the new rule also looks at what is already there
                    Toast.makeText(a, "Regla guardada · al terminar el análisis te muestro qué encontró", Toast.LENGTH_LONG).show(); Jobs.enqueue(a, Jobs.BASIC); } catch (Exception ignored) {}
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
