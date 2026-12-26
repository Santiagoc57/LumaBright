package com.lumacontrol.filtro;

import android.app.Activity;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;

/** The weekly backup in Google Drive: one file you choose once, written again every week through the Drive app of the phone, without keys or sign-in here. The same in every Luma. */
public class Cloud extends android.app.job.JobService {
    static final int JOB = 91;
    private static final int RW = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    static SharedPreferences p(Context c) { return c.getSharedPreferences("cloud", MODE_PRIVATE); }
    static boolean on(Context c) { return !p(c).getString("file", "").isEmpty(); }
    static boolean bad(Context c) { return p(c).getBoolean("err", false); }
    /** Only Drive counts: a file of the phone is lost with the phone. */
    static boolean drive(String authority) { return authority != null && authority.startsWith("com.google.android.apps.docs"); }

    /** Looks once a day, only with internet; what couldn't be saved today is tried again tomorrow. */
    static void start(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!on(c)) { js.cancel(JOB); return; }
        if (js.getPendingJob(JOB) == null) js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Cloud.class)).setPeriodic(Weekly.DAY).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters j) {
        new Thread(() -> { save(getApplicationContext(), false); jobFinished(j, false); }, "cloud").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters j) { return false; }

    static synchronized boolean save(Context c, boolean now) {
        SharedPreferences p = p(c);
        String f = p.getString("file", "");
        if (f.isEmpty() || !now && !bad(c) && !Weekly.due(p.getLong("last", 0), System.currentTimeMillis()) || !Weekly.free()) return false;
        try {
            Weekly.write(c, Uri.parse(f));
            p.edit().putLong("last", System.currentTimeMillis()).putBoolean("err", false).apply();
            return true;
        } catch (Throwable e) {
            android.util.Log.w("LumaCloud", e.getClass().getSimpleName());
            p.edit().putBoolean("err", true).apply();
            return false;
        }
    }

    static void pick(Activity a, int code) {
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(Weekly.TYPE).putExtra(Intent.EXTRA_TITLE, Weekly.FILE.replaceAll("-$", "") + Weekly.EXT)
                    .addFlags(RW | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), code);
        } catch (Exception e) { android.widget.Toast.makeText(a, "Tu teléfono no tiene una app de archivos", android.widget.Toast.LENGTH_LONG).show(); }
    }

    /** Null when the first copy is already there; otherwise, why not. Not from the main thread. */
    static String chosen(Context c, Uri f) {
        if (!drive(f.getAuthority())) {
            try { DocumentsContract.deleteDocument(c.getContentResolver(), f); } catch (Exception ignored) { }
            return "Ese lugar no es Google Drive. Toca ☰ y elige Drive";
        }
        try { c.getContentResolver().takePersistableUriPermission(f, RW); } catch (Exception e) { return "Drive no me dejó guardar ahí"; }
        String old = p(c).getString("file", "");
        if (!old.isEmpty() && !old.equals(f.toString())) release(c, old);
        p(c).edit().clear().putString("file", f.toString()).commit();
        start(c);
        return save(c, true) ? null : "Drive no me dejó guardar ahí";
    }

    /** The file already in Drive stays there. */
    static void off(Context c) {
        release(c, p(c).getString("file", ""));
        p(c).edit().clear().commit();
        if (!Weekly.on(c)) Weekly.p(c).edit().clear().commit();
        start(c);
    }
    private static void release(Context c, String f) { try { c.getContentResolver().releasePersistableUriPermission(Uri.parse(f), RW); } catch (Exception ignored) { } }

    static String state(Context c) {
        if (!on(c)) return "Apagada. Toca para elegir dónde";
        long t = p(c).getLong("last", 0);
        String when = t == 0 ? "" : " · última: " + new java.text.SimpleDateFormat(L.en ? "MMMM d" : "d 'de' MMMM", new java.util.Locale(L.en ? "en" : "es")).format(new java.util.Date(t));
        return (bad(c) ? "✕ No pude guardar. Lo intento otra vez mañana" : "✓ Cada semana") + when;
    }
}
