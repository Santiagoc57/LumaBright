package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.*;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.tasks.components.containers.Detection;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector;
import java.io.*;
import java.util.*;

/**
 * Pets, like faces: MediaPipe finds each cat / dog in the photo (EfficientDet-Lite0, on the phone), Gemma reads just that cut-out.
 * A pet is then «cut-outs close to the ones you said are Michi» — much more exact than the whole photo.
 */
class Pets {
    private static ObjectDetector det;
    private static Map<String, List<float[]>> crops; // key → one vector per animal in the photo (empty = none)
    private static File file(Context c) { return new File(c.getFilesDir(), "pets.bin"); }
    private static synchronized Map<String, List<float[]>> load(Context c) {
        if (crops != null) return crops; crops = new HashMap<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file(c))))) {
            while (true) { String k = in.readUTF(); int n = in.readByte(); List<float[]> l = new ArrayList<>();
                for (int i = 0; i < n; i++) { float[] v = new float[Meaning.DIM]; for (int d = 0; d < v.length; d++) v[d] = in.readFloat(); l.add(v); } crops.put(k, l); }
        } catch (Exception ignored) {}
        return crops;
    }
    private static synchronized void put(Context c, String k, List<float[]> l) {
        load(c).put(k, l);
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file(c), true)))) {
            o.writeUTF(k); o.writeByte(l.size()); for (float[] v : l) for (float f : v) o.writeFloat(f); } catch (Exception ignored) {}
    }
    static synchronized void clear(Context c) { file(c).delete(); crops = new HashMap<>(); }
    static List<float[]> of(Context c, String key) { return load(c).get(key); }

    private static final Set<String> ANIMAL = new HashSet<>(Arrays.asList("Cat", "Dog", "Pet", "Shetland sheepdog"));
    /** Only photos ML Kit already saw an animal in (or that you marked as a pet). */
    static boolean candidate(Context c, Media.Item it) {
        if (it.video) return false; if (marked(c).contains(it.key())) return true;
        org.json.JSONObject o = Ai.entry(c, it); if (o == null) return false;
        for (String l : o.optString("L").split("\\|")) if (ANIMAL.contains(l)) return true;
        return false;
    }
    static volatile Set<String> marked;
    private static Set<String> marked(Context c) {
        Set<String> m = marked; if (m != null) return m; m = new HashSet<>();
        for (String p : Find.pets(c)) m.addAll(Find.petExamples(c, p)); return marked = m;
    }
    static boolean done(Context c, Media.Item it) { return it.video || (Ai.analyzed(c, it) && !candidate(c, it)) || load(c).containsKey(it.key()); }
    private static synchronized ObjectDetector det(Context c) {
        if (det == null) det = ObjectDetector.createFromOptions(c, ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/efficientdet_lite0.tflite").build())
            .setRunningMode(RunningMode.IMAGE).setMaxResults(4).setScoreThreshold(0.3f).setCategoryAllowlist(Arrays.asList("cat", "dog")).build());
        return det;
    }
    /** Finds the animals, cuts each out (a bit of margin, square) and reads it with Gemma. */
    static boolean add(Context c, Media.Item it) { return add(c, it, false); }
    static boolean add(Context c, Media.Item it, boolean force) {
        if (!force && done(c, it)) return true;
        Bitmap b = Media.thumb(c, it, 960); if (b == null) return false;
        try {
            if (b.getConfig() != Bitmap.Config.ARGB_8888) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; }
            List<float[]> out = new ArrayList<>();
            for (Detection d : det(c).detect(new BitmapImageBuilder(b).build()).detections()) {
                RectF r = d.boundingBox(); float side = Math.max(r.width(), r.height()) * 1.15f; if (side < 64) continue;
                int cx = (int) r.centerX(), cy = (int) r.centerY(), s = (int) Math.min(side, Math.min(b.getWidth(), b.getHeight()));
                int x = Math.max(0, Math.min(b.getWidth() - s, cx - s / 2)), y = Math.max(0, Math.min(b.getHeight() - s, cy - s / 2));
                Bitmap cut = Bitmap.createBitmap(b, x, y, s, s); Bitmap sq = Bitmap.createScaledBitmap(cut, 448, 448, true);
                out.add(Meaning.bitmap(c, sq)); if (sq != cut) sq.recycle(); cut.recycle();
            }
            put(c, it.key(), out); return true;
        } catch (Throwable e) { Meaning.error = "Mascotas: " + e.getMessage(); return false; }
        finally { b.recycle(); }
    }
    static float dot(float[] a, float[] b) { float d = 0; for (int i = 0; i < a.length; i++) d += a[i] * b[i]; return d; }
}
