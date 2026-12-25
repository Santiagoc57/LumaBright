package com.lumacontrol.clima;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Full forecast: now, next 24 h, 7 days, sun/UV and practical tips. */
public class WeatherActivity extends Activity {
    private static final int FG = 0xfff4f8fa, MUTED = 0xffb8c7d3, ACCENT = 0xffa9e7b5;
    private LinearLayout root;
    private boolean busy = false;
    private SkyView sky;

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        t.setShadowLayer(dp(3), 0, dp(1), 0x40000000);
        return t;
    }
    private GradientDrawable glass(int radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x33101a24, 0x40101a24});
        d.setCornerRadius(dp(radius)); d.setStroke(dp(1), 0x22ffffff); return d;
    }
    private LinearLayout card(String title) {
        LinearLayout p = new LinearLayout(this); p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(18), dp(14), dp(18), dp(16)); p.setBackground(glass(22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); root.addView(p, lp);
        if (title != null) {
            TextView t = text(title.toUpperCase(Locale.getDefault()), 11, MUTED, true); t.setLetterSpacing(.06f); t.setPadding(0, 0, 0, dp(6)); p.addView(t);
            View line = new View(this); line.setBackgroundColor(0x33ffffff); p.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }
        return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Welcome.fresh(this)) { startActivity(new android.content.Intent(this, WelcomeActivity.class)); finish(); return; }
        boolean asked = getIntent().getBooleanExtra("welcomed", false); // the welcome already asked for the permissions
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(24), dp(18), dp(30));
        scroll.addView(root);
        FrameLayout frame = new FrameLayout(this);
        sky = new SkyView(this); int hr0 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); sky.set(2, hr0 >= 6 && hr0 < 18, hr0);
        frame.addView(sky, new FrameLayout.LayoutParams(-1, -1)); frame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        root.setPadding(dp(16), dp(20), dp(16), dp(130));
        frame.addView(bottomBar(), new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(frame);
        render();
        frame.postDelayed(() -> Update.auto(this), 1500);
        ClockWidget.schedule(this, true); ClockWidget.update(this); RainAlert.schedule(this); Reports.schedule(this);
        if (Weather.hasLocation(this)) new Thread(() -> RainAlert.check(getApplicationContext())).start();
        if (!Weather.hasPermission(this)) { if (!asked) requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7); }
        else if (!asked && android.os.Build.VERSION.SDK_INT >= 33 && RainAlert.enabled(this) && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8);
        else if (Weather.cached(this) == null || Weather.age(this) > 30 * 60_000L) refresh();
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 7 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) { ClockWidget.schedule(this, true); refresh(); }
        else render();
    }

    private void refresh() {
        if (busy) return;
        busy = true; render();
        Weather.refresh(this, ok -> {
            busy = false;
            if (!ok) Toast.makeText(this, "No se pudo actualizar el clima. Revisa internet y ubicación.", Toast.LENGTH_LONG).show();
            render();
        });
    }


    /** Bottom bar: flat white icons, centred — Radar · Actualizar · Ajustes. */
    private View bottomBar() {
        LinearLayout bar = new LinearLayout(this); bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(24), dp(8), dp(24), dp(14));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xff101820); bar.setBackground(bg);
        bar.addView(barItem(R.drawable.ic_radar, "Radar", v -> startActivity(new android.content.Intent(this, RadarActivity.class))), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(barItem(R.drawable.ic_refresh, "Actualizar", v -> { if (Weather.hasPermission(this)) refresh(); else requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7); }), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(barItem(R.drawable.ic_settings, "Ajustes", v -> settings()), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(barItem(R.drawable.ic_help, "Ayuda y copia", v -> startActivity(new android.content.Intent(this, HelpActivity.class))), new LinearLayout.LayoutParams(0, -2, 1));
        return bar;
    }
    private View barItem(int icon, String label, View.OnClickListener l) {
        LinearLayout it = new LinearLayout(this); it.setOrientation(LinearLayout.VERTICAL); it.setGravity(Gravity.CENTER); it.setPadding(0, dp(6), 0, dp(4));
        ImageView i = new ImageView(this); i.setImageResource(icon); i.setColorFilter(0xffe6edf2); it.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = text(label, 12, MUTED, false); t.setShadowLayer(0, 0, 0, 0); t.setPadding(0, dp(4), 0, 0); t.setGravity(Gravity.CENTER); it.addView(t);
        it.setOnClickListener(l);
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true); it.setBackgroundResource(tv.resourceId);
        return it;
    }
    /** Alerts and options live here instead of on the main screen. */
    private void settings() {
        String[] names = {"🔔 Aviso de lluvia (15–45 min antes)", "⛈ Aviso de tormenta y aguacero fuerte", "📌 Clima fijo en la barra de notificaciones",
            "📡 Avisar si llueve a menos de 10 km", "🌅 Reporte de la mañana (6:30 a. m.)", "🌙 Reporte de la noche (7:30 p. m.)", "🌎 Aviso de sismos cercanos"};
        String[] keys = {"rainAlert", "stormAlert", "ongoing", "rainRadius", "repAm", "repPm", "quakeAlert"};
        boolean[] on = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) on[i] = Weather.prefs(this).getBoolean(keys[i], true);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Ajustes de Luma Clima")
            .setMultiChoiceItems(names, on, (d, w, x) -> on[w] = x)
            .setPositiveButton("Listo", (d, w) -> {
                SharedPreferences.Editor e = Weather.prefs(this).edit();
                for (int i = 0; i < keys.length; i++) e.putBoolean(keys[i], on[i]);
                e.apply(); RainAlert.ongoing(this); Reports.schedule(this);
                if ((on[0] || on[1] || on[2]) && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8);
            })
            .setNeutralButton("⏰ Alarmas", (d, w) -> startActivity(new android.content.Intent(this, AlarmSetupActivity.class)))
            .setNegativeButton("Cancelar", null).show();
    }

    private void render() {
        root.removeAllViews();
        JSONObject j = Weather.cached(this);
        String city = Weather.city(this);
        if (!Weather.hasPermission(this)) {
            LinearLayout c = card(null);
            c.addView(text("Luma Clima necesita tu ubicación aproximada (~1 km) para mostrar el clima. Solo se envían coordenadas redondeadas a Open-Meteo, sin cuenta ni datos personales.", 15, FG, false));
            Button g = new Button(this); g.setText("Permitir ubicación aproximada"); g.setAllCaps(false); g.setTextColor(0xff0e2a1a); g.setBackground(glass(14));
            ((GradientDrawable) g.getBackground()).setColors(new int[]{0xffc4f5cd, 0xffa9e7b5});
            g.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); c.addView(g, lp);
        }
        if (j == null) {
            TextView t = text(busy ? "Actualizando…" : "Sin datos aún. Toca Ajustes › Actualizar clima.", 16, FG, false); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(80), 0, 0);
            root.addView(t); return;
        }
        try { content(j, city); } catch (JSONException e) { card(null).addView(text("Los datos guardados están dañados. Toca Ajustes › Actualizar clima.", 15, FG, false)); }
        places();
        footer();
    }

    // ---------- saved places, side by side ----------
    private JSONArray placesData;
    private void places() {
        LinearLayout c = card("Tus lugares");
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this); row.setPadding(0, dp(10), 0, 0); hs.addView(row); c.addView(hs);
        JSONArray pl = Places.list(this);
        for (int i = 0; i < pl.length(); i++) {
            final int idx = i; JSONObject w = placesData != null && i < placesData.length() ? placesData.optJSONObject(i) : null;
            LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(14), dp(12), dp(14), dp(12)); t.setBackground(glass(18));
            t.addView(text(pl.optJSONObject(i).optString("n"), 13, MUTED, true));
            try {
                JSONObject cu = w.getJSONObject("current"), d = w.getJSONObject("daily");
                t.addView(text(Weather.emoji(cu.optInt("weather_code"), cu.optInt("is_day", 1) == 1) + " " + Math.round(cu.getDouble("temperature_2m")) + "°", 26, FG, false));
                t.addView(text("↑" + Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)) + "° ↓" + Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)) + "°", 12.5f, FG, false));
                t.addView(text("☔ " + d.getJSONArray("precipitation_probability_max").optInt(0) + "%", 12.5f, FG, false));
            } catch (Exception e) { t.addView(text("…", 22, FG, false)); }
            t.setOnLongClickListener(v -> { new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("¿Quitar " + pl.optJSONObject(idx).optString("n") + "?")
                .setPositiveButton("Quitar", (dd, ww) -> { Places.remove(this, idx); placesData = null; loadPlaces(true); }).setNegativeButton("Cancelar", null).show(); return true; });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(112), -2); l.rightMargin = dp(10); row.addView(t, l);
        }
        TextView add = text("＋\nAgregar", 14, FG, false); add.setGravity(Gravity.CENTER); add.setBackground(glass(18)); add.setPadding(dp(14), dp(18), dp(14), dp(18));
        add.setOnClickListener(v -> addPlace());
        row.addView(add, new LinearLayout.LayoutParams(dp(96), -2));
        if (pl.length() > 0) c.addView(text("Desliza para comparar · mantén presionado para quitar", 11.5f, MUTED, false));
        if (placesData != null && pl.length() >= 2) {
            List<Object[]> rk = new ArrayList<>();
            for (int i = 0; i < pl.length() && i < placesData.length(); i++) try {
                JSONObject d = placesData.getJSONObject(i).getJSONObject("daily");
                rk.add(new Object[]{pl.optJSONObject(i).optString("n"), d.getJSONArray("temperature_2m_max").getDouble(0), d.optJSONArray("uv_index_max") == null ? 0.0 : d.getJSONArray("uv_index_max").optDouble(0, 0)});
            } catch (Exception ignored) {}
            if (rk.size() >= 2) {
                rk.sort((x, y) -> Double.compare((double) y[1], (double) x[1]));
                LinearLayout rc = card("🔥  Calor de hoy en tus lugares");
                double top = (double) rk.get(0)[1], low = (double) rk.get(rk.size() - 1)[1];
                for (Object[] o : rk) {
                    double t = (double) o[1];
                    LinearLayout row2 = new LinearLayout(this); row2.setGravity(Gravity.CENTER_VERTICAL); row2.setPadding(0, dp(6), 0, dp(6));
                    row2.addView(text((t == top ? "🥵 " : t == low ? "🧊 " : "") + o[0], 15, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
                    View bar = new View(this); GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff8fd8c8, t >= 34 ? 0xffff6b6b : t >= 28 ? 0xffffa24c : 0xffffe082}); g.setCornerRadius(dp(4)); bar.setBackground(g);
                    row2.addView(bar, new LinearLayout.LayoutParams(dp((int) (30 + 90 * (t - low) / Math.max(1, top - low))), dp(8)));
                    TextView tv = text(" " + Math.round(t) + "°", 15, FG, true); row2.addView(tv, new LinearLayout.LayoutParams(dp(48), -2));
                    rc.addView(row2);
                }
                rc.addView(text("Máximas de hoy · UV más alto: " + Math.round((double) rk.stream().map(o -> (Double) o[2]).max(Double::compare).orElse(0.0)), 11.5f, MUTED, false));
            }
        }
        if (placesData == null && pl.length() > 0) loadPlaces(false);
    }
    private boolean loadingPlaces;
    private void loadPlaces(boolean force) {
        if (loadingPlaces) return; loadingPlaces = true;
        new Thread(() -> { JSONArray r = Places.weather(this, force); runOnUiThread(() -> { loadingPlaces = false; placesData = r; if (r != null || force) render(); }); }).start();
    }
    private void addPlace() {
        EditText e = new EditText(this); e.setHint("Ej: Guatapé, Bogotá, Rionegro"); e.setSingleLine(true);
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Agregar lugar").setView(e)
            .setPositiveButton("Buscar", (d, w) -> {
                String q = e.getText().toString().trim(); if (q.isEmpty()) return;
                new Thread(() -> {
                    List<JSONObject> r = Places.search(q);
                    runOnUiThread(() -> {
                        if (r.isEmpty()) { Toast.makeText(this, "No encontré «" + q + "»", Toast.LENGTH_SHORT).show(); return; }
                        String[] names = new String[r.size()];
                        for (int i = 0; i < r.size(); i++) names[i] = r.get(i).optString("n") + " · " + r.get(i).optString("sub");
                        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("¿Cuál?").setItems(names, (d2, w2) -> {
                            JSONObject g = r.get(w2); Places.add(this, g.optString("n"), g.optDouble("lat"), g.optDouble("lon")); placesData = null; loadPlaces(true);
                        }).show();
                    });
                }).start();
            })
            .setNeutralButton("Donde estoy", (d, w) -> {
                if (!Weather.hasLocation(this)) return;
                String n = e.getText().toString().trim(); if (n.isEmpty()) n = Weather.city(this) == null ? "Aquí" : Weather.city(this);
                Places.add(this, n, Weather.lat(this), Weather.lon(this)); placesData = null; loadPlaces(true);
            })
            .setNegativeButton("Cancelar", null).show();
    }

    private String ago() {
        long m = Weather.age(this) / 60_000L;
        if (busy) return "Actualizando…";
        if (m < 1) return "Actualizado ahora";
        if (m < 60) return L.en ? "Updated " + m + " min ago" : "Actualizado hace " + m + " min";
        return L.en ? "Updated " + (m / 60) + " h ago" : "Actualizado hace " + (m / 60) + " h";
    }

    private void footer() {
        TextView f = text(ago() + " · Datos: Open-Meteo.com · Radar: SIATA / RainViewer", 11, MUTED, false);
        f.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(18); root.addView(f, lp);
    }

    /** One plain sentence about the day: rain now/soon (live nowcast) + the most useful tip. */
    private String summary(JSONObject j, int di) throws JSONException {
        String now = Weather.prefs(this).getString("nowcast", null);
        boolean freshNow = now != null && System.currentTimeMillis() - Weather.prefs(this).getLong("nowcastTime", 0) < 60 * 60_000L;
        List<String> t = tips(j, di);
        StringBuilder b = new StringBuilder();
        if (freshNow) b.append(clean(now));
        for (String s : t) {
            if (s.startsWith("☂")) { if (!freshNow) b.append(clean(s)); continue; }
            if (b.length() > 0) b.append(". ");
            b.append(clean(s));
            break;
        }
        if (b.length() > 0) b.setCharAt(0, Character.toUpperCase(b.charAt(0)));
        return b.length() == 0 ? "Día tranquilo, sin lluvia a la vista." : b.toString();
    }

    /** Drops a leading emoji, keeps text that starts with a letter. */
    private static String clean(String s) { return s.isEmpty() || Character.isLetterOrDigit(s.charAt(0)) ? s : s.replaceFirst("^\\S+ ", ""); }

    private void content(JSONObject j, String city) throws JSONException {
        JSONObject cur = j.getJSONObject("current"), h = j.getJSONObject("hourly"), d = j.getJSONObject("daily");
        int k = Weather.nowIndex(j), di = Weather.todayIndex(j);
        boolean fresh = Weather.age(this) < 90 * 60_000L;
        int code = fresh ? cur.optInt("weather_code") : h.getJSONArray("weather_code").optInt(k);
        boolean day = (fresh ? cur.optInt("is_day", 1) : h.getJSONArray("is_day").optInt(k, 1)) == 1;
        double temp = fresh ? cur.getDouble("temperature_2m") : h.getJSONArray("temperature_2m").getDouble(k);
        sky.set(code, day, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        RainAlert.ongoing(this);

        // Hero, centred like the iPhone: city, big temperature, condition, high/low.
        LinearLayout hero = new LinearLayout(this); hero.setOrientation(LinearLayout.VERTICAL); hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(0, dp(28), 0, dp(18));
        TextView c = text(city == null ? "Mi ubicación" : city, 30, FG, false); hero.addView(c);
        TextView t = text(Math.round(temp) + "°", 96, FG, false); t.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL)); t.setIncludeFontPadding(false);
        t.setPadding(dp(18), 0, 0, 0); hero.addView(t);
        hero.addView(text(Weather.text(code), 20, FG, false));
        hero.addView(text("Máx " + Math.round(d.getJSONArray("temperature_2m_max").getDouble(di)) + "°   Mín " + Math.round(d.getJSONArray("temperature_2m_min").getDouble(di)) + "°", 17, FG, false));
        for (int i = 0; i < hero.getChildCount(); i++) ((TextView) hero.getChildAt(i)).setGravity(Gravity.CENTER);
        hero.setOnClickListener(v -> { if (Weather.hasPermission(this)) refresh(); });
        root.addView(hero);

        // Summary sentence + next 24 h on one card, like the iPhone's top card.
        LinearLayout hc = card(null);
        TextView sum = text(summary(j, di), 15, FG, false); sum.setPadding(0, 0, 0, dp(10)); hc.addView(sum);
        View line = new View(this); line.setBackgroundColor(0x33ffffff); hc.addView(line, new LinearLayout.LayoutParams(-1, 1));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        JSONArray ht = h.getJSONArray("time"), htemp = h.getJSONArray("temperature_2m"), hcode = h.getJSONArray("weather_code"), hp = h.getJSONArray("precipitation_probability"), hday = h.getJSONArray("is_day");
        int end = Math.min(k + 25, ht.length()), n = Math.max(0, end - k);
        String[] hrs = new String[n], ics = new String[n]; double[] tt = new double[n]; int[] rr = new int[n];
        for (int i = k; i < end; i++) {
            int hr = Integer.parseInt(ht.getString(i).substring(11, 13));
            hrs[i - k] = i == k ? "Ahora" : (hr == 0 ? "12 a" : hr < 12 ? hr + " a" : hr == 12 ? "12 p" : (hr - 12) + " p");
            ics[i - k] = Weather.emoji(hcode.optInt(i), hday.optInt(i, 1) == 1);
            tt[i - k] = i == k ? temp : htemp.getDouble(i); rr[i - k] = hp.optInt(i, 0);
        }
        HourChart chart = new HourChart(this); chart.set(hrs, ics, tt, rr);
        hs.addView(chart);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.topMargin = dp(10); hc.addView(hs, cp);

        // 7 days.
        LinearLayout dc = card("📅  Pronóstico de 7 días");
        JSONArray dt = d.getJSONArray("time"), dmax = d.getJSONArray("temperature_2m_max"), dmin = d.getJSONArray("temperature_2m_min"), dcode = d.getJSONArray("weather_code"), dprob = d.getJSONArray("precipitation_probability_max");
        double wMin = 999, wMax = -999;
        for (int i = di; i < dt.length(); i++) { wMin = Math.min(wMin, dmin.getDouble(i)); wMax = Math.max(wMax, dmax.getDouble(i)); }
        double range = Math.max(1, wMax - wMin);
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US), out = new SimpleDateFormat("EEE", Locale.getDefault());
        for (int i = di; i < dt.length(); i++) {
            if (i > di) { View sep = new View(this); sep.setBackgroundColor(0x22ffffff); dc.addView(sep, new LinearLayout.LayoutParams(-1, 1)); }
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, dp(10), 0, dp(10));
            String name;
            try { name = i == di ? "Hoy" : out.format(in.parse(dt.getString(i))).replace(".", ""); } catch (java.text.ParseException ex) { name = dt.getString(i); }
            name = name.substring(0, 1).toUpperCase(Locale.getDefault()) + name.substring(1);
            r.addView(text(name, 16, FG, false), new LinearLayout.LayoutParams(dp(54), -2));
            LinearLayout ic = new LinearLayout(this); ic.setOrientation(LinearLayout.VERTICAL); ic.setGravity(Gravity.CENTER);
            ic.addView(text(Weather.emoji(dcode.optInt(i), true), 18, FG, false));
            int p = dprob.optInt(i, 0);
            if (p >= 30) ic.addView(text(p + "%", 10, 0xff9fd3ff, true));
            r.addView(ic, new LinearLayout.LayoutParams(dp(44), -2));
            double lo = dmin.getDouble(i), hi = dmax.getDouble(i);
            TextView tl = text(Math.round(lo) + "°", 16, MUTED, false); tl.setGravity(Gravity.END);
            r.addView(tl, new LinearLayout.LayoutParams(dp(36), -2));
            LinearLayout bar = new LinearLayout(this); bar.setPadding(dp(10), 0, dp(10), 0); bar.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable track = new GradientDrawable(); track.setColor(0x26000000); track.setCornerRadius(dp(3));
            LinearLayout inner = new LinearLayout(this); inner.setBackground(track);
            inner.addView(new View(this), new LinearLayout.LayoutParams(0, dp(5), (float) ((lo - wMin) / range)));
            View fill = new View(this);
            GradientDrawable fd = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff8fd8c8, 0xffffd27a}); fd.setCornerRadius(dp(3)); fill.setBackground(fd);
            inner.addView(fill, new LinearLayout.LayoutParams(0, dp(5), (float) Math.max(.04, (hi - lo) / range)));
            inner.addView(new View(this), new LinearLayout.LayoutParams(0, dp(5), (float) ((wMax - hi) / range)));
            bar.addView(inner, new LinearLayout.LayoutParams(-1, dp(5)));
            r.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(text(Math.round(hi) + "°", 16, FG, false), new LinearLayout.LayoutParams(dp(34), -2));
            dc.addView(r);
        }

        heat(j, k, di, temp);

        // Detail tiles, two per row (UV, feels like, humidity, wind, sunrise, sunset).
        double uv = d.getJSONArray("uv_index_max").optDouble(di, 0);
        String uvTxt = uv >= 8 ? "Muy alto" : uv >= 6 ? "Alto" : uv >= 3 ? "Moderado" : "Bajo";
        double feels = cur.optDouble("apparent_temperature", temp);
        int hum = cur.optInt("relative_humidity_2m");
        double wind = cur.optDouble("wind_speed_10m", 0);
        tiles(new String[][]{
            {"☀️  Índice UV", String.valueOf(Math.round(uv)), uvTxt + (uv >= 6 ? ". Usa protector." : ".")},
            {"🌡  Sensación", Math.round(feels) + "°", Math.abs(feels - temp) < 2 ? "Similar a la real." : feels > temp ? "Se siente más caliente." : "Se siente más fresco."},
            {"💧  Humedad", hum + "%", hum >= 85 ? "Ambiente muy húmedo." : hum <= 35 ? "Aire seco." : "Normal."},
            {"💨  Viento", Math.round(wind) + " km/h", wind < 10 ? "Calmado." : wind < 25 ? "Brisa." : "Ventoso."},
            {"🌅  Amanecer", d.getJSONArray("sunrise").getString(di).substring(11), ""},
            {"🌇  Atardecer", d.getJSONArray("sunset").getString(di).substring(11), ""}});
    }

    /** «Sol y calor»: ground vs. air, how much it warmed up since 7 a. m., clouds, UV hour by hour, fire risk. */
    private void heat(JSONObject j, int k, int di, double temp) throws JSONException {
        JSONObject cur = j.getJSONObject("current"), h = j.getJSONObject("hourly");
        JSONArray ht = h.getJSONArray("time"), htemp = h.getJSONArray("temperature_2m"), huv = h.optJSONArray("uv_index"), hsoil = h.optJSONArray("soil_temperature_0cm");
        double soil = cur.optDouble("soil_temperature_0cm", hsoil == null ? Double.NaN : hsoil.optDouble(k, Double.NaN));
        int cloud = cur.optInt("cloud_cover", -1), hum = cur.optInt("relative_humidity_2m", 60);
        double wind = Math.max(cur.optDouble("wind_speed_10m", 0), cur.optDouble("wind_gusts_10m", 0) * 0.6);
        String today = ht.getString(k).substring(0, 10); double at7 = Double.NaN;
        for (int i = 0; i < ht.length(); i++) if (ht.getString(i).startsWith(today + "T07")) { at7 = htemp.getDouble(i); break; }
        LinearLayout c = card("☀️  Sol y calor");
        LinearLayout r = new LinearLayout(this);
        stat(r, "Aire", Math.round(temp) + "°");
        if (!Double.isNaN(soil)) stat(r, "Suelo", Math.round(soil) + "°");
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (!Double.isNaN(at7) && hr >= 8 && hr <= 18) stat(r, "Desde las 7 a. m.", (temp - at7 >= 0 ? "+" : "") + Math.round(temp - at7) + "°");
        if (cloud >= 0) stat(r, "Nubes", cloud + "%");
        c.addView(r);
        List<String> notes = new ArrayList<>();
        if (!Double.isNaN(soil) && soil >= 40) notes.add("🦶 El suelo está a " + Math.round(soil) + "°: no camines descalzo y cuida las patas de tus mascotas.");
        else if (!Double.isNaN(soil) && soil - temp >= 6) notes.add("🌡 El suelo está " + Math.round(soil - temp) + "° más caliente que el aire.");
        if (cloud >= 0 && cloud <= 20 && hr >= 9 && hr <= 16) notes.add("☀️ Cielo casi despejado: el sol pega más fuerte.");
        // UV hour by hour today: when to avoid the sun
        int from = -1, to = -1; double peak = 0;
        if (huv != null) for (int i = 0; i < ht.length(); i++) {
            if (!ht.getString(i).startsWith(today)) continue; double u = huv.optDouble(i, 0); peak = Math.max(peak, u);
            int hh = Integer.parseInt(ht.getString(i).substring(11, 13)); if (u >= 6) { if (from < 0) from = hh; to = hh + 1; }
        }
        if (from >= 0) notes.add("🧴 Evita el sol directo de " + hour12(from) + " a " + hour12(to) + " (UV hasta " + Math.round(peak) + "): protector, sombrero, gafas y agua.");
        // Fire risk: hot + dry + windy (like the Hot-Dry-Windy index)
        int fire = (temp >= 30 ? 1 : 0) + (hum <= 40 ? 1 : 0) + (wind >= 20 ? 1 : 0) + (temp >= 34 && hum <= 30 ? 1 : 0);
        if (fire >= 2) notes.add((fire >= 3 ? "🔥 Riesgo ALTO de incendio" : "🔥 Riesgo moderado de incendio") + " (calor " + Math.round(temp) + "°, humedad " + hum + "%, viento " + Math.round(wind) + " km/h): no hagas quemas ni dejes fogatas, apaga bien las colillas. Si ves humo o fuego, llama al 123.");
        if (huv != null) {
            HorizontalScrollView hs = new HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
            LinearLayout strip = new LinearLayout(this); strip.setPadding(0, dp(10), 0, dp(4)); hs.addView(strip);
            for (int i = 0; i < ht.length(); i++) {
                if (!ht.getString(i).startsWith(today)) continue; int hh = Integer.parseInt(ht.getString(i).substring(11, 13)); if (hh < 6 || hh > 18) continue;
                double u = huv.optDouble(i, 0);
                LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView v = text(String.valueOf(Math.round(u)), 13, 0xff10151c, true); v.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable(); g.setCornerRadius(dp(8)); g.setColor(u >= 11 ? 0xffb388ff : u >= 8 ? 0xffff6b6b : u >= 6 ? 0xffffa24c : u >= 3 ? 0xffffe082 : 0xff9ff0b5); v.setBackground(g);
                col.addView(v, new LinearLayout.LayoutParams(dp(30), dp(26)));
                col.addView(text(hour12(hh), 10.5f, MUTED, false));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.rightMargin = dp(6); strip.addView(col, l);
            }
            c.addView(text("UV por hora", 12, MUTED, true), lpTop(10)); c.addView(hs);
        }
        for (String n : notes) { TextView t = text(n, 14, FG, false); t.setPadding(0, dp(8), 0, 0); c.addView(t); }
    }
    private static String hour12(int h) { return h == 0 || h == 24 ? "12 a. m." : h < 12 ? h + " a. m." : h == 12 ? "12 p. m." : (h - 12) + " p. m."; }
    private LinearLayout.LayoutParams lpTop(int t) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2); l.topMargin = dp(t); return l; }

    private void tiles(String[][] items) {
        for (int i = 0; i < items.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2); rl.topMargin = dp(12); root.addView(row, rl);
            for (int k = i; k < Math.min(i + 2, items.length); k++) {
                LinearLayout t = new LinearLayout(this); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(dp(16), dp(12), dp(16), dp(14)); t.setBackground(glass(20));
                TextView lb = text(items[k][0].toUpperCase(Locale.getDefault()), 11, MUTED, true); lb.setLetterSpacing(.06f); t.addView(lb);
                TextView v = text(items[k][1], 30, FG, false); v.setPadding(0, dp(6), 0, dp(2)); t.addView(v);
                if (!items[k][2].isEmpty()) t.addView(text(items[k][2], 13, FG, false));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                if (k % 2 == 1) lp.leftMargin = dp(12);
                row.addView(t, lp);
            }
        }
    }

    private void stat(LinearLayout parent, String label, String value) {
        LinearLayout s = new LinearLayout(this); s.setOrientation(LinearLayout.VERTICAL); s.setGravity(Gravity.CENTER_HORIZONTAL); s.setPadding(0, dp(6), 0, 0);
        s.addView(text(value, 18, FG, true)); s.addView(text(label, 12, MUTED, false));
        parent.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private List<String> tips(JSONObject j, int di) throws JSONException {
        List<String> out = new ArrayList<>();
        JSONObject d = j.getJSONObject("daily");
        String rain = Weather.rainHint(j);
        if (rain != null) out.add(rain + " — lleva paraguas");
        double uv = d.getJSONArray("uv_index_max").optDouble(di, 0);
        if (uv >= 8) out.add("🧴 UV muy alto hoy (" + Math.round(uv) + "): protector solar y gafas");
        else if (uv >= 6) out.add("🧴 UV alto hoy (" + Math.round(uv) + "): usa protector solar");
        double lo = d.getJSONArray("temperature_2m_min").getDouble(di), hi = d.getJSONArray("temperature_2m_max").getDouble(di);
        if (lo <= 10) out.add("🧥 Mínima de " + Math.round(lo) + "°: abrígate");
        if (hi >= 34) out.add("🥵 Calor fuerte (" + Math.round(hi) + "°): toma agua seguido, sobre todo niños y adultos mayores, y busca sombra");
        else if (hi >= 30) out.add("💧 Máxima de " + Math.round(hi) + "°: hidrátate");
        if (hi - lo >= 12) out.add("🌗 Mucha diferencia entre día y noche (" + Math.round(hi - lo) + "°): lleva una capa");
        JSONArray p = d.getJSONArray("precipitation_probability_max");
        if (di + 1 < p.length() && p.optInt(di + 1) >= 60) out.add("☔ Mañana probable lluvia (" + p.optInt(di + 1) + "%)");
        return out;
    }
}
