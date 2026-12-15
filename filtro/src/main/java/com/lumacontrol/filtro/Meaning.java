package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import com.google.ai.edge.litertlm.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.util.*;

/**
 * Search by meaning, 100 % on the phone (like DigUp): Google's EmbeddingGemma 2 (text + images, 388 MB) turns each photo
 * and your words into vectors; the closest photos win. Vectors (256 numbers each) live in files/vec.bin.
 */
class Meaning {
    static final String URL = "https://huggingface.co/litert-community/embeddinggemma-2-text-vision-440m-litert-lm/resolve/main/embeddinggemma-2-text-vision-440m.litertlm";
    static final long SIZE = 387710976L; static final int DIM = 256, TOKENS = 70; // 70 image tokens instead of 280: much faster
    static int threads() { return Math.max(2, Math.min(6, Runtime.getRuntime().availableProcessors() - 2)); }
    static volatile boolean downloading, indexing; static volatile int done, total; static volatile long got; static volatile String error = "", speed = "";
    private static EmbeddingEngine engine; private static final Map<String, float[]> vecs = new java.util.concurrent.ConcurrentHashMap<>(); private static volatile boolean loaded;

    static File model(Context c) { return new File(c.getExternalFilesDir(null), "embeddinggemma2-440m.litertlm"); }
    static boolean ready(Context c) { return model(c).length() == SIZE; }
    static int count(Context c) { if (!loaded) load(c); return vecs.size(); }
    static boolean has(Context c, Media.Item it) { if (!loaded) load(c); return vecs.containsKey(it.key()); }
    static boolean failed(Context c, Media.Item it) { return Media.prefs(c).getStringSet("vecFail", Collections.emptySet()).contains(it.key()); }
    private static synchronized void markFail(Context c, Media.Item it) {
        Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("vecFail", Collections.emptySet())); s.add(it.key()); Media.prefs(c).edit().putStringSet("vecFail", s).apply();
    }
    /** Jobs: read one photo and append its vector. */
    static boolean add(Context c, Media.Item it) {
        if (has(c, it)) return true;
        float[] v; try { v = image(c, it); } catch (Throwable e) { error = "Modelo: " + e.getMessage(); v = null; }
        if (v == null) { markFail(c, it); return false; }
        synchronized (Meaning.class) {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file(c), true)))) { out.writeUTF(it.key()); for (float f : v) out.writeFloat(f); }
            catch (IOException e) { error = "Guardar: " + e.getMessage(); return false; }
            vecs.put(it.key(), v);
        }
        if (!error.isEmpty()) error = "";
        return true;
    }
    static synchronized void clearAll(Context c) { load(c); vecs.clear(); file(c).delete(); retryFailed(c); }
    static void retryFailed(Context c) { Media.prefs(c).edit().remove("vecFail").apply(); }

    static void download(Context ctx) {
        if (downloading) return; downloading = true; error = ""; Context c = ctx.getApplicationContext();
        new Thread(() -> {
            File part = new File(model(c).getPath() + ".part");
            try {
                long have = part.length();
                HttpURLConnection con = (HttpURLConnection) new URL(URL).openConnection(); con.setConnectTimeout(20000); con.setReadTimeout(60000);
                if (have > 0) con.setRequestProperty("Range", "bytes=" + have + "-");
                int code = con.getResponseCode(); if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                if (code == 200) have = 0;
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(part, have > 0)) {
                    byte[] buf = new byte[1 << 16]; int n; got = have;
                    while ((n = in.read(buf)) > 0) { out.write(buf, 0, n); got += n; }
                }
                if (part.length() != SIZE) throw new IOException("descarga incompleta");
                part.renameTo(model(c));
                Jobs.enqueue(c, Jobs.MEANING); // downloaded: start understanding the photos right away
            } catch (Exception e) { error = "Descarga: " + e.getMessage(); }
            downloading = false;
        }).start();
    }
    private static synchronized EmbeddingEngine engine(Context c) {
        if (engine != null) return engine;
        EmbeddingEngine e = new EmbeddingEngine(new EmbeddingEngineConfig(model(c).getPath(), new Backend.CPU(threads(), null), new Backend.CPU(threads(), null), null, c.getCacheDir().getPath(), null, null, TOKENS, null));
        e.initialize(); return engine = e;
    }
    private static float[] run(Context c, List<InputData> in) {
        return engine(c).computeEmbedding(in, new EmbeddingOptions(true, null, DIM, TOKENS)).getEmbedding();
    }
    static float[] text(Context c, String q) { return run(c, Collections.singletonList(new InputData.Text("task: search result | query: " + q))); }
    static float[] image(Context c, Media.Item it) {
        Bitmap b = Media.thumb(c, it, 512); if (b == null) return null;
        ByteArrayOutputStream jpg = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 85, jpg); b.recycle();
        return run(c, Collections.singletonList(new InputData.Image(jpg.toByteArray())));
    }

    /** Indexes every photo in the chosen albums that has no vector yet. Resumes where it left off. */
    static void index(Context ctx) {
        if (indexing || !ready(ctx)) return;
        Jobs.enqueue(ctx, Jobs.MEANING);
    }
    /** Runs inside IndexService (keeps going with the app closed or the screen off). */
    static void runIndex(Context c) {
        {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            try {
                labels(c);
                load(c);
                List<Media.Item> todo = new ArrayList<>(); for (Media.Item it : Media.pending(c, false)) if (!it.video && !vecs.containsKey(it.key()) && !failed(c, it)) todo.add(it);
                total = todo.size(); done = 0; long t0 = System.currentTimeMillis();
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file(c), true)))) {
                    for (Media.Item it : todo) {
                        if (!indexing) break;
                        float[] v = null; try { v = image(c, it); } catch (Throwable e) { error = "Modelo: " + e.getMessage(); if (done == 0 && count(c) == 0) break; }
                        if (v == null) markFail(c, it); else { out.writeUTF(it.key()); for (float f : v) out.writeFloat(f); synchronized (Meaning.class) { vecs.put(it.key(), v); } }
                        done++;
                        if (v != null && !error.isEmpty()) error = "";
                        if (done % 5 == 0) { out.flush(); long ms = (System.currentTimeMillis() - t0) / done; speed = String.format(Locale.US, "%.1f s por foto", ms / 1000f);
                            nm.notify(12, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true).setContentTitle("Paso 2 de 2 · entendiendo fotos").setContentIntent(PendingIntent.getActivity(c, 4, new Intent(c, AnalyzeActivity.class), PendingIntent.FLAG_IMMUTABLE))
                                .setContentText(done + " de " + total + " · " + speed + " · faltan ≈ " + left(ms * (total - done))).setProgress(total, done, false).build()); }
                    }
                }
            } catch (Throwable e) { error = "Modelo: " + e.getMessage(); }
            indexing = false;
        }
    }
    // Zero-shot: compare each doubtful photo with descriptions of keep / junk (plus your own words from Criterios).
    static final String[][] KEEP_L = {{"una foto personal de personas, familia o amigos", "personas"}, {"una mascota, un perro o un gato", "mascota"},
        {"un viaje, un paisaje o un lugar bonito", "viaje o lugar"}, {"un recibo, factura, comprobante de pago o documento", "documento"}, {"un bebé o niño", "niños"}};
    static final String[][] TRASH_L = {{"un meme con texto gracioso", "meme"}, {"una imagen de buenos días o buenas noches con flores y frases", "saludo de cadena"},
        {"un sticker o dibujo animado", "sticker"}, {"publicidad o promoción de un producto", "publicidad"}, {"una frase motivacional o religiosa sobre fondo decorado", "frase de cadena"}};
    private static volatile float[][] lk, lt; private static volatile String[] nk, nt;
    static synchronized void labels(Context c) {
        if (lk != null) return;
        List<String[]> k = new ArrayList<>(Arrays.asList(KEEP_L)), t = new ArrayList<>(Arrays.asList(TRASH_L));
        for (String w : Crit.words(c, "keepWords")) k.add(new String[]{w, w});
        for (String w : Crit.words(c, "junkWords")) t.add(new String[]{w, w});
        float[][] a = new float[k.size()][], b = new float[t.size()][]; String[] na = new String[k.size()], nb = new String[t.size()];
        for (int i = 0; i < a.length; i++) { a[i] = text(c, k.get(i)[0]); na[i] = k.get(i)[1]; }
        for (int i = 0; i < b.length; i++) { b[i] = text(c, t.get(i)[0]); nb[i] = t.get(i)[1]; }
        nk = na; nt = nb; lt = b; lk = a;
    }
    static void resetLabels() { lk = null; }
    /** Loads the model in the background so zero-shot is ready (only if photos were already read). */
    static void warm(Context ctx) {
        Context c = ctx.getApplicationContext();
        if (lk != null || !ready(c)) return;
        new Thread(() -> { try { if (count(c) > 0) labels(c); } catch (Throwable e) { error = "Modelo: " + e.getMessage(); } }).start();
    }
    static Ai.Verdict zero(Context c, Media.Item it) {
        float[][] a = lk, b = lt; if (a == null || b == null) return null;
        float[] v; synchronized (Meaning.class) { load(c); v = vecs.get(it.key()); } if (v == null) return null;
        int ia = 0, ib = 0; float sa = -9, sb = -9;
        for (int i = 0; i < a.length; i++) { float d = dot(v, a[i]); if (d > sa) { sa = d; ia = i; } }
        for (int i = 0; i < b.length; i++) { float d = dot(v, b[i]); if (d > sb) { sb = d; ib = i; } }
        String wk = "🧠 Parece " + nk[ia], wt = "🧠 Parece " + nt[ib];
        // your own taste: once you've decided enough photos, «like the ones you keep / trash» competes too
        loadLearn(c);
        if (nK >= 10 && nT >= 10) {
            float dk = dot(v, unit(sumK)), dt = dot(v, unit(sumT));
            if (dk > sa) { sa = dk; wk = "🧠 Como las que guardas"; } if (dt > sb) { sb = dt; wt = "🧠 Como las que borras"; }
        }
        if (sb - sa > margin(c, wt, Ai.KEEP)) return new Ai.Verdict(Ai.TRASH, wt);
        if (sa - sb > margin(c, wk, Ai.TRASH)) return new Ai.Verdict(Ai.KEEP, wk);
        return null;
    }
    /** Stricter when you often disagreed with this kind of guess, looser when you always agreed. */
    static float margin(Context c, String why, int disagreeKind) {
        int[] s = Learn.counts(c, Learn.kindKey(why)); int n = s[0] + s[1]; if (n < 3) return 0.03f;
        float wrong = (disagreeKind == Ai.KEEP ? s[0] : s[1]) / (float) n;
        return 0.015f + 0.08f * wrong;
    }
    static float[] vec(Context c, String key) { synchronized (Meaning.class) { load(c); return vecs.get(key); } }
    /** Closeness of every item with a vector to q (−1 if not read yet). */
    static Map<String, Float> scores(Context c, List<Media.Item> items, float[] q) {
        Map<String, Float> m = new HashMap<>(); for (Media.Item it : items) { float[] v = vec(c, it.key()); if (v != null) m.put(it.key(), dot(v, q)); } return m;
    }
    // ---- learns from you: average of the photos you kept vs. the ones you trashed ----
    private static float[] sumK, sumT; private static int nK, nT;
    private static File learnFile(Context c) { return new File(c.getFilesDir(), "vec_learn.bin"); }
    private static synchronized void loadLearn(Context c) {
        if (sumK != null) return; sumK = new float[DIM]; sumT = new float[DIM];
        try (DataInputStream in = new DataInputStream(new FileInputStream(learnFile(c)))) { nK = in.readInt(); nT = in.readInt(); for (int i = 0; i < DIM; i++) sumK[i] = in.readFloat(); for (int i = 0; i < DIM; i++) sumT[i] = in.readFloat(); } catch (IOException ignored) {}
    }
    static synchronized void learn(Context c, Media.Item it, int kind) {
        float[] v = vec(c, it.key()); if (v == null) return; loadLearn(c);
        float[] s = kind == Ai.KEEP ? sumK : sumT; for (int i = 0; i < DIM; i++) s[i] += v[i]; if (kind == Ai.KEEP) nK++; else nT++;
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(learnFile(c)))) { out.writeInt(nK); out.writeInt(nT); for (float f : sumK) out.writeFloat(f); for (float f : sumT) out.writeFloat(f); } catch (IOException ignored) {}
    }
    static synchronized void forget(Context c) { sumK = null; learnFile(c).delete(); }
    private static float[] unit(float[] s) { float n = 0; for (float f : s) n += f * f; n = (float) Math.sqrt(n); float[] r = new float[DIM]; if (n > 0) for (int i = 0; i < DIM; i++) r[i] = s[i] / n; return r; }
    static float dot(float[] x, float[] y) { float d = 0; for (int i = 0; i < DIM; i++) d += x[i] * y[i]; return d; }
    static String left(long ms) { long m = ms / 60000; return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min"; }
    private static File file(Context c) { return new File(c.getFilesDir(), "vec.bin"); }
    private static synchronized void load(Context c) {
        if (loaded) return; loaded = true;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file(c))))) {
            while (true) { String k = in.readUTF(); float[] v = new float[DIM]; for (int i = 0; i < DIM; i++) v[i] = in.readFloat(); vecs.put(k, v); }
        } catch (IOException ignored) {} // EOF (or a half-written last record)
    }
    /** Items ordered by closeness to the query; only those reasonably close. */
    static List<Media.Item> rank(Context c, List<Media.Item> items, float[] q, int max) {
        load(c);
        List<Object[]> s = new ArrayList<>();
        for (Media.Item it : items) { float[] v; synchronized (Meaning.class) { v = vecs.get(it.key()); } if (v == null) continue;
            float d = 0; for (int i = 0; i < DIM; i++) d += v[i] * q[i]; s.add(new Object[]{it, d}); }
        s.sort((a, b) -> Float.compare((float) b[1], (float) a[1]));
        List<Media.Item> r = new ArrayList<>(); if (s.isEmpty()) return r;
        float best = (float) s.get(0)[1];
        for (Object[] o : s) { if (r.size() >= max || (float) o[1] < best - 0.12f) break; r.add((Media.Item) o[0]); }
        return r;
    }
}
