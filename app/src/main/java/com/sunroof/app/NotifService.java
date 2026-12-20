package com.sunroof.app;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Lee las notificaciones para mostrarlas en la pantalla de bloqueo, como en el iPhone. */
public class NotifService extends NotificationListenerService {

    public static class Item {
        public String key, pkg, app, title, text;
        public long time;
        public Drawable icon;
    }

    public interface Listener { void onChanged(); }

    private static NotifService instance;
    private static Listener listener;

    public static void setListener(Listener l) { listener = l; }

    public static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(c, NotifService.class).flattenToString());
    }

    @Override public void onListenerConnected() { instance = this; notifyChanged(); }
    @Override public void onListenerDisconnected() { instance = null; }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { notifyChanged(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { notifyChanged(); }

    private static void notifyChanged() { if (listener != null) listener.onChanged(); }

    /** Notificaciones que se pueden borrar, de la más nueva a la más vieja. */
    public static List<Item> items(Context c) {
        List<Item> out = new ArrayList<>();
        NotifService s = instance;
        if (s == null) return out;
        StatusBarNotification[] all;
        try { all = s.getActiveNotifications(); } catch (Exception e) { return out; }
        if (all == null) return out;
        PackageManager pm = c.getPackageManager();
        for (StatusBarNotification sbn : all) {
            Notification n = sbn.getNotification();
            if (!sbn.isClearable() || sbn.getPackageName().equals(c.getPackageName())) continue;
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
            Bundle ex = n.extras;
            CharSequence title = ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null && text == null) continue;
            Item it = new Item();
            it.key = sbn.getKey();
            it.pkg = sbn.getPackageName();
            it.title = title != null ? title.toString() : "";
            it.text = text != null ? text.toString() : "";
            it.time = sbn.getPostTime();
            try {
                ApplicationInfo ai = pm.getApplicationInfo(it.pkg, 0);
                it.app = pm.getApplicationLabel(ai).toString();
                it.icon = pm.getApplicationIcon(ai);
            } catch (Exception e) { it.app = it.pkg; }
            out.add(it);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    public static void dismiss(String key) {
        NotifService s = instance;
        if (s != null) try { s.cancelNotification(key); } catch (Exception ignored) { }
    }

    public static void dismissAll() {
        NotifService s = instance;
        if (s != null) try { s.cancelAllNotifications(); } catch (Exception ignored) { }
    }
}
