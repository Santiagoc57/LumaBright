package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import java.util.*;

/** «Analizar» as Immich-style jobs: each one only processes what it is missing, can be paused, or redone from scratch. */
class Jobs {
    static final int BASIC = 0, MEANING = 1, FACES = 2, HQ = 3, N = 4;
    static final String[] NAME = {"Analizar", "Entender", "Personas", "Calidad alta"};
    static final String[] DESC = {"Una sola pasada: texto, caras, duplicados, similares y calidad", "Búsqueda por significado · EmbeddingGemma (foto, texto y 3 momentos de cada video)",
        "Agrupa las caras de la misma persona · MobileFaceNet", "Vuelve a mirar cada foto con el doble de detalle · solo con el cargador"};
    static final String[] ICON = {"✨", "🧠", "👤", "🔬"};
    static final int[][] COLOR = {{0xff7c5cff, 0xff5b4cf0}, {0xffc86bfa, 0xffe0479e}, {0xff3ec6ff, 0xff2a7bff}, {0xff34d399, 0xff10a36a}};
    static final boolean[] PHOTOS = {false, false, true, true}; // Entender also reads 3 moments of each video
    static final long[] DEFAULT_MS = {300, 2500, 120, 8000};
    static boolean charging(Context c) { android.os.BatteryManager b = c.getSystemService(android.os.BatteryManager.class); return b != null && b.isCharging(); }

    static volatile int running = -1, done, total; static volatile boolean stop; static volatile long startedAt;
    private static final LinkedHashSet<Integer> queue = new LinkedHashSet<>();
    static final ArrayDeque<Media.Item> recent = new ArrayDeque<>();

    static boolean busy() { return running >= 0 || Meaning.indexing || !queued().isEmpty(); }
    static synchronized List<Integer> queued() { return new ArrayList<>(queue); }
    static boolean isRunning(int j) { return running == j || (j == MEANING && Meaning.indexing && running != MEANING); }
    static long ms(Context c, int j) { return Media.prefs(c).getLong("jobMs" + j, DEFAULT_MS[j]); }

    static boolean applies(int j, Media.Item it) { return !PHOTOS[j] || !it.video; }
    static boolean isDone(Context c, int j, Media.Item it) {
        if (j == MEANING) return Meaning.has(c, it);
        if (j == HQ) return Meaning.hasHQ(c, it);
        if (j == FACES) return Faces.has(c, it);
        return Ai.analyzed(c, it) && Ai.hasHash(c, it) && (it.video || (Similar.has(c, it) && Ai.hasQuality(c, it) && !Ai.needsEyes(c, it)));
    }
    static boolean isFailed(Context c, int j, Media.Item it) { return j == BASIC ? Ai.failed(c, it) : j == MEANING && Meaning.failed(c, it); }
    /** One pass per photo: ML Kit + quality + visual fingerprint from the same picture, then the exact fingerprint. */
    private static boolean run(Context c, int j, Media.Item it) {
        if (j == MEANING) return Meaning.add(c, it);
        if (j == HQ) return Meaning.has(c, it) ? Meaning.addHQ(c, it) : Meaning.add(c, it);
        if (j == FACES) { if (!Ai.analyzed(c, it)) Ai.analyze(c, it); return Faces.add(c, it); }
        boolean ok = Ai.analyze(c, it);
        Ai.dupHash(c, it);
        if (!it.video) { if (!Similar.has(c, it)) Similar.hash(c, it); if (!Ai.hasQuality(c, it)) Ai.quality(c, it); if (Ai.needsEyes(c, it)) Ai.eyes(c, it); }
        return ok;
    }
    private static void save(Context c, int j) { if (j != MEANING) { Ai.save(c); Similar.save(c); } }

    /** Queue a job (only what it is missing) and make sure the worker is running. */
    static void enqueue(Context ctx, int... js) {
        Context c = ctx.getApplicationContext();
        synchronized (Jobs.class) { for (int j : js) if (j != HQ && (j != MEANING || Meaning.ready(c))) if (running != j) queue.add(j); }
        if (!queued().isEmpty()) c.startForegroundService(new Intent(c, IndexService.class).putExtra("jobs", true));
    }
    static void enqueueAll(Context c) { enqueue(c, BASIC, FACES, MEANING); }
    /** Pause one job (running or waiting). */
    static void pause(int j) { synchronized (Jobs.class) { queue.remove(j); } if (running == j) stop = true; if (j == MEANING) Meaning.indexing = false; }
    static void pauseAll() { synchronized (Jobs.class) { queue.clear(); } stop = true; Meaning.indexing = false; }
    /** «Rehacer todo»: forget this job's results and run it again. */
    static void redo(Context c, int j) {
        pause(j);
        new Thread(() -> {
            while (running == j) try { Thread.sleep(200); } catch (InterruptedException ignored) {}
            if (j == MEANING) Meaning.clearAll(c);
            else if (j == FACES) { Faces.clearAll(c); Ai.clearFields(c, "fe"); }
            else if (j == HQ) { new java.io.File(c.getFilesDir(), "hq.txt").delete(); }
            else { Ai.clearFields(c, "f", "t", "L", "l", "k", "w", "x", "h", "qb", "qm", "qd", "qo"); Similar.clear(c); }
            enqueue(c, j);
        }).start();
    }

