package com.lumacontrol.android;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;

/** "Luma Audio": its own launcher icon. Softens or boosts all sound (gain −30…+12 dB), by default only with Bluetooth headphones. */
public class AudioActivity extends Activity {
    static final int BG = 0xff0b0d12, CARD = 0xff161a22, ACC = 0xff4fc3f7, TXT = 0xffe8edf2, DIM = 0xff8a96a3;
    private SharedPreferences p; private TextView status, big, hint; private SeekBar bar; private LinearLayout presets;
    private final Handler h = new Handler(Looper.getMainLooper());

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView tv(String s, float sp, int col) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(col); return t; }
    private GradientDrawable round(int col, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(col); g.setCornerRadius(dp(r)); return g; }
    private LinearLayout card() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(18), dp(16), dp(18), dp(16)); l.setBackground(round(CARD, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); l.setLayoutParams(lp); return l; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = BtVolume.prefs(this);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(20), dp(36), dp(20), dp(30)); sv.addView(root);

        root.addView(tv("Luma Audio", 32, TXT));
        status = tv("", 15, DIM); root.addView(status);

        LinearLayout c1 = card(); root.addView(c1);
        big = tv("", 56, TXT); big.setGravity(Gravity.CENTER); big.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL)); c1.addView(big);
        hint = tv("", 14, DIM); hint.setGravity(Gravity.CENTER); c1.addView(hint);
        bar = new SeekBar(this); bar.setMax(42); bar.setPadding(dp(8), dp(22), dp(8), dp(10));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACC)); bar.setThumbTintList(android.content.res.ColorStateList.valueOf(ACC));
        c1.addView(bar);
        LinearLayout ends = new LinearLayout(this); TextView l = tv("🔉 Más bajo", 13, DIM), r = tv("Más alto 🔊", 13, DIM);
        ends.addView(l, new LinearLayout.LayoutParams(0, -2, 1)); r.setGravity(Gravity.END); ends.addView(r, new LinearLayout.LayoutParams(0, -2, 1)); c1.addView(ends);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) { p.edit().putInt("btGain", v - 30).apply(); show(); h.removeCallbacks(push); h.postDelayed(push, 150); } }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) { push.run(); } });

        presets = new LinearLayout(this); presets.setPadding(0, dp(14), 0, 0); c1.addView(presets);
        preset("Muy suave", -20); preset("Suave", -12); preset("Normal", 0); preset("Booster", 8);

        LinearLayout c2 = card(); root.addView(c2);
        sw(c2, "Activado", "Aplica el ajuste automáticamente", "btSoft", true);
        sw(c2, "Siempre, también sin audífonos", "Si está apagado, solo actúa con Bluetooth conectado", "btAlways", false);

        LinearLayout c3 = card(); root.addView(c3);
        c3.addView(tv("Volumen del teléfono", 15, TXT));
        AudioManager am = getSystemService(AudioManager.class);
        SeekBar vol = new SeekBar(this); vol.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); vol.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        vol.setPadding(dp(8), dp(16), dp(8), dp(6)); vol.setProgressTintList(android.content.res.ColorStateList.valueOf(ACC)); vol.setThumbTintList(android.content.res.ColorStateList.valueOf(ACC));
        vol.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) { if (u) am.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0); }
            public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {} });
        c3.addView(vol);
        TextView tip = tv("Consejo: si aún suena fuerte, activa \"Inhabilitar volumen absoluto\" en Opciones de desarrollador y desinstala otros amplificadores de volumen.", 13, DIM);
        tip.setPadding(0, dp(12), 0, 0); c3.addView(tip);
        setContentView(sv);
    }
    private final Runnable push = () -> BtVolume.refresh(this);

    private void preset(String name, int db) {
        TextView t = tv(name, 14, TXT); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(10), 0, dp(10)); t.setTag(db);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1); lp.setMargins(dp(3), 0, dp(3), 0);
        t.setOnClickListener(v -> { p.edit().putInt("btGain", db).apply(); show(); push.run(); });
        presets.addView(t, lp);
    }
    private void sw(LinearLayout parent, String title, String sub, String key, boolean def) {
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, dp(6), 0, dp(6));
        LinearLayout txt = new LinearLayout(this); txt.setOrientation(LinearLayout.VERTICAL);
        txt.addView(tv(title, 16, TXT)); txt.addView(tv(sub, 13, DIM)); row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
        Switch s = new Switch(this); s.setChecked(p.getBoolean(key, def));
        s.setThumbTintList(android.content.res.ColorStateList.valueOf(ACC));
        s.setOnCheckedChangeListener((v, on) -> { p.edit().putBoolean(key, on).apply(); push.run(); h.postDelayed(this::show, 300); });
        row.addView(s); parent.addView(row);
    }
    private void show() {
        int g = BtVolume.gain(this);
        bar.setProgress(g + 30);
        big.setText(g == 0 ? "0 dB" : (g > 0 ? "+" : "") + g + " dB");
        hint.setText(g < 0 ? "Todo suena más suave" : g > 0 ? "Sonido amplificado, con limitador" : "Sin cambios");
        for (int i = 0; i < presets.getChildCount(); i++) { TextView t = (TextView) presets.getChildAt(i); boolean sel = (int) t.getTag() == g;
            t.setBackground(round(sel ? ACC : 0xff222834, 14)); t.setTextColor(sel ? 0xff06121a : TXT); }
        String dev = BtVolume.device();
        status.setText((dev != null ? "🎧 " + dev : "Sin audífonos Bluetooth") + " · " + (BtVolume.isOn() ? "ajuste activo" : "ajuste en pausa")
            + (BtVolume.running() ? "" : "\n⚠ Activa la accesibilidad de Luma Control para que funcione siempre"));
    }
    @Override protected void onResume() { super.onResume(); if (!BtVolume.running()) BtVolume.start(getApplicationContext()); h.postDelayed(this::show, 300); show(); }
}
