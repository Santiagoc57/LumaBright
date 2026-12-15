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
    static class Verdict { int kind; String why; Verdict(int k, String w) { kind = k; why = w; } }

    private static FaceDetector faces; private static ImageLabeler labeler; private static TextRecognizer text;
    private static synchronized void init() {
        if (faces != null) return;
        faces = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).setMinFaceSize(0.08f).build());
        labeler = ImageLabeling.getClient(new ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build());
        text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    }
    private static final String[] CHAIN = {"buenos dias", "buenos días", "buenas noches", "buenas tardes", "bendicion", "bendición", "feliz dia", "feliz día", "feliz lunes", "feliz martes",
        "feliz miercoles", "feliz miércoles", "feliz jueves", "feliz viernes", "feliz sabado", "feliz sábado", "feliz domingo", "dios te", "dios los", "amen", "amén", "comparte", "reenvia", "reenvía", "jajaja"};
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
    static Verdict cached(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key());
        return o == null ? null : new Verdict(o.optInt("k"), o.optString("w"));
    }

    /** Blocking (call off the main thread). */
    /** Searchable text of an analysed photo (what it says + what's in it), or null if not analysed with text yet. */
    static String searchable(Context c, Media.Item it) {
        JSONObject o = cache(c).optJSONObject(it.key()); if (o == null || !o.has("t")) return null;
        return (o.optString("t") + " " + o.optString("l") + " " + o.optString("w")).toLowerCase(Locale.ROOT);
    }
    /** Reads text/labels for a photo already judged before text was stored. */
    static void index(Context c, Media.Item it) {
        if (searchable(c, it) != null || it.video) return;
        init(); Bitmap b = Media.thumb(c, it, 800); if (b == null) return;
        try { InputImage img = InputImage.fromBitmap(b, 0);
            String txt = Tasks.await(text.process(img), 8, TimeUnit.SECONDS).getText().toLowerCase(Locale.ROOT);
            StringBuilder lb = new StringBuilder(); for (ImageLabel l : Tasks.await(labeler.process(img), 8, TimeUnit.SECONDS)) lb.append(es(l.getText())).append(' ');
            JSONObject o = cache(c).optJSONObject(it.key()); if (o == null) o = new JSONObject().put("k", ASK).put("w", "");
            o.put("t", txt.length() > 600 ? txt.substring(0, 600) : txt).put("l", lb.toString());
            synchronized (Ai.class) { cache(c).put(it.key(), o); }
        } catch (Exception ignored) {} finally { b.recycle(); }
    }
    static synchronized Verdict judge(Context c, Media.Item it, Set<String> seenHashes) {
        Verdict v = cached(c, it);
        if (v != null && v.why.indexOf("Duplicad") < 0) return v;
        String h = hash(c, it);
        if (h != null && !seenHashes.add(h)) return put(c, it, new Verdict(TRASH, "Duplicado (ya la tienes)"));
        if (v != null) { if (v.kind == ASK && Cloud.on(c) && !v.why.startsWith("☁")) return askOrCloud(c, it, v); return v; }
        init();
        Bitmap b = Media.thumb(c, it, 640);
        if (b == null) return put(c, it, new Verdict(ASK, "Sin vista previa"));
        try {
            InputImage img = InputImage.fromBitmap(b, 0);
            int nFaces = Tasks.await(faces.process(img), 8, TimeUnit.SECONDS).size();
            String txt = Tasks.await(text.process(img), 8, TimeUnit.SECONDS).getText().toLowerCase(Locale.ROOT);
            List<ImageLabel> ls = Tasks.await(labeler.process(img), 8, TimeUnit.SECONDS);
            Set<String> labels = new HashSet<>(); for (ImageLabel l : ls) labels.add(l.getText());
            lastText = txt; lastLabels = labels;
            for (String w : CHAIN) if (txt.contains(w)) return put(c, it, new Verdict(TRASH, "Cadena / saludo («" + w + "»)"));
            boolean flat = false; for (String l : labels) if (FLAT.contains(l)) flat = true;
            int letters = txt.replaceAll("[^a-záéíóúñ]", "").length();
            if (nFaces > 0 && letters < 60) return put(c, it, new Verdict(KEEP, nFaces == 1 ? "Una persona" : nFaces + " personas"));
            if (it.video && nFaces > 0) return put(c, it, new Verdict(KEEP, "Video con personas"));
            if (letters > 140) return flat ? put(c, it, new Verdict(TRASH, "Meme o captura con mucho texto")) : askOrCloud(c, it, new Verdict(ASK, "Documento o captura (¿recibo?)"));
            if (flat && letters > 20) return put(c, it, new Verdict(TRASH, "Meme / imagen reenviada"));
            for (String l : labels) if (NICE.contains(l)) return put(c, it, new Verdict(KEEP, "Foto: " + es(l)));
            if (it.size < 40_000 && !it.video) return put(c, it, new Verdict(TRASH, "Imagen pequeña reenviada"));
            return askOrCloud(c, it, new Verdict(ASK, labels.isEmpty() ? "Sin pistas" : "Contiene: " + es(labels.iterator().next())));
        } catch (Exception e) { return put(c, it, new Verdict(ASK, "No se pudo analizar")); }
        finally { b.recycle(); }
    }
    /** Hybrid: only the doubtful ones go to OpenAI (if you turned it on). */
    private static Verdict askOrCloud(Context c, Media.Item it, Verdict local) {
        if (!Cloud.on(c)) return put(c, it, local);
        Verdict v = Cloud.judge(c, it);
        return put(c, it, v != null ? v : local);
    }
    private static String lastText; private static Set<String> lastLabels;
    private static Verdict put(Context c, Media.Item it, Verdict v) {
        try { JSONObject o = new JSONObject().put("k", v.kind).put("w", v.why);
            if (lastText != null) { o.put("t", lastText.length() > 600 ? lastText.substring(0, 600) : lastText); StringBuilder b = new StringBuilder(); for (String l : lastLabels) b.append(es(l)).append(' '); o.put("l", b.toString()); }
            synchronized (Ai.class) { cache(c).put(it.key(), o); } } catch (Exception ignored) {}
        lastText = null; lastLabels = null;
        return v;
    }
    /** Size + first 64 KB: same picture forwarded in several groups. */
    private static String hash(Context c, Media.Item it) {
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
