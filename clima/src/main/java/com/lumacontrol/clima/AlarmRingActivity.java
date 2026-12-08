package com.lumacontrol.clima;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Calendar;
import java.util.Locale;

/**
 * The ringing screen: shows over the lock screen, plays the chosen YouTube video in YouTube's own embedded
 * player and raises the volume little by little (media volume in steps + the player's volume between steps,
 * from the chosen start level to the final one in at most a minute). No video download. If the video can't play (no internet…), a backup sound
 * rises the same way so you still wake up.
 */
public class AlarmRingActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web;
    private MediaPlayer backup;
    private AudioManager am;
    private int prevVol = -1, max;
    private float startPct, endPct;
    private long start, fadeMs;
    private volatile boolean playing;
    private TextView status;
    private LinearLayout info;
    private android.content.BroadcastReceiver powerOff, endRx;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getSystemService(android.app.NotificationManager.class).cancel(AlarmFire.NOTIF); // the full-screen alarm notification did its job
        SharedPreferences p = LumaAlarm.prefs(this);
        // A snooze that just fired is used up; the repeating alarm moves to its next day.
        LumaAlarm.fired(this);
        AlarmSafety.ringing = true;
        p.edit().putLong("alarmSnooze", 0).apply();
        LumaAlarm.schedule(this);

        am = getSystemService(AudioManager.class);
        max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        endPct = p.getInt("alarmVol", 70);
        startPct = Math.min(endPct, p.getInt("alarmStart", 20));       // starts here (default 20 %)…
        fadeMs = Math.max(5, Math.min(60, p.getInt("alarmFadeSec", 60))) * 1000L; // …and reaches the top in ≤ 1 min
        prevVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);

        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(22), dp(54), dp(22), dp(30));
        Calendar k = Calendar.getInstance();
        TextView lab = new TextView(this); lab.setText(SceneView.greeting()); lab.setTextColor(0xfff5f7f8); lab.setTextSize(20); lab.setShadowLayer(dp(6), 0, dp(1), 0x80000000); lab.setGravity(Gravity.CENTER);
        root.addView(lab);
        TextView clock = new TextView(this); clock.setText(String.format(Locale.US, "%d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE)));
        clock.setTextSize(92); clock.setTextColor(0xfff5f7f8); clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); clock.setGravity(Gravity.CENTER);
        clock.setIncludeFontPadding(false); clock.setShadowLayer(dp(10), 0, dp(2), 0x66000000);
        root.addView(clock);
        String date = new java.text.SimpleDateFormat("EEEE, d 'de' MMMM", new Locale("es")).format(k.getTime());
        TextView dt = new TextView(this); dt.setText(date.substring(0, 1).toUpperCase(Locale.ROOT) + date.substring(1)); dt.setTextColor(0xffeef2f5); dt.setTextSize(17); dt.setShadowLayer(dp(6), 0, dp(1), 0x80000000); dt.setGravity(Gravity.CENTER);
        dt.setPadding(0, dp(4), 0, dp(18));
        root.addView(dt);
        // Morning info: today's weather and rain, the dollar, a shortcut to traffic.
        info = new LinearLayout(this); info.setOrientation(LinearLayout.VERTICAL); info.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable ig = new GradientDrawable(); ig.setColor(0x59000000); ig.setCornerRadius(dp(22)); ig.setStroke(1, 0x33ffffff); info.setBackground(ig);
        root.addView(info, new LinearLayout.LayoutParams(-1, -2));
        morningInfo();
        status = new TextView(this); status.setText(""); status.setTextColor(0xccffffff); status.setShadowLayer(6, 0, 1, 0x80000000); status.setTextSize(13); status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(10), 0, dp(8));
        root.addView(status);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setMediaPlaybackRequiresUserGesture(false); s.setDomStorageEnabled(true);
        web.setBackgroundColor(0xff000000);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new android.webkit.WebViewClient());
        String audio = p.getString("alarmAudio", null);
        if (p.getInt("alarmSource", 0) == 1 && audio != null) {
            // Own audio file: offline and reliable; the video player isn't needed.
            web.setVisibility(android.view.View.GONE);
            playing = true;
            startSound(android.net.Uri.parse(audio), "🎵 " + p.getString("alarmAudioName", "Tu audio"));
        } else {
        String id = LumaAlarm.videoId(p.getString("alarmUrl", LumaAlarm.DEFAULT_URL));
        if (id == null) id = LumaAlarm.videoId(LumaAlarm.DEFAULT_URL);
        // YouTube's own embed page, loaded directly and with a Referer: without one YouTube refuses to play embeds.
        java.util.Map<String, String> hdr = new java.util.HashMap<>();
        hdr.put("Referer", "https://lumacontrol.app/");
        web.loadUrl("https://www.youtube.com/embed/" + id + "?autoplay=1&playsinline=1&rel=0&controls=1", hdr);
        h.postDelayed(watch, 1500);
        }
        web.setClipToOutline(true);
        web.setOutlineProvider(new android.view.ViewOutlineProvider() { @Override public void getOutline(android.view.View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18)); } });
        // The video plays as sound only: a tiny, invisible player (the landscape is what you see).
        web.setAlpha(0.01f);
        root.addView(web, new LinearLayout.LayoutParams(dp(160), dp(90)));
        ((LinearLayout.LayoutParams) web.getLayoutParams()).topMargin = -dp(90);
        root.addView(new android.view.View(this), new LinearLayout.LayoutParams(1, 0, 1));
        // Two pads: swipe UP on one to snooze or stop (no accidental taps).
        LinearLayout pads = new LinearLayout(this);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, dp(150), 1); pl.rightMargin = dp(7);
        pads.addView(swipeUp("Posponer", "10 min", 0xffff9f43, 0xff1a1206, () -> { LumaAlarm.snooze(this, 10); finish(); }), pl);
        LinearLayout.LayoutParams pr = new LinearLayout.LayoutParams(0, dp(150), 1); pr.leftMargin = dp(7);
        pads.addView(swipeUp("Detener", "", 0xfff5f7f8, 0xff15191e, () -> {
            // Good morning: Luma Control turns off the automatic night mode.
            try { sendBroadcast(new android.content.Intent("com.lumacontrol.android.MORNING").setPackage("com.lumacontrol.android")); } catch (Exception ignored) {}
            finish(); }), pr);
        root.addView(pads, new LinearLayout.LayoutParams(-1, -2));
        TextView hint = new TextView(this); hint.setText("desliza hacia arriba"); hint.setTextColor(0xccffffff); hint.setTextSize(13); hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(6, 0, 1, 0x80000000); hint.setPadding(0, dp(10), 0, 0);
        root.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(new SceneView(this), new android.widget.FrameLayout.LayoutParams(-1, -1));
        frame.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -1));
        getWindow().setStatusBarColor(0); getWindow().setNavigationBarColor(0xff000000);
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        setContentView(frame);

        // Power button = stop, like Android's own alarm (armed after 2 s, so the screen turning on doesn't count).
        h.postDelayed(() -> {
            if (isFinishing()) return;
            powerOff = new android.content.BroadcastReceiver() { @Override public void onReceive(android.content.Context c, android.content.Intent i) { finish(); } };
            registerReceiver(powerOff, new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF));
        }, 2000);
        endRx = new android.content.BroadcastReceiver() { @Override public void onReceive(android.content.Context c, android.content.Intent i) { finish(); } };
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(endRx, new android.content.IntentFilter("com.lumacontrol.clima.ALARM_END"), android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(endRx, new android.content.IntentFilter("com.lumacontrol.clima.ALARM_END"));
        start = SystemClock.elapsedRealtime();
        h.post(ramp);
        // Nothing playing after 30 s (no internet, blocked video…): backup sound so you don't oversleep.
        h.postDelayed(() -> { if (!playing) startBackup("El video no arrancó"); }, 12_000);
        h.postDelayed(this::finish, 60 * 60_000L); // stops by itself after an hour
    }

    /** Overall level 0→1 over the fade time; media volume in whole steps, the player's volume smooths between them. */
    private final Runnable ramp = new Runnable() { public void run() {
        float level = Math.min(1f, (SystemClock.elapsedRealtime() - start) / (float) fadeMs);
        float want = Math.max(0.3f, max * (startPct + (endPct - startPct) * level) / 100f); // in volume steps
        int step = Math.max(1, (int) Math.ceil(want));
        int inner = Math.max(5, Math.min(100, Math.round(100f * want / step)));
        try { if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != step) am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0); } catch (Exception ignored) {}
        if (web != null) web.evaluateJavascript("(function(){var v=document.querySelector('video');if(v){v.muted=false;v.volume=" + (inner / 100f) + ";}})()", null);
        if (backup != null) backup.setVolume(inner / 100f, inner / 100f);
        if (level < 1f) h.postDelayed(this, 400);
    }};

    /** Every second: is the video really advancing? If it's paused, press play (and the big play button). */
    private final Runnable watch = new Runnable() { public void run() {
        if (web == null) return;
        web.evaluateJavascript("(function(){var v=document.querySelector('video');if(!v)return -1;"
            + "if(v.paused){v.play();var b=document.querySelector('.ytp-large-play-button');if(b)b.click();}return v.currentTime;})()",
            r -> { try { if (Float.parseFloat(r) > 0.5f) playing = true; } catch (Exception ignored) {} });
        h.postDelayed(this, 1000);
    }};

    private void startBackup(String why) {
        String audio = LumaAlarm.prefs(this).getString("alarmAudio", null);
        startSound(audio != null ? android.net.Uri.parse(audio) : RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), why + " · sonido de respaldo");
    }
    private void startSound(android.net.Uri uri, String label) {
        if (backup != null || isFinishing()) return;
        status.setText(label);
        try {
            backup = new MediaPlayer();
            backup.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            backup.setDataSource(this, uri);
            backup.setLooping(true); backup.prepare(); backup.setVolume(0.05f, 0.05f); backup.start();
        } catch (Exception ignored) {}
    }

    private void infoLine(String t) {
        TextView v = new TextView(this); v.setText(t); v.setTextColor(0xffe8edf1); v.setTextSize(15.5f); v.setPadding(0, dp(4), 0, dp(4));
        info.addView(v);
    }
    /** Today: weather + when it rains (cached Open-Meteo), dollar to pesos (live), and a traffic shortcut. */
    private void morningInfo() {
        try {
            org.json.JSONObject j = Weather.cached(this);
            if (j != null) {
                org.json.JSONObject d = j.getJSONObject("daily"), hr = j.getJSONObject("hourly");
                int code = d.getJSONArray("weather_code").optInt(0);
                infoLine(Weather.emoji(code, true) + "  Hoy " + Weather.text(code).toLowerCase(Locale.ROOT) + " · " + Math.round(d.getJSONArray("temperature_2m_min").getDouble(0)) + "° / " + Math.round(d.getJSONArray("temperature_2m_max").getDouble(0)) + "°");
                org.json.JSONArray ht = hr.getJSONArray("time"), hp = hr.getJSONArray("precipitation_probability");
                String today = ht.getString(0).substring(0, 10), from = null; int best = 0;
                int nowH = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                for (int x = 0; x < ht.length(); x++) {
                    String t = ht.getString(x); if (!t.startsWith(today)) continue;
                    int hh = Integer.parseInt(t.substring(11, 13)); if (hh < nowH) continue;
                    int pr = hp.optInt(x); if (pr > best) best = pr;
                    if (from == null && pr >= 50) from = t.substring(11, 16);
                }
                infoLine(from != null ? "🌧  Va a llover hoy desde las " + from + " (" + best + " %) · lleva paraguas" : "☂️  Poca lluvia hoy (máx. " + best + " %)");
            }
        } catch (Exception ignored) {}
        TextView usd = new TextView(this); usd.setText("💵  Dólar hoy: cargando…"); usd.setTextColor(0xffe8edf1); usd.setTextSize(15.5f); usd.setPadding(0, dp(4), 0, dp(4));
        info.addView(usd);
        new Thread(() -> {
            String t = "💵  Dólar hoy: sin conexión";
            try {
                double cop = new org.json.JSONObject(Weather.download("https://open.er-api.com/v6/latest/USD")).getJSONObject("rates").getDouble("COP");
                t = "💵  Dólar hoy: $" + String.format(new Locale("es", "CO"), "%,.0f", cop) + " pesos";
            } catch (Exception ignored) {}
            String tt = t; h.post(() -> usd.setText(tt));
        }).start();
        TextView tr = new TextView(this); tr.setText("🚗  Ver el tráfico ahora ›"); tr.setTextColor(0xff9fd3ff); tr.setTextSize(15.5f); tr.setPadding(0, dp(4), 0, dp(4));
        tr.setOnClickListener(v -> { try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=&mode=d")).setPackage("com.google.android.apps.maps")); } catch (Exception e) { try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/maps/@?api=1&map_action=map&layer=traffic"))); } catch (Exception ignored) {} } });
        info.addView(tr);
    }
    /** A pad that follows the finger upward; past the threshold it fires, otherwise it springs back. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private android.view.View swipeUp(String title, String sub, int bg, int fg, Runnable r) {
        LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); v.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setColor(bg); d.setCornerRadius(dp(30)); v.setBackground(d);
        TextView ar = new TextView(this); ar.setText("︿"); ar.setTextColor(fg); ar.setTextSize(26); ar.setGravity(Gravity.CENTER); v.addView(ar);
        TextView t = new TextView(this); t.setText(title); t.setTextColor(fg); t.setTextSize(20); t.setTypeface(Typeface.DEFAULT_BOLD); t.setGravity(Gravity.CENTER); v.addView(t);
        if (!sub.isEmpty()) { TextView s2 = new TextView(this); s2.setText(sub); s2.setTextColor(fg); s2.setAlpha(.7f); s2.setTextSize(14); s2.setGravity(Gravity.CENTER); v.addView(s2); }
        ar.animate().translationY(-dp(6)).setDuration(700).withEndAction(new Runnable() { boolean up = true; public void run() { up = !up; ar.animate().translationY(up ? -dp(6) : 0).setDuration(700).withEndAction(this).start(); } }).start();
        v.setOnTouchListener(new android.view.View.OnTouchListener() {
            float sy; boolean done;
            @Override public boolean onTouch(android.view.View x, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: sy = e.getRawY(); x.animate().cancel(); return true;
                    case android.view.MotionEvent.ACTION_MOVE: { float dy = Math.min(0, e.getRawY() - sy); x.setTranslationY(dy); x.setAlpha(1f + dy / dp(400)); return true; }
                    case android.view.MotionEvent.ACTION_UP: case android.view.MotionEvent.ACTION_CANCEL:
                        if (!done && sy - e.getRawY() > dp(110)) { done = true; x.animate().translationY(-dp(600)).alpha(0).setDuration(200).withEndAction(r).start(); }
                        else x.animate().translationY(0).alpha(1).setDuration(250).start();
                        return true;
                }
                return false;
            }
        });
        return v;
    }
    /** iPhone-style "slide to stop": drag the knob to the end to stop the alarm. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private android.view.View slideToStop() {
        android.widget.FrameLayout track = new android.widget.FrameLayout(this);
        GradientDrawable tg = new GradientDrawable(); tg.setColor(0x66000000); tg.setCornerRadius(dp(36)); tg.setStroke(1, 0x33ffffff); track.setBackground(tg);
        TextView hint = new TextView(this); hint.setText("desliza para detener"); hint.setTextColor(0xffaab4be); hint.setTextSize(17); hint.setGravity(Gravity.CENTER);
        track.addView(hint, new android.widget.FrameLayout.LayoutParams(-1, -1));
        TextView knob = new TextView(this); knob.setText("■"); knob.setTextSize(20); knob.setTextColor(0xff15191e); knob.setGravity(Gravity.CENTER);
        GradientDrawable kg = new GradientDrawable(); kg.setColor(0xfff5f7f8); kg.setCornerRadius(dp(30)); knob.setBackground(kg);
        android.widget.FrameLayout.LayoutParams kl = new android.widget.FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER_VERTICAL); kl.leftMargin = dp(6);
        track.addView(knob, kl);
        knob.setOnTouchListener(new android.view.View.OnTouchListener() {
            float sx;
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
                float maxX = track.getWidth() - v.getWidth() - dp(12);
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN: sx = e.getRawX() - v.getTranslationX(); return true;
                    case android.view.MotionEvent.ACTION_MOVE: {
                        float x = Math.max(0, Math.min(maxX, e.getRawX() - sx)); v.setTranslationX(x);
                        hint.setAlpha(1f - x / Math.max(1, maxX)); return true;
                    }
                    case android.view.MotionEvent.ACTION_UP: case android.view.MotionEvent.ACTION_CANCEL:
                        if (v.getTranslationX() > maxX * 0.8f) { v.setTranslationX(maxX); finish(); }
                        else { v.animate().translationX(0).setDuration(250).start(); hint.animate().alpha(1f).setDuration(250).start(); }
                        return true;
                }
                return false;
            }
        });
        return track;
    }
    private TextView button(String t, int bg, int fg, Runnable r) {
        TextView v = new TextView(this); v.setText(t); v.setTextColor(fg); v.setTextSize(17); v.setTypeface(Typeface.DEFAULT_BOLD); v.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable(); d.setColor(bg); d.setCornerRadius(dp(32)); v.setBackground(d);
        v.setOnClickListener(x -> r.run());
        return v;
    }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** Back doesn't silence it by accident; use the buttons. */
    @Override public boolean onKeyDown(int code, KeyEvent e) { return code == KeyEvent.KEYCODE_BACK || super.onKeyDown(code, e); }

    @Override protected void onDestroy() {
        AlarmSafety.ringing = false;
        if (isFinishing()) stopService(new android.content.Intent(this, AlarmSafety.class));
        h.removeCallbacksAndMessages(null);
        if (powerOff != null) try { unregisterReceiver(powerOff); } catch (Exception ignored) {}
        if (endRx != null) try { unregisterReceiver(endRx); } catch (Exception ignored) {}
        getSystemService(android.app.NotificationManager.class).cancel(AlarmFire.NOTIF);
        if (web != null) { web.loadUrl("about:blank"); web.destroy(); web = null; }
        if (backup != null) { try { backup.stop(); backup.release(); } catch (Exception ignored) {} backup = null; }
        if (prevVol >= 0) try { am.setStreamVolume(AudioManager.STREAM_MUSIC, prevVol, 0); } catch (Exception ignored) {}
        super.onDestroy();
    }
}
