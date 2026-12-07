package com.lumacontrol.android;

import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import rikka.shizuku.Shizuku;

/**
 * Shell commands through Shizuku (adb-level rights, no root): instant Wi‑Fi/Bluetooth/data/airplane/location.
 * Everything falls back gracefully when Shizuku isn't running or hasn't allowed Luma.
 */
final class Sh {
    private Sh() {}
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Shizuku is running (its service answers). */
    static boolean running() { try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; } }
    /** Running and Luma may use it. */
    static boolean ready() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (Throwable t) { return false; }
    }
    /** Shows Shizuku's "allow Luma?" dialog (once; after "deny forever" Shizuku stops asking). */
    static void ask() {
        try { if (Shizuku.pingBinder() && !Shizuku.isPreV11() && !Shizuku.shouldShowRequestPermissionRationale()) Shizuku.requestPermission(7); }
        catch (Throwable ignored) {}
    }

    /** Runs a command in the background; then {@code done} gets true if it exited with 0. */
    static void run(String cmd, java.util.function.Consumer<Boolean> done) {
        new Thread(() -> {
            boolean ok = false;
            try {
                // newProcess is hidden in the API jar but still there; reflection is the usual way for one-off commands.
                java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
                m.setAccessible(true);
                Process p = (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
                ok = p.waitFor() == 0;
            } catch (Throwable ignored) {}
            boolean r = ok;
            if (done != null) MAIN.post(() -> done.accept(r));
        }, "luma-sh").start();
    }

    /** Starts a long-running command and feeds each output line to {@code line} (background thread). Returns the process or null. */
    static Process stream(String cmd, java.util.function.Consumer<String> line) {
        try {
            java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            Process p = (Process) m.invoke(null, new String[]{"sh", "-c", cmd}, null, null);
            new Thread(() -> {
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    String l; while ((l = r.readLine()) != null) line.accept(l);
                } catch (Throwable ignored) {}
            }, "luma-sh-stream").start();
            return p;
        } catch (Throwable t) { return null; }
    }
}
