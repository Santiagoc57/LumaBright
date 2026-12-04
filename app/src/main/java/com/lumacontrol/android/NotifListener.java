package com.lumacontrol.android;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Feeds Luma Panel with the phone's notifications and media sessions. */
public class NotifListener extends NotificationListenerService {
    static volatile NotifListener instance;
    @Override public void onListenerConnected() { instance = this; PanelService.changed(); }
    @Override public void onListenerDisconnected() { instance = null; }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { PanelService.changed(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { PanelService.changed(); }
}
