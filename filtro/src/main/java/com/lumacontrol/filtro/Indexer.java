package com.lumacontrol.filtro;

import android.app.*;
import android.content.*;
import java.util.*;

/** «Analizar todo» step 1 (ML Kit): only items never read before. Runs inside IndexService, so it survives screen off / app closed. */
class Indexer {
    static volatile boolean running; static volatile int done, total, fails; static volatile String speed = "", eta = "";
    /** Starts the whole pipeline (step 1, then step 2 if the model is there). */
    static void start(Context ctx) {
        if (running || Meaning.indexing) return; running = true; Context c = ctx.getApplicationContext();
        c.startForegroundService(new Intent(c, IndexService.class).putExtra("all", true));
    }
    static void stop() { running = false; Meaning.indexing = false; }
    /** [items, step-1 done, failed, step-2 done, step-2 pending, step-2 failed] */
    static int[] stats(Context c) {
        List<Media.Item> l = Media.pending(c, false); int a = 0, f = 0, v = 0, vp = 0, vf = 0;
        for (Media.Item it : l) {
            if (Ai.analyzed(c, it)) a++; else if (Ai.failed(c, it)) f++;
            if (!it.video) { if (Meaning.has(c, it)) v++; else if (Meaning.failed(c, it)) vf++; else vp++; }
        }
        return new int[]{l.size(), a, f, v, vp, vf};
    }
    static void run(Context c, NotificationManager nm) {
        try {
            List<Media.Item> todo = new ArrayList<>();
            for (Media.Item it : Media.pending(c, false)) if (!Ai.analyzed(c, it) && !Ai.failed(c, it)) todo.add(it);
            total = todo.size(); done = 0; fails = 0; speed = ""; eta = ""; long t0 = System.currentTimeMillis();
            for (Media.Item it : todo) {
                if (!running) break;
                if (!Ai.analyze(c, it)) fails++; else if (!it.video) Similar.hash(c, it);
                done++;
                if (done % 10 == 0) {
                    Ai.save(c); Similar.save(c);
                    long ms = (System.currentTimeMillis() - t0) / done; speed = String.format(Locale.US, "%.1f s por foto", ms / 1000f); eta = Meaning.left(ms * (total - done));
                    nm.notify(12, new Notification.Builder(c, "index").setSmallIcon(R.drawable.ic_filtro).setOngoing(true).setContentTitle("Paso 1 de 2 · leyendo fotos nuevas")
                        .setContentText(done + " de " + total + " · faltan ≈ " + eta).setProgress(total, done, false)
                        .setContentIntent(PendingIntent.getActivity(c, 4, new Intent(c, AnalyzeActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
                }
            }
        } finally { Ai.save(c); Similar.save(c); }
    }
}
