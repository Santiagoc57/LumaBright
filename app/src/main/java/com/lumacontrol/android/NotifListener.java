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
        // Scheduled summary removed: notifications always show right away.
        verificationCode(sbn);
        record(this, sbn);
        if (System.currentTimeMillis() - lastClean > 10 * 60_000L) { lastClean = System.currentTimeMillis(); autoClean(this); }
        PanelService.changed();
        PanelService.islandChanged();
    }

    private final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.Set<String> codeKeys = new java.util.HashSet<>();
    /** Code in an SMS/mail: pill to copy it, and the notification clears itself after 10 minutes. */
    private void verificationCode(StatusBarNotification s) {
        android.app.Notification n = s.getNotification();
        if (s.getPackageName().equals(getPackageName()) || (n.flags & android.app.Notification.FLAG_GROUP_SUMMARY) != 0) return;
        CharSequence t = n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE), b = n.extras.getCharSequence(android.app.Notification.EXTRA_BIG_TEXT);
        if (b == null) b = n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT);
        String code = PanelService.findCode(t, b);
        if (code == null) return;
        String key = s.getKey();
        if (codeKeys.add(key + code)) {
            String from;
            try { from = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(s.getPackageName(), 0)).toString(); } catch (Exception e) { from = ""; }
            Extras.codePill(code, from);
        }
        if (s.isClearable()) { h.removeCallbacksAndMessages(key); h.postAtTime(() -> { try { cancelNotification(key); } catch (Exception ignored) {} codeKeys.removeIf(x -> x.startsWith(key)); }, key, android.os.SystemClock.uptimeMillis() + 10 * 60_000L); }
    }

    /** Summary apps (Zapia, shops, promos…): the notification is put away until the next summary hour and comes back then. */
    private boolean holdForSummary(StatusBarNotification s) {
        android.content.SharedPreferences p = getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
        if (!p.getBoolean("summarySeeded", false)) {
            java.util.Set<String> m = new java.util.HashSet<>(p.getStringSet("summaryApps", java.util.Collections.emptySet()));
            for (String pk : new String[]{"com.brainlogic.zapia", "com.alibaba.aliexpresshd", "com.exito.appcompania", "com.mercadolibre", "com.einnovation.temu", "com.shein.android"})
                try { getPackageManager().getPackageInfo(pk, 0); m.add(pk); } catch (Exception ignored) {}
            p.edit().putStringSet("summaryApps", m).putBoolean("summarySeeded", true).apply();
        }
        if (!p.getBoolean("summaryHold", true) || !p.getStringSet("summaryApps", java.util.Collections.emptySet()).contains(s.getPackageName())) return false;
        android.app.Notification n = s.getNotification();
        if (!s.isClearable() || (n.flags & (android.app.Notification.FLAG_ONGOING_EVENT | android.app.Notification.FLAG_GROUP_SUMMARY)) != 0) return false;
        long[] slot = PanelService.summarySlots(p);
        long wait = slot[1] - System.currentTimeMillis();
        // Already returned from a previous hold (posted around the summary hour): let it through.
        if (System.currentTimeMillis() - slot[0] < 2 * 60_000L || wait <= 0 || wait == Long.MAX_VALUE) return false;
        try { snoozeNotification(s.getKey(), wait); return true; } catch (Exception e) { return false; }
    }

    /** Clears old notifications of non-important apps after the chosen hours (3 h by default). */
    static void autoClean(NotifListener nl) {
        try {
            android.content.SharedPreferences p = nl.getSharedPreferences(BrightnessService.PREF, MODE_PRIVATE);
            int hours = p.getInt("autoCleanHours", 3);
            if (hours <= 0) return;
            java.util.Set<String> imp = p.getStringSet("importantApps", java.util.Collections.emptySet());
            long limit = System.currentTimeMillis() - hours * 3600_000L;
            for (StatusBarNotification s : nl.getActiveNotifications()) {
                Notification n = s.getNotification();
                if (!s.isClearable() || s.getPostTime() > limit || imp.contains(s.getPackageName())) continue;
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
