package com.lumacontrol.android;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.os.*;

/**
 * Screenshot with a 3-finger swipe down. Reads raw touch events through Shizuku (getevent), so normal
 * touches are never blocked. Pref "threeShot" (default on). Needs Shizuku running and allowed.
 */
final class ThreeFinger {
    private ThreeFinger() {}
    private static java.lang.Process proc; private static final Handler h = new Handler(Looper.getMainLooper());
    private static int maxY = 0, slot = 0; private static final int[] id = new int[10], y = new int[10];
    private static long startY = -1, lastShot = 0; private static boolean fired;

    static void start(Context c) {
        stop();
        if (!BtVolume.prefs(c).getBoolean("threeShot", true)) return;
        if (!Sh.ready()) { h.postDelayed(() -> start(c), 30000); return; }   // Shizuku may come up later
        java.util.Arrays.fill(id, -1);
        proc = Sh.stream("getevent -pl 2>/dev/null | grep ABS_MT_POSITION_Y; exec getevent -l", ThreeFinger::line);
    }
    static void stop() { if (proc != null) try { proc.destroy(); } catch (Throwable ignored) {} proc = null; }

    private static void line(String l) {
        try {
            if (l.contains("ABS_MT_POSITION_Y") && l.contains("max")) {
                int m = Integer.parseInt(l.replaceAll(".*max (\\d+).*", "$1")); if (m > maxY) maxY = m; return;
            }
            if (!l.contains("EV_ABS") && !l.contains("SYN_REPORT")) return;
            String[] t = l.trim().split("\\s+");
            String code = t[t.length - 2]; String val = t[t.length - 1];
            if (code.equals("SYN_REPORT")) { check(); return; }
            long v = Long.parseLong(val, 16);
            switch (code) {
                case "ABS_MT_SLOT": slot = (int) Math.min(9, v); break;
                case "ABS_MT_TRACKING_ID": id[slot] = v == 0xffffffffL ? -1 : (int) v; break;
                case "ABS_MT_POSITION_Y": y[slot] = (int) v; break;
            }
        } catch (Throwable ignored) {}
    }
    private static void check() {
        int n = 0; long sum = 0;
        for (int i = 0; i < 10; i++) if (id[i] >= 0) { n++; sum += y[i]; }
        if (n < 3) { startY = -1; fired = false; return; }
        long avg = sum / n;
        if (startY < 0) { startY = avg; return; }
        int need = maxY > 0 ? maxY / 7 : 300;
        if (!fired && avg - startY > need && SystemClock.uptimeMillis() - lastShot > 1500) {
            fired = true; lastShot = SystemClock.uptimeMillis();
            h.post(() -> { PanelService s = PanelService.instance; if (s != null) s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT); });
        }
    }
}
