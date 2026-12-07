package com.lumacontrol.clima;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.net.Uri;
import android.os.*;

/**
 * Safety net so the alarm ALWAYS sounds: started when the alarm fires. If the ringing screen hasn't
 * started playing within 20 s (screen blocked, video failed, app killed…), it plays the phone's alarm
 * ringtone on the ALARM stream (ignores silent mode/DND) until you stop or snooze. Gives up after 10 min.
 */
public class AlarmSafety extends Service {
    static volatile boolean ringing = false;   // set by AlarmRingActivity while it is making sound
    private MediaPlayer mp; private final Handler h = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver end = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { stopSelf(); } };

    static void start(Context c) {
        try { c.startForegroundService(new Intent(c, AlarmSafety.class)); } catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("alarmsafe", "Respaldo de la alarma", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "alarmsafe").setSmallIcon(R.drawable.ic_alarm).setContentTitle("Alarma activa")
            .setContentIntent(PendingIntent.getActivity(this, 506, new Intent(this, AlarmRingActivity.class), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Detener", PendingIntent.getBroadcast(this, 505, new Intent(this, AlarmFire.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
            .build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(78, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(78, n);
        IntentFilter fl = new IntentFilter("com.lumacontrol.clima.ALARM_END");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(end, fl, RECEIVER_NOT_EXPORTED); else registerReceiver(end, fl);
        h.postDelayed(this::check, 20_000);
        h.postDelayed(this::stopSelf, 10 * 60_000);
        return START_NOT_STICKY;
    }
    private void check() {
        if (ringing) { stopSelf(); return; }
        try {
            Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
            if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            AudioManager am = getSystemService(AudioManager.class);
            am.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(am.getStreamVolume(AudioManager.STREAM_ALARM), am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 7 / 10), 0);
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            mp.setDataSource(this, u); mp.setLooping(true); mp.prepare(); mp.start();
        } catch (Exception ignored) {}
        try { startActivity(new Intent(this, AlarmRingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
    }
    @Override public void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(end); } catch (Exception ignored) {}
        if (mp != null) { try { mp.stop(); mp.release(); } catch (Exception ignored) {} mp = null; }
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
