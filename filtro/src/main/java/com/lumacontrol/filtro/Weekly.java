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
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A backup by itself every week, in a folder of yours. The phone looks once a day whether it's time. The same in every Luma; only what's saved changes. */
public class Weekly extends android.app.job.JobService {
    static final int JOB = 90, KEEP = 2;
    static final long DAY = 86400_000L;

    // ---------- this app's ----------
    static final String TYPE = "application/octet-stream", FILE = "Luma-Clean-", EXT = ".luma";
    static boolean free() { return !Jobs.busy(); }
    /** Without the vault, which needs your fingerprint. Then opened with the password, as when done by hand. */
    static void write(Context c, Uri u) throws Exception {
        char[] k = pass(c);
        try {
            try (OutputStream o = c.getContentResolver().openOutputStream(u, "wt")) { Backup.write(c, o, k, false, () -> false, s -> { }); }
            try (InputStream i = c.getContentResolver().openInputStream(u)) { Backup.check(i, k, 0); }
        } finally { Arrays.fill(k, '0'); }
    }
    /** Your password stays here locked with a key of the phone's secure chip that nobody can take out. */
    private static javax.crypto.SecretKey key() throws Exception {
        java.security.KeyStore ks = java.security.KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (!ks.containsAlias("luma_weekly")) {
            javax.crypto.KeyGenerator g = javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore");
            g.init(new android.security.keystore.KeyGenParameterSpec.Builder("luma_weekly", android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build());
            g.generateKey();
        }
        return (javax.crypto.SecretKey) ks.getKey("luma_weekly", null);
    }
    static void pass(Context c, char[] k) throws Exception {
        javax.crypto.Cipher x = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); x.init(javax.crypto.Cipher.ENCRYPT_MODE, key());
        byte[] in = new String(k).getBytes("UTF-8"), out = x.doFinal(in); Arrays.fill(in, (byte) 0);
        p(c).edit().putString("iv", android.util.Base64.encodeToString(x.getIV(), 2)).putString("pass", android.util.Base64.encodeToString(out, 2)).commit();
    }
    private static char[] pass(Context c) throws Exception {
        javax.crypto.Cipher x = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"); x.init(javax.crypto.Cipher.DECRYPT_MODE, key(), new javax.crypto.spec.GCMParameterSpec(128, android.util.Base64.decode(p(c).getString("iv", ""), 2)));
        return new String(x.doFinal(android.util.Base64.decode(p(c).getString("pass", ""), 2)), "UTF-8").toCharArray();
    }

    // ---------- the same everywhere ----------
    static SharedPreferences p(Context c) { return c.getSharedPreferences("weekly", MODE_PRIVATE); }
    static boolean on(Context c) { return !p(c).getString("dir", "").isEmpty(); }
    static boolean bad(Context c) { return p(c).getBoolean("err", false); }
    /** A clock set back doesn't leave you without copies. */
    static boolean due(long last, long now) { return now - last >= 7 * DAY || last > now; }

    static void start(Context c) {
        JobScheduler js = c.getSystemService(JobScheduler.class);
        if (!on(c)) { js.cancel(JOB); return; }
        if (js.getPendingJob(JOB) == null) js.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Weekly.class)).setPeriodic(DAY).setRequiresBatteryNotLow(true).setPersisted(true).build());
    }

    @Override public boolean onStartJob(JobParameters j) {
        new Thread(() -> { save(getApplicationContext(), false); jobFinished(j, false); }, "weekly").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters j) { return false; }

    /** Saves one if a week has passed. Only then are its own oldest ones removed; other files of the folder are never touched. */
    static synchronized boolean save(Context c, boolean now) {
        SharedPreferences p = p(c);
        String dir = p.getString("dir", "");
        if (dir.isEmpty() || !now && !due(p.getLong("last", 0), System.currentTimeMillis()) || !free()) return false;
        Uri f = null;
        try {
            Uri tree = Uri.parse(dir);
            f = DocumentsContract.createDocument(c.getContentResolver(), DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), TYPE, FILE + java.time.LocalDate.now() + EXT);
            if (f == null) throw new java.io.IOException();
            write(c, f);
            List<String> mine = new ArrayList<>(Arrays.asList(p.getString("files", "").split("\n")));
            mine.remove("");
            mine.add(f.toString());
            while (mine.size() > KEEP) try { DocumentsContract.deleteDocument(c.getContentResolver(), Uri.parse(mine.remove(0))); } catch (Exception ignored) { }
            p.edit().putString("files", String.join("\n", mine)).putLong("last", System.currentTimeMillis()).putBoolean("err", false).apply();
            return true;
        } catch (Throwable e) {
            // a half-made file doesn't stay looking like a good one
            if (f != null) try { DocumentsContract.deleteDocument(c.getContentResolver(), f); } catch (Exception ignored) { }
            p.edit().putBoolean("err", true).apply();
            return false;
        }
    }

    static byte[] read(Context c, Uri u) throws java.io.IOException {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] k = new byte[65536];
            for (int n; (n = in.read(k)) > 0; ) b.write(k, 0, n);
            return b.toByteArray();
        }
    }

    /** Opens on Documents, where a folder can be made. */
    static void pick(Activity a, int code) {
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    .putExtra("android.provider.extra.INITIAL_URI", Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments")), code);
        } catch (Exception e) { android.widget.Toast.makeText(a, "Tu teléfono no tiene una app de archivos", android.widget.Toast.LENGTH_LONG).show(); }
    }

    /** The folder you chose: the first copy is made right away, so you know it works. Not from the main thread. */
    static boolean chosen(Context c, Uri dir) {
        try { c.getContentResolver().takePersistableUriPermission(dir, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception e) { return false; }
        SharedPreferences.Editor e = p(c).edit();
        if (!dir.toString().equals(p(c).getString("dir", ""))) e.putString("files", "");
        e.putString("dir", dir.toString()).commit();
        start(c);
        return save(c, true);
    }

    static void off(Context c) {
        try { c.getContentResolver().releasePersistableUriPermission(Uri.parse(p(c).getString("dir", "")), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) { }
        // the copy in Drive goes on with the same password
        if (Cloud.on(c)) p(c).edit().remove("dir").remove("files").remove("last").remove("err").commit(); else p(c).edit().clear().commit();
        start(c);
    }

    /** content://…/tree/primary%3ADocuments%2FLuma → Luma */
    static String folder(String decoded) { String s = decoded.substring(Math.max(decoded.lastIndexOf('/'), decoded.lastIndexOf(':')) + 1); return s.isEmpty() ? "tu carpeta" : s; }

    static String state(Context c) {
        if (!on(c)) return "Apagada. Toca para elegir una carpeta";
        String f = "«" + folder(Uri.decode(p(c).getString("dir", ""))) + "»";
        if (bad(c)) return "✕ No pude guardar en " + f + ". Elige otra carpeta";
        long t = p(c).getLong("last", 0);
        return "✓ En " + f + (t == 0 ? "" : " · última: " + new java.text.SimpleDateFormat(L.en ? "MMMM d" : "d 'de' MMMM", new java.util.Locale(L.en ? "en" : "es")).format(new java.util.Date(t)));
    }
}
