package com.lumacontrol.via;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The same help page in every Luma: how it's used, what happens with your data, bringing someone in, telling a problem and starting from zero. Each app only gives the words. */
public abstract class Help extends Activity {
    abstract String name();
    abstract int accent();
    boolean light() { return false; }
    /** {picture, title, what} */
    abstract String[][] how();
    abstract String[][] privacy();
    abstract String credits();
    /** What gets lost, or null when it can't be done now (the app already said why). */
    abstract String wipe();
    /** Last things before everything is deleted. */
    void leaving() { }
    void invite() { sendApp(); }

    int bg, card, fg, soft, dim;
    LinearLayout col;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean l = light();
        bg = l ? 0xFFF4F4FA : 0xFF08090C; card = l ? 0xFFFFFFFF : 0xFF15181E; fg = l ? 0xFF15151C : 0xFFF4F4F5; soft = l ? 0xFF4A4A57 : 0xFFD4D4D8; dim = l ? 0xFF6B6B78 : 0xFFA1A1AA;
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(bg);
        col = column(this);
        col.setPadding(dp(16), dp(16), dp(16), dp(40));
        sv.addView(col);
        setContentView(sv);
        build();
        if (b == null) { int go = getIntent().getIntExtra("copy", 0); if (go == SAVE) save(); else if (go == OPEN) open(); }
    }

    void build() {
        boolean l = light();
        col.removeAllViews();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = new ImageView(this);
        back.setImageDrawable(new Welcome.Glyph(Welcome.Glyph.BACK, fg));
        back.setPadding(dp(14), dp(14), dp(14), dp(14));
        back.setBackground(Welcome.round(card, dp(24)));
        back.setContentDescription("Atrás");
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView t = bold("Ayuda", 26, fg);
        t.setPadding(dp(14), 0, 0, 0);
        top.addView(t);
        col.addView(top);

        backup();
        tips("Cómo se usa", how());
        LinearLayout g = section("Idioma · Language");
        row(g, L.name(this), "La app se abre otra vez", this::language);
        LinearLayout c = section("Compartir y ayuda");
        row(c, "Invitar a alguien", "Mándale la app", this::invite);
        row(c, "Ver la bienvenida otra vez", "Permisos y tu pase", () -> startActivity(new Intent(this, WelcomeActivity.class)));
        row(c, "Buscar versión nueva", "Tienes la " + version(this), () -> Update.now(this));
        row(c, "Contar un problema", crash().isEmpty() ? "Tú eliges a quién se lo mandas" : "Va con el último error que hubo", this::trouble);
        tips("Qué pasa con tus datos", privacy());
        LinearLayout z = section("Empezar de cero");
        row(z, "Borrar todo de este teléfono", "Como recién instalada", this::ask).setTextColor(l ? 0xFFC81E3A : 0xFFFCA5A5);
        TextView v = text(name() + " " + version(this) + "\n" + credits(), 13, dim);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(12), dp(28), dp(12), 0);
        col.addView(v);
    }

    // ---------- backup ----------
    static final int SAVE = 41, OPEN = 42, WEEK = 43, CLOUD = 44;
    /** Where the app keeps its things. */
    abstract SharedPreferences data();
    /** The name inside the file: never change it, old copies carry it. */
    abstract String id();
    /** What travels to another phone; downloads, clocks and things of this moment don't. */
    abstract boolean keeps(String key);
    abstract String saves();
    /** What there is in it, to recognize it: «40 viajes». */
    abstract void inside(java.util.Map<String, ?> m, java.util.List<String> to);
    private String what(java.util.Map<String, ?> m) { java.util.List<String> l = new java.util.ArrayList<>(); inside(m, l); l.add("tus opciones"); return Copia.join(l); }
    /** What this phone already had and what comes: normally what comes. */
    Object merge(String key, Object now, Object then) { return then; }
    /** Why it can't be done right now, or null. */
    String busy() { return null; }
    /** Puts to work what has just arrived. Returns something to tell, or "". */
    abstract String restored();
    abstract Class<?> home();

    void backup() {
        LinearLayout c = section("Copia de seguridad");
        long t = Welcome.once(this).getLong("copied", 0);
        row(c, "Hacer copia", t == 0 ? "Todavía no tienes ninguna" : "Última: " + day(t), this::save);
        TextView w0 = row(c, "Copia automática cada semana", Weekly.state(this), this::weekly);
        if (Weekly.bad(this)) w0.setTextColor(light() ? 0xFFC81E3A : 0xFFFCA5A5);
        TextView w1 = row(c, "Copia semanal en Google Drive", Cloud.state(this), this::cloud);
        if (Cloud.bad(this)) w1.setTextColor(light() ? 0xFFC81E3A : 0xFFFCA5A5);
        row(c, "Recuperar una copia", "En este teléfono o en uno nuevo", this::open);
        TextView w = text(saves() + "\nGuárdala fuera de este teléfono, por ejemplo en Drive. El archivo no lleva contraseña.", 14, dim);
        w.setPadding(0, dp(6), 0, dp(10));
        c.addView(w);
    }
    void weekly() {
        if (!Weekly.on(this)) { Weekly.pick(this, WEEK); return; }
        dialog("Copia automática").setItems(new String[]{"Cambiar de carpeta", "Apagar"}, (d, w) -> { if (w == 0) Weekly.pick(this, WEEK); else { Weekly.off(this); build(); } }).show();
    }
    private void weekly(Uri u) {
        boolean ok = Weekly.chosen(this, u);
        runOnUiThread(() -> { if (isDestroyed()) return; build(); Toast.makeText(this, ok ? "Copia guardada. Haré una cada semana" : "No pude guardar en esa carpeta", Toast.LENGTH_LONG).show(); });
    }
    void cloud() {
        if (!Cloud.on(this)) { dialog("Copia en Google Drive").setMessage("Se abre el selector de archivos: toca ☰ arriba, elige Drive y luego «Guardar».\n\nCada semana reemplazo ese mismo archivo.").setPositiveButton("Elegir", (d, w) -> Cloud.pick(this, CLOUD)).setNegativeButton("Cancelar", null).show(); return; }
        dialog("Copia en Google Drive").setItems(new String[]{"Guardar ahora", "Elegir otro archivo", "Apagar"}, (d, w) -> {
            if (w == 0) new Thread(() -> cloud(Cloud.save(this, true) ? null : "No pude guardar en Drive")).start();
            else if (w == 1) Cloud.pick(this, CLOUD);
            else { Cloud.off(this); build(); }
        }).show();
    }
    private void cloud(String bad) { runOnUiThread(() -> { if (isDestroyed()) return; build(); Toast.makeText(this, bad == null ? "Copia guardada en Drive" : bad, Toast.LENGTH_LONG).show(); }); }
    static String day(long t) { return new java.text.SimpleDateFormat("d 'de' MMMM yyyy", new java.util.Locale("es")).format(new java.util.Date(t)); }
    void save() { pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE, java.text.Normalizer.normalize(name(), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace(' ', '-') + "-" + java.time.LocalDate.now() + ".json"), SAVE); }
    void open() { String no = busy(); if (no != null) { tell("Ahora no", no, null); return; } pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"), OPEN); }
    private void pick(Intent i, int code) { try { startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE), code); } catch (Exception e) { Toast.makeText(this, "Tu teléfono no tiene una app de archivos", Toast.LENGTH_LONG).show(); } }
    void tell(String title, String what, Runnable then) { if (!isDestroyed()) dialog(title).setMessage(what).setCancelable(then == null).setPositiveButton("Entendido", (d, w) -> { if (then != null) then.run(); }).show(); }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d);
        if (res != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        if (req == SAVE) new Thread(() -> write(u)).start(); else if (req == OPEN) new Thread(() -> read(u)).start(); else if (req == WEEK) new Thread(() -> weekly(u)).start(); else if (req == CLOUD) new Thread(() -> cloud(Cloud.chosen(this, u))).start();
    }
    private String text(Uri u) throws java.io.IOException {
        try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] k = new byte[65536];
            for (int n; (n = in.read(k)) > 0; ) { b.write(k, 0, n); if (b.size() > Copia.MAX) throw new java.io.IOException(); }
            return b.toString("UTF-8");
        }
    }
    /** Saved, read again and compared: a copy that can't be opened is not a copy. */
    private void write(Uri u) {
        try {
            java.util.Map<String, ?> all = data().getAll();
            long at = System.currentTimeMillis();
            String s = Copia.write(id(), at, all, this::keeps);
            try (java.io.OutputStream o = getContentResolver().openOutputStream(u, "wt")) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
            if (!s.equals(text(u))) throw new java.io.IOException();
            Welcome.once(this).edit().putLong("copied", at).apply();
            String in = what(all);
            runOnUiThread(() -> { if (isDestroyed()) return; build(); tell("Copia lista ✓", "Tiene " + in + "." + "\n\nSi la guardaste en este teléfono, pásala a Drive o a tu computador.", null); });
        } catch (Exception e) {
            try { android.provider.DocumentsContract.deleteDocument(getContentResolver(), u); } catch (Exception ignored) { } // a half-made file doesn't stay looking like a good one
            runOnUiThread(() -> tell("No se hizo la copia", "No pude escribir ahí. Prueba en otra carpeta.", null));
        }
    }
    /** First says what the file has; nothing changes until you accept. */
    private void read(Uri u) {
        try {
            Copia c = Copia.read(text(u), id(), this::keeps);
            String in = what(c.values);
            runOnUiThread(() -> { if (!isDestroyed()) dialog("¿Recuperar esta copia?").setMessage((c.made > 0 ? "Es del " + day(c.made) + ". " : "") + "Tiene " + in + "." + "\n\nReemplaza las opciones que tienes ahora.").setPositiveButton("Recuperar", (d, w) -> put(c)).setNegativeButton("Cancelar", null).show(); });
        } catch (Exception e) { String m = e instanceof Copia.Bad ? e.getMessage() + "." : "No pude leer ese archivo."; runOnUiThread(() -> tell("No se recuperó", m + "\n\nTodo sigue como estaba.", null)); }
    }
    @SuppressWarnings("unchecked") private void put(Copia c) {
        String no = busy();
        if (no != null) { tell("Ahora no", no, null); return; }
        SharedPreferences p = data();
        java.util.Map<String, ?> now = p.getAll();
        SharedPreferences.Editor e = p.edit();
        for (String k : now.keySet()) if (keeps(k) && !c.values.containsKey(k) && merge(k, now.get(k), null) == null) e.remove(k);
        for (java.util.Map.Entry<String, Object> x : c.values.entrySet()) {
            String k = x.getKey();
            Object v = merge(k, now.get(k), x.getValue());
            if (v instanceof Boolean) e.putBoolean(k, (Boolean) v); else if (v instanceof Integer) e.putInt(k, (Integer) v); else if (v instanceof Long) e.putLong(k, (Long) v);
            else if (v instanceof Float) e.putFloat(k, (Float) v); else if (v instanceof String) e.putString(k, (String) v); else if (v instanceof java.util.Set) e.putStringSet(k, (java.util.Set<String>) v);
        }
        if (!e.commit()) { tell("No se recuperó", "El teléfono no dejó guardar. ¿Tiene espacio?", null); return; }
        Welcome.once(this).edit().putBoolean("back", true).apply();
        String more = restored();
        tell("Listo ✓", "Tu copia ya está aquí." + (more.isEmpty() ? "" : "\n\n" + more) + "\n\nLos permisos no viajan en la copia: si es un teléfono nuevo, la app te los pide otra vez.", () -> startActivity(Intent.makeRestartActivityTask(new android.content.ComponentName(this, home()))));
    }

    /** The phone's language, Spanish or English. */
    void language() {
        if (DriveService.running) { Toast.makeText(this, "Termina primero el viaje: cambiar el idioma cierra la app un momento", Toast.LENGTH_LONG).show(); return; }
        String[] n = new String[L.NAMES.length]; int on = 0;
        for (int k = 0; k < n.length; k++) { n[k] = L.NAMES[k][1]; if (L.NAMES[k][0].equals(L.get(this))) on = k; }
        dialog("Idioma · Language").setSingleChoiceItems(n, on, (d, w) -> { d.dismiss(); if (!L.NAMES[w][0].equals(L.get(this))) L.set(this, L.NAMES[w][0]); }).setNegativeButton("Cancelar", null).show();
    }

    int dp(float v) { return Welcome.dp(this, v); }
    TextView text(String s, float sp, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setLineSpacing(0, 1.12f); return t; }
    TextView bold(String s, float sp, int color) { TextView t = text(s, sp, color); t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0)); return t; }

    LinearLayout section(String title) {
        TextView t = bold(title, 18, fg);
        t.setPadding(dp(4), dp(26), 0, dp(10));
        col.addView(t);
        LinearLayout c = column(this);
        c.setBackground(Welcome.round(card, dp(20)));
        c.setPadding(dp(16), dp(8), dp(16), dp(8));
        col.addView(c, new LinearLayout.LayoutParams(-1, -2));
        return c;
    }

    void tips(String title, String[][] l) {
        LinearLayout c = section(title);
        for (String[] x : l) {
            LinearLayout r = new LinearLayout(this), t = column(this);
            r.setPadding(0, dp(10), 0, dp(10));
            r.addView(text(x[0], 20, fg));
            t.setPadding(dp(14), 0, 0, 0);
            t.addView(bold(x[1], 16, fg));
            t.addView(text(x[2], 14, soft));
            r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(r);
        }
    }

    TextView row(LinearLayout c, String name, String what, Runnable go) {
        LinearLayout r = new LinearLayout(this), t = column(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(60));
        TextView n = bold(name, 16, fg);
        t.addView(n);
        t.addView(text(what, 14, dim));
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView g = new ImageView(this);
        g.setImageDrawable(new Welcome.Glyph(Welcome.Glyph.NEXT, dim));
        r.addView(g, new LinearLayout.LayoutParams(dp(16), dp(16)));
        r.setOnClickListener(v -> { Welcome.tap(v); go.run(); });
        c.addView(r);
        return n;
    }

    AlertDialog.Builder dialog(String title) { return new AlertDialog.Builder(this, light() ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert : android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title); }

    static String version(android.content.Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { return ""; } }

    String crash() { try { return new String(Files.readAllBytes(new File(getFilesDir(), "crash.txt").toPath()), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }

    /** You see the message and choose who gets it. */
    void trouble() {
        String e = crash();
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name() + ": un problema")
                .putExtra(Intent.EXTRA_TEXT, "Qué estaba haciendo y qué pasó:\n\n\n—\n" + name() + " " + version(this) + " · Android " + Build.VERSION.RELEASE + " · " + Build.MODEL + (e.isEmpty() ? "" : "\n\n" + e.substring(0, Math.min(6000, e.length())))), "Contar un problema"));
    }

    /** The app as it is installed here. */
    void sendApp() {
        Toast.makeText(this, "Preparando la app…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                File dir = new File(getCacheDir(), "share"), f = new File(dir, name().replace(" ", "") + "-" + version(this) + ".apk");
                dir.mkdirs();
                Files.copy(new File(getApplicationInfo().sourceDir).toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                Uri u = Uri.parse("content://" + getPackageName() + ".share/" + f.getName());
                Intent i = new Intent(Intent.ACTION_SEND).setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(android.content.ClipData.newRawUri("", u));
                runOnUiThread(() -> { if (!isDestroyed()) startActivity(Intent.createChooser(i, "Enviar " + name())); });
            } catch (Exception e) { runOnUiThread(() -> Toast.makeText(this, "No se pudo preparar la app", Toast.LENGTH_LONG).show()); }
        }).start();
    }

    void ask() {
        String what = wipe();
        if (what == null) return;
        dialog("¿Borrar todo?").setMessage(what + "\n\nNo se puede deshacer.")
                .setPositiveButton("Borrar todo", (d, w) -> { leaving(); col.postDelayed(() -> getSystemService(android.app.ActivityManager.class).clearApplicationUserData(), 800); })
                .setNegativeButton("Cancelar", null).show();
    }

    static LinearLayout column(android.content.Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
}
