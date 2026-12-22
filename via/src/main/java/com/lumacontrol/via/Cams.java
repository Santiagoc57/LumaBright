package com.lumacontrol.via;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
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
        String id, name, place, address, kind, town, photo; // kind: "radar" (speed) or "cfd" (photo-detection: light, speed, pico y placa)
        double lat, lon;
        float heading = -1;   // direction of travel it watches (0 = north); -1 = unknown
        boolean active = true, mine;
        int limit;            // 0 = use the default from settings
        String spoken() {
            StringBuilder b = new StringBuilder();
            if (place != null && !place.isEmpty()) b.append("a la altura de ").append(place);
            else if (town != null) b.append("en ").append(town);
            if (address != null && !address.isEmpty()) { if (b.length() > 0) b.append(", "); b.append(speak(address)); }
            return b.toString();
        }
        String kindLabel() { return "radar".equals(kind) ? "Radar de velocidad" : mine ? "Cámara (agregada por ti)" : "Cámara de fotodetección"; }
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

    private static volatile List<Cam> cache;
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
        // Rest of the metro area (and the country, once updated): national list of authorized cameras (ANSV).
        String tsv = null;
        File af = new File(c.getFilesDir(), "ansv.tsv");
        try { if (af.exists()) tsv = read(new FileInputStream(af)); } catch (Exception ignored) {}
        if (tsv == null) try { tsv = read(c.getAssets().open("ansv.tsv")); } catch (Exception ignored) {}
        if (tsv != null) {
            List<Cam> simm = new ArrayList<>(out);
            float[] r = new float[1];
            outer:
            for (Cam k : parseTsv(tsv)) {
                for (Cam o : simm) { Location.distanceBetween(k.lat, k.lon, o.lat, o.lon, r); if (r[0] < 60) continue outer; }
                out.add(k);
            }
        }
        Set<String> removed = prefs(c).getStringSet("removed", Collections.emptySet());
        out.removeIf(x -> removed.contains(x.id));
        out.addAll(mine(c));
        cache = out;
        return out;
    }
    static synchronized void invalidate() { cache = null; }
    /** Already read from disk? Reading the official lists takes a moment, so the screen doesn't wait for it. */
    static boolean loaded() { return cache != null; }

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
            if (desc != null) { Matcher im = Pattern.compile("<img src=\\\\?\"([^\"\\\\]+)").matcher(desc); if (im.find()) k.photo = im.group(1).replace("&amp;", "&"); }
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

    /** "sentido norte - sur" → 180°, "Occ / Ori" → 90°, "SN" → 0°, "NE-SO" → 225°… */
    static float heading(String s) {
        String t = s.toLowerCase(Locale.ROOT);
        int k = t.indexOf("sentido"); if (k >= 0) t = t.substring(k + 7);
        else if (!t.matches(".*\\b(occ|ori)\\b\\s*/.*")) {
            if (!t.matches(".*\\b(norte|sur|oriente|occidente)\\s*[-–/]\\s*(norte|sur|oriente|occidente)\\b.*") && !t.matches(".*\\b[ns]\\s*-\\s*[ns]\\b.*")) return -1;
        }
        t = t.replace("noroeste", "NO").replace("noreste", "NE").replace("nororiente", "NE").replace("noroccidente", "NO").replace("suroeste", "SO").replace("sureste", "SE")
             .replace("suroriente", "SE").replace("suroccidente", "SO").replace("occidente", "O").replace("oriente", "E").replace("norte", "N").replace("sur", "S")
             .replaceAll("\\bocc\\b", "O").replaceAll("\\bori\\b", "E");
        java.util.regex.Matcher m = Pattern.compile("(?i)\\b([NSEO]{1,3})\\s*[-–/]?\\s*([NSEO]{1,3})\\b").matcher(t);
        if (!m.find()) return -1;
        String a = m.group(1).toUpperCase(Locale.ROOT), b = m.group(2).toUpperCase(Locale.ROOT);
        double[] va = vec(a), vb = vec(b);
        double dx = vb[0] - va[0], dy = vb[1] - va[1];
        if (Math.abs(dx) < 1e-6 && Math.abs(dy) < 1e-6) return -1;
        return (float) ((Math.toDegrees(Math.atan2(dx, dy)) % 360 + 360) % 360);
    }
    private static double[] vec(String d) {
        double x = 0, y = 0;
        for (char ch : d.toCharArray()) { switch (ch) { case 'N': y++; break; case 'S': y--; break; case 'E': x++; break; case 'O': x--; break; } }
        double n = Math.hypot(x, y); return n == 0 ? new double[]{0, 0} : new double[]{x / n, y / n};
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

    static List<Cam> parseTsv(String tsv) {
        List<Cam> out = new ArrayList<>();
        for (String line : tsv.split("\n")) {
            String[] x = line.split("\t");
            if (x.length < 7) continue;
            try {
                Cam k = new Cam();
                k.town = title(x[0]); k.lat = Double.parseDouble(x[1]); k.lon = Double.parseDouble(x[2]);
                try { k.limit = Integer.parseInt(x[3]); } catch (Exception ignored) {}
                k.active = "1".equals(x[4]); k.kind = "r".equals(x[5]) ? "radar" : "cfd";
                String addr = x[6];
                k.heading = heading(addr.toLowerCase(Locale.ROOT));
                String clean = addr.replaceAll("(?i)[,(]?\\s*sentido.*$", "").replaceAll("(?i)\\b(ruta|pr|tramo|c[oó]digo)\\b[^,]*", "").replaceAll("\\s*[-,/.]\\s*$", "").trim();
                k.address = clean.isEmpty() ? addr : clean;
                k.place = null; k.name = k.address + " · " + k.town;
                k.id = String.format(Locale.US, "a:%.5f,%.5f,%.0f", k.lat, k.lon, k.heading);
                out.add(k);
            } catch (Exception ignored) {}
        }
        return out;
    }
    private static String title(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.toLowerCase(new Locale("es")).split(" ")) if (!w.isEmpty()) { if (b.length() > 0) b.append(' '); b.append(w.length() <= 2 && b.length() > 0 ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1)); }
        return b.toString().replace("Itagui", "Itagüí").replace("Amaga", "Amagá").replace("Santafe", "Santa Fe");
    }
    /** Whole-country list of authorized cameras from the ANSV (public JSON behind its map). Returns how many, or -1. */
    static int updateAnsv(Context c) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://fotodeteccion.ansv.gov.co/data/sast.json").openConnection();
            h.setConnectTimeout(15000); h.setReadTimeout(40000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
            h.setRequestProperty("Referer", "https://fotodeteccion.ansv.gov.co/ubicaciones-aprobadas.html");
            String body = read(h.getInputStream()).trim();
            JSONArray arr;
            if (body.startsWith("[")) arr = new JSONArray(body);
            else { JSONObject o = new JSONObject(body); arr = null; for (Iterator<String> it = o.keys(); it.hasNext(); ) { Object v = o.get(it.next()); if (v instanceof JSONArray) { arr = (JSONArray) v; break; } } }
            if (arr == null) return -1;
            StringBuilder b = new StringBuilder(); int n = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject s = arr.getJSONObject(i);
                if (s.optString("municipio").toUpperCase(Locale.ROOT).startsWith("MEDELL")) continue; // Medellín comes from its own map
                JSONArray u = s.optJSONArray("ubicaciones"); if (u == null) continue;
                for (int j = 0; j < u.length(); j++) {
                    JSONObject x = u.getJSONObject(j);
                    String op = x.optString("estado_operacion");
                    boolean on = op.contains("Operando");
                    if (!on && !op.toLowerCase(Locale.ROOT).contains("instalar")) continue;
                    String tech = x.optString("tipo_tecnologia");
                    b.append(s.optString("municipio")).append('\t').append(x.optDouble("latitud")).append('\t').append(x.optDouble("longitud")).append('\t')
                     .append(x.optString("velocidad_maxima_permitida")).append('\t').append(on ? 1 : 0).append('\t')
                     .append(tech.matches("(?i).*(radar|laser|l[aá]ser).*") ? "r" : "c").append('\t')
                     .append(x.optString("direccion").replaceAll("\\s+", " ").trim()).append('\n');
                    n++;
                }
            }
            if (n < 20) return -1;
            try (FileOutputStream o = new FileOutputStream(new File(c.getFilesDir(), "ansv.tsv"))) { o.write(b.toString().getBytes("UTF-8")); }
            invalidate();
            return n;
        } catch (Exception e) { return -1; }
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
            int n = updateAnsv(c);
            return l.size() + Math.max(0, n);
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
