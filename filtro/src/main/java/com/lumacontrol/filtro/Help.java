package com.lumacontrol.filtro;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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

    /** The phone's language, Spanish or English. */
    void language() {
        if (Jobs.busy()) { Toast.makeText(this, "Espera a que termine lo que está en marcha: cambiar el idioma cierra la app un momento", Toast.LENGTH_LONG).show(); return; }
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
