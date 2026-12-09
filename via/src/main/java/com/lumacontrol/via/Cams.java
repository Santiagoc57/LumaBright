package com.lumacontrol.via;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/**
 * Cameras: the official Medellín photo-detection map (SIMM, a Google My Maps layer exported as KML),
 * bundled in the app and refreshed weekly, plus the ones you add yourself while driving.
 */
public class Cams {
    static final String KML_URL = "https://www.google.com/maps/d/kml?mid=1QI4LAVYA56BJeVziE-12yWXDYBc&forcekml=1";
    static final String PREF = "via";

    public static class Cam {
        String id, name, place, address, kind; // kind: "radar" (speed) or "cfd" (photo-detection: light, speed, pico y placa)
        double lat, lon;
        float heading = -1;   // direction of travel it watches (0 = north); -1 = unknown
        boolean active = true, mine;
        int limit;            // 0 = use the default from settings
        String spoken() {
            StringBuilder b = new StringBuilder();
            if (place != null && !place.isEmpty()) b.append("a la altura de ").append(place);
            if (address != null && !address.isEmpty()) { if (b.length() > 0) b.append(", "); b.append(speak(address)); }
            return b.toString();
        }
        String kindLabel() { return "radar".equals(kind) ? "Radar de velocidad" : mine ? "Cámara (agregada por ti)" : "Cámara de fotodetección"; }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

    private static List<Cam> cache;
    static synchronized List<Cam> all(Context c) {
        if (cache != null) return cache;
        List<Cam> out = new ArrayList<>();
        String kml = null;
        File f = new File(c.getFilesDir(), "cams.kml");
        try { if (f.exists()) kml = read(new FileInputStream(f)); } catch (Exception ignored) {}
        if (kml == null) try { kml = read(c.getAssets().open("cams.kml")); } catch (Exception ignored) {}
        if (kml != null) out.addAll(parse(kml));
        // Speed limit of each camera (list published by semaforo.com.co), matched by place name: longest name wins.
        Map<String, Integer> lim = new LinkedHashMap<>();
        try { for (String line : read(c.getAssets().open("limits.txt")).split("\n")) { String[] x = line.split("\\|"); if (x.length == 2) lim.put(norm(x[0]), Integer.parseInt(x[1].trim())); } } catch (Exception ignored) {}
        for (Cam k : out) {
            String n = norm(k.name); int best = 0;
            for (Map.Entry<String, Integer> e : lim.entrySet()) if (n.contains(e.getKey()) && e.getKey().length() > best) { best = e.getKey().length(); k.limit = e.getValue(); }
        }
        Set<String> removed = prefs(c).getStringSet("removed", Collections.emptySet());
        out.removeIf(x -> removed.contains(x.id));
        out.addAll(mine(c));
        cache = out;
        return out;
    }
    static synchronized void invalidate() { cache = null; }

    static List<Cam> parse(String kml) {
        List<Cam> out = new ArrayList<>();
        Matcher m = Pattern.compile("<Placemark>(.*?)</Placemark>", Pattern.DOTALL).matcher(kml);
        while (m.find()) {
            String p = m.group(1);
            String name = tag(p, "name"), desc = tag(p, "description"), co = tag(p, "coordinates");
            if (co == null || name == null) continue;
            String[] xy = co.trim().split(",");
            if (xy.length < 2) continue;
            Cam k = new Cam();
            try { k.lon = Double.parseDouble(xy[0].trim()); k.lat = Double.parseDouble(xy[1].trim()); } catch (Exception e) { continue; }
            name = clean(name); desc = desc == null ? "" : clean(desc.replaceAll("<[^>]+>", " "));
            k.id = String.format(Locale.US, "o:%.5f,%.5f", k.lat, k.lon);
            k.name = name;
            k.kind = name.toLowerCase(Locale.ROOT).startsWith("radar") ? "radar" : "cfd";
            String all = (name + " " + desc).toLowerCase(Locale.ROOT);
            k.active = !all.contains("inactiva");
            // Place = landmark ("Éxito del Poblado"), address = "Cl 10 por Cr 43F" (from parentheses or the description).
            String place = name.replaceFirst("(?i)^(CFD|Radar)\\s*-?\\s*", "");
            String addr = null;
            Matcher pa = Pattern.compile("\\(([^)]*)\\)?").matcher(place);
            if (pa.find()) { addr = pa.group(1); place = place.substring(0, pa.start()); }
            place = place.replaceAll("(?i)\\(l[aá]ser\\)", "").replaceAll("\\s+", " ").trim().replaceAll("[-–]\\s*$", "").trim();
            if (place.contains(" - ") && addr == null) { String[] s = place.split(" - ", 2); place = s[0]; addr = s[1]; }
            if ((addr == null || addr.isEmpty()) && !desc.isEmpty() && !desc.equalsIgnoreCase(name)) addr = desc.replaceAll("(?i)\\((in)?activa\\)", "").replaceAll("(?i)^ubicaci[oó]n:?\\s*(en)?", "").trim();
            if (addr != null) addr = addr.replaceAll("(?i),?\\s*(calzada|sentido).*$", "").replaceAll("(?i)\\((in)?activa\\)", "").trim();
            k.place = place; k.address = addr;
            k.heading = heading(all);
            out.add(k);
        }
        return out;
    }

