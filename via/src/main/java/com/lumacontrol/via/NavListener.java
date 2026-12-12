package com.lumacontrol.via;

import android.app.Notification;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.*;

/** Google Maps / Zaxor / Waze start navigating → driving mode on; navigation ends → off (if it was started this way). */
public class NavListener extends NotificationListenerService {
    static final Set<String> NAV = new HashSet<>(Arrays.asList("com.google.android.apps.maps", "app.zaxor.android.apps.maps", "com.waze"));
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable stop = () -> { if ("nav".equals(DriveService.by(this)) && !navigating()) DriveService.stop(this); };

    private static boolean isNav(StatusBarNotification s) {
        if (!NAV.contains(s.getPackageName())) return false;
        Notification n = s.getNotification();
        return Notification.CATEGORY_NAVIGATION.equals(n.category) || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0;
    }
    private boolean navigating() {
        try { for (StatusBarNotification s : getActiveNotifications()) if (isNav(s)) return true; } catch (Exception ignored) {}
        return false;
    }
    @Override public void onListenerConnected() { if (navigating() && !DriveService.running && Cams.prefs(this).getBoolean("autoNav", true)) DriveService.start(this, "nav"); }
    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (!isNav(s)) return;
        h.removeCallbacks(stop);
        // Next maneuver street ("Gira a la derecha en Calle 10") → route keys; recent ones = the road we're on now.
        android.os.Bundle x = s.getNotification().extras;
        StringBuilder t = new StringBuilder();
        for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT}) { CharSequence v = x.getCharSequence(k); if (v != null) t.append(v).append(' '); }
        Set<String> k = Roads.keys(t.toString());
        if (!k.isEmpty()) DriveService.route(k);
        if (!DriveService.running && Cams.prefs(this).getBoolean("autoNav", true)) try { DriveService.start(this, "nav"); } catch (Exception ignored) {}
    }
    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (isNav(s)) { h.removeCallbacks(stop); h.postDelayed(stop, 90_000); } // short pauses (rerouting, app restart) don't end the trip
    }
}
