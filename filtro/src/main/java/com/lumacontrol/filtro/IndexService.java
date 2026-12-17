package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Runs the «Analizar» jobs one after another, with the app closed or the screen off. */
public class IndexService extends Service {
    private static volatile boolean alive;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("index", "Análisis", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true).setContentTitle("Analizando: preparando…")
            .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, AnalyzeActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
        startForeground(12, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (alive) return START_NOT_STICKY; // the running worker picks up the new jobs
        alive = true;
        PowerManager.WakeLock wl = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "luma:jobs");
        new Thread(() -> {
            wl.acquire(12 * 3600_000L); android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try { Jobs.work(this, nm); }
            finally {
                alive = false; if (wl.isHeld()) wl.release();
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
                if (!Jobs.queued().isEmpty()) Jobs.enqueue(this); // something was added right at the end
            }
        }).start();
        return START_NOT_STICKY;
    }
}
