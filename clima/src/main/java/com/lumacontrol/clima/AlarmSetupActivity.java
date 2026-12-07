package com.lumacontrol.clima;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.*;
import java.util.Locale;

/** Set up the YouTube alarm: on/off, time, days, video link, fade-in minutes, final volume, and a test button. */
public class AlarmSetupActivity extends Activity {
    private static final int BG = 0xff0f141a, ROW = 0xff19222c, FG = 0xfff1f5f6, MUTED = 0xff9fb0bd, ACC = 0xffa8e6b8;
    private SharedPreferences p;
    private TextView next, warn;
    private Runnable paintSrc;
    private LinearLayout list;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = LumaAlarm.prefs(this);
        if (!p.contains("alarmUrl")) p.edit().putString("alarmUrl", LumaAlarm.DEFAULT_URL).apply();
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(18), dp(28), dp(18), dp(28));
        sv.addView(c);

        TextView title = text("⏰ Alarmas", 24, FG); title.setTypeface(Typeface.DEFAULT_BOLD); c.addView(title);
        TextView sub = text("Suena un video o tu audio, empezando suave. Si algo falla, a los 20 s suena el tono de alarma del teléfono como respaldo.", 14, MUTED);
        sub.setPadding(0, dp(6), 0, dp(14)); c.addView(sub);

        // One Google Clock-style card per alarm + «Add alarm».
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); c.addView(list);
        TextView add = text("＋  Agregar alarma", 16, ACC); add.setGravity(Gravity.CENTER); add.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable ag = new GradientDrawable(); ag.setCornerRadius(dp(28)); ag.setStroke(dp(2), ACC); add.setBackground(ag);
        add.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> {
            org.json.JSONArray l = LumaAlarm.list(this);
            try { l.put(new org.json.JSONObject().put("on", true).put("h", hh).put("m", mm).put("days", "1111100").put("label", "")); } catch (Exception ignored) {}
            LumaAlarm.save(this, l); renderList(); changed();
        }, 7, 0, true).show());
        LinearLayout.LayoutParams adl = new LinearLayout.LayoutParams(-1, dp(52)); adl.topMargin = dp(12); c.addView(add, adl);
        renderList();

        next = text("", 14, ACC); next.setGravity(Gravity.CENTER); next.setPadding(0, dp(4), 0, dp(10)); c.addView(next);
        warn = text("", 14, 0xffffb4ab); warn.setGravity(Gravity.CENTER); warn.setPadding(dp(8), dp(4), dp(8), dp(10)); c.addView(warn);

        c.addView(label("Qué suena"));
        LinearLayout srcRow = new LinearLayout(this);
        TextView yt = text("▶ Video de YouTube", 14, FG), au = text("🎵 Audio del teléfono", 14, FG);
        for (TextView t : new TextView[]{yt, au}) { t.setGravity(Gravity.CENTER); t.setPadding(dp(8), dp(10), dp(8), dp(10)); }
        Runnable paintSrc = () -> {
            boolean own = p.getInt("alarmSource", 0) == 1;
            GradientDrawable g1 = new GradientDrawable(); g1.setCornerRadius(dp(14)); g1.setColor(own ? 0x22ffffff : ACC);
            GradientDrawable g2 = new GradientDrawable(); g2.setCornerRadius(dp(14)); g2.setColor(own ? ACC : 0x22ffffff);
            yt.setBackground(g1); yt.setTextColor(own ? FG : BG); au.setBackground(g2); au.setTextColor(own ? BG : FG);
            au.setText(own && p.contains("alarmAudioName") ? "🎵 " + p.getString("alarmAudioName", "") : "🎵 Audio del teléfono");
        };
        yt.setOnClickListener(v -> { p.edit().putInt("alarmSource", 0).apply(); paintSrc.run(); });
        au.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 21));
        paintSrc.run(); this.paintSrc = paintSrc;
        srcRow.addView(yt, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams al2 = new LinearLayout.LayoutParams(0, -2, 1); al2.leftMargin = dp(8);
        srcRow.addView(au, al2);
        c.addView(row(srcRow));
        TextView srcHint = text("El audio del teléfono funciona sin internet y siempre suena; el video necesita conexión.", 12.5f, MUTED);
        srcHint.setPadding(dp(4), dp(6), 0, 0); c.addView(srcHint);
        c.addView(label("Video de YouTube (enlace)"));
        EditText url = new EditText(this); url.setText(p.getString("alarmUrl", LumaAlarm.DEFAULT_URL)); url.setTextColor(FG); url.setTextSize(14); url.setSingleLine(true);
        url.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int c2) {}
            public void onTextChanged(CharSequence s, int a, int b2, int c2) {}
            public void afterTextChanged(Editable e) { p.edit().putString("alarmUrl", e.toString().trim()).apply(); }
        });
        c.addView(row(url));

        c.addView(label("Cómo arranca"));
        c.addView(row(slider("alarmStart", 20, 5, 100, v -> "Empieza al " + v + " % del volumen")));
        c.addView(label("Volumen final"));
        c.addView(row(slider("alarmVol", 70, 10, 100, v -> "Llega al " + v + " % del volumen")));
        c.addView(label("Tiempo de subida"));
        c.addView(row(slider("alarmFadeSec", 60, 5, 60, v -> v + " s hasta el volumen final")));

        TextView test = text("▶  Probar ahora", 17, BG); test.setGravity(Gravity.CENTER); test.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable(); g.setColor(ACC); g.setCornerRadius(dp(28)); test.setBackground(g);
        test.setOnClickListener(v -> startActivity(new Intent(this, AlarmRingActivity.class)));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(56)); tl.topMargin = dp(18);
        c.addView(test, tl);
        TextView hint = text("La prueba suena igual que la alarma; usa «Detener» para cortarla.", 13, MUTED); hint.setPadding(0, dp(8), 0, 0); c.addView(hint);

        setContentView(sv);
        changed();
    }

    /** The alarm needs notifications + full-screen permission to show over the lock screen. */
    @Override protected void onResume() {
        super.onResume();
        if (warn == null) return;
        android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
        boolean notif = android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        boolean full = android.os.Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent();
        if (!notif) { warn.setText("⚠️ Sin permiso de notificaciones la alarma no puede encender la pantalla. Toca aquí."); warn.setOnClickListener(v -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3)); }
        else if (!full) { warn.setText("⚠️ Falta «Notificaciones a pantalla completa». Toca aquí y actívalo."); warn.setOnClickListener(v -> { try { startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())); } }); }
        else if (!getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
            warn.setText("⚠️ Para que la alarma suene siempre, quita el ahorro de batería de Luma Clima. Toca aquí.");
            warn.setOnClickListener(v -> { try { startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + getPackageName()))); } catch (Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } });
        }
        else { warn.setText(""); warn.setOnClickListener(null); }
        warn.setVisibility(warn.getText().length() == 0 ? android.view.View.GONE : android.view.View.VISIBLE);
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 21 || res != RESULT_OK || data == null || data.getData() == null) return;
        android.net.Uri u = data.getData();
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
        String name = "Tu audio";
        try (android.database.Cursor cu = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cu != null && cu.moveToFirst()) name = cu.getString(0).replaceAll("\\.[A-Za-z0-9]+$", "");
        } catch (Exception ignored) {}
        p.edit().putString("alarmAudio", u.toString()).putString("alarmAudioName", name).putInt("alarmSource", 1).apply();
        if (paintSrc != null) paintSrc.run();
    }
    @Override public void onRequestPermissionsResult(int r, String[] p2, int[] g) { super.onRequestPermissionsResult(r, p2, g); onResume(); }

    private void changed() {
        LumaAlarm.schedule(this);
        next.setText(LumaAlarm.describe(this));
    }

    private void renderList() {
        list.removeAllViews();
        org.json.JSONArray l = LumaAlarm.list(this);
        if (l.length() == 0) { TextView e = text("No tienes alarmas. Agrega una abajo.", 14, MUTED); e.setGravity(Gravity.CENTER); e.setPadding(0, dp(16), 0, dp(4)); list.addView(e); }
        for (int i = 0; i < l.length(); i++) list.addView(alarmCard(l, i));
    }
    /** Google Clock-style card: label/days, big time + switch, day circles, delete. Pink when on. */
    private LinearLayout alarmCard(org.json.JSONArray l, int i) {
        org.json.JSONObject a = l.optJSONObject(i);
        Runnable save = () -> { LumaAlarm.save(this, l); changed(); };
        boolean onNow = a.optBoolean("on");
        int ink = onNow ? 0xff3b1f1f : FG;
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL); card.setPadding(dp(20), dp(14), dp(14), dp(16));
        GradientDrawable g = new GradientDrawable(); g.setCornerRadius(dp(28)); g.setColor(onNow ? 0xfff0b8b3 : ROW); card.setBackground(g);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2); cl.topMargin = dp(10); card.setLayoutParams(cl);
        String ds = a.optString("days", "1111100");
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        String sumTxt = ds.equals("1111111") ? "Todos los días" : ds.equals("1111100") ? "Lun-vie" : ds.equals("0000011") ? "Fines de semana" : ds.contains("1") ? "Días elegidos" : "Una vez";
        String lab = a.optString("label", "");
        TextView sum = text((lab.isEmpty() ? "" : lab + " · ") + sumTxt, 15, ink);
        sum.setOnClickListener(v -> {
            EditText e = new EditText(this); e.setText(lab); e.setHint("Ej.: Gimnasio");
            new android.app.AlertDialog.Builder(this).setTitle("Nombre de la alarma").setView(e)
                .setPositiveButton("Listo", (d, w) -> { try { a.put("label", e.getText().toString().trim()); } catch (Exception ignored) {} save.run(); renderList(); })
                .setNegativeButton("Cancelar", null).show();
        });
        top.addView(sum, new LinearLayout.LayoutParams(0, -2, 1));
        TextView del = text("🗑", 18, ink); del.setPadding(dp(10), dp(4), dp(8), dp(4));
        del.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setTitle("¿Borrar esta alarma?")
            .setPositiveButton("Borrar", (d, w) -> { l.remove(i); save.run(); renderList(); }).setNegativeButton("Cancelar", null).show());
        top.addView(del);
        card.addView(top);
        LinearLayout tr = new LinearLayout(this); tr.setGravity(Gravity.CENTER_VERTICAL);
        TextView time = text(String.format(Locale.US, "%02d:%02d", a.optInt("h", 6), a.optInt("m", 0)), 58, ink);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); time.setIncludeFontPadding(false);
        time.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { try { a.put("h", hh).put("m", mm).put("on", true); } catch (Exception ignored) {} save.run(); renderList(); },
            a.optInt("h", 6), a.optInt("m", 0), true).show());
        tr.addView(time, new LinearLayout.LayoutParams(0, -2, 1));
        Switch on = new Switch(this); on.setScaleX(1.25f); on.setScaleY(1.25f); on.setChecked(onNow);
        on.setOnCheckedChangeListener((v, x) -> { try { a.put("on", x); } catch (Exception ignored) {} save.run(); renderList(); });
        tr.addView(on);
        card.addView(tr);
        LinearLayout days = new LinearLayout(this); days.setPadding(0, dp(12), 0, 0);
        String[] names = {"L", "M", "X", "J", "V", "S", "D"};
        for (int k = 0; k < 7; k++) {
            final int idx = k; boolean sel = ds.charAt(k) == '1';
            TextView d = text(names[k], 14, sel ? (onNow ? 0xfffbe9e7 : BG) : ink); d.setGravity(Gravity.CENTER); d.setTypeface(Typeface.DEFAULT_BOLD);
            GradientDrawable gd = new GradientDrawable(); gd.setShape(GradientDrawable.OVAL);
            gd.setColor(sel ? (onNow ? 0xff6e3434 : ACC) : (onNow ? 0x22000000 : 0x22ffffff)); d.setBackground(gd);
            d.setOnClickListener(v -> {
                char[] c2 = ds.toCharArray(); c2[idx] = c2[idx] == '1' ? '0' : '1';
                try { a.put("days", new String(c2)); } catch (Exception ignored) {} save.run(); renderList();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1); lp.leftMargin = lp.rightMargin = dp(3);
            days.addView(d, lp);
        }
        card.addView(days);
        return card;
    }

    private interface Fmt { String f(int v); }
    private LinearLayout slider(String key, int def, int min, int max, Fmt fmt) {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(fmt.f(p.getInt(key, def)), 15, FG);
        SeekBar sb = new SeekBar(this); sb.setMax(max - min); sb.setProgress(p.getInt(key, def) - min);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) { t.setText(fmt.f(v + min)); if (u) p.edit().putInt(key, v + min).apply(); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        l.addView(t); l.addView(sb);
        return l;
    }
    private TextView label(String s) { TextView t = text(s, 13, MUTED); t.setPadding(dp(4), dp(14), 0, dp(6)); return t; }
    private LinearLayout row(android.view.View v) {
        LinearLayout r = new LinearLayout(this); r.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable g = new GradientDrawable(); g.setColor(ROW); g.setCornerRadius(dp(18)); r.setBackground(g);
        r.addView(v, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8); r.setLayoutParams(lp);
        return r;
    }
    private TextView text(String s, float size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
