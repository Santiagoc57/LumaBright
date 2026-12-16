package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.tensorflow.lite.Interpreter;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** «Personas»: every face → 192 numbers (MobileFaceNet, on the phone); close numbers = same person. You give each group a name. */
class Faces {
    static final int D = 192; static final float SAME = 0.62f;
    static class Face { String key; Rect box; float[] v; }
    static class Group { String name; final List<Face> faces = new ArrayList<>(); float[] sum = new float[D]; final Set<String> photos = new LinkedHashSet<>(); }
    private static Interpreter net; private static FaceDetector det; private static List<Face> all; 

    private static synchronized Interpreter net(Context c) throws IOException {
        if (net != null) return net;
        File f = new File(c.getFilesDir(), "mobilefacenet.tflite");
        if (!f.exists() || f.length() < 1000) try (InputStream in = c.getAssets().open("models/mobilefacenet.tflite"); OutputStream out = new FileOutputStream(f)) { byte[] b = new byte[1 << 16]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
        Interpreter.Options o = new Interpreter.Options(); o.setNumThreads(Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
        return net = new Interpreter(f, o);
    }
    private static synchronized FaceDetector det() {
        if (det == null) det = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setMinFaceSize(0.08f).build());
        return det;
    }
    private static File file(Context c) { return new File(c.getFilesDir(), "faces.bin"); }
    static boolean has(Context c, Media.Item it) { JSONObject o = Ai.entry(c, it); return o != null && (o.has("fe") || (o.has("f") && o.optInt("f") == 0)); }

    /** Job: find the faces of one photo and store their numbers. */
    static boolean add(Context c, Media.Item it) {
        if (has(c, it)) return true;
        Bitmap b = Media.thumb(c, it, 720); if (b == null) { Ai.mark(c, it, "fe", 0); return false; }
        try {
            if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; }
            List<Face> found = new ArrayList<>();
            for (com.google.mlkit.vision.face.Face f : Tasks.await(det().process(InputImage.fromBitmap(b, 0)), 10, TimeUnit.SECONDS)) {
                Rect r = f.getBoundingBox(); int s = (int) (Math.max(r.width(), r.height()) * 1.15f); if (s < 44) continue;
                int cx = r.centerX(), cy = r.centerY(); Rect sq = new Rect(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
                if (!sq.intersect(0, 0, b.getWidth(), b.getHeight()) || sq.width() < 40 || sq.height() < 40) continue;
                Bitmap crop = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, sq.left, sq.top, sq.width(), sq.height()), 112, 112, true);
                Face fc = new Face(); fc.key = it.key(); fc.v = embed(c, crop); crop.recycle();
                fc.box = new Rect(sq.left * 1000 / b.getWidth(), sq.top * 1000 / b.getHeight(), sq.right * 1000 / b.getWidth(), sq.bottom * 1000 / b.getHeight());
                found.add(fc);
            }
            synchronized (Faces.class) {
                try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file(c), true)))) {
                    for (Face f : found) { out.writeUTF(f.key); out.writeShort(f.box.left); out.writeShort(f.box.top); out.writeShort(f.box.right); out.writeShort(f.box.bottom); for (float x : f.v) out.writeFloat(x); }
                }
                if (all != null) all.addAll(found);
            }
            Ai.mark(c, it, "fe", found.size()); return true;
        } catch (Exception e) { Ai.mark(c, it, "fe", 0); return false; }
        finally { if (b != null && !b.isRecycled()) b.recycle(); }
    }
    private static float[] embed(Context c, Bitmap face) throws IOException {
        float[][][][] in = new float[2][112][112][3]; int[] px = new int[112 * 112]; face.getPixels(px, 0, 112, 0, 0, 112, 112);
        for (int y = 0; y < 112; y++) for (int x = 0; x < 112; x++) { int p = px[y * 112 + x];
            in[0][y][x][0] = (((p >> 16) & 255) - 127.5f) / 128f; in[0][y][x][1] = (((p >> 8) & 255) - 127.5f) / 128f; in[0][y][x][2] = ((p & 255) - 127.5f) / 128f; }
        in[1] = in[0]; float[][] out = new float[2][D];
        synchronized (Faces.class) { net(c).run(in, out); }
        return unit(out[0]);
    }
    static float[] unit(float[] v) { double n = 0; for (float x : v) n += x * x; n = Math.sqrt(n) + 1e-9; float[] o = new float[v.length]; for (int i = 0; i < v.length; i++) o[i] = (float) (v[i] / n); return o; }
    static float dot(float[] a, float[] b) { float d = 0; for (int i = 0; i < a.length; i++) d += a[i] * b[i]; return d; }

    static synchronized List<Face> load(Context c) {
        if (all != null) return all;
        all = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file(c))))) {
            while (true) { Face f = new Face(); f.key = in.readUTF(); f.box = new Rect(in.readShort(), in.readShort(), in.readShort(), in.readShort()); f.v = new float[D]; for (int i = 0; i < D; i++) f.v[i] = in.readFloat(); all.add(f); }
        } catch (EOFException ignored) {} catch (IOException ignored) {}
        return all;
    }
    static synchronized void clearAll(Context c) { file(c).delete(); all = null; }

    // ---------- names: a name = the average face of the group you named ----------
    static Map<String, float[]> named(Context c) {
        Map<String, float[]> m = new LinkedHashMap<>();
        try { JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}")); for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); JSONArray a = o.getJSONArray(k); float[] v = new float[D]; for (int j = 0; j < D; j++) v[j] = (float) a.getDouble(j); m.put(k, v); } } catch (Exception ignored) {}
        return m;
    }
    static void setName(Context c, Group g, String name) {
        try { JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}"));
            if (g.name != null) o.remove(g.name);
            if (name != null && !name.trim().isEmpty()) { JSONArray a = new JSONArray(); for (float x : unit(g.sum)) a.put((double) x); o.put(name.trim(), a); }
            Media.prefs(c).edit().putString("people", o.toString()).apply(); } catch (Exception ignored) {}
    }
    /** «No es X»: these photos never go into X again. */
    static void exclude(Context c, String name, Set<String> photoKeys) {
        Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("pex_" + name, new HashSet<>())); s.addAll(photoKeys); Media.prefs(c).edit().putStringSet("pex_" + name, s).apply();
    }
    /** «Son la misma persona»: one name for several groups (its face = average of all of them). */
    static void merge(Context c, List<Group> gs, String name) {
        Group m = new Group(); for (Group g : gs) { float[] u = unit(g.sum); for (int i = 0; i < D; i++) m.sum[i] += u[i]; }
        try { JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}")); for (Group g : gs) if (g.name != null) o.remove(g.name); Media.prefs(c).edit().putString("people", o.toString()).apply(); } catch (Exception ignored) {}
        setName(c, m, name);
    }
    /** Groups of the same person (named ones first). Only photos still in the list count. */
    static List<Group> groups(Context c, Set<String> onlyKeys) {
        List<Group> g = new ArrayList<>();
        for (Map.Entry<String, float[]> e : named(c).entrySet()) { Group x = new Group(); x.name = e.getKey(); x.sum = e.getValue().clone(); g.add(x); }
        int seeded = g.size(); Map<String, Set<String>> ex = new HashMap<>(); for (Group x : g) ex.put(x.name, Media.prefs(c).getStringSet("pex_" + x.name, Collections.emptySet()));
        for (Face f : new ArrayList<>(load(c))) {
            if (onlyKeys != null && !onlyKeys.contains(f.key)) continue;
            Group best = null; float bs = SAME;
            for (int i = 0; i < g.size(); i++) { Group x = g.get(i); if (i < seeded && ex.get(x.name).contains(f.key)) continue; float s = dot(f.v, unit(x.sum)); if (i < seeded) s += 0.02f; if (s > bs) { bs = s; best = x; } }
            if (best == null) { best = new Group(); g.add(best); }
            best.faces.add(f); best.photos.add(f.key); if (best.faces.size() > 1 || best.name == null) for (int i = 0; i < D; i++) best.sum[i] += f.v[i];
        }
        g.removeIf(x -> x.photos.isEmpty() || (x.name == null && x.photos.size() < 3));
        g.sort((a, b) -> a.name != null && b.name == null ? -1 : a.name == null && b.name != null ? 1 : b.photos.size() - a.photos.size());
        return g;
    }
    /** Square crop of the face, for the round picture. */
    static Bitmap crop(Context c, Media.Item it, Rect box, int px) {
        Bitmap b = Media.thumb(c, it, 720); if (b == null) return null;
        try { if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; }
            Rect r = new Rect(box.left * b.getWidth() / 1000, box.top * b.getHeight() / 1000, box.right * b.getWidth() / 1000, box.bottom * b.getHeight() / 1000);
            if (!r.intersect(0, 0, b.getWidth(), b.getHeight()) || r.width() < 4) return null;
            Bitmap o = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height()), px, px, true); b.recycle(); return o;
        } catch (Exception e) { return null; }
    }
}
