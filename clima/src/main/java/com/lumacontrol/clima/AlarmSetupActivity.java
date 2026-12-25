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
import android.view.View;
import android.widget.*;
import java.util.Locale;

/** Set up the YouTube alarm: on/off, time, days, video link, fade-in minutes, final volume, and a test button. */
public class AlarmSetupActivity extends Activity {
    private static final int BG = 0xff0b0d10, ROW = 0xff15191f, FG = 0xffeef1f4, MUTED = 0xff8a96a3, ACC = 0xffff9f43, LINE = 0xff23272e, OFF = 0xff5c6670;
    private SharedPreferences p;
    private TextView next, warn;
    private Runnable paintSrc;
    private LinearLayout list;
    private RingView ring;
    private boolean soundMode;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = LumaAlarm.prefs(this);
        if (!p.contains("alarmUrl")) p.edit().putString("alarmUrl", LumaAlarm.DEFAULT_URL).apply();
        soundMode = getIntent().getBooleanExtra("sound", false);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(20), dp(24), dp(20), dp(28));
        sv.addView(c);

        // Header: title + round orange «＋».
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(soundMode ? "Sonido" : "Alarmas", 30, FG); title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (!soundMode) {
            TextView add = text("+", 26, 0xff2b1700); add.setGravity(Gravity.CENTER); add.setIncludeFontPadding(false);
            GradientDrawable ag = new GradientDrawable(); ag.setShape(GradientDrawable.OVAL); ag.setColor(ACC); add.setBackground(ag);
            add.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> {
                org.json.JSONArray l = LumaAlarm.list(this);
                try { l.put(new org.json.JSONObject().put("on", true).put("h", hh).put("m", mm).put("days", "1111100").put("label", "")); } catch (Exception ignored) {}
                LumaAlarm.save(this, l); renderList(); changed();
            }, 7, 0, true).show());
            head.addView(add, new LinearLayout.LayoutParams(dp(46), dp(46)));
        }
        c.addView(head);

        warn = text("", 14, 0xffffb4ab); warn.setGravity(Gravity.CENTER); warn.setPadding(dp(8), dp(10), dp(8), 0); c.addView(warn);
        next = text("", 1, BG); next.setVisibility(android.view.View.GONE);

        if (!soundMode) {
            // The ring: next alarm in the centre, orange arc = how much of the wait is left (out of 24 h).
            ring = new RingView(this);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(230), dp(230)); rl.gravity = Gravity.CENTER_HORIZONTAL; rl.topMargin = dp(18); rl.bottomMargin = dp(18);
            c.addView(ring, rl);
            list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); c.addView(list);
            renderList();
            // Bottom: «♪ Sonido» opens the sound screen.
            LinearLayout snd = new LinearLayout(this); snd.setGravity(Gravity.CENTER_VERTICAL); snd.setPadding(dp(4), dp(16), dp(4), dp(16));
            snd.addView(text("♪  Sonido y volumen", 17, FG), new LinearLayout.LayoutParams(0, -2, 1));
            String what = p.getInt("alarmSource", 0) == 1 && p.contains("alarmAudioName") ? p.getString("alarmAudioName", "") : "Video de YouTube";
            TextView wv = text(what + "  ›", 14, MUTED); wv.setMaxWidth(dp(180)); wv.setSingleLine(true); wv.setEllipsize(android.text.TextUtils.TruncateAt.END); snd.addView(wv);
            snd.setOnClickListener(v -> startActivity(new Intent(this, AlarmSetupActivity.class).putExtra("sound", true)));
            View line = new View(this); line.setBackgroundColor(LINE); c.addView(line, new LinearLayout.LayoutParams(-1, 1));
            c.addView(snd);
            TextView sub = text("Si algo falla, a los 20 s suena el tono de alarma del teléfono como respaldo.", 12.5f, MUTED); sub.setPadding(dp(4), 0, 0, 0); c.addView(sub);
            setContentView(sv);
            changed();
            return;
        }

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
        au.setOnClickListener(v -> {
            if (!p.contains("alarmAudio")) useHelium();
            p.edit().putInt("alarmSource", 1).apply(); paintSrc.run();
        });
        paintSrc.run(); this.paintSrc = paintSrc;
        srcRow.addView(yt, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams al2 = new LinearLayout.LayoutParams(0, -2, 1); al2.leftMargin = dp(8);
        srcRow.addView(au, al2);
        c.addView(row(srcRow));
        LinearLayout pick = new LinearLayout(this);
        TextView tone = text("🔔 Elegir tono de alarma ›", 14, ACC), file = text("📁 Usar un archivo ›", 14, ACC);
        tone.setPadding(dp(4), dp(10), dp(16), dp(4)); file.setPadding(dp(4), dp(10), dp(4), dp(4));
        tone.setOnClickListener(v -> {
            Intent i = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Tono de la alarma")
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
            if (p.contains("alarmAudio")) i.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, android.net.Uri.parse(p.getString("alarmAudio", "")));
            startActivityForResult(i, 22);
        });
        file.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 21));
        pick.addView(tone); pick.addView(file); c.addView(pick);
        TextView srcHint = text("El audio del teléfono (por defecto Helium) funciona sin internet y siempre suena; el video necesita conexión.", 12.5f, MUTED);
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
        if (req == 22 && res == RESULT_OK && data != null) {
            android.net.Uri u = data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
            if (u != null) {
                String n = android.media.RingtoneManager.getRingtone(this, u).getTitle(this);
                p.edit().putString("alarmAudio", u.toString()).putString("alarmAudioName", n).putInt("alarmSource", 1).apply();
                if (paintSrc != null) paintSrc.run();
            }
            return;
        }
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

    /** Default phone sound: the «Helium» alarm tone (falls back to the phone's default alarm). */
    private void useHelium() {
        android.net.Uri u = null; String n = "Helium";
        try (android.database.Cursor cu = getContentResolver().query(android.provider.MediaStore.Audio.Media.INTERNAL_CONTENT_URI,
                new String[]{android.provider.MediaStore.Audio.Media._ID}, android.provider.MediaStore.Audio.Media.TITLE + "=? AND " + android.provider.MediaStore.Audio.Media.IS_ALARM + "=1", new String[]{"Helium"}, null)) {
            if (cu != null && cu.moveToFirst()) u = android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.INTERNAL_CONTENT_URI, cu.getLong(0));
        } catch (Exception ignored) {}
        if (u == null) { u = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_ALARM); n = "Tono de alarma"; }
        if (u != null) p.edit().putString("alarmAudio", u.toString()).putString("alarmAudioName", n).apply();
    }

    private void changed() {
        LumaAlarm.schedule(this);
        next.setText(LumaAlarm.describe(this));
        if (ring != null) {
            long t = LumaAlarm.next(this), sn = p.getLong("alarmSnooze", 0);
            if (sn > System.currentTimeMillis() && (t < 0 || sn < t)) t = sn;
            ring.set(t);
        }
    }

    private void renderList() {
        list.removeAllViews();
        org.json.JSONArray l = LumaAlarm.list(this);
        if (l.length() == 0) { TextView e = text("Sin alarmas. Toca + para crear una.", 15, MUTED); e.setGravity(Gravity.CENTER); e.setPadding(0, dp(20), 0, dp(20)); list.addView(e); }
        for (int i = 0; i < l.length(); i++) list.addView(alarmRow(l, i));
    }
    /** Minimal row: big thin time + name, day letters (orange = on), orange switch. Tap time to change; long-press for name/delete. */
    private View alarmRow(org.json.JSONArray l, int i) {
        org.json.JSONObject a = l.optJSONObject(i);
        Runnable save = () -> { LumaAlarm.save(this, l); changed(); };
        boolean on = a.optBoolean("on");
        LinearLayout wrap = new LinearLayout(this); wrap.setOrientation(LinearLayout.VERTICAL);
        View line = new View(this); line.setBackgroundColor(LINE); wrap.addView(line, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(4), dp(12), 0, dp(12));
        LinearLayout left = new LinearLayout(this); left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.BOTTOM);
        TextView time = text(String.format(Locale.US, "%d:%02d", a.optInt("h", 6), a.optInt("m", 0)), 40, on ? FG : OFF);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); time.setIncludeFontPadding(false);
        top.addView(time);
        String lab = a.optString("label", "");
        TextView name = text(lab.isEmpty() ? "Alarma" : lab, 15, on ? MUTED : OFF); name.setPadding(dp(10), 0, 0, dp(5));
        top.addView(name);
        left.addView(top);
        String ds = a.optString("days", "1111100");
        LinearLayout days = new LinearLayout(this); days.setPadding(0, dp(6), 0, 0);
        String[] names = L.en ? new String[]{"M", "T", "W", "T", "F", "S", "S"} : new String[]{"L", "M", "X", "J", "V", "S", "D"};
        for (int k = 0; k < 7; k++) {
            final int idx = k; boolean sel = ds.charAt(k) == '1';
            TextView d = text(names[k], 13, sel ? (on ? ACC : 0xff8a6a4a) : 0xff3a414b); d.setTypeface(Typeface.DEFAULT_BOLD);
            d.setGravity(Gravity.CENTER); d.setPadding(0, dp(2), 0, dp(2));
            d.setOnClickListener(v -> { char[] c2 = ds.toCharArray(); c2[idx] = c2[idx] == '1' ? '0' : '1'; try { a.put("days", new String(c2)); } catch (Exception ignored) {} save.run(); renderList(); });
            days.addView(d, new LinearLayout.LayoutParams(dp(26), -2));
        }
        if (!ds.contains("1")) { TextView once = text("· una vez", 12, OFF); once.setPadding(dp(6), dp(2), 0, 0); days.addView(once); }
        left.addView(days);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(this); sw.setChecked(on); sw.setScaleX(1.15f); sw.setScaleY(1.15f);
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
        sw.setTrackTintList(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{ACC, 0xff2a3038}));
        sw.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC);
        sw.setOnCheckedChangeListener((v, x) -> { try { a.put("on", x); } catch (Exception ignored) {} save.run(); list.post(this::renderList); });
        row.addView(sw);
        time.setOnClickListener(v -> new TimePickerDialog(this, (tp, hh, mm) -> { try { a.put("h", hh).put("m", mm).put("on", true); } catch (Exception ignored) {} save.run(); renderList(); },
            a.optInt("h", 6), a.optInt("m", 0), true).show());
        View.OnLongClickListener menu = v -> {
            new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setItems(new String[]{"Cambiar nombre", "Borrar alarma"}, (dlg, w) -> {
                if (w == 0) {
                    EditText e = new EditText(this); e.setText(lab); e.setHint("Ej.: Gimnasio");
                    new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle("Nombre de la alarma").setView(e)
                        .setPositiveButton("Listo", (d2, w2) -> { try { a.put("label", e.getText().toString().trim()); } catch (Exception ignored) {} save.run(); renderList(); })
                        .setNegativeButton("Cancelar", null).show();
                } else { l.remove(i); save.run(); renderList(); }
            }).show();
            return true;
        };
        row.setOnLongClickListener(menu); time.setOnLongClickListener(menu); name.setOnClickListener(v -> menu.onLongClick(v));
        wrap.addView(row);
        return wrap;
    }

    /** Thin ring with an orange arc; next alarm time and «in X h Y min» in the centre. */
    static class RingView extends android.view.View {
        long at = -1;
        private final android.graphics.Paint pt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final float d;
        RingView(android.content.Context c) { super(c); d = c.getResources().getDisplayMetrics().density; }
        void set(long t) { at = t; invalidate(); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2 - 6 * d, cx = w / 2, cy = h / 2;
            pt.setStyle(android.graphics.Paint.Style.STROKE); pt.setStrokeWidth(6 * d); pt.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            pt.setColor(0xff1d2229); c.drawCircle(cx, cy, r, pt);
            long left = at < 0 ? 0 : at - System.currentTimeMillis();
            if (at > 0) {
                float frac = Math.max(.02f, Math.min(1f, 1f - left / (24f * 3600_000f)));
                pt.setColor(ACC); c.drawArc(cx - r, cy - r, cx + r, cy + r, -90, 360 * frac, false, pt);
            }
            pt.setStyle(android.graphics.Paint.Style.FILL); pt.setTextAlign(android.graphics.Paint.Align.CENTER);
            if (at < 0) {
                pt.setColor(MUTED); pt.setTextSize(17 * d); c.drawText("Sin alarmas activas", cx, cy + 6 * d, pt);
            } else {
                java.util.Calendar k = java.util.Calendar.getInstance(); k.setTimeInMillis(at);
                pt.setColor(FG); pt.setTextSize(50 * d); pt.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
                c.drawText(String.format(Locale.US, "%d:%02d", k.get(java.util.Calendar.HOUR_OF_DAY), k.get(java.util.Calendar.MINUTE)), cx, cy + 12 * d, pt);
                pt.setTypeface(Typeface.DEFAULT); pt.setTextSize(13 * d); pt.setColor(MUTED);
                String[] dn = {"domingo", "lunes", "martes", "miércoles", "jueves", "viernes", "sábado"};
                long mins = Math.max(0, left / 60000);
                c.drawText(dn[k.get(java.util.Calendar.DAY_OF_WEEK) - 1], cx, cy - 40 * d, pt);
                c.drawText("en " + (mins >= 60 ? (mins / 60) + " h " : "") + (mins % 60) + " min", cx, cy + 40 * d, pt);
            }
            postInvalidateDelayed(30_000);
        }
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
