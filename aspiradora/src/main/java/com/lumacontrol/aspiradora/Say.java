package com.lumacontrol.aspiradora;

import org.json.JSONArray;
import org.json.JSONObject;

/** Short texts and guesses for the main screen. */
final class Say {
    /** Usual minutes of a whole cleaning: the middle one among the big ones. -1 when there's nothing to go by. */
    static int usual(JSONArray runs) {
        int max = biggest(runs);
        java.util.List<Integer> m = new java.util.ArrayList<>();
        for (int i = 0; i < runs.length(); i++) { JSONObject r = runs.optJSONObject(i); if (whole(r, max)) m.add(r.optInt("min")); }
        if (m.isEmpty()) return -1;
        java.util.Collections.sort(m); return m.get(m.size() / 2);
    }
    private static int biggest(JSONArray runs) {
        int max = 0; for (int i = 0; i < runs.length(); i++) if (!runs.optJSONObject(i).optBoolean("part")) max = Math.max(max, runs.optJSONObject(i).optInt("area"));
        return max;
    }
    private static boolean whole(JSONObject r, int max) { return !r.optBoolean("part") && r.optInt("area") >= max * 0.6 && r.optInt("min") >= 3; }
    /** Minutes left of a whole cleaning: the m² still to do, at the usual pace and, more and more, at today's. 0 when it can't tell. */
    static int left(JSONArray runs, int area, int min) {
        int max = biggest(runs); double sumA = 0, sumM = 0; int n = 0;
        for (int i = 0; i < runs.length(); i++) { JSONObject r = runs.optJSONObject(i); if (whole(r, max)) { sumA += r.optInt("area"); sumM += r.optInt("min"); n++; } }
        if (n == 0 || sumA == 0) return 0;
        double total = sumA / n, pace = sumM / sumA, k = Math.min(1, area / total);
        if (area > 0) pace = pace * (1 - k) + k * min / area;
        return (int) Math.round(Math.max(0, total - area) * pace);
    }
    /** How bright the floor stays after some days: 1 just cleaned, 0 after a week. */
    static float fresh(double days) { return (float) Math.max(0, 1 - days / 7); }
    /** The first part with less than a tenth of its life left; -1 if none. */
    static int worn(int[] parts) {
        for (int i = 0; parts != null && i < parts.length && i < Robot.LIFE.length; i++) if (parts[i] > Robot.LIFE[i] * 0.9) return i;
        return -1;
    }
    /** What the person should do today, most pressing first. Empty when there's nothing. */
    static java.util.List<String> needs(int binPct, int tankPct, int[] parts) {
        java.util.List<String> l = new java.util.ArrayList<>();
        if (binPct >= 90) l.add("Vacía el depósito");
        if (tankPct >= 90) l.add("Rellena el tanque de agua");
        for (int i = 0; parts != null && i < parts.length && i < Robot.LIFE.length; i++) if (parts[i] > Robot.LIFE[i] * 0.9) l.add("Cambia: " + Robot.PARTS[i].toLowerCase());
        return l;
    }
    /** Why the cloud couldn't help, short enough for the line under the state. */
    static String why(Exception e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        if (m.contains("caduc") || m.contains("sesión") || m.contains("session")) return "Tu sesión de Xiaomi caducó";
        return e instanceof Miio.DeviceError ? "Apagada o sin Wi-Fi" : "Sin respuesta de Xiaomi";
    }
    static String ago(long ms) {
        long min = ms / 60000;
        if (min < 1) return "ahora mismo";
        if (min < 60) return back(min + " min");
        if (min < 24 * 60) return back(min / 60 + " h");
        long d = min / (24 * 60); return back(d + (d == 1 ? " día" : " días"));
    }
    private static String back(String t) { return L.en ? t + " ago" : "hace " + t; }
    /** 1,5 or 1.5. */
    static String num(double v) { return String.format(L.en ? java.util.Locale.US : new java.util.Locale("es"), "%.1f", v); }
}
