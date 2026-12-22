package com.lumacontrol.clima;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.View;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

/** The first minutes of Luma Clima: where you are, what you want to be told and a pass with your weather. */
public class WelcomeActivity extends Welcome {
    static final int HELLO = 0, PLACE = 1, ALERTS = 2, DONE = 3;
    static final String[] KEYS = {"rainAlert", "stormAlert", "rainRadius", "repAm", "repPm", "quakeAlert", "ongoing"},
            NAMES = {"☔  Va a llover", "⛈  Tormenta", "📡  Lluvia cerca", "🌅  Reporte de la mañana", "🌙  Reporte de la noche", "🌎  Sismos cercanos", "📌  Clima siempre arriba"};
    final Set<String> alerts = new LinkedHashSet<>();
    boolean asking;

    @Override int pages() { return DONE + 1; }
    @Override int accent() { return 0xFF8FD3FF; }
    @Override int ink() { return 0xFF062538; }
    @Override boolean skippable(int p) { return true; }
    @Override Backdrop backdrop() { return new Weathers(this); }
    @Override View make(int p) { return p == HELLO ? hello() : p == PLACE ? place() : p == ALERTS ? alerts() : done(); }

    @Override protected void onCreate(android.os.Bundle b) {
        for (String k : KEYS) if (Weather.prefs(this).getBoolean(k, true)) alerts.add(k);
        super.onCreate(b);
    }

    View hello() {
        next("Empezar", true, () -> show(PLACE));
        LinearLayout in = (LinearLayout) cover("Luma Clima", new String[][]{{"☔", "Te avisa antes de que llueva donde estás"}, {"📡", "Radar para ver la lluvia venir"}, {"⏰", "Un despertador que te cuenta el día"}}, "Son 2 pasos. Funciona sin cuenta.");
        if (firstTime() && once(this).getBoolean("back", false)) in.addView(bold("✓ Tu copia ya está aquí. Faltan los permisos.", 15, accent()));
        else if (firstTime()) link(in, "¿La usabas en otro teléfono? Recupera tu copia", () -> startActivity(new android.content.Intent(this, HelpActivity.class).putExtra("copy", Help.OPEN)));
        return in;
    }

    // ---------- where ----------
    View place() {
        View[] out = new View[1];
        boolean on = Weather.hasPermission(this);
        LinearLayout in = page("¿Dónde estás?", "Con eso sé qué cielo mirar.", true, out);
        permit(in, "📍", "Tu ubicación aproximada", "Basta con el barrio. Al servicio del clima solo le llegan coordenadas redondeadas.", on, () -> ask(Manifest.permission.ACCESS_COARSE_LOCATION));
        watch = () -> "" + Weather.hasPermission(this) + Weather.hasLocation(this);
        if (on) {
            JSONObject j = Weather.cached(this);
            if (j != null) in.addView(now(j)); else {
                TextView t = state(in);
                if (!asking) {
                    asking = true;
                    say(t, "Mirando el cielo…", SOFT);
                    Weather.refresh(this, ok -> { if (isDestroyed()) return; asking = false; if (step == PLACE && ok) show(PLACE); else if (!ok) say(t, "No pude traer el clima todavía. Revisa internet y que la ubicación esté encendida.", WRONG); });
                }
            }
        }
        LinearLayout c = box(in);
        ((LinearLayout.LayoutParams) c.getLayoutParams()).topMargin = dp(12);
        c.addView(bold("¿Quieres ver otro lugar?", 17, FG));
        TextView w = text("La finca, tu familia, el próximo viaje. Puedes agregar varios.", 14, DIM);
        w.setPadding(0, dp(4), 0, 0);
        c.addView(w);
        Flow have = new Flow(this, dp(8));
        have.setPadding(0, dp(10), 0, 0);
        c.addView(have);
        saved(have);
        EditText e = field(c, "Escribe una ciudad", false);
        TextView st = state(c);
        Flow found = new Flow(this, dp(8));
        c.addView(found);
        Runnable go = () -> {
            String q = e.getText().toString().trim();
            if (q.isEmpty()) return;
            hideKeys();
            say(st, "Buscando…", SOFT);
            found.removeAllViews();
            work.submit(() -> {
                List<JSONObject> l = Places.search(q);
                h.post(() -> {
                    if (isDestroyed()) return;
                    say(st, l.isEmpty() ? "No encontré «" + q + "»" : "¿Cuál?", l.isEmpty() ? WRONG : SOFT);
                    Set<String> told = new HashSet<>();  // the town and its municipality come with the same name
                    for (JSONObject g : l) {
                        if (!told.add(g.optString("n") + g.optString("sub"))) continue;
                        TextView t = bold(g.optString("n") + " · " + g.optString("sub"), 15, FG);
                        t.setPadding(dp(14), dp(11), dp(14), dp(11));
                        chip(t, false);
                        t.setOnClickListener(v -> { tap(v); Places.add(this, g.optString("n"), g.optDouble("lat"), g.optDouble("lon")); found.removeAllViews(); st.setText(""); e.setText(""); saved(have); });
                        found.addView(t);
                        pop(t, 40 * found.getChildCount());
                    }
                });
            });
        };
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setOnEditorActionListener((v, a, k) -> { go.run(); return true; });
        link(c, "Buscar", go);
        next(on ? "Continuar" : "Seguir sin ubicación", true, () -> show(ALERTS));
        return out[0];
    }

