package dev.tripper.bridge;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import java.util.Arrays;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class MapsListener extends NotificationListenerService {
    private static MapsListener instance;
    private String activeKey;
    @Override public void onListenerConnected() { instance = this; refresh(); }
    @Override public void onListenerDisconnected() { instance = null; BridgeService.listenerDisconnected(); }
    static void ensureBound(Context context) {
        if (instance != null) return;
        String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        ComponentName component = new ComponentName(context, MapsListener.class);
        if (enabled != null && Arrays.stream(enabled.split(":")).anyMatch(s -> component.equals(ComponentName.unflattenFromString(s)))) {
            try { requestRebind(component); }
            catch (SecurityException e) { BridgeService.report("Notification access needs to be enabled again."); }
        }
    }
    public static void refreshCurrent() { if (instance != null) instance.refresh(); }
    private void refresh() {
        StatusBarNotification[] current = getActiveNotifications();
        if (current != null) for (StatusBarNotification n : current) onNotificationPosted(n);
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (!"com.google.android.apps.maps".equals(sbn.getPackageName())) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) == 0) return;
        String title = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE, ""));
        String text = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT, ""));
        // Do not use bigText: its route summary may contain a different distance.
        Navigation nav = Navigation.parse(title, text);
        activeKey = sbn.getKey();
        BridgeService.navigation(nav);
        if (nav == null) BridgeService.report("Maps update not recognized — direction cleared. English turn text and distance are required.");
    }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn.getKey().equals(activeKey)) { activeKey = null; BridgeService.navigation(null); }
    }
}
