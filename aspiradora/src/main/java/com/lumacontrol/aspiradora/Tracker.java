package com.lumacontrol.aspiradora;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The robot doesn't report charge cycles or battery health, so we keep our own notebook:
 * every status we see (app open or the 15-min check) goes through observe().
 * - cycles: every % gained while docked adds 1/100 of a cycle.
 * - runs: battery spent per m² for each cleaning; if it grows over months, the battery is wearing out.
 * - charges: minutes per 1 % while charging.
 * State is a JSONObject so it can live in SharedPreferences and be tested on the JVM.
 */
public class Tracker {
    static final int KEEP = 60;

    public static JSONObject observe(JSONObject s, long now, int pct, int state, int area, int minutes) throws Exception {
        if (s == null) s = new JSONObject();
        boolean cleaning = state == 3 || state == 6 || state == 7, docked = state == 5;
        int lastPct = s.optInt("lastPct", -1); long lastT = s.optLong("lastT", 0);
        boolean lastDocked = s.optBoolean("lastDocked", false);

        // cycles: gains seen while docked (both samples docked, so a manual swap of battery doesn't count)
        if (lastPct >= 0 && docked && lastDocked && pct > lastPct) s.put("cycles", s.optDouble("cycles", 0) + (pct - lastPct) / 100.0);

        // cleaning runs
        if (cleaning && !s.has("runStart")) {
            s.put("runStart", now).put("runPct", lastPct >= 0 && now - lastT < 20 * 60000 ? Math.max(lastPct, pct) : pct);
        }
        if (cleaning) s.put("runArea", area).put("runMin", minutes).put("runLow", pct);
        if (!cleaning && s.has("runStart")) {
            int a = Math.max(area, s.optInt("runArea", area)), used = s.optInt("runPct") - Math.min(pct, s.optInt("runLow", pct));
            if (a >= 3 && used > 0) push(s, "runs", new JSONObject().put("t", s.getLong("runStart")).put("area", a)
                .put("min", s.optInt("runMin", minutes)).put("used", used));
            s.remove("runStart"); s.remove("runPct"); s.remove("runArea"); s.remove("runMin"); s.remove("runLow");
        }

        // charging sessions
        if (docked && pct < 100 && !s.has("chgStart")) s.put("chgStart", now).put("chgPct", pct);
        if (s.has("chgStart") && (!docked || pct >= 100)) {
            long dt = now - s.getLong("chgStart"); int gained = Math.min(pct, 100) - s.getInt("chgPct");
            if (docked && pct >= 100 && gained >= 10) push(s, "charges", new JSONObject().put("t", now).put("from", s.getInt("chgPct")).put("min", dt / 60000));
            s.remove("chgStart"); s.remove("chgPct");
        }

        s.put("lastPct", pct).put("lastT", now).put("lastDocked", docked);
        if (!s.has("since")) s.put("since", now);
        return s;
    }

    static void push(JSONObject s, String key, JSONObject item) throws Exception {
        JSONArray a = s.optJSONArray(key); if (a == null) a = new JSONArray();
        a.put(item);
        while (a.length() > KEEP) a.remove(0);
        s.put(key, a);
    }

    /** % of battery per m², averaged over the given runs [from, to). NaN if none. */
    public static double perM2(JSONArray runs, int from, int to) {
        double used = 0, area = 0;
        for (int i = Math.max(0, from); runs != null && i < Math.min(to, runs.length()); i++) {
            JSONObject r = runs.optJSONObject(i); used += r.optInt("used"); area += r.optInt("area");
        }
        return area > 0 ? used / area : Double.NaN;
    }

    /** Minutes per 1 % of charge, averaged. NaN if none. */
    public static double minPerPct(JSONArray charges, int from, int to) {
        double min = 0, pct = 0;
        for (int i = Math.max(0, from); charges != null && i < Math.min(to, charges.length()); i++) {
            JSONObject c = charges.optJSONObject(i); min += c.optLong("min"); pct += 100 - c.optInt("from");
        }
        return pct > 0 ? min / pct : Double.NaN;
    }

    /** Health guess: compares recent runs with the first ones. 100 = like new. -1 if not enough data. */
    public static int health(JSONArray runs) {
        if (runs == null || runs.length() < 6) return -1;
        int n = runs.length(), k = Math.min(5, n / 2);
        double first = perM2(runs, 0, k), last = perM2(runs, n - k, n);
        if (Double.isNaN(first) || Double.isNaN(last) || last <= 0) return -1;
        return (int) Math.max(0, Math.min(100, Math.round(100 * first / last)));
    }
}
