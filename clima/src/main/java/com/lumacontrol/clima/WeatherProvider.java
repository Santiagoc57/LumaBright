package com.lumacontrol.clima;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.*;
import android.net.Uri;
import org.json.*;

/**
 * Shares the cached weather with Luma Control (same signing key only).
 * content://com.lumacontrol.clima.weather/now → temp, icon, text, tip, nowcast, age.
 */
public class WeatherProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private boolean trusted() {
        String caller = getCallingPackage();
        Context c = getContext();
        if (caller == null || c == null) return false;
        if (caller.equals(c.getPackageName())) return true;
        return c.getPackageManager().checkSignatures(c.getPackageName(), caller) == PackageManager.SIGNATURE_MATCH;
    }

    @Override public Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
        if (!trusted()) return null;
        Context c = getContext();
        MatrixCursor m = new MatrixCursor(new String[]{"temp", "icon", "text", "tip", "nowcast", "age"});
        JSONObject j = Weather.cached(c);
        if (j == null) return m;
        try {
            JSONObject cur = j.getJSONObject("current");
            int code = cur.optInt("weather_code"); boolean day = cur.optInt("is_day", 1) == 1;
            String nowcast = null;
            SharedPreferences p = Weather.prefs(c);
            if (System.currentTimeMillis() - p.getLong("nowcastTime", 0) < 90 * 60_000L) nowcast = p.getString("nowcast", null);
            m.addRow(new Object[]{Math.round(cur.optDouble("temperature_2m")), Weather.emoji(code, day), Weather.text(code),
                Weather.shortTip(j), nowcast, Weather.age(c)});
        } catch (JSONException ignored) {}
        return m;
    }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
