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

/** 系统只让有“通知使用权”的 App 看到别的 App 在放什么。这里只看音乐 App 的播放通知：歌曲信息缺歌名或封面时用它补。车主点“导航诊断”时，另外看一眼地图 App 的通知。别的通知不读。 */
public final class MusicListener extends NotificationListenerService {
    private static volatile MusicListener now;

    static ComponentName name(Context c) { return new ComponentName(c, MusicListener.class); }
    static boolean allowed(Context c) { return c.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(name(c)); }

    static boolean connected() { return now != null; }
    static void reconnect(Context c) { try { requestRebind(name(c)); } catch (RuntimeException ignored) {} }

    /** 有“通知使用权”时，开机、App 被清理后台停掉之后，系统都会自己来连这个服务：趁机把仪表也连上 */
    @Override public void onCreate() { super.onCreate(); Hub.wake(this, "通知服务", false); }
    @Override public void onListenerConnected() { now = this; MusicFeed m = ClusterService.music; if (m != null) m.open(); }
    @Override public void onListenerDisconnected() { now = null; MusicFeed m = ClusterService.music; if (m != null) m.again(); }
    @Override public void onDestroy() { now = null; super.onDestroy(); }

    /** 地图 App 正显示着的通知，写进“导航诊断” */
    static String maps(java.util.Set<String> pkgs) {
        MusicListener s = now;
        if (s == null || pkgs.isEmpty()) return "";
        StringBuilder o = new StringBuilder();
        try {
            StatusBarNotification[] all = s.getActiveNotifications();
            if (all != null) for (StatusBarNotification b : all) {
                if (b == null || !pkgs.contains(b.getPackageName()) || b.getNotification() == null || b.getNotification().extras == null) continue;
                Bundle e = b.getNotification().extras;
                String t = e.getCharSequence(Notification.EXTRA_TITLE) + "｜" + e.getCharSequence(Notification.EXTRA_TEXT);
                o.append("\n地图通知：").append(t.length() > 120 ? t.substring(0, 120) : t);
            }
        } catch (RuntimeException e) { return ""; }
        return o.length() == 0 ? "\n地图通知：无" : o.toString();
    }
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
