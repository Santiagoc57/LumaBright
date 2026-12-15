package com.lumacontrol.filtro;

import android.app.job.*;
import android.content.*;

/** While charging (e.g. at night), reads new photos for «Buscar por significado» on its own, in slices. */
public class MeaningJob extends JobService {
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (js.getPendingJob(77) != null) return;
        js.schedule(new JobInfo.Builder(77, new ComponentName(c, MeaningJob.class)).setRequiresCharging(true).setRequiresBatteryNotLow(true)
            .setPeriodic(3600_000L).setPersisted(true).build());
    }
    @Override public boolean onStartJob(JobParameters p) {
        if (!Meaning.ready(this) || Meaning.indexing || Jobs.running >= 0) return false;
        Meaning.indexing = true; Meaning.error = "";
        new Thread(() -> { try { Meaning.runIndex(this); } finally { Meaning.indexing = false; jobFinished(p, false); } }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { Meaning.indexing = false; return false; }
}
