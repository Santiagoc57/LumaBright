package com.lumacontrol.android;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.*;

/** "Personalizar panel": toggles, look, notification behaviour and the opening zone of Luma Panel. */
public class PanelSettingsActivity extends Activity {
    private static final int BG = 0xff10151c, CARD = 0xff1b2530, FG = 0xfff1f5f6, MUTED = 0xffaab9c5;
    private SharedPreferences p;
    private LinearLayout root, tileList, mutedList, privateList, importantList;
    private static final int REQ_EXPORT = 31, REQ_IMPORT = 32;

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private int acc() { return PanelService.accent(this); }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private GradientDrawable shape(int color, int r) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(r)); return d; }
    private void add(LinearLayout parent, View v, int top) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(top); parent.addView(v, lp); }
    private LinearLayout panel(String title, String sub) {
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setBackground(shape(CARD, 20)); add(root, c, 14);
        add(c, text(title, 17, FG, true), 0);
        if (sub != null) add(c, text(sub, 13, MUTED, false), 3);
        return c;
    }
    private void changed() { if (PanelService.instance != null) PanelService.changed(); }

    /** Segmented choice (Chips). */
    private void choice(LinearLayout parent, String label, String key, int def, String[] names, int[] values, Runnable after) {
        add(parent, text(label, 14, FG, true), 14);
        LinearLayout row = new LinearLayout(this);
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int v = values[i];
            TextView c = text(names[i], 13, FG, true); c.setGravity(Gravity.CENTER); c.setPadding(dp(8), dp(9), dp(8), dp(9)); c.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); if (i > 0) lp.leftMargin = dp(6);
            row.addView(c, lp); chips.add(c);
            c.setOnClickListener(x -> { p.edit().putInt(key, v).apply(); paint(chips, values, v); changed(); if (after != null) after.run(); });
        }
        paint(chips, values, p.getInt(key, def));
        add(parent, row, 6);
    }
    private void paint(List<TextView> chips, int[] values, int sel) {
        for (int i = 0; i < chips.size(); i++) {
            boolean on = values[i] == sel;
            chips.get(i).setBackground(shape(on ? acc() : 0x1affffff, 14));
            chips.get(i).setTextColor(on ? 0xff0e1a14 : FG);
        }
    }
    private Switch toggle(LinearLayout parent, String label, String key, boolean def, Runnable after) {
        Switch s = new Switch(this); s.setText(label); s.setTextColor(FG); s.setTextSize(15); s.setChecked(p.getBoolean(key, def));
        s.setPadding(0, dp(6), 0, dp(6));
        s.setOnCheckedChangeListener((v, on) -> { p.edit().putBoolean(key, on).apply(); changed(); if (after != null) after.run(); });
        add(parent, s, 6);
        return s;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        if (!p.contains("edgeZone")) p.edit().putInt("edgeZone", p.getBoolean("edgeLeftHalf", false) ? 1 : 0).apply();
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        build();
    }

    private void build() {
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(BG);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(20), dp(20), dp(20), dp(40));
        scroll.addView(root); setContentView(scroll);
        add(root, text("LUMA PANEL", 12, acc(), true), 0);
        add(root, text("Personalizar panel", 28, FG, true), 6);
        add(root, text("Los cambios se ven la próxima vez que bajes el panel.", 14, MUTED, false), 4);

        // ----- quick toggles -----
        LinearLayout q = panel("Botones rápidos", "Elige cuáles salen, en qué orden y cómo se ven. Mantén pulsado un botón en el panel para abrir sus ajustes.");
        choice(q, "Filas visibles", "tileRows", 2, new String[]{"1", "2", "3"}, new int[]{1, 2, 3}, null);
        add(q, text("Si hay más botones, aparece una flecha para ver el resto.", 12, MUTED, false), 4);
        choice(q, "Botones por fila", "tileCols", 5, new String[]{"4", "5", "6"}, new int[]{4, 5, 6}, null);
        choice(q, "Forma", "tileShape", 0, new String[]{"● Círculo", "▢ Redondeado"}, new int[]{0, 1}, null);
        toggle(q, "Mostrar nombres debajo", "tileLabels", true, null);
        add(q, text("Botones (marca y ordena con ▲ ▼)", 14, FG, true), 16);
        tileList = new LinearLayout(this); tileList.setOrientation(LinearLayout.VERTICAL); add(q, tileList, 4);
        fillTiles();
        TextView reset = text("Restablecer botones", 14, acc(), true); reset.setPadding(0, dp(12), 0, 0);
        add(q, text("Perfiles: «Dormir» activa No molestar y brillo 5 %; «Cine» pone vibrar y brillo 15 %. Tócalo otra vez para volver a como estabas.", 12, MUTED, false), 10);
        reset.setOnClickListener(v -> { p.edit().putString("tiles", PanelService.DEFAULT_TILES).apply(); fillTiles(); changed(); });
        q.addView(reset);

        // ----- look -----
        LinearLayout a = panel("Apariencia", null);
        add(a, text("Color de acento", 14, FG, true), 12);
        LinearLayout colors = new LinearLayout(this);
        for (int c : PanelService.ACCENTS) {
            View dot = new View(this);
            GradientDrawable d = new GradientDrawable(); d.setShape(GradientDrawable.OVAL); d.setColor(c);
            if (c == acc() && !p.getBoolean("accentAuto", false)) d.setStroke(dp(3), 0xffffffff);
            dot.setBackground(d);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1); lp.rightMargin = dp(8);
            colors.addView(dot, lp);
            dot.setOnClickListener(v -> { p.edit().putInt("accent", c).putBoolean("accentAuto", false).apply(); changed(); build(); });
        }
        add(a, colors, 8);
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            Switch auto = toggle(a, "Auto: tomar el color de mi fondo de pantalla", "accentAuto", false, this::build);
            add(a, text("Usa el color de Material You de tu teléfono; cambia solo cuando cambias el fondo.", 12, MUTED, false), 2);
        }
        choice(a, "Fondo", "panelBg", 0, new String[]{"Vidrio", "Oscuro", "Negro"}, new int[]{0, 1, 2}, null);
        add(a, text("«Negro» ahorra batería en pantallas AMOLED.", 12, MUTED, false), 4);
        toggle(a, "Desenfocar lo que hay detrás (vidrio)", "blur", true, null);
        toggle(a, "Mostrar hora, fecha y batería", "showHeader", true, null);
        toggle(a, "Mostrar clima de Luma Clima en la cabecera", "showWeather", true, null);
        add(a, text("Necesita Luma Clima instalada y con el clima cargado. Tócalo en el panel para abrirla.", 12, MUTED, false), 2);
        toggle(a, "Mostrar barra de brillo de Luma", "showBrightness", true, null);
        toggle(a, "Mostrar reproductor de música", "showMedia", true, null);

        // ----- notifications -----
        LinearLayout n = panel("Notificaciones", null);
        toggle(n, "Separar «Nuevas» y «Anteriores»", "newEarlier", true, null);
        add(n, text("Lo que ya viste (panel abierto 1,5 s o tocado) pasa a Anteriores, más tenue.", 12, MUTED, false), 2);
        choice(n, "Agrupar ráfagas de la misma app", "stackMin", 30, new String[]{"15 min", "30 min", "1 h"}, new int[]{15, 30, 60}, null);
        choice(n, "Descargas, GPS y servicios", "runningMode", 0, new String[]{"Píldora «en curso»", "Ocultar"}, new int[]{0, 1}, null);
        choice(n, "Deslizar a la derecha", "swipeRight", 0, new String[]{"Descartar", "Posponer 1 h"}, new int[]{0, 1}, null);
        add(n, text("Deslizar a la izquierda siempre descarta. Tras descartar tienes unos segundos para «Deshacer».", 12, MUTED, false), 4);
        toggle(n, "Chats: ver las últimas 3 líneas de la conversación", "convoLines", true, null);
        toggle(n, "Fila de iconos para filtrar por app", "appFilter", true, null);
        add(n, text("Arriba de la lista: toca el icono de una app para ver solo las suyas.", 12, MUTED, false), 2);
        add(n, text("Respuestas rápidas", 14, FG, true), 16);
        add(n, text("Una por línea. Salen como botones al tocar «↩ Responder» y se envían al momento.", 12, MUTED, false), 2);
        EditText qr = new EditText(this);
        qr.setText(p.getString("quickReplies", PanelService.DEFAULT_REPLIES)); qr.setTextColor(FG); qr.setTextSize(15);
        qr.setBackground(shape(0x1affffff, 12)); qr.setPadding(dp(12), dp(10), dp(12), dp(10)); qr.setMinLines(3);
        add(n, qr, 6);
        TextView saveQ = text("Guardar frases", 14, acc(), true); saveQ.setPadding(0, dp(8), 0, 0);
        saveQ.setOnClickListener(v -> { p.edit().putString("quickReplies", qr.getText().toString().trim()).apply(); Toast.makeText(this, "Frases guardadas", Toast.LENGTH_SHORT).show(); });
        n.addView(saveQ);
        add(n, text("Apps importantes", 14, FG, true), 16);
        add(n, text("Salen siempre arriba y con borde de color. Márcalas manteniendo pulsada una notificación › «⭐ Importante».", 12, MUTED, false), 2);
        importantList = new LinearLayout(this); importantList.setOrientation(LinearLayout.VERTICAL); add(n, importantList, 4);
        fillList(importantList, "importantApps", "Quitar");
        toggle(n, "Guardar historial (solo en el teléfono)", "history", true, null);
        TextView clearH = text("Vaciar historial", 14, acc(), true); clearH.setPadding(0, dp(8), 0, 0);
        clearH.setOnClickListener(v -> { NotifListener.hist(this).edit().remove("h").apply(); Toast.makeText(this, "Historial vacío", Toast.LENGTH_SHORT).show(); });
        n.addView(clearH);
        add(n, text("Apps ocultas", 14, FG, true), 16);
        add(n, text("Oculta una app manteniendo pulsada su notificación › «Ocultar app».", 12, MUTED, false), 2);
        mutedList = new LinearLayout(this); mutedList.setOrientation(LinearLayout.VERTICAL); add(n, mutedList, 4);
        fillMuted();
        add(n, text("Apps privadas", 14, FG, true), 16);
        add(n, text("Su contenido se oculta («🔒 Contenido oculto») hasta que tocas ⌄. Actívalo manteniendo pulsada una notificación › «🔒 Privado».", 12, MUTED, false), 2);
        privateList = new LinearLayout(this); privateList.setOrientation(LinearLayout.VERTICAL); add(n, privateList, 4);
        fillList(privateList, "privateApps", "Quitar");

        // ----- opening -----
        LinearLayout o = panel("Apertura", "Desde qué parte del borde superior se abre Luma Panel.");
        choice(o, "Zona", "edgeZone", 0, new String[]{"Toda", "Izquierda", "Derecha"}, new int[]{0, 1, 2}, this::edgeChanged);
        add(o, text("Con «Izquierda» o «Derecha», la otra mitad sigue abriendo el panel de Android.", 12, MUTED, false), 4);
        TextView hl = text("", 14, FG, true); add(o, hl, 14);
        SeekBar hb = new SeekBar(this); hb.setMax(28); int hv = p.getInt("edgeHeight", 26); hb.setProgress(hv - 16);
        hl.setText("Alto de la zona  ·  " + hv + " dp");
        hb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) { hl.setText("Alto de la zona  ·  " + (v + 16) + " dp"); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { p.edit().putInt("edgeHeight", s.getProgress() + 16).apply(); edgeChanged(); }
        });
        add(o, hb, 4);
        toggle(o, "Vibrar un poco al abrir", "openHaptic", true, null);
        add(o, text("El panel sigue tu dedo: suelta pronto para cancelar, o desliza rápido para abrirlo.", 12, MUTED, false), 4);

        LinearLayout bk = panel("Copia de ajustes", "Guarda toda tu configuración de Luma (panel, brillo, horarios) en un archivo, para recuperarla si reinstalas o cambias de teléfono. No incluye el historial.");
        LinearLayout br = new LinearLayout(this);
        Button ex = new Button(this); ex.setText("Exportar"); ex.setAllCaps(false); ex.setTextColor(0xff0e1a14); ex.setBackground(shape(acc(), 14));
        ex.setOnClickListener(v -> startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(android.content.Intent.EXTRA_TITLE, "luma-ajustes.json"), REQ_EXPORT));
        Button im = new Button(this); im.setText("Importar"); im.setAllCaps(false); im.setTextColor(FG); im.setBackground(shape(0x1affffff, 14));
        im.setOnClickListener(v -> startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(46), 1); br.addView(ex, l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, dp(46), 1); l2.leftMargin = dp(10); br.addView(im, l2);
        add(bk, br, 12);
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (req == REQ_EXPORT) {
                org.json.JSONObject o = new org.json.JSONObject();
                for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                    Object v = e.getValue();
                    if (e.getKey().equals("lastCheck") || e.getKey().startsWith("previous")) continue;
                    org.json.JSONObject t = new org.json.JSONObject();
                    if (v instanceof Boolean) t.put("b", v);
                    else if (v instanceof Integer) t.put("i", v);
                    else if (v instanceof Long) t.put("l", v);
                    else if (v instanceof Float) t.put("f", ((Float) v).doubleValue());
                    else if (v instanceof String) t.put("s", v);
                    else if (v instanceof Set) { org.json.JSONArray a = new org.json.JSONArray(); for (Object x : (Set<?>) v) a.put(String.valueOf(x)); t.put("set", a); }
                    else continue;
                    o.put(e.getKey(), t);
                }
                org.json.JSONObject root = new org.json.JSONObject().put("luma", 1).put("prefs", o);
                try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) { out.write(root.toString(2).getBytes("UTF-8")); }
                Toast.makeText(this, "Ajustes exportados", Toast.LENGTH_SHORT).show();
            } else if (req == REQ_IMPORT) {
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                    byte[] b = new byte[8192]; int n; long total = 0;
                    while ((n = in.read(b)) > 0) { buf.write(b, 0, n); total += n; if (total > 512 * 1024) throw new java.io.IOException("too big"); }
                }
                org.json.JSONObject root = new org.json.JSONObject(buf.toString("UTF-8"));
                if (root.optInt("luma") != 1) throw new org.json.JSONException("not luma");
                org.json.JSONObject o = root.getJSONObject("prefs");
                SharedPreferences.Editor ed = p.edit();
                for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                    String k = it.next(); org.json.JSONObject t = o.getJSONObject(k);
                    if (t.has("b")) ed.putBoolean(k, t.getBoolean("b"));
                    else if (t.has("i")) ed.putInt(k, t.getInt("i"));
                    else if (t.has("l")) ed.putLong(k, t.getLong("l"));
                    else if (t.has("f")) ed.putFloat(k, (float) t.getDouble("f"));
                    else if (t.has("s")) ed.putString(k, t.getString("s"));
                    else if (t.has("set")) { Set<String> set = new HashSet<>(); org.json.JSONArray a = t.getJSONArray("set"); for (int i = 0; i < a.length(); i++) set.add(a.getString(i)); ed.putStringSet(k, set); }
                }
                ed.apply();
                if (PanelService.instance != null) PanelService.instance.refreshEdge();
                changed();
                Toast.makeText(this, "Ajustes importados", Toast.LENGTH_SHORT).show();
                build();
            }
        } catch (Exception e) {
            Toast.makeText(this, req == REQ_IMPORT ? "Ese archivo no es una copia de Luma" : "No se pudo exportar", Toast.LENGTH_LONG).show();
        }
    }

    private void edgeChanged() {
        p.edit().putBoolean("edgeLeftHalf", p.getInt("edgeZone", 0) == 1).apply();
        if (PanelService.instance != null) PanelService.instance.refreshEdge();
    }

    private List<String> enabled() {
        List<String> out = new ArrayList<>();
        for (String s : p.getString("tiles", PanelService.DEFAULT_TILES).split(",")) if (PanelService.indexOf(s) >= 0 && !out.contains(s)) out.add(s);
        return out;
    }
    private void save(List<String> ids) { p.edit().putString("tiles", TextUtilsJoin(ids)).apply(); changed(); }
    private static String TextUtilsJoin(List<String> ids) { StringBuilder b = new StringBuilder(); for (String s : ids) { if (b.length() > 0) b.append(','); b.append(s); } return b.toString(); }

    private void fillTiles() {
        tileList.removeAllViews();
        List<String> on = enabled();
        List<String> order = new ArrayList<>(on);
        for (String id : PanelService.TILE_IDS) if (!order.contains(id)) order.add(id);
        for (String id : order) {
            int i = PanelService.indexOf(id);
            boolean checked = on.contains(id);
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(dp(10), dp(2), dp(4), dp(2));
            r.setBackground(shape(checked ? 0x14ffffff : 0x00000000, 12));
            ImageView iv = new ImageView(this); iv.setImageResource(PanelService.TILE_ICONS[i]); iv.setColorFilter(checked ? acc() : MUTED);
            r.addView(iv, new LinearLayout.LayoutParams(dp(22), dp(22)));
            CheckBox cb = new CheckBox(this); cb.setText(PanelService.TILE_NAMES[i]); cb.setTextColor(checked ? FG : MUTED); cb.setChecked(checked);
            cb.setOnCheckedChangeListener((v, c) -> {
                List<String> e = enabled();
                if (c) { if (!e.contains(id)) e.add(id); } else e.remove(id);
                save(e); fillTiles();
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, -2, 1); clp.leftMargin = dp(6); r.addView(cb, clp);
            if (checked) {
                int pos = on.indexOf(id);
                r.addView(arrow("▲", pos > 0, () -> { List<String> e = enabled(); Collections.swap(e, pos, pos - 1); save(e); fillTiles(); }));
                r.addView(arrow("▼", pos < on.size() - 1, () -> { List<String> e = enabled(); Collections.swap(e, pos, pos + 1); save(e); fillTiles(); }));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(3);
            tileList.addView(r, lp);
        }
    }
    private TextView arrow(String s, boolean enabled, Runnable r) {
        TextView t = text(s, 16, enabled ? FG : 0x33ffffff, false); t.setGravity(Gravity.CENTER);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        if (enabled) t.setOnClickListener(v -> r.run());
        return t;
    }

    private void fillMuted() { fillList(mutedList, "mutedApps", "Mostrar"); }
    private void fillList(LinearLayout list, String key, String action) {
        list.removeAllViews();
        Set<String> m = p.getStringSet(key, Collections.emptySet());
        if (m.isEmpty()) { add(list, text("Ninguna", 13, MUTED, false), 4); return; }
        PackageManager pm = getPackageManager();
        for (String pkg : new TreeSet<>(m)) {
            String name;
            try { name = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(); } catch (Exception e) { name = pkg; }
            LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(text(name, 15, FG, false), new LinearLayout.LayoutParams(0, -2, 1));
            TextView show = text(action, 14, acc(), true); show.setPadding(dp(12), dp(10), dp(4), dp(10));
            show.setOnClickListener(v -> {
                Set<String> s = new HashSet<>(p.getStringSet(key, Collections.emptySet())); s.remove(pkg);
                p.edit().putStringSet(key, s).apply(); fillList(list, key, action); changed();
            });
            r.addView(show);
            add(list, r, 2);
        }
    }
}
