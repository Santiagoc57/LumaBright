package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import java.util.*;

/** «Analizar todas»: runs the AI (+ text for search + similar fingerprint) over everything pending, with progress in a notification. */
class Indexer {
    static volatile boolean running; static volatile int done, total;
    static void start(Context ctx) {
        if (running) return; running = true; Context c = ctx.getApplicationContext();
        new Thread(() -> {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel("index", "Análisis", NotificationManager.IMPORTANCE_LOW));
            try {
                List<Media.Item> l = Media.pendingAll(c, false); Set<String> hashes = new HashSet<>();
                total = l.size(); done = 0;
                for (Media.Item it : l) {
                    if (!running) break;
                    Ai.judge(c, it, hashes); Ai.index(c, it); if (!it.video) Similar.hash(c, it);
                    done++;
                    if (done % 40 == 0) { Ai.save(c); Similar.save(c);
                        nm.notify(9, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true).setContentTitle("Analizando fotos de WhatsApp")
                            .setContentText(done + " de " + total).setProgress(total, done, false).build()); }
                }
            } finally {
                Ai.save(c); Similar.save(c); running = false; nm.cancel(9);
                nm.notify(10, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setContentTitle("Análisis listo")
                    .setContentText(done + " fotos analizadas: ya puedes buscar y limpiar rápido").setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
            }
        }).start();
    }
}