    /** "sentido norte - sur" → 180°, "Occ / Ori" → 90°, "S-N" → 0°… */
    static float heading(String s) {
        Matcher m = Pattern.compile("(norte|sur|oriente|occidente|ori|occ|\\bn\\b|\\bs\\b)\\s*[-/–]\\s*(norte|sur|oriente|occidente|ori|occ|\\bn\\b|\\bs\\b)").matcher(s);
        if (!m.find()) return -1;
        float a = dir(m.group(1)), b = dir(m.group(2));
        if (a < 0 || b < 0 || a == b) return -1;
        double dx = Math.sin(Math.toRadians(b)) - Math.sin(Math.toRadians(a)), dy = Math.cos(Math.toRadians(b)) - Math.cos(Math.toRadians(a));
        return (float) ((Math.toDegrees(Math.atan2(dx, dy)) % 360 + 360) % 360);
    }
    private static float dir(String w) {
        switch (w) { case "norte": case "n": return 0; case "oriente": case "ori": return 90; case "sur": case "s": return 180; case "occidente": case "occ": return 270; }
        return -1;
    }

    /** "Cra 49 x Cll 18" → "carrera 49 con calle 18". */
    static String speak(String a) {
        String s = " " + a + " ";
        s = s.replaceAll("(?i)\\b(cra|cr|car|kr)\\.?\\s*", "carrera ").replaceAll("(?i)\\b(cll|cl|cal|calle)\\.?\\s*", "calle ")
             .replaceAll("(?i)\\bdiag\\.?\\s*", "diagonal ").replaceAll("(?i)\\bav\\.?\\s+", "avenida ").replaceAll("(?i)\\btv\\.?\\s*", "transversal ")
             .replaceAll("(?i)\\s(x|por)\\s", " con ").replaceAll("(?i)\\bkm\\b", "kilómetro").replaceAll("\\s+", " ");
        return s.trim();
    }

    static List<Cam> mine(Context c) {
        List<Cam> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("mine", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Cam k = new Cam(); k.mine = true; k.kind = o.optString("kind", "cfd");
                k.lat = o.getDouble("lat"); k.lon = o.getDouble("lon"); k.heading = (float) o.optDouble("h", -1);
                k.id = "m:" + o.optLong("t"); k.place = o.optString("place", ""); k.address = o.optString("addr", "");
                k.name = o.optString("name", "Cámara agregada");
                out.add(k);
            }
        } catch (Exception ignored) {}
        return out;
    }
    static void addMine(Context c, double lat, double lon, float heading, String place, String addr) {
        try {
            JSONArray a = new JSONArray(prefs(c).getString("mine", "[]"));
            JSONObject o = new JSONObject().put("lat", lat).put("lon", lon).put("h", heading).put("t", System.currentTimeMillis())
                .put("place", place == null ? "" : place).put("addr", addr == null ? "" : addr)
                .put("name", place == null || place.isEmpty() ? "Cámara agregada" : place);
            a.put(o);
            prefs(c).edit().putString("mine", a.toString()).apply();
        } catch (Exception ignored) {}
        invalidate();
    }
    static void remove(Context c, Cam k) {
        if (k.mine) {
            try {
                JSONArray a = new JSONArray(prefs(c).getString("mine", "[]")), b = new JSONArray();
                for (int i = 0; i < a.length(); i++) if (!k.id.equals("m:" + a.getJSONObject(i).optLong("t"))) b.put(a.get(i));
                prefs(c).edit().putString("mine", b.toString()).apply();
            } catch (Exception ignored) {}
        } else {
            Set<String> r = new HashSet<>(prefs(c).getStringSet("removed", Collections.emptySet())); r.add(k.id);
            prefs(c).edit().putStringSet("removed", r).apply();
        }
        invalidate();
    }

    /** Downloads the official map again (call off the main thread). Returns the number of cameras, or -1. */
    static int update(Context c) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(KML_URL).openConnection();
            h.setConnectTimeout(15000); h.setReadTimeout(20000); h.setInstanceFollowRedirects(true);
            String kml = read(h.getInputStream());
            List<Cam> l = parse(kml);
            if (l.size() < 10) return -1;
            try (FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), "cams.kml"))) { o.write(kml.getBytes("UTF-8")); }
            prefs(c).edit().putLong("updated", System.currentTimeMillis()).apply();
            invalidate();
            return l.size();
        } catch (Exception e) { return -1; }
    }

    static String norm(String s) {
        return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("[^a-z0-9]", "");
    }
    private static String tag(String s, String t) {
        Matcher m = Pattern.compile("<" + t + ">(.*?)</" + t + ">", Pattern.DOTALL).matcher(s);
        if (!m.find()) return null;
        return m.group(1).replace("<![CDATA[", "").replace("]]>", "");
    }
    private static String clean(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
            .replaceAll("<br\\s*/?>", " ").replaceAll("\\s+", " ").trim();
    }
    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
            while ((n = i.read(buf)) > 0) b.write(buf, 0, n);
            return b.toString("UTF-8");
        }
    }
}
