package com.lumacontrol.filtro;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/** These apps aren't in a store: once a day this looks at the project's public releases on GitHub and offers the new version. Nothing about you or the phone is sent. */
final class Update {
    private static final String OWNER = "Santiagoc57", REPO = "LumaBright", TAG = "filtro", NAME = "Luma Filtro";
    private static final long DAY = 86400_000L;
    private Update() { }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("luma_update", Context.MODE_PRIVATE); }

    /** On opening the app: quiet, at most once a day, and silent for three days after «Después». */
    static void auto(Activity a) {
        long now = System.currentTimeMillis(), last = prefs(a).getLong("checked", 0);
        if (now >= last && now - last < DAY) return;
        new Thread(() -> {
            try {
                String[] n = latest();
                prefs(a).edit().putLong("checked", now).apply();
                if (n == null || !newer(n[0], Help.version(a)) || n[0].equals(prefs(a).getString("later", "")) && now < prefs(a).getLong("until", 0)) return;
                a.runOnUiThread(() -> { if (!a.isFinishing() && !a.isDestroyed()) { if (a.hasWindowFocus()) show(a, n); else prefs(a).edit().remove("checked").apply(); } });
            } catch (Exception ignored) { } // no network: next time
        }).start();
    }

    /** «Buscar versión nueva»: always answers. */
    static void now(Activity a) {
        Toast.makeText(a, "Buscando…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String[] n = null; boolean ok = true;
            try { n = latest(); } catch (Exception e) { ok = false; }
            String[] r = n; boolean fine = ok;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (r != null && newer(r[0], Help.version(a))) show(a, r);
                else Toast.makeText(a, fine ? "Ya tienes la última versión" : "No pude mirar. Revisa tu conexión", Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private static void show(Activity a, String[] n) {
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(NAME + " " + n[0])
                .setMessage((n[2].isEmpty() ? "" : n[2] + "\n\n") + "Se baja con tu navegador. Al terminar, ábrela y toca «Actualizar». Tus datos se quedan.")
                .setPositiveButton("Descargar", (d, w) -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(n[1]))); } catch (Exception e) { Toast.makeText(a, "No encontré un navegador", Toast.LENGTH_LONG).show(); } })
                .setNegativeButton("Después", (d, w) -> prefs(a).edit().putString("later", n[0]).putLong("until", System.currentTimeMillis() + 3 * DAY).apply())
                .show();
    }

    private static String[] latest() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases?per_page=100").openConnection();
        c.setConnectTimeout(10000); c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Luma"); c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int r;
            try (InputStream in = c.getInputStream()) { while ((r = in.read(b)) > 0) o.write(b, 0, r); }
            return pick(o.toString("UTF-8"), TAG);
        } finally { c.disconnect(); }
    }

    /** The highest version of this app among the releases: {version, apk address, what's new}; null if there is none. Only files of this same project count. */
    static String[] pick(String json, String tag) throws Exception {
        JSONArray l = new JSONArray(json);
        String[] best = null;
        for (int i = 0; i < l.length(); i++) {
            JSONObject x = l.getJSONObject(i);
            String t = x.optString("tag_name");
            if (!t.startsWith(tag + "-v") || x.optBoolean("draft") || x.optBoolean("prerelease")) continue;
            String v = t.substring(tag.length() + 2), url = "";
            JSONArray f = x.optJSONArray("assets");
            for (int k = 0; f != null && k < f.length(); k++) {
                String u = f.getJSONObject(k).optString("browser_download_url");
                if (u.startsWith("https://github.com/" + OWNER + "/") && u.endsWith(".apk")) url = u;
            }
            if (!url.isEmpty() && (best == null || newer(v, best[0]))) best = new String[]{v, url, x.isNull("body") ? "" : x.optString("body").trim()};
        }
        return best;
    }

    /** 1.10 is newer than 1.9. */
    static boolean newer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) { int p = num(x, i), q = num(y, i); if (p != q) return p > q; }
        return false;
    }
    private static int num(String[] s, int i) { try { return i < s.length ? Integer.parseInt(s[i].replaceAll("\\D", "")) : 0; } catch (Exception e) { return 0; } }
}