    /** Worker loop, inside IndexService. */
    static void work(Context c, NotificationManager nm) {
        while (true) {
            int j;
            synchronized (Jobs.class) { Iterator<Integer> i = queue.iterator(); if (!i.hasNext()) return; j = i.next(); i.remove(); running = j; stop = false; }
            try {
                if (j == MEANING) { if (Meaning.indexing) continue; Meaning.indexing = true; Meaning.error = ""; try { Meaning.labels(c); } catch (Throwable e) { Meaning.error = "Modelo: " + e.getMessage(); } }
                List<Media.Item> todo = new ArrayList<>();
                for (Media.Item it : Media.pending(c, false)) if (applies(j, it) && !isDone(c, j, it) && !isFailed(c, j, it)) todo.add(it);
                total = todo.size(); done = 0; startedAt = System.currentTimeMillis();
                for (Media.Item it : todo) {
                    if (stop || (j == MEANING && !Meaning.indexing)) break;
                    if (j == HQ && !charging(c)) break; // continues next time it's plugged in
                    if (Ui.shown > 0 && j != BASIC) try { Thread.sleep(400); } catch (InterruptedException ignored) {} // you're using the app: let scrolling and search go first
                    run(c, j, it); done++;
                    synchronized (recent) { recent.addFirst(it); while (recent.size() > 14) recent.removeLast(); }
                    if (done % 10 == 0 || (j == MEANING && done % 3 == 0)) {
                        long per = (System.currentTimeMillis() - startedAt) / done;
                        if (done >= 10) Media.prefs(c).edit().putLong("jobMs" + j, Math.max(1, per)).apply();
                        if (done % 10 == 0) save(c, j);
                        nm.notify(12, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true)
                            .setContentTitle("Analizando · " + NAME[j]).setContentText(done + " de " + total + " · faltan ≈ " + Meaning.left(per * (total - done)))
                            .setProgress(total, done, false).setContentIntent(PendingIntent.getActivity(c, 4, new Intent(c, AnalyzeActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
                    }
                }
            } catch (Throwable e) { Meaning.error = NAME[j] + ": " + e.getMessage(); }
            finally { save(c, j); if (j == MEANING) Meaning.indexing = false; running = -1; finishedAt = System.currentTimeMillis();
                boolean last; synchronized (Jobs.class) { last = queue.isEmpty(); } if (last) try { Auto.applyRules(c, nm); } catch (Throwable ignored) {} }
        }
    }

    /** One pass over the pending items: per-job counts + findings. */
    static class Stats {
        int items; int[] ok = new int[N], left = new int[N], fail = new int[N], all = new int[N];
        final Map<String, List<Media.Item>> found = new LinkedHashMap<>(); final Map<String, Long> bytes = new HashMap<>();
        void add(String k, Media.Item it) { found.computeIfAbsent(k, x -> new ArrayList<>()).add(it); bytes.merge(k, it.size, Long::sum); }
    }
    static final String F_CAP = "Capturas", F_MEME = "Memes y cadenas", F_DUP = "Duplicados", F_DOC = "Documentos", F_FACE = "Con personas", F_BLUR = "Borrosas", F_DARK = "Oscuras", F_BURN = "Quemadas";
    static final String F_ANIMAL = "Animales", F_EYES = "Ojos cerrados", F_CHAIN = "Cadenas y saludos", F_EXPIRE = "Capturas que caducan", F_IMPORTANT = "Documentos importantes",
        F_BURST = "Ráfagas: sobran", F_BIGVID = "Videos pesados", F_PRIVATE = "Para la bóveda";
    private static final Set<String> ANIMALS = new HashSet<>(Arrays.asList("Dog", "Cat", "Pet", "Bird", "Horse", "Bear", "Butterfly", "Insect", "Fish", "Cattle", "Duck", "Penguin", "Turtle", "Shetland sheepdog", "Bull", "Lizard", "Bee"));
    static final String F_KEEP = "IA: guardar", F_TRASH = "IA: basura", F_ASK = "IA: dudosas";
    /** Categories of one item (for «Lo que encontré» and the filters of the main view). dupExtra = copies after the first. */
    static Set<String> tags(Context c, Media.Item it, Set<String> dupExtra) {
        Set<String> t = new HashSet<>();
        if (dupExtra != null && dupExtra.contains(it.key())) t.add(F_DUP);
        org.json.JSONObject o = Ai.entry(c, it); if (o == null || !o.has("f")) return t;
        String w = Ai.why(c, it); boolean cap = Ai.isCapture(c, it);
        if (cap) t.add(F_CAP);
        if (w.startsWith("Meme") || w.startsWith("Cadena")) t.add(F_MEME);
        if (w.startsWith("Documento")) t.add(F_DOC);
        if (o.optInt("f") > 0) t.add(F_FACE);
        Auto.tags(c, it, o, cap, t);
        for (String l : o.optString("L").split("\\|")) if (ANIMALS.contains(l)) { t.add(F_ANIMAL); break; }
        if (o.has("qb") && o.optInt("qb") >= 0 && !cap && o.optString("t").length() < 40) {
            if (o.optInt("qb") < 40 && o.optInt("qm") > 30) t.add(F_BLUR);
            if (o.optInt("qm") < 35 || o.optInt("qd") > 70) t.add(F_DARK);
            if (o.optInt("qo") > 45) t.add(F_BURN);
        }
        return t;
    }
    /** Keys of exact copies (all but the oldest of each group). */
    static Set<String> dupExtras(Context c, List<Media.Item> l) {
        Map<String, List<Media.Item>> byHash = new HashMap<>();
        for (Media.Item it : l) { org.json.JSONObject o = Ai.entry(c, it); if (o == null) continue; String h = o.optString("h"); if (!h.isEmpty()) byHash.computeIfAbsent(h, x -> new ArrayList<>()).add(it); }
        Set<String> out = new HashSet<>();
        for (List<Media.Item> g0 : byHash.values()) if (g0.size() > 1) {
            Map<String, List<Media.Item>> full = new HashMap<>(); // confirm with the whole file
            for (Media.Item it : g0) { String h = Ai.fullHash(c, it); if (h != null) full.computeIfAbsent(h, x -> new ArrayList<>()).add(it); }
            for (List<Media.Item> g : full.values()) if (g.size() > 1) { g.sort((a, b) -> Long.compare(a.date, b.date)); for (int i = 1; i < g.size(); i++) out.add(g.get(i).key()); }
        }
        return out;
    }
    /** Last «Lo que encontré», saved so the home screen shows it at once. Items carry only their id. */
    static void saveStats(Context c, Stats s) {
        try { org.json.JSONObject o = new org.json.JSONObject().put("items", s.items).put("t", System.currentTimeMillis()); org.json.JSONObject f = new org.json.JSONObject();
            for (Map.Entry<String, List<Media.Item>> e : s.found.entrySet()) { org.json.JSONArray a = new org.json.JSONArray(); for (Media.Item it : e.getValue()) a.put(it.id);
                f.put(e.getKey(), new org.json.JSONObject().put("ids", a).put("b", s.bytes.getOrDefault(e.getKey(), 0L))); }
            o.put("found", f);
            try (java.io.FileWriter w = new java.io.FileWriter(new java.io.File(c.getFilesDir(), "found.json"))) { w.write(o.toString()); } } catch (Exception ignored) {}
    }
    static volatile long finishedAt;
    static long statsAge(Context c) { return new java.io.File(c.getFilesDir(), "found.json").lastModified(); }
    static Stats cachedStats(Context c) {
        try { java.io.File fl = new java.io.File(c.getFilesDir(), "found.json"); if (!fl.exists()) return null;
            org.json.JSONObject o = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(fl.toPath()), "UTF-8")); Stats s = new Stats(); s.items = o.optInt("items");
            org.json.JSONObject f = o.getJSONObject("found");
            for (Iterator<String> i = f.keys(); i.hasNext(); ) { String k = i.next(); org.json.JSONObject x = f.getJSONObject(k); org.json.JSONArray a = x.getJSONArray("ids"); List<Media.Item> l = new ArrayList<>();
                for (int j = 0; j < a.length(); j++) { Media.Item it = new Media.Item(); it.id = a.getLong(j); l.add(it); } s.found.put(k, l); s.bytes.put(k, x.optLong("b")); }
            return s; } catch (Exception e) { return null; }
    }
    static Stats stats(Context c) {
        Stats s = new Stats(); List<Media.Item> l = Media.pending(c, false); s.items = l.size();
        Set<String> dup = dupExtras(c, l); Auto.compute(c, l);
        for (Media.Item it : l) {
            for (int j = 0; j < N; j++) { if (!applies(j, it)) continue; s.all[j]++; if (isDone(c, j, it)) s.ok[j]++; else if (isFailed(c, j, it)) s.fail[j]++; else s.left[j]++; }
            for (String t : tags(c, it, dup)) s.add(t, it);
        }
        return s;
    }
}
