package com.lumacontrol.android;

import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;

/** Feeds Luma Panel with the phone's notifications and media sessions, and keeps a local history. */
public class NotifListener extends NotificationListenerService {
    static volatile NotifListener instance;
    static final int HISTORY_MAX = 200;
    @Override public void onListenerConnected() { instance = this; PanelService.changed(); PanelService.islandChanged(); autoClean(this); }
    @Override public void onListenerDisconnected() { instance = null; }
    private long lastClean;
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        record(this, sbn);
        if (System.currentTimeMillis() - lastClean > 10 * 60_000L) { lastClean = System.currentTimeMillis(); autoClean(this); }
        PanelService.changed();
        PanelService.islandChanged();
    }

    /** Clears old notifications of non-important apps after the chosen hours (off by default). */
    static void autoClean(NotifListener nl) {
        try {
            android.content.SharedPreferences p = nl.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
            int hours = p.getInt("autoCleanHours", 0);
            if (hours <= 0) return;
            java.util.Set<String> imp = p.getStringSet("importantApps", java.util.Collections.emptySet());
            java.util.Set<String> unseen = p.getStringSet("unseenKeys", java.util.Collections.emptySet());
            long limit = System.currentTimeMillis() - hours * 3600_000L;
            for (StatusBarNotification s : nl.getActiveNotifications()) {
                Notification n = s.getNotification();
                if (!s.isClearable() || s.getPostTime() > limit || imp.contains(s.getPackageName()) || unseen.contains(s.getKey())) continue;
                if (Notification.CATEGORY_CALL.equals(n.category) || Notification.CATEGORY_ALARM.equals(n.category) || Notification.CATEGORY_REMINDER.equals(n.category)) continue;
                if (n.extras.getParcelableArray(Notification.EXTRA_MESSAGES) != null || Notification.CATEGORY_MESSAGE.equals(n.category)) continue; // never chats
                nl.cancelNotification(s.getKey());
            }
        } catch (Exception ignored) {}
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { PanelService.changed(); PanelService.islandChanged(); }

    static SharedPreferences hist(Context c) { return c.getSharedPreferences("luma_hist", MODE_PRIVATE); }

    /** Stores normal (clearable, non-ongoing) notifications, newest first; updates replace the same key. Stays on the phone. */
    static void record(Context c, StatusBarNotification s) {
        try {
            if (!c.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE).getBoolean("history", true)) return;
            Notification n = s.getNotification();
            if ((n.flags & (Notification.FLAG_GROUP_SUMMARY | Notification.FLAG_ONGOING_EVENT | Notification.FLAG_FOREGROUND_SERVICE)) != 0 || !s.isClearable()) return;
            if (s.getPackageName().equals(c.getPackageName())) return;
            CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), x = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null && x == null) return;
            JSONArray old = new JSONArray(hist(c).getString("h", "[]")), out = new JSONArray();
            JSONObject e = new JSONObject();
            e.put("k", s.getKey()); e.put("p", s.getPackageName()); e.put("w", s.getPostTime());
            e.put("t", t == null ? "" : t.toString()); e.put("x", x == null ? "" : x.toString());
            out.put(e);
            for (int i = 0; i < old.length() && out.length() < HISTORY_MAX; i++) {
                JSONObject o = old.getJSONObject(i);
                if (!s.getKey().equals(o.optString("k"))) out.put(o);
            }
            hist(c).edit().putString("h", out.toString()).apply();
        } catch (Exception ignored) {}
    }
}
