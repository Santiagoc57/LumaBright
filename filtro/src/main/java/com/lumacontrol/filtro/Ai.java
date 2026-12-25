package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;
import com.google.mlkit.vision.label.*;
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * On-device AI (ML Kit, nothing leaves the phone): faces, text and what's in the picture → a suggestion.
 *   KEEP: people, babies, pets, places, food… · TRASH: «buenos días» chains, memes, screenshots, duplicates · ASK: the rest.
 */
class Ai {
    static final int KEEP = 1, TRASH = -1, ASK = 0;
    static class Verdict { int kind; String why, desc = ""; Verdict(int k, String w) { kind = k; why = w; } }

    private static FaceDetector faces; private static ImageLabeler labeler; private static TextRecognizer text;
    private static synchronized void init() {
        if (faces != null) return;
        faces = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).setMinFaceSize(0.08f).build());
        labeler = ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build());
        text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    }
    static final String[] CHAIN = {"buenos dias", "buenos días", "buenas noches", "buenas tardes", "bendicion", "bendición", "feliz dia", "feliz día", "feliz lunes", "feliz martes",
        "feliz miercoles", "feliz miércoles", "feliz jueves", "feliz viernes", "feliz sabado", "feliz sábado", "feliz domingo", "dios te", "dios los", "amen", "amén", "comparte", "reenvia", "reenvía", "jajaja", "good morning", "happy friday", "happy monday", "have a blessed", "god bless", "share this with", "forward this to"};
    private static final Set<String> NICE = new HashSet<>(Arrays.asList("Baby", "Child", "Smile", "Selfie", "Team", "Dog", "Cat", "Pet", "Bird", "Flower", "Beach", "Mountain", "Lake",
        "Sky", "Sunset", "Food", "Cake", "Party", "Wedding", "Christmas", "Event", "Bride", "Pool", "Garden", "Snow", "Vacation", "Skyscraper", "Car"));
    private static final Set<String> FLAT = new HashSet<>(Arrays.asList("Poster", "Comics", "Cartoon", "Font", "Menu", "Text", "Paper", "Screenshot", "Web page", "Document"));

    private static JSONObject cache;
    private static synchronized JSONObject cache(Context c) {
        if (cache != null) return cache;
        try (FileInputStream in = new FileInputStream(new File(c.getFilesDir(), "ai.json"))) { cache = new JSONObject(new String(in.readAllBytes(), "UTF-8")); } catch (Exception e) { cache = new JSONObject(); }
        return cache;
    }
    static synchronized void save(Context c) {
        try (FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), "ai.json"))) { out.write(cache(c).toString().getBytes("UTF-8")); } catch (Exception ignored) {}
    }
    /** Screenshot or text-heavy capture, from cached analysis. */
    static boolean isCapture(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o != null && (o.optString("L").contains("Screenshot") || o.optString("t").length() > 140); }
    /** [keep, trash, ask] counts of OpenAI answers among these items. */
    static int[] cloudStats(Context c, List<Media.Item> l) { int[] r = new int[3]; for (Media.Item it : l) { JSONObject o = cache(c).optJSONObject(it.key()); if (o != null && o.has("ck")) { int k = o.optInt("ck"); r[k == KEEP ? 0 : k == TRASH ? 1 : 2]++; } } return r; }
    /** Doubtful? Old OpenAI answer if there is one, else EmbeddingGemma's opinion (on the phone). */
    private static Verdict smart(Context c, Media.Item it, JSONObject o, Verdict v) {
        if (v.kind != ASK) return v;
        if (o.has("ck")) return new Verdict(o.optInt("ck"), o.optString("cw"));
        Verdict m = Meaning.zero(c, it); return m != null ? m : v;
    }
    static boolean hasCloud(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o != null && o.has("ck"); }
    static synchronized void setCloud(Context c, String key, Verdict v) {
        try { JSONObject o = cache(c).optJSONObject(key); if (o == null) o = new JSONObject(); o.put("ck", v.kind).put("cw", v.why); if (v.desc != null && !v.desc.isEmpty()) o.put("cd", v.desc); cache(c).put(key, o); } catch (org.json.JSONException ignored) {}
    }
    /** AI-only verdict (for learning what you corrected). */
    static Verdict cachedRaw(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key());
        if (o == null || !o.has("f")) return null;
        return smart(c, it, o, classify(c, it, o));
    }
    static Verdict cached(Context c, Media.Item it) {
        Verdict v = cachedRaw(c, it); if (v == null) return null;
        JSONObject o = cache(c).optJSONObject(it.key());
        return Learn.adjust(c, it, v, o.optInt("f"));
    }

    /** Blocking (call off the main thread). */
    /** Searchable text of an analysed photo (what it says + what's in it), or null if not analysed with text yet. */
    static String searchable(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key()); if (o == null || !(o.has("t") || o.has("cd"))) return null;
        return plain(o.optString("t") + " " + o.optString("l") + " " + o.optString("w") + " " + o.optString("cd") + " " + o.optString("cw") + " " + (it.chat == null ? "" : it.chat));
    }
    /** Lowercase without accents, so «cafe» finds «café». */
    static String plain(String s) { return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
    /** Reads text/labels for a photo already judged before text was stored. */
    static void index(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key());
        if (it.video || (o != null && o.has("f"))) return;
        extract(c, it);
    }
    /** Final verdict: AI features → your criteria → your chat rules → what it learned from you. Blocking. */
    static synchronized Verdict judge(Context c, Media.Item it, Set<String> seenHashes) {
        Verdict v = raw(c, it, seenHashes);
        return Learn.adjust(c, it, v, faces(c, it));
    }
    static JSONObject entry(Context c, Media.Item it) { return cache(c).optJSONObject(it.key()); }
    private static synchronized JSONObject ensure(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key());
        if (o == null) { o = new JSONObject(); try { cache(c).put(it.key(), o); } catch (Exception ignored) {} }
        return o;
    }
    /** Remove some fields from every entry («Rehacer todo» of a job). */
    static synchronized void clearFields(Context c, String... f) {
        JSONObject a = cache(c); for (Iterator<String> i = a.keys(); i.hasNext(); ) { JSONObject o = a.optJSONObject(i.next()); if (o != null) for (String k : f) o.remove(k); }
        save(c);
    }
    static void mark(Context c, Media.Item it, String k, int v) { JSONObject o = ensure(c, it); try { synchronized (Ai.class) { o.put(k, v); } } catch (Exception ignored) {} }
    static boolean hasHash(Context c, Media.Item it) { JSONObject o = entry(c, it); return o != null && o.has("h"); }
    /** Duplicates job: exact fingerprint (size + first 64 KB). */
    static boolean dupHash(Context c, Media.Item it) {
        JSONObject o = ensure(c, it); if (o.has("h")) return true;
        String h = md5(c, it); try { synchronized (Ai.class) { o.put("h", h == null ? "" : h); } } catch (Exception ignored) {}
        return h != null;
    }
    static boolean hasQuality(Context c, Media.Item it) { JSONObject o = entry(c, it); return o != null && o.has("qb"); }
    /** Quality job: sharpness (Laplacian variance), brightness, % dark and % burnt pixels. */
    static boolean quality(Context c, Media.Item it) {
        JSONObject o = ensure(c, it); if (o.has("qb")) return true;
        Bitmap b = Media.thumb(c, it, 256);
        try {
            if (b == null) { synchronized (Ai.class) { o.put("qb", -1); } return false; }
            if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; if (b == null) return false; }
            measure(o, b); return true;
        } catch (Exception e) { return false; }
        finally { if (b != null && !b.isRecycled()) b.recycle(); }
    }
    /** Fills qb/qm/qd/qo from a picture (scaled to 256 px so thresholds stay the same). */
    static void measure(JSONObject o, Bitmap src) throws Exception {
            Bitmap b = src; int mx = Math.max(src.getWidth(), src.getHeight());
            if (mx > 256) b = Bitmap.createScaledBitmap(src, Math.max(1, src.getWidth() * 256 / mx), Math.max(1, src.getHeight() * 256 / mx), true);
            int w = b.getWidth(), h = b.getHeight(); int[] px = new int[w * h]; b.getPixels(px, 0, w, 0, 0, w, h);
            int[] g = new int[w * h]; long sum = 0; int dark = 0, burnt = 0;
            for (int i = 0; i < px.length; i++) { int p = px[i]; int l = (((p >> 16) & 255) * 3 + ((p >> 8) & 255) * 6 + (p & 255)) / 10; g[i] = l; sum += l; if (l < 25) dark++; if (l > 245) burnt++; }
            double m = 0, m2 = 0; int n = 0;
            for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) { int i = y * w + x; int lap = g[i - 1] + g[i + 1] + g[i - w] + g[i + w] - 4 * g[i]; m += lap; m2 += (double) lap * lap; n++; }
            double var = n == 0 ? 0 : m2 / n - (m / n) * (m / n);
            synchronized (Ai.class) { o.put("qb", (int) var).put("qm", (int) (sum / px.length)).put("qd", dark * 100 / px.length).put("qo", burnt * 100 / px.length); }
            if (b != src) b.recycle();
    }
    /** What a photo is, for «Lo que encontré» (no learning / no model). */
    static String why(Context c, Media.Item it) { JSONObject o = entry(c, it); return o == null || !o.has("f") ? "" : classify(c, it, o).why; }
    /** Step 1 already done for this item (ML Kit features stored). */
    static boolean analyzed(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o != null && o.has("f"); }
    /** Failed twice (corrupt / unreadable): not retried until «Reintentar». */
    static boolean failed(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o != null && !o.has("f") && o.optInt("x") >= 2; }
    static synchronized void markFail(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key());
        try { if (o == null) { o = new JSONObject(); cache(c).put(it.key(), o); } if (!o.has("f")) o.put("x", o.optInt("x") + 1); } catch (Exception ignored) {}
    }
    static synchronized int retryFailed(Context c) {
        JSONObject a = cache(c); List<String> k = new ArrayList<>(); for (Iterator<String> i = a.keys(); i.hasNext(); ) { String x = i.next(); JSONObject o = a.optJSONObject(x); if (o != null && !o.has("f") && o.has("x")) k.add(x); }
        for (String x : k) a.remove(x); save(c); return k.size();
    }
    /** Step 1 for one item: ML Kit once (returns false if it could not be read). */
    static boolean analyze(Context c, Media.Item it) { if (analyzed(c, it)) return true; if (extract(c, it) != null) return true; markFail(c, it); return false; }
    /** Faces with eyes measured («eo» = the most closed face, 0..100; -1 = no clear face). Old photos get it on the next «Analizar». */
    static boolean needsEyes(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o != null && o.optInt("f") > 0 && !it.video && !o.has("eo"); }
    private static com.google.mlkit.vision.face.FaceDetector eyesDet;
    static void eyes(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key()); if (o == null) return;
        synchronized (Ai.class) { if (eyesDet == null) eyesDet = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL).setMinFaceSize(0.15f).build()); }
        Bitmap b = Media.thumb(c, it, 640); int eo = -1;
        if (b != null) try {
            if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; }
            for (com.google.mlkit.vision.face.Face f : Tasks.await(eyesDet.process(InputImage.fromBitmap(b, 0)), 8, TimeUnit.SECONDS)) {
                Float l = f.getLeftEyeOpenProbability(), r = f.getRightEyeOpenProbability(); if (l == null || r == null) continue;
                int v = (int) ((l + r) * 50); eo = eo < 0 ? v : Math.min(eo, v); }
        } catch (Exception ignored) {} finally { if (b != null) b.recycle(); }
        try { synchronized (Ai.class) { o.put("eo", eo); } } catch (Exception ignored) {}
    }
    static int faces(Context c, Media.Item it) { JSONObject o = cache(c).optJSONObject(it.key()); return o == null ? 0 : o.optInt("f", 0); }
    /** What the AI thinks with your criteria (no rules / learning). Cached features are re-classified instantly when criteria change. */
    static Verdict raw(Context c, Media.Item it, Set<String> seenHashes) {
        String h = Crit.on(c, "dup") ? hash(c, it) : null;
        if (h != null && seenHashes != null && !seenHashes.add(h)) return new Verdict(TRASH, "Duplicado");
        JSONObject o = cache(c).optJSONObject(it.key());
        if (o == null || !o.has("f")) o = extract(c, it);
        if (o == null) return new Verdict(ASK, "Sin vista previa");
        return smart(c, it, o, classify(c, it, o)); // OpenAI answers come from the batch (or the one-by-one screen), never block analysis here
    }
    /** Runs ML Kit once and stores faces, text and labels. */
    private static JSONObject extract(Context c, Media.Item it) {
        init();
        Bitmap b = Media.thumb(c, it, 640);
        if (b == null) return null;
        if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; if (b == null) return null; }
        try {
            InputImage img = InputImage.fromBitmap(b, 0);
            int nFaces = Tasks.await(faces.process(img), 8, TimeUnit.SECONDS).size();
            String txt = Tasks.await(text.process(img), 8, TimeUnit.SECONDS).getText().toLowerCase(Locale.ROOT);
            StringBuilder raw = new StringBuilder(), sp = new StringBuilder();
            for (ImageLabel l : Tasks.await(labeler.process(img), 8, TimeUnit.SECONDS)) { raw.append(l.getText()).append('|'); sp.append(es(l.getText())).append(' '); }
            JSONObject o = new JSONObject().put("f", nFaces).put("t", txt.length() > 600 ? txt.substring(0, 600) : txt).put("L", raw.toString()).put("l", sp.toString()).put("k", ASK).put("w", "");
            JSONObject prev = cache(c).optJSONObject(it.key()); if (prev != null) for (String k2 : new String[]{"h", "H", "qb", "qm", "qd", "qo", "eo", "ck", "cw", "cd"}) if (prev.has(k2)) o.put(k2, prev.get(k2));
            if (!it.video) { try { if (!o.has("qb")) measure(o, b); } catch (Exception ignored) {} Similar.from(c, it, b); }
            synchronized (Ai.class) { cache(c).put(it.key(), o); }
            return o;
        } catch (Exception e) { return null; }
        finally { b.recycle(); }
    }
    static Verdict classify(Context c, Media.Item it, JSONObject o) {
        int nFaces = o.optInt("f"); String txt = o.optString("t"); String sp = o.optString("l");
        Set<String> labels = new HashSet<>(Arrays.asList(o.optString("L").split("\\|"))); labels.remove("");
        String hay = txt + " " + sp;
        for (String w : Crit.words(c, "keepWords")) if (hay.contains(w)) return new Verdict(KEEP, "Tu palabra «" + w + "»");
        for (String w : Crit.words(c, "junkWords")) if (hay.contains(w)) return new Verdict(TRASH, "Tu palabra «" + w + "»");
        if (Crit.on(c, "chain")) for (String w : CHAIN) if (txt.contains(w)) return new Verdict(TRASH, "Cadena / saludo («" + w + "»)");
        boolean flat = false; for (String l : labels) if (FLAT.contains(l)) flat = true;
        int letters = txt.replaceAll("[^a-záéíóúñ]", "").length();
        if (Crit.on(c, "faces") && nFaces > 0 && letters < 60) return new Verdict(KEEP, nFaces == 1 ? "Una persona" : nFaces + " personas");
        if (Crit.on(c, "faces") && it.video && nFaces > 0) return new Verdict(KEEP, "Video con personas");
        if (letters > 140) {
            if (flat && Crit.on(c, "textMeme")) return new Verdict(TRASH, "Meme o captura con mucho texto");
            if (!flat && Crit.on(c, "docs")) return new Verdict(KEEP, "Documento o recibo");
            return new Verdict(ASK, flat ? "Captura con mucho texto" : "Documento o captura (¿recibo?)");
        }
        if (Crit.on(c, "flatMeme") && flat && letters > 20) return new Verdict(TRASH, "Meme / afiche");
        if (Crit.on(c, "screens") && labels.contains("Screenshot")) return new Verdict(TRASH, "Captura de pantalla");
        if (Crit.on(c, "scenes")) for (String l : labels) if (NICE.contains(l)) return new Verdict(KEEP, "Foto: " + es(l));
        if (Crit.on(c, "small") && it.size < 40_000 && !it.video) return new Verdict(TRASH, "Imagen pequeña reenviada");
        if (Crit.on(c, "oldVideo") && it.video && System.currentTimeMillis() - it.date > 180L * 86400_000 && nFaces == 0) return new Verdict(TRASH, "Video viejo sin personas");
        return new Verdict(ASK, labels.isEmpty() ? "Sin pistas" : "Contiene: " + es(labels.iterator().next()));
    }
    /** Size + first 64 KB: same picture forwarded in several groups. */
    private static String hash(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key()); if (o != null && o.has("h")) return o.optString("h");
        String h = md5(c, it); if (h != null && o != null) { try { synchronized (Ai.class) { o.put("h", h); } } catch (Exception ignored) {} }
        return h;
    }
    /** Whole-file MD5 (only for candidates that already share size + first 64 KB). Cached as «H». */
    static String fullHash(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key()); if (o != null && o.has("H")) return o.optString("H");
        String h = null;
        try (InputStream in = c.getContentResolver().openInputStream(it.uri)) { MessageDigest md = MessageDigest.getInstance("MD5"); byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) md.update(b, 0, n); h = new java.math.BigInteger(1, md.digest()).toString(16); }
        catch (Exception ignored) {}
        if (h != null && o != null) try { synchronized (Ai.class) { o.put("H", h); } } catch (Exception ignored) {}
        return h;
    }
    private static String md5(Context c, Media.Item it) {
        try (InputStream in = c.getContentResolver().openInputStream(it.uri)) {
            MessageDigest md = MessageDigest.getInstance("MD5"); byte[] b = new byte[65536]; int n = in.read(b); if (n > 0) md.update(b, 0, n);
            return it.size + ":" + new java.math.BigInteger(1, md.digest()).toString(16);
        } catch (Exception e) { return null; }
    }
    private static String es(String l) {
        switch (l) {
            case "Baby": return "bebé"; case "Child": return "niños"; case "Smile": return "sonrisas"; case "Dog": return "perro"; case "Cat": return "gato"; case "Pet": return "mascota";
            case "Flower": return "flores"; case "Beach": return "playa"; case "Mountain": return "montaña"; case "Sky": return "cielo"; case "Sunset": return "atardecer";
            case "Food": return "comida"; case "Cake": return "torta"; case "Party": return "fiesta"; case "Wedding": return "boda"; case "Christmas": return "navidad";
            case "Team": return "grupo"; case "Selfie": return "selfie"; case "Car": return "carro"; case "Vacation": return "paseo"; default: return l.toLowerCase(Locale.ROOT);
        }
    }
}
