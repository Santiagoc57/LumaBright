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
    static final int D = 192, VERSION = 2; static final float SAME = 0.6f, JOIN = 0.7f;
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
        if (det == null) det = FaceDetection.getClient(new FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL).setMinFaceSize(0.08f).build());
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
                Rect r = f.getBoundingBox(); int side = Math.max(r.width(), r.height()); if (side < 48) continue;
                if (Math.abs(f.getHeadEulerAngleY()) > 35) continue; // profile: the model can't tell who it is
                // level the eyes (alignment), then a tight square crop like the model was trained on
                float ang = f.getHeadEulerAngleZ();
                FaceLandmark le = f.getLandmark(FaceLandmark.LEFT_EYE), re = f.getLandmark(FaceLandmark.RIGHT_EYE);
                if (le != null && re != null) ang = (float) Math.toDegrees(Math.atan2(re.getPosition().y - le.getPosition().y, re.getPosition().x - le.getPosition().x));
                int big = (int) (side * 1.6f), cx = r.centerX(), cy = r.centerY(); Rect sq = new Rect(cx - big / 2, cy - big / 2, cx + big / 2, cy + big / 2);
                if (!sq.intersect(0, 0, b.getWidth(), b.getHeight()) || sq.width() < 40 || sq.height() < 40) continue;
                Bitmap region = Bitmap.createBitmap(b, sq.left, sq.top, sq.width(), sq.height());
                Bitmap level = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(level);
                Matrix m = new Matrix(); m.postTranslate(-(cx - sq.left), -(cy - sq.top)); m.postRotate(ang > 180 ? ang - 360 : ang > 90 || ang < -90 ? 0 : -ang); m.postTranslate(side / 2f, side / 2f);
                cv.drawBitmap(region, m, new Paint(Paint.FILTER_BITMAP_FLAG)); region.recycle();
                Bitmap crop = Bitmap.createScaledBitmap(level, 112, 112, true); level.recycle();
                Rect box = new Rect(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2); box.intersect(0, 0, b.getWidth(), b.getHeight());
                Face fc = new Face(); fc.key = it.key(); fc.v = embed(c, crop); crop.recycle();
                fc.box = new Rect(box.left * 1000 / b.getWidth(), box.top * 1000 / b.getHeight(), box.right * 1000 / b.getWidth(), box.bottom * 1000 / b.getHeight());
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
            android.content.SharedPreferences.Editor e = Media.prefs(c).edit();
            if (g.name != null) e.remove("pk_" + g.name).remove("pex_" + g.name).remove("pin_" + g.name);
            if (name != null && !name.trim().isEmpty()) { JSONArray a = new JSONArray(); for (float x : unit(g.sum)) a.put((double) x); o.put(name.trim(), a);
                Set<String> pk = new HashSet<>(Media.prefs(c).getStringSet("pk_" + name.trim(), new HashSet<>())); pk.addAll(g.photos); e.putStringSet("pk_" + name.trim(), pk); }
            e.putString("people", o.toString()).apply(); } catch (Exception ignored) {}
    }
    /** «Es X»: these photos belong to X (pinned), and X learns their faces. */
    static void assign(Context c, String name, Set<String> photoKeys) {
        android.content.SharedPreferences p = Media.prefs(c);
        Set<String> pin = new HashSet<>(p.getStringSet("pin_" + name, new HashSet<>())); pin.addAll(photoKeys);
        Set<String> pk = new HashSet<>(p.getStringSet("pk_" + name, new HashSet<>())); pk.addAll(photoKeys);
        Set<String> ex = new HashSet<>(p.getStringSet("pex_" + name, new HashSet<>())); ex.removeAll(photoKeys);
        p.edit().putStringSet("pin_" + name, pin).putStringSet("pk_" + name, pk).putStringSet("pex_" + name, ex).apply();
        for (String other : named(c).keySet()) if (!other.equals(name)) { Set<String> op = new HashSet<>(p.getStringSet("pin_" + other, new HashSet<>())); if (op.removeAll(photoKeys)) p.edit().putStringSet("pin_" + other, op).apply(); }
        try { JSONObject o = new JSONObject(p.getString("people", "{}")); float[] sum = new float[D]; int n = 0;
            if (o.has(name)) { JSONArray a = o.getJSONArray(name); for (int j = 0; j < D; j++) sum[j] = (float) a.getDouble(j) * 3; } // keep the old face (weight 3)
            for (Face f : load(c)) if (photoKeys.contains(f.key)) { for (int j = 0; j < D; j++) sum[j] += f.v[j]; n++; }
            if (n == 0 && !o.has(name)) return;
            JSONArray a = new JSONArray(); for (float x : unit(sum)) a.put((double) x); o.put(name, a); p.edit().putString("people", o.toString()).apply(); } catch (Exception ignored) {}
    }
    /** «No es X»: these photos never go into X again. */
    static void exclude(Context c, String name, Set<String> photoKeys) {
        Set<String> s = new HashSet<>(Media.prefs(c).getStringSet("pex_" + name, new HashSet<>())); s.addAll(photoKeys); Media.prefs(c).edit().putStringSet("pex_" + name, s).apply();
    }
    /** «Son la misma persona»: one name for several groups (its face = average of all of them). */
    static void merge(Context c, List<Group> gs, String name) {
        Media.prefs(c).edit().putString("peopleUndo", snapshot(c)).apply();
        Group m = new Group(); for (Group g : gs) { float[] u = unit(g.sum); for (int i = 0; i < D; i++) m.sum[i] += u[i]; m.photos.addAll(g.photos);
            if (g.name != null) m.photos.addAll(Media.prefs(c).getStringSet("pk_" + g.name, Collections.emptySet())); }
        try { JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}")); android.content.SharedPreferences.Editor e = Media.prefs(c).edit();
            for (Group g : gs) if (g.name != null) { o.remove(g.name); if (!g.name.equals(name)) e.remove("pk_" + g.name); } e.putString("people", o.toString()).apply(); } catch (Exception ignored) {}
        setName(c, m, name);
    }
    /** Names + their photos, to undo the last «same person». */
    private static String snapshot(Context c) {
        try { JSONObject s = new JSONObject(); JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}")); s.put("people", o);
            JSONObject pk = new JSONObject(); for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); pk.put(k, new JSONArray(Media.prefs(c).getStringSet("pk_" + k, Collections.emptySet()))); } s.put("pk", pk);
            return s.toString(); } catch (Exception e) { return ""; }
    }
    static boolean canUndo(Context c) { return !Media.prefs(c).getString("peopleUndo", "").isEmpty(); }
    static void undo(Context c) {
        try { JSONObject s = new JSONObject(Media.prefs(c).getString("peopleUndo", "")); android.content.SharedPreferences.Editor e = Media.prefs(c).edit();
            for (String k : named(c).keySet()) e.remove("pk_" + k);
            JSONObject pk = s.getJSONObject("pk"); for (Iterator<String> i = pk.keys(); i.hasNext(); ) { String k = i.next(); JSONArray a = pk.getJSONArray(k); Set<String> set = new HashSet<>(); for (int j = 0; j < a.length(); j++) set.add(a.getString(j)); e.putStringSet("pk_" + k, set); }
            e.putString("people", s.getJSONObject("people").toString()).remove("peopleUndo").apply(); } catch (Exception ignored) {}
    }
    /** «Separar»: forget the name; its faces go back to automatic groups. */
    static void split(Context c, Group g) { Media.prefs(c).edit().putString("peopleUndo", snapshot(c)).apply(); setName(c, g, null); }
    /** After the faces are redone (better model input), rebuild each name from the photos you gave it. */
    static void rebuildNames(Context c) {
        try { JSONObject o = new JSONObject(Media.prefs(c).getString("people", "{}")); boolean ch = false;
            for (Iterator<String> i = o.keys(); i.hasNext(); ) { String k = i.next(); Set<String> pk = Media.prefs(c).getStringSet("pk_" + k, Collections.emptySet()); if (pk.isEmpty()) continue;
                float[] sum = new float[D]; int n = 0; for (Face f : load(c)) if (pk.contains(f.key)) { for (int j = 0; j < D; j++) sum[j] += f.v[j]; n++; }
                if (n == 0) continue; JSONArray a = new JSONArray(); for (float x : unit(sum)) a.put((double) x); o.put(k, a); ch = true; }
            if (ch) Media.prefs(c).edit().putString("people", o.toString()).apply(); } catch (Exception ignored) {}
    }
    /** One-time: save which photos each name had, then redo the faces with aligned crops. */
    static void upgrade(Context c) {
        android.content.SharedPreferences p = Media.prefs(c); if (p.getInt("faceVer", 1) >= VERSION) return;
        p.edit().putInt("faceVer", VERSION).apply();
        if (!file(c).exists()) return;
        for (Group g : groups(c, null)) if (g.name != null && !p.contains("pk_" + g.name)) p.edit().putStringSet("pk_" + g.name, new HashSet<>(g.photos)).apply();
        p.edit().putBoolean("rebuildNames", true).apply();
        Jobs.redo(c, Jobs.FACES);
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
        // second pass: join automatic groups whose average faces are clearly the same person (only groups with 2+ faces)
        List<Group> multi = new ArrayList<>(); for (int i = seeded; i < g.size(); i++) if (g.get(i).faces.size() >= 2) multi.add(g.get(i));
        for (int pass = 0; pass < 2; pass++) {
            List<float[]> u = new ArrayList<>(); for (Group x : multi) u.add(unit(x.sum));
            for (int i = 0; i < multi.size(); i++) for (int j = multi.size() - 1; j > i; j--) {
                if (dot(u.get(i), u.get(j)) < JOIN) continue;
                Group a = multi.get(i), b2 = multi.remove(j); u.remove(j);
                a.faces.addAll(b2.faces); a.photos.addAll(b2.photos); for (int k = 0; k < D; k++) a.sum[k] += b2.sum[k]; u.set(i, unit(a.sum)); g.remove(b2);
            }
        }
        // photos you put in a person by hand always stay there
        for (int i = 0; i < seeded; i++) { Group x = g.get(i); Set<String> pin = Media.prefs(c).getStringSet("pin_" + x.name, Collections.emptySet()); if (pin.isEmpty()) continue;
            for (String k : pin) { if (onlyKeys != null && !onlyKeys.contains(k)) continue; x.photos.add(k); for (int j = 0; j < g.size(); j++) if (j != i) g.get(j).photos.remove(k); } }
        g.removeIf(x -> x.photos.isEmpty() || (x.name == null && x.photos.size() < 3));
        g.sort((a, b) -> a.name != null && b.name == null ? -1 : a.name == null && b.name != null ? 1 : b.photos.size() - a.photos.size());
        return g;
    }
    /** «Buscar más»: faces close to this person that didn't make it in, closest first (one per photo). */
    static List<Face> candidates(Context c, String name, Set<String> onlyKeys, int max) {
        float[] cen = named(c).get(name); if (cen == null) return new ArrayList<>(); cen = unit(cen);
        Set<String> have = new HashSet<>(); for (Group g : groups(c, onlyKeys)) if (name.equals(g.name)) have.addAll(g.photos);
        Set<String> ex = Media.prefs(c).getStringSet("pex_" + name, Collections.emptySet());
        Map<String, Face> best = new HashMap<>(); Map<String, Float> bs = new HashMap<>();
        for (Face f : new ArrayList<>(load(c))) { if (onlyKeys != null && !onlyKeys.contains(f.key)) continue; if (have.contains(f.key) || ex.contains(f.key)) continue;
            float s = dot(f.v, cen); if (s < 0.25f) continue; if (s > bs.getOrDefault(f.key, -9f)) { bs.put(f.key, s); best.put(f.key, f); } }
        List<Face> out = new ArrayList<>(best.values()); out.sort((a, b) -> Float.compare(bs.get(b.key), bs.get(a.key)));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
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
