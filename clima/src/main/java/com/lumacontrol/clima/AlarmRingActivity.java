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
    private android.content.BroadcastReceiver powerOff, endRx;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        getSystemService(android.app.NotificationManager.class).cancel(AlarmFire.NOTIF); // the full-screen alarm notification did its job
        SharedPreferences p = LumaAlarm.prefs(this);
        // A snooze that just fired is used up; the repeating alarm moves to its next day.
        p.edit().putLong("alarmSnooze", 0).apply();
        LumaAlarm.schedule(this);

        am = getSystemService(AudioManager.class);
        max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        endPct = p.getInt("alarmVol", 70);
        startPct = Math.min(endPct, p.getInt("alarmStart", 20));       // starts here (default 20 %)…
        fadeMs = Math.max(5, Math.min(60, p.getInt("alarmFadeSec", 60))) * 1000L; // …and reaches the top in ≤ 1 min
        prevVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);

        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff0b1015); root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(20), dp(48), dp(20), dp(28));
        Calendar k = Calendar.getInstance();
        TextView clock = new TextView(this); clock.setText(String.format(Locale.US, "%d:%02d", k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE)));
        clock.setTextSize(64); clock.setTextColor(0xfff1f5f6); clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); clock.setGravity(Gravity.CENTER);
        root.addView(clock);
        status = new TextView(this); status.setText("Buenos días ☀️"); status.setTextColor(0xff9fb0bd); status.setTextSize(15); status.setGravity(Gravity.CENTER);
        status.setPadding(0, 0, 0, dp(18));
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
        root.addView(web, new LinearLayout.LayoutParams(-1, dp(210)));

        LinearLayout btns = new LinearLayout(this); btns.setGravity(Gravity.CENTER); btns.setPadding(0, dp(28), 0, 0);
        btns.addView(button("Posponer 10 min", 0xff2a3a4a, 0xfff1f5f6, () -> { LumaAlarm.snooze(this, 10); finish(); }), new LinearLayout.LayoutParams(0, dp(64), 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(64), 1); lp.leftMargin = dp(12);
        btns.addView(button("Detener", 0xffa8e6b8, 0xff0b1015, this::finish), lp);
        root.addView(btns);
        setContentView(root);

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
            backup.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            backup.setDataSource(this, uri);
            backup.setLooping(true); backup.prepare(); backup.setVolume(0.05f, 0.05f); backup.start();
        } catch (Exception ignored) {}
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
