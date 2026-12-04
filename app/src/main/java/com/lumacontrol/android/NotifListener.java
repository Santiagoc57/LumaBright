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
    @Override public void onListenerConnected() { instance = this; PanelService.changed(); }
    @Override public void onListenerDisconnected() { instance = null; }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { record(this, sbn); PanelService.changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { PanelService.changed(); }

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
