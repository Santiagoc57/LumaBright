package com.lumacontrol.android;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.audiofx.DynamicsProcessing;
import android.os.*;
import android.widget.Toast;

/**
 * Bluetooth headphones too loud (even at the lowest step)? When they connect, Luma puts a gain in front of
 * ALL audio (a global DynamicsProcessing effect, session 0): e.g. −12 dB, so every volume step is softer and
 * the low end becomes usable. Positive values amplify instead (with a limiter so it never clips).
 * A notification lets you tune it on the fly; the media volume you leave is remembered for next time.
 * Prefs: btSoft (on/off), btGain (dB, −30…+12), btVol (media volume step last used on headphones).
 */
final class BtVolume {
    private BtVolume() {}
    static final String ACT = "com.lumacontrol.android.BTVOL";
    private static DynamicsProcessing dp;
    private static Context app; private static AudioManager am;
    private static boolean on = false, bt = false; private static String name = "Audífonos";
    private static final Handler h = new Handler(Looper.getMainLooper());

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(BrightnessService.PREF, Context.MODE_PRIVATE); }
    static int gain(Context c) { return prefs(c).getInt("btGain", -12); }

    private static boolean isBt(AudioDeviceInfo d) {
        int t = d.getType();
        return d.isSink() && (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || (Build.VERSION.SDK_INT >= 31 && (t == AudioDeviceInfo.TYPE_BLE_HEADSET || t == AudioDeviceInfo.TYPE_BLE_SPEAKER)));
    }
    private static final AudioDeviceCallback cb = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] a) { for (AudioDeviceInfo d : a) if (isBt(d)) { name = String.valueOf(d.getProductName()); bt = true; h.postDelayed(BtVolume::connected, 800); return; } }
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] a) { for (AudioDeviceInfo d : a) if (isBt(d)) { bt = false; disconnected(); return; } }
    };

    /** Per-app audio sessions announced by players (YouTube, Spotify, …): the gain is also put on each one,
     *  because on some phones the global effect only reaches the speaker output, not Bluetooth. */
    private static final java.util.Map<Integer, DynamicsProcessing> sessions = new java.util.HashMap<>();
    private static final BroadcastReceiver sessRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int id = i.getIntExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, -1);
            if (id <= 0) return;
            if (android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION.equals(i.getAction())) {
                if (!sessions.containsKey(id)) sessions.put(id, null);
                if (on) applyTo(id);
            } else {
                DynamicsProcessing d = sessions.remove(id);
                if (d != null) try { d.release(); } catch (Exception ignored) {}
            }
        }
    };
    private static DynamicsProcessing make(int session) {
        DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, false, 0, false, 0, false, 0, true).build();
        return new DynamicsProcessing(Integer.MAX_VALUE, session, cfg);
    }
    private static void setGain(DynamicsProcessing d, int g) {
        d.setInputGainAllChannelsTo(g);
        d.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, g > 0, 0, 1, 60, 10, -1, 0));
        d.setEnabled(on && g != 0);
    }
    private static void applyTo(int id) {
        try {
            DynamicsProcessing d = sessions.get(id);
            if (d == null) { d = make(id); sessions.put(id, d); }
            setGain(d, gain(app));
        } catch (Throwable ignored) {}
    }

    static void start(Context c) {
        app = c.getApplicationContext(); am = app.getSystemService(AudioManager.class);
        am.registerAudioDeviceCallback(cb, h);   // also fires for devices already connected
        IntentFilter f = new IntentFilter(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION);
        f.addAction(android.media.audiofx.AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(sessRx, f, Context.RECEIVER_EXPORTED); else app.registerReceiver(sessRx, f);
    }
    static void stop() {
        try { if (app != null) app.unregisterReceiver(sessRx); } catch (Exception ignored) {}
        if (am != null) try { am.unregisterAudioDeviceCallback(cb); } catch (Exception ignored) {}
        release(); on = false;
        if (app != null) app.getSystemService(NotificationManager.class).cancel(41);
    }

    private static void connected() {
        if (app == null || !prefs(app).getBoolean("btSoft", true) || on) return;
        on = true;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int v = prefs(app).getInt("btVol", Math.max(1, max / 3));
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(max, v), 0); } catch (Exception ignored) {}
        apply();
        notifyNow();
        Toast.makeText(app, "🎧 " + name + ": volumen suave activado (" + label(gain(app)) + ")", Toast.LENGTH_SHORT).show();
    }
    private static void disconnected() {
        if (!on || prefs(app).getBoolean("btAlways", false)) return;
        on = false;
        try { prefs(app).edit().putInt("btVol", am.getStreamVolume(AudioManager.STREAM_MUSIC)).apply(); } catch (Exception ignored) {}
        release();
        app.getSystemService(NotificationManager.class).cancel(41);
    }

    static boolean isOn() { return on; }
    static boolean btConnected() { return bt; }
    static String device() { return bt ? name : null; }
    static boolean running() { return app != null; }
    /** Called by Luma Audio after a change: turn the effect on/off and re-apply the gain. */
    static void refresh(Context c) {
        if (app == null) start(c);
        SharedPreferences p = prefs(c);
        boolean want = p.getBoolean("btSoft", true) && (bt || p.getBoolean("btAlways", false));
        if (want) { on = true; apply(); notifyNow(); }
        else if (on) { on = false; release(); app.getSystemService(NotificationManager.class).cancel(41); }
    }

    static String label(int db) { return db == 0 ? "sin cambio" : (db > 0 ? "+" : "") + db + " dB"; }

    /** (Re)applies the gain to all audio. */
    private static void apply() {
        int g = gain(app);
        for (Integer id : new java.util.ArrayList<>(sessions.keySet())) applyTo(id);
        try {
            if (dp == null) {
                DynamicsProcessing.Config cfg = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2, false, 0, false, 0, false, 0, true).build();
                dp = make(0);
            }
            setGain(dp, g);   // limiter just below 0 dBFS so a boost never distorts
        } catch (Throwable e) {
            release();
            Toast.makeText(app, "Este teléfono no deja ajustar todo el audio; usa los botones de volumen", Toast.LENGTH_LONG).show();
        }
    }
    private static void release() {
        for (DynamicsProcessing d : sessions.values()) if (d != null) try { d.setEnabled(false); } catch (Exception ignored) {}
        if (dp != null) { try { dp.setEnabled(false); dp.release(); } catch (Exception ignored) {} dp = null; }
    }

    private static PendingIntent act(String what, int code) {
        return PendingIntent.getBroadcast(app, code, new Intent(ACT).setClass(app, Rx.class).putExtra("do", what), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    private static void notifyNow() {
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("btvol", "Volumen de audífonos", NotificationManager.IMPORTANCE_LOW));
        int g = gain(app);
        try {
            nm.notify(41, new Notification.Builder(app, "btvol").setSmallIcon(R.drawable.qs_bluetooth)
                .setContentIntent(PendingIntent.getActivity(app, 45, new Intent(app, AudioActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setContentTitle("🎧 " + (bt ? name : "Luma Audio") + " · " + label(g))
                .setContentText(g < 0 ? "Todo suena más bajo para que el volumen mínimo no sea tan fuerte" : g > 0 ? "Sonido amplificado (con limitador)" : "Sin ajuste")
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
                .addAction(new Notification.Action.Builder(null, "🔉 Más bajo", act("down", 42)).build())
                .addAction(new Notification.Action.Builder(null, "🔊 Más alto", act("up", 43)).build())
                .addAction(new Notification.Action.Builder(null, "Quitar", act("off", 44)).build())
                .build());
        } catch (SecurityException ignored) {}
    }

    public static class Rx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (app == null) return;
            SharedPreferences p = prefs(c);
            switch (String.valueOf(i.getStringExtra("do"))) {
                case "down": p.edit().putInt("btGain", Math.max(-30, gain(c) - 3)).apply(); break;
                case "up": p.edit().putInt("btGain", Math.max(gain(c), Math.min(0, gain(c) + 3))).apply(); break;  // from the notification it never boosts above normal
                case "off": p.edit().putInt("btGain", 0).apply(); break;
            }
            if (on) { apply(); notifyNow(); }
        }
    }
}
