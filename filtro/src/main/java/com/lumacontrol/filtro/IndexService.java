package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;

/** Runs «Analizar todo» (step 1 ML Kit + step 2 EmbeddingGemma) with the app closed or the screen off. */
public class IndexService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int f, int id) {
        boolean all = i != null && i.getBooleanExtra("all", false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("index", "Análisis", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true).setContentTitle("Analizando: preparando…")
            .setContentIntent(PendingIntent.getActivity(this, 4, new Intent(this, AnalyzeActivity.class), PendingIntent.FLAG_IMMUTABLE)).build();
        startForeground(12, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        PowerManager.WakeLock wl = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "luma:meaning");
        new Thread(() -> {
            wl.acquire(12 * 3600_000L);
            int got = 0;
            try {
                if (all) { Indexer.run(this, nm); got = Indexer.done; boolean go = Indexer.running; Indexer.running = false; if (go && Meaning.ready(this)) { Meaning.indexing = true; Meaning.error = ""; } }
                if (Meaning.indexing) Meaning.runIndex(this);
            } finally {
                if (wl.isHeld()) wl.release(); Indexer.running = false; Meaning.indexing = false;
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
            }
        }).start();
        return START_NOT_STICKY;
    }
}
