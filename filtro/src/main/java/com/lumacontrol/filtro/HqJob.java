package com.lumacontrol.filtro;

import android.app.job.*;
import android.content.*;
import java.util.*;

/** «Calidad alta»: Android wakes this when the phone is charging (and idle-ish); it just queues the job. */
public class HqJob extends JobService {
    static final int ID = 7;
    static void schedule(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
        if (true) { js.cancel(ID); return; } // the model only accepts 70-token pictures this way: «Calidad alta» off
        if (js.getPendingJob(ID) != null) return;
        try { js.schedule(new JobInfo.Builder(ID, new ComponentName(c, HqJob.class)).setRequiresCharging(true).setPeriodic(3 * 3600_000L).setPersisted(true).build()); } catch (Throwable ignored) {}
    }
    private volatile boolean stop;
    /** Works right here (a job may run in the background; a foreground service may not start from here). */
    @Override public boolean onStartJob(JobParameters p) {
        if (!Meaning.ready(this) || !Media.prefs(this).getBoolean("hqAuto", true) || Jobs.running >= 0) return false;
        stop = false; Context c = getApplicationContext();
        new Thread(() -> {
            try { Jobs.running = Jobs.HQ;
                List<Media.Item> todo = new ArrayList<>(); for (Media.Item it : Media.pending(c, false)) if (Jobs.applies(Jobs.HQ, it) && !Meaning.hasHQ(c, it)) todo.add(it);
                Jobs.total = todo.size(); Jobs.done = 0; Jobs.startedAt = System.currentTimeMillis();
                for (Media.Item it : todo) { if (stop || !Jobs.charging(c) || Jobs.stop) break; if (Meaning.has(c, it)) Meaning.addHQ(c, it); else Meaning.add(c, it); Jobs.done++; }
            } catch (Throwable ignored) {} finally { if (Jobs.running == Jobs.HQ) Jobs.running = -1; jobFinished(p, false); }
        }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { stop = true; return true; }
}