    void saved(Flow f) {
        f.removeAllViews();
        org.json.JSONArray a = Places.list(this);
        for (int i = 0; i < a.length(); i++) {
            TextView t = bold("✓ " + a.optJSONObject(i).optString("n"), 14, FG);
            t.setPadding(dp(12), dp(8), dp(12), dp(8));
            t.setBackground(round(0xFF1C3A4D, dp(18)));
            f.addView(t);
        }
    }

    /** The first thing it knows about your sky. */
    View now(JSONObject j) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(android.view.Gravity.CENTER_VERTICAL);
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF2F7ED8, 0xFF1F4D80});
        g.setCornerRadius(dp(20));
        c.setBackground(g);
        JSONObject cu = j.optJSONObject("current");
        if (cu == null) cu = new JSONObject();
        TextView e = text(Weather.emoji(cu.optInt("weather_code"), cu.optInt("is_day", 1) == 1), 40, FG);
        c.addView(e);
        LinearLayout t = column();
        t.setPadding(dp(16), 0, 0, 0);
        TextView n = text(Math.round(cu.optDouble("temperature_2m", 0)) + "°", 34, FG);
        n.setTypeface(heavy());
        t.addView(n);
        String city = Weather.city(this);
        t.addView(text((city == null ? "Aquí" : city) + " · " + Weather.text(cu.optInt("weather_code")), 15, FG));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        pop(e, 350);
        return c;
    }

    // ---------- what to be told ----------
    View alerts() {
        View[] out = new View[1];
        LinearLayout in = page("¿Qué te aviso?", "Toca lo que no quieras. Lo cambias luego en Ajustes.", true, out);
        boolean on = android.os.Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS");
        permit(in, "🔔", "Mandarte avisos", "Sin esto, no me puedo comunicar contigo cuando la app está cerrada.", on, () -> ask("android.permission.POST_NOTIFICATIONS"));
        watch = () -> "" + (android.os.Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS"));
        Flow f = new Flow(this, dp(10));
        in.addView(f);
        chips(f, Arrays.asList(KEYS), Arrays.asList(NAMES), alerts, () -> { });
        next("Continuar", true, () -> {
            SharedPreferences p = Weather.prefs(this);
            boolean moved = false;
            SharedPreferences.Editor e = p.edit();
            for (String k : KEYS) if (p.getBoolean(k, true) != alerts.contains(k)) { e.putBoolean(k, alerts.contains(k)); moved = true; }
            e.apply();
            if (moved) { RainAlert.ongoing(this); Reports.schedule(this); }
            show(DONE);
        });
        return out[0];
    }

    // ---------- ready ----------
    View done() {
        JSONObject j = Weather.cached(this), cu = j == null ? null : j.optJSONObject("current"), d = j == null ? null : j.optJSONObject("daily");
        int code = cu == null ? 0 : cu.optInt("weather_code");
        boolean day = cu == null || cu.optInt("is_day", 1) == 1;
        SkyView sky = new SkyView(this);
        sky.set(code, day, java.time.LocalTime.now().getHour());
        Pass p = new Pass(this) {
            @Override void art(Canvas c, float l, float t, float w, float hh) {
                sky.layout(0, 0, (int) w, (int) hh);
                c.save();
                c.translate(l, t);
                c.clipRect(0, 0, w, hh);
                sky.draw(c);
                if (cu != null) {
                    this.p.setTypeface(heavy());
                    this.p.setTextSize(w * 0.26f);
                    this.p.setColor(0xF2FFFFFF);
                    c.drawText(Math.round(cu.optDouble("temperature_2m", 0)) + "°", w * 0.5f, hh * 0.62f, this.p);
                }
                c.restore();
            }
        };
        String city = Weather.city(this);
        p.brand = "LUMA CLIMA";
        p.kind = "TU CIELO";
        p.name = city == null ? phone() : city;
        p.accent = accent();
        p.colors = new int[]{0xFF205A8C, 0xFF16395C, 0xFF0B1A2B};
        p.rows = new String[][]{{"Ahora", cu == null ? "Listo para mirar el cielo" : Weather.text(code)}, {"Te aviso de", alerts.isEmpty() ? "Nada, tú me buscas" : alerts.size() == KEYS.length ? "Todo lo importante" : alerts.size() + (alerts.size() == 1 ? " cosa" : " cosas")}};
        double hi = d == null || d.optJSONArray("temperature_2m_max") == null ? Double.NaN : d.optJSONArray("temperature_2m_max").optDouble(0), lo = d == null || d.optJSONArray("temperature_2m_min") == null ? Double.NaN : d.optJSONArray("temperature_2m_min").optDouble(0);
        p.stub = Double.isNaN(hi) || Double.isNaN(lo) ? new String[][]{{"Desde", String.valueOf(java.time.LocalDate.now().getYear())}} : new String[][]{{"Máxima", Math.round(hi) + "°"}, {"Mínima", Math.round(lo) + "°"}};
        android.appwidget.AppWidgetManager m = getSystemService(android.appwidget.AppWidgetManager.class);
        android.content.ComponentName w = new android.content.ComponentName(this, ClockWidget.class);
        boolean pin = m.isRequestPinAppWidgetSupported() && m.getAppWidgetIds(w).length == 0;
        return finale("Ya miro el cielo por ti", "Muévelo para verlo brillar y tira del talón para entrar", p, "Ver el clima", () -> sharePass(p, "Luma Clima"), pin ? () -> m.requestPinAppWidget(w, null, null) : null, "Poner el widget");
    }

    @Override void end() { leave(WeatherActivity.class); }

    /** The skies of the app, one after another. */
    static final class Weathers extends Backdrop {
        static final int[][] SKY = {{0, 1, 12}, {63, 1, 14}, {0, 1, 18}, {95, 0, 21}, {0, 0, 23}, {2, 1, 10}};
        static final float EACH = 5.5f;
        final SkyView[] v = new SkyView[SKY.length];
        final Paint p = new Paint();

        Weathers(Context c) { super(c); for (int i = 0; i < v.length; i++) { v[i] = new SkyView(c); v[i].set(SKY[i][0], SKY[i][1] == 1, SKY[i][2]); } }

        @Override void paint(Canvas c, int w, int hh, float s) {
            int i = (int) (s / EACH) % v.length, n = (i + 1) % v.length;
            float k = Math.max(0, (s % EACH - (EACH - 1.2f)) / 1.2f);
            sky(c, i, w, hh);
            if (k > 0) { c.saveLayerAlpha(0, 0, w, hh, (int) (255 * k)); sky(c, n, w, hh); c.restore(); }
            p.setShader(new LinearGradient(0, hh * 0.25f, 0, hh * 0.75f, BG & 0xFFFFFF, (BG & 0xFFFFFF) | 0xD9000000, Shader.TileMode.CLAMP));
            c.drawRect(0, hh * 0.25f, w, hh, p);
        }

        void sky(Canvas c, int i, int w, int hh) { if (v[i].getWidth() != w || v[i].getHeight() != hh) v[i].layout(0, 0, w, hh); v[i].draw(c); }
    }
}
