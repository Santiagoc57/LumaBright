package com.lumacontrol.filtro;

import android.content.*;
import org.json.*;
import java.time.*;
import java.util.*;

/** What you have cleaned: the totals of always and, day by day, {to the trash, saved, bytes freed} for «Tu avance». */
class Tally {
    private static final int MOST = 400; // days kept
    static synchronized void add(Context c, int trashed, int kept, long freed) {
        if (trashed == 0 && kept == 0 && freed == 0) return;
        SharedPreferences p = Media.prefs(c); JSONObject h = days(c); put(h, LocalDate.now(), trashed, kept, freed);
        p.edit().putInt("trashed", Math.max(0, p.getInt("trashed", 0) + trashed)).putInt("kept", Math.max(0, p.getInt("kept", 0) + kept)).putLong("freed", Math.max(0, p.getLong("freed", 0) + freed)).putString("days", h.toString()).apply();
    }
    static JSONObject days(Context c) { try { return new JSONObject(Media.prefs(c).getString("days", "{}")); } catch (JSONException e) { return new JSONObject(); } }
    static void put(JSONObject h, LocalDate d, int trashed, int kept, long freed) {
        long[] x = day(h, d); long[] y = {trashed, kept, freed}; JSONArray a = new JSONArray(); for (int i = 0; i < 3; i++) a.put(Math.max(0, x[i] + y[i])); // an undo can't leave a day below zero
        try { h.put(d.toString(), a); } catch (JSONException ignored) {}
        if (h.length() > MOST) { List<String> k = new ArrayList<>(); for (Iterator<String> i = h.keys(); i.hasNext(); ) k.add(i.next()); Collections.sort(k); for (String s : k.subList(0, k.size() - MOST)) h.remove(s); }
    }
    static long[] day(JSONObject h, LocalDate d) { JSONArray a = h.optJSONArray(d.toString()); return a == null ? new long[3] : new long[]{a.optLong(0), a.optLong(1), a.optLong(2)}; }
    /** The week (Monday to Sunday) that is that many weeks back; 0 is this one. */
    static long[] week(JSONObject h, LocalDate today, int back) {
        LocalDate m = today.with(DayOfWeek.MONDAY).minusWeeks(back); long[] s = new long[3]; for (int i = 0; i < 7; i++) { long[] x = day(h, m.plusDays(i)); for (int j = 0; j < 3; j++) s[j] += x[j]; } return s;
    }
    /** Days in a row with something decided. Today still counts as pending, so it doesn't break it. */
    static int streak(JSONObject h, LocalDate today) {
        LocalDate d = any(h, today) ? today : today.minusDays(1); int n = 0; while (any(h, d)) { n++; d = d.minusDays(1); } return n;
    }
    private static boolean any(JSONObject h, LocalDate d) { long[] x = day(h, d); return x[0] + x[1] + x[2] > 0; }
}
