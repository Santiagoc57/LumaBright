package com.lumacontrol.filtro;

import android.content.Context;
import android.graphics.Bitmap;
import java.io.*;
import java.util.*;

/** "Visual fingerprint" (dHash 64 bits) per photo; photos close in time with almost the same fingerprint = similar. */
class Similar {
    private static Map<String, Long> cache;
    private static synchronized Map<String, Long> cache(Context c) {
        if (cache != null) return cache;
        cache = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new FileReader(new File(c.getFilesDir(), "dhash.txt")))) {
            String l; while ((l = r.readLine()) != null) { int i = l.indexOf(' '); if (i > 0) cache.put(l.substring(0, i), Long.parseLong(l.substring(i + 1))); }
        } catch (Exception ignored) {}
        return cache;
    }
    static synchronized void save(Context c) {
        try (FileWriter w = new FileWriter(new File(c.getFilesDir(), "dhash.txt"))) { for (Map.Entry<String, Long> e : cache(c).entrySet()) w.write(e.getKey() + " " + e.getValue() + "\n"); } catch (IOException ignored) {}
    }
    static boolean has(Context c, Media.Item it) { return cache(c).containsKey(it.key()); }
    static synchronized void clear(Context c) { cache(c).clear(); save(c); }
    /** Fingerprint from a picture already in memory (one pass with ML Kit). */
    static void from(Context c, Media.Item it, Bitmap b) {
        if (has(c, it)) return;
        try { Bitmap s = Bitmap.createScaledBitmap(b, 9, 8, true); long v = 0; int bit = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) { if (lum(s.getPixel(x, y)) > lum(s.getPixel(x + 1, y))) v |= 1L << bit; bit++; }
            if (s != b) s.recycle(); synchronized (Similar.class) { cache(c).put(it.key(), v); } } catch (Exception ignored) {}
    }
    static Long hash(Context c, Media.Item it) {
        Long h = cache(c).get(it.key()); if (h != null) return h;
        Bitmap b = Media.thumb(c, it, 96); if (b == null) return null;
        if (b.getConfig() == Bitmap.Config.HARDWARE) { Bitmap sw = b.copy(Bitmap.Config.ARGB_8888, false); b.recycle(); b = sw; if (b == null) return null; }
        Bitmap s = Bitmap.createScaledBitmap(b, 9, 8, true); b.recycle();
        long v = 0; int bit = 0;
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) { if (lum(s.getPixel(x, y)) > lum(s.getPixel(x + 1, y))) v |= 1L << bit; bit++; }
        s.recycle();
        synchronized (Similar.class) { cache(c).put(it.key(), v); }
        return v;
    }
    private static int lum(int p) { return ((p >> 16) & 255) * 3 + ((p >> 8) & 255) * 6 + (p & 255); }

    interface Progress { void at(int done, int total); }
    /** Groups of 2+ similar photos (within 6 hours, ≤ 9 of 64 bits different). */
    static List<List<Media.Item>> groups(Context c, List<Media.Item> items, Progress pr) {
        List<Media.Item> ph = new ArrayList<>(); for (Media.Item it : items) if (!it.video) ph.add(it);
        ph.sort((a, b) -> Long.compare(a.date, b.date));
        long[] h = new long[ph.size()]; boolean[] ok = new boolean[ph.size()];
        for (int i = 0; i < ph.size(); i++) { Long v = hash(c, ph.get(i)); if (v != null) { h[i] = v; ok[i] = true; } if (pr != null && i % 20 == 0) pr.at(i, ph.size()); }
        save(c);
        int[] parent = new int[ph.size()]; for (int i = 0; i < parent.length; i++) parent[i] = i;
        for (int i = 0; i < ph.size(); i++) {
            if (!ok[i]) continue;
            for (int j = i - 1; j >= 0 && ph.get(i).date - ph.get(j).date < 6 * 3600_000L; j--)
                if (ok[j] && Long.bitCount(h[i] ^ h[j]) <= 9) parent[find(parent, i)] = find(parent, j);
        }
        // Same scene on another day / cropped / recompressed: EmbeddingGemma vectors almost equal (random-hyperplane buckets, no n² loop).
        float[][] v = new float[ph.size()][]; for (int i = 0; i < v.length; i++) v[i] = Meaning.vec(c, ph.get(i).key());
        Random rnd = new Random(7); int D = 256;
        for (int table = 0; table < 4; table++) {
            float[][] planes = new float[12][D]; for (float[] pl : planes) for (int d = 0; d < D; d++) pl[d] = (float) rnd.nextGaussian();
            Map<Integer, List<Integer>> buckets = new HashMap<>();
            for (int i = 0; i < v.length; i++) { if (v[i] == null || v[i].length != D) continue; int k = 0;
                for (int b = 0; b < planes.length; b++) { float d = 0; for (int x = 0; x < D; x++) d += planes[b][x] * v[i][x]; if (d > 0) k |= 1 << b; }
                buckets.computeIfAbsent(k, z -> new ArrayList<>()).add(i); }
            for (List<Integer> bk : buckets.values()) { if (bk.size() < 2 || bk.size() > 400) continue;
                for (int a = 0; a < bk.size(); a++) for (int b2 = a + 1; b2 < bk.size(); b2++) { int i = bk.get(a), j = bk.get(b2);
                    if (find(parent, i) != find(parent, j) && cos(v[i], v[j]) >= SAME) parent[find(parent, i)] = find(parent, j); } }
        }
        Map<Integer, List<Media.Item>> g = new LinkedHashMap<>();
        for (int i = 0; i < ph.size(); i++) g.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(ph.get(i));
        List<List<Media.Item>> out = new ArrayList<>();
        for (List<Media.Item> l : g.values()) if (l.size() > 1) { l.sort((a, b) -> Long.compare(b.size, a.size)); out.add(l); }
        out.sort((a, b) -> Long.compare(b.get(0).date, a.get(0).date));
        return out;
    }
    static final float SAME = 0.93f;
    static float cos(float[] a, float[] b) { float d = 0, na = 0, nb = 0; for (int i = 0; i < a.length; i++) { d += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; } return (float) (d / Math.sqrt(na * nb + 1e-9)); }
    private static int find(int[] p, int i) { while (p[i] != i) { p[i] = p[p[i]]; i = p[i]; } return i; }
}
