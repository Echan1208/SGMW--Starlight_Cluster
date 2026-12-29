package com.sgmwstarlight.starcluster;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** 系统只让有“通知使用权”的 App 看到别的 App 在放什么。这里只看音乐 App 的播放通知：歌曲信息缺歌名或封面时用它补，别的通知不读。 */
public final class MusicListener extends NotificationListenerService {
    private static volatile MusicListener now;

    static ComponentName name(Context c) { return new ComponentName(c, MusicListener.class); }
    static boolean allowed(Context c) { return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(name(c)); }

    static boolean connected() { return now != null; }
    static void reconnect(Context c) { try { requestRebind(name(c)); } catch (RuntimeException ignored) {} }

    @Override public void onListenerConnected() { now = this; MusicFeed m = ClusterService.music; if (m != null) m.open(); }
    @Override public void onListenerDisconnected() { now = null; MusicFeed m = ClusterService.music; if (m != null) m.again(); }
    @Override public void onDestroy() { now = null; super.onDestroy(); }

    private static Notification find(String pkg) {
        MusicListener s = now;
        if (s == null) return null;
        StatusBarNotification[] all;
        try { all = s.getActiveNotifications(); } catch (RuntimeException e) { return null; }
        if (all == null) return null;
        Notification maybe = null;
        for (StatusBarNotification b : all) {
            if (b == null || !pkg.equals(b.getPackageName()) || b.getNotification() == null) continue;
            if (media(b.getNotification())) return b.getNotification();
            if (maybe == null && b.isOngoing() && b.getNotification().getLargeIcon() != null) maybe = b.getNotification();
        }
        return maybe;
    }
    private static boolean media(Notification n) {
        if (Notification.CATEGORY_TRANSPORT.equals(n.category)) return true;
        if (n.extras == null) return false;
        String t = n.extras.getString(Notification.EXTRA_TEMPLATE);
        return n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) || t != null && t.contains("MediaStyle");
    }
    /** {歌名, 歌手}；没有就是 null */
    static String[] words(String pkg) {
        Notification n = find(pkg);
        if (n == null || !media(n) || n.extras == null) return null;
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TITLE), a = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (t == null || t.length() == 0) return null;
        if (a == null || a.length() == 0) a = n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT);
        return new String[]{t.toString(), a == null ? "" : a.toString()};
    }
    static Bitmap art(Context c, String pkg) {
        Notification n = find(pkg);
        if (n == null) return null;
        try {
            Bitmap b = picture(c, pkg, n.getLargeIcon());
            Bundle x = n.extras;
            if (b != null || x == null) return b;
            Object o = x.get(Notification.EXTRA_LARGE_ICON_BIG);
            if (o == null) o = x.get(Notification.EXTRA_LARGE_ICON);
            return o instanceof Bitmap ? (Bitmap) o : o instanceof Icon ? picture(c, pkg, (Icon) o) : null;
        } catch (RuntimeException e) { return null; }
    }
    private static Bitmap picture(Context c, String pkg, Icon i) {
        if (i == null) return null;
        try { c = c.createPackageContext(pkg, 0); } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        Drawable d = i.loadDrawable(c);
        if (d == null) return null;
        int w = d.getIntrinsicWidth() > 0 ? Math.min(d.getIntrinsicWidth(), 512) : 224, h = d.getIntrinsicHeight() > 0 ? Math.min(d.getIntrinsicHeight(), 512) : 224;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        return b;
    }
}
