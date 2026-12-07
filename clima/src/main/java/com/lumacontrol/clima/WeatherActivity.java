package com.lumacontrol.clima;

import android.Manifest;
import android.app.Activity;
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
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2effffff, 0x12ffffff});
        d.setCornerRadius(dp(radius)); d.setStroke(dp(1), 0x40ffffff); return d;
    }
    private LinearLayout card(String title) {
        LinearLayout p = new LinearLayout(this); p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(18), dp(14), dp(18), dp(16)); p.setBackground(glass(22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); root.addView(p, lp);
        if (title != null) { TextView t = text(title.toUpperCase(Locale.getDefault()), 12, MUTED, true); t.setLetterSpacing(.1f); p.addView(t); }
        return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(18), dp(24), dp(18), dp(30));
        scroll.addView(root);
        FrameLayout frame = new FrameLayout(this);
        sky = new SkyView(this); int hr0 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY); sky.set(2, hr0 >= 6 && hr0 < 18, hr0);
        frame.addView(sky, new FrameLayout.LayoutParams(-1, -1)); frame.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        render();
        ClockWidget.schedule(this, true); ClockWidget.update(this); RainAlert.schedule(this);
        if (Weather.hasLocation(this)) new Thread(() -> RainAlert.check(getApplicationContext())).start();
        if (!Weather.hasPermission(this)) requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7);
        else if (android.os.Build.VERSION.SDK_INT >= 33 && RainAlert.enabled(this) && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8);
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

    private String ago() {
        long m = Weather.age(this) / 60_000L;
        if (m < 1) return "Actualizado ahora";
        if (m < 60) return "Actualizado hace " + m + " min";
        return "Actualizado hace " + (m / 60) + " h";
    }

    private void render() {
        root.removeAllViews();
        LinearLayout head = new LinearLayout(this); head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this); titles.setOrientation(LinearLayout.VERTICAL);
        String city = Weather.city(this);
        titles.addView(text(city == null ? "Clima" : city, 24, FG, true));
        JSONObject j = Weather.cached(this);
        titles.addView(text(busy ? "Actualizando…" : j == null ? "Sin datos aún" : ago(), 13, MUTED, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        Button r = new Button(this); r.setText("⟳"); r.setTextSize(20); r.setTextColor(FG); r.setBackground(glass(18));
        r.setOnClickListener(v -> { if (Weather.hasPermission(this)) refresh(); else requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7); });
        head.addView(r, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(head);
        Button al = new Button(this); al.setAllCaps(false); al.setTextSize(15); al.setTextColor(FG); al.setBackground(glass(16));
        al.setText("⏰  Alarma con YouTube · " + LumaAlarm.describe(this).replace("Próxima: ", ""));
        al.setOnClickListener(v -> startActivity(new android.content.Intent(this, AlarmSetupActivity.class)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, dp(48)); alp.topMargin = dp(14); root.addView(al, alp);
        if (Weather.hasLocation(this)) {
            Button radar = new Button(this); radar.setText("📡  Radar de lluvia"); radar.setAllCaps(false); radar.setTextSize(15); radar.setTextColor(FG); radar.setBackground(glass(16));
            radar.setOnClickListener(v -> startActivity(new android.content.Intent(this, RadarActivity.class)));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(48)); rp.topMargin = dp(14); root.addView(radar, rp);
            Button ra = new Button(this); ra.setAllCaps(false); ra.setTextSize(14); ra.setTextColor(FG); ra.setBackground(glass(16));
            ra.setText(RainAlert.enabled(this) ? "🔔  Aviso de lluvia: activado" : "🔕  Aviso de lluvia: desactivado");
            ra.setOnClickListener(v -> {
                boolean on = !RainAlert.enabled(this);
                Weather.prefs(this).edit().putBoolean("rainAlert", on).apply();
                if (on && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8);
                render();
            });
            LinearLayout.LayoutParams rap = new LinearLayout.LayoutParams(-1, dp(46)); rap.topMargin = dp(8); root.addView(ra, rap);
            toggle("⛈  Aviso de tormenta y aguacero fuerte", "stormAlert");
            toggle("📌  Clima fijo en la barra de notificaciones", "ongoing");
            TextView rinfo = new TextView(this); rinfo.setText("Te avisa ~15–45 min antes de que empiece a llover donde estás (revisa cada media hora).");
            rinfo.setTextColor(0xffaab9c5); rinfo.setTextSize(12); rinfo.setPadding(dp(4), dp(4), dp(4), 0); root.addView(rinfo);
        }

        if (!Weather.hasPermission(this)) {
            LinearLayout c = card(null);
            c.addView(text("Luma Clima necesita tu ubicación aproximada (~1 km) para mostrar el clima. Solo se envían coordenadas redondeadas a Open-Meteo, sin cuenta ni datos personales.", 15, FG, false));
            Button g = new Button(this); g.setText("Permitir ubicación aproximada"); g.setAllCaps(false); g.setTextColor(0xff0e2a1a); g.setBackground(glass(14));
            ((GradientDrawable) g.getBackground()).setColors(new int[]{0xffc4f5cd, 0xffa9e7b5});
            g.setOnClickListener(v -> requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(12); c.addView(g, lp);
        }
        if (j == null) { footer(); return; }
        try { content(j); } catch (JSONException e) { card(null).addView(text("Los datos guardados están dañados. Pulsa ⟳.", 15, FG, false)); }
        footer();
    }

    private void toggle(String label, String key) {
        boolean on = Weather.prefs(this).getBoolean(key, true);
        Button b = new Button(this); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(FG); b.setBackground(glass(16));
        b.setText(label + (on ? ": sí" : ": no"));
        b.setOnClickListener(v -> {
            Weather.prefs(this).edit().putBoolean(key, !on).apply();
            if (key.equals("ongoing")) RainAlert.ongoing(this);
            if (!on && android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8);
            render();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(46)); lp.topMargin = dp(8); root.addView(b, lp);
    }

    private void footer() {
        TextView f = text("Datos: Open-Meteo.com (CC BY 4.0) · Radar: RainViewer", 11, MUTED, false);
        f.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(18); root.addView(f, lp);
    }

    private void content(JSONObject j) throws JSONException {
        JSONObject cur = j.getJSONObject("current"), h = j.getJSONObject("hourly"), d = j.getJSONObject("daily");
        int k = Weather.nowIndex(j), di = Weather.todayIndex(j);
        boolean fresh = Weather.age(this) < 90 * 60_000L;
        int code = fresh ? cur.optInt("weather_code") : h.getJSONArray("weather_code").optInt(k);
        boolean day = (fresh ? cur.optInt("is_day", 1) : h.getJSONArray("is_day").optInt(k, 1)) == 1;
        double temp = fresh ? cur.getDouble("temperature_2m") : h.getJSONArray("temperature_2m").getDouble(k);
        sky.set(code, day, Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
        RainAlert.ongoing(this);

        // Now
        LinearLayout now = new LinearLayout(this); now.setOrientation(LinearLayout.VERTICAL); now.setGravity(Gravity.CENTER_HORIZONTAL);
        now.setPadding(0, dp(18), 0, dp(6));
        LinearLayout big = new LinearLayout(this); big.setGravity(Gravity.CENTER_VERTICAL);
        big.addView(text(Weather.emoji(code, day), 56, FG, false));
        TextView t = text(" " + Math.round(temp) + "°", 72, FG, false); t.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        big.addView(t);
        now.addView(big);
        now.addView(text(Weather.text(code), 20, FG, true));
        now.addView(text("↑" + Math.round(d.getJSONArray("temperature_2m_max").getDouble(di)) + "°   ↓" + Math.round(d.getJSONArray("temperature_2m_min").getDouble(di)) + "°", 16, MUTED, false));
        root.addView(now);

        LinearLayout stats = card(null); stats.setOrientation(LinearLayout.HORIZONTAL);
        stat(stats, "Sensación", Math.round(cur.getDouble("apparent_temperature")) + "°");
        stat(stats, "Humedad", cur.optInt("relative_humidity_2m") + "%");
        stat(stats, "Viento", Math.round(cur.getDouble("wind_speed_10m")) + " km/h");
        stat(stats, "UV máx", String.valueOf(Math.round(d.getJSONArray("uv_index_max").optDouble(di, 0))));

        // Tips
        List<String> tips = tips(j, di);
        if (!tips.isEmpty()) {
            LinearLayout c = card("Consejos");
            for (String s : tips) { TextView tv = text(s, 15, FG, false); tv.setPadding(0, dp(6), 0, 0); c.addView(tv); }
        }

        // Next 24 h
        LinearLayout hc = card("Próximas 24 horas");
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
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2); cp.topMargin = dp(10);
        hs.addView(chart);
        hc.addView(hs, cp);

        // 7 days
        LinearLayout dc = card("7 días");
        JSONArray dt = d.getJSONArray("time"), dmax = d.getJSONArray("temperature_2m_max"), dmin = d.getJSONArray("temperature_2m_min"), dcode = d.getJSONArray("weather_code"), dprob = d.getJSONArray("precipitation_probability_max");
        double wMin = 999, wMax = -999;
        for (int i = di; i < dt.length(); i++) { wMin = Math.min(wMin, dmin.getDouble(i)); wMax = Math.max(wMax, dmax.getDouble(i)); }
        double range = Math.max(1, wMax - wMin);
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US), out = new SimpleDateFormat("EEE d", Locale.getDefault());
        for (int i = di; i < dt.length(); i++) {
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(0, dp(9), 0, dp(9));
            String name;
            try { name = i == di ? "Hoy" : out.format(in.parse(dt.getString(i))); } catch (java.text.ParseException ex) { name = dt.getString(i); }
            r.addView(text(name, 15, FG, i == di), new LinearLayout.LayoutParams(dp(68), -2));
            r.addView(text(Weather.emoji(dcode.optInt(i), true), 20, FG, false), new LinearLayout.LayoutParams(dp(34), -2));
            int p = dprob.optInt(i, 0);
            r.addView(text(p >= 10 ? p + "%" : "", 12, 0xff9fd3ff, false), new LinearLayout.LayoutParams(dp(38), -2));
            double lo = dmin.getDouble(i), hi = dmax.getDouble(i);
            TextView tl = text(Math.round(lo) + "°", 15, MUTED, false); tl.setGravity(Gravity.END);
            r.addView(tl, new LinearLayout.LayoutParams(dp(34), -2));
            LinearLayout bar = new LinearLayout(this); bar.setPadding(dp(8), 0, dp(8), 0); bar.setGravity(Gravity.CENTER_VERTICAL);
            GradientDrawable track = new GradientDrawable(); track.setColor(0x1fffffff); track.setCornerRadius(dp(3));
            LinearLayout inner = new LinearLayout(this); inner.setBackground(track);
            inner.addView(new View(this), new LinearLayout.LayoutParams(0, dp(6), (float) ((lo - wMin) / range)));
            View fill = new View(this);
            GradientDrawable fd = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xff9fd3ff, 0xffffd27a}); fd.setCornerRadius(dp(3)); fill.setBackground(fd);
            inner.addView(fill, new LinearLayout.LayoutParams(0, dp(6), (float) Math.max(.04, (hi - lo) / range)));
            inner.addView(new View(this), new LinearLayout.LayoutParams(0, dp(6), (float) ((wMax - hi) / range)));
            bar.addView(inner, new LinearLayout.LayoutParams(-1, dp(6)));
            r.addView(bar, new LinearLayout.LayoutParams(0, -2, 1));
            r.addView(text(Math.round(hi) + "°", 15, FG, true), new LinearLayout.LayoutParams(dp(34), -2));
            dc.addView(r);
        }

        // Sun
        LinearLayout sc = card("Sol"); sc.setOrientation(LinearLayout.VERTICAL);
        LinearLayout srow = new LinearLayout(this); sc.addView(srow);
        stat(srow, "Amanecer", d.getJSONArray("sunrise").getString(di).substring(11));
        stat(srow, "Atardecer", d.getJSONArray("sunset").getString(di).substring(11));
        stat(srow, "UV máx", String.valueOf(Math.round(d.getJSONArray("uv_index_max").optDouble(di, 0))));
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
        if (hi >= 30) out.add("💧 Máxima de " + Math.round(hi) + "°: hidrátate");
        if (hi - lo >= 12) out.add("🌗 Mucha diferencia entre día y noche (" + Math.round(hi - lo) + "°): lleva una capa");
        JSONArray p = d.getJSONArray("precipitation_probability_max");
        if (di + 1 < p.length() && p.optInt(di + 1) >= 60) out.add("☔ Mañana probable lluvia (" + p.optInt(di + 1) + "%)");
        return out;
    }
}
