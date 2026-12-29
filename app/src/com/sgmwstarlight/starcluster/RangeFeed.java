package com.sgmwstarlight.starcluster;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.RemoteException;

/** 从“里程记录”App 取预估续航，给仪表显示。只有打开了开关才去取；取不到时仪表显示它自己的续航。 */
final class RangeFeed {
    private static final String APP = "com.sgmwstarlight.starrange", AUTHORITY = APP + ".reading";
    private static final Uri URI = Uri.parse("content://" + AUTHORITY);
    static final int MISSING = 0, OLD = 1, READY = 2;
    /** 数值一变对方就会通知；另外隔几秒看一次，防止对方停了还显示旧数 */
    private static final long POLL_MS = 5000;
    /** 对方最久 10 秒采样一次（车机休眠时），超过这么久没有新采样就当作没有数据 */
    private static final long STALE_MS = 30000;

    private final Context context;
    private final Tuner tuner;
    private final HandlerThread thread = new HandlerThread("cluster-range");
    private Handler worker;
    private final Runnable poll = this::poll;
    private ContentObserver observer;
    private volatile boolean stopped;

    RangeFeed(Context c, Tuner t) { context = c; tuner = t; }

    /** “里程记录”装了没有；1.9.7 及以前的版本没有提供续航的接口 */
    static int state(Context c) {
        PackageManager p = c.getPackageManager();
        if (p.resolveContentProvider(AUTHORITY, 0) != null) return READY;
        try { p.getPackageInfo(APP, 0); return OLD; } catch (PackageManager.NameNotFoundException e) { return MISSING; }
    }
    /** 用户打开了，而且用得了 */
    static boolean on(Context c) { return Hub.prefs(c).getBoolean(Hub.RANGE, false) && state(c) == READY; }

    /** 当前的预估续航（公里）；没有就是 -1 */
    static int read(Context c) {
        // 用“不稳定”的连接：对方正好更新或退出时，系统不会把本 App 一起结束
        try (ContentProviderClient p = c.getContentResolver().acquireUnstableContentProviderClient(URI)) {
            Bundle b = p == null ? null : p.call("range", null, null);
            return b == null || b.getLong("age", Long.MAX_VALUE) > STALE_MS ? -1 : b.getInt("km", -1);
        } catch (RemoteException | RuntimeException unavailable) { return -1; }
    }

    void start() {
        thread.start();
        worker = new Handler(thread.getLooper());
        try { context.getContentResolver().registerContentObserver(URI, false, observer = new ContentObserver(worker) { @Override public void onChange(boolean self) { poll(); } }); }
        catch (RuntimeException ignored) { observer = null; }   // 靠定时查看
        check();
    }
    /** 开关变了，马上重新看一次 */
    void check() { worker.post(poll); }
    private void poll() {
        worker.removeCallbacks(poll);
        if (stopped) return;
        int km = on(context) ? read(context) : -1;
        if (stopped) return;
        tuner.setRange(km);
        worker.postDelayed(poll, POLL_MS);
    }
    void stop() {
        stopped = true;
        if (observer != null) context.getContentResolver().unregisterContentObserver(observer);
        thread.quitSafely();
        try { thread.join(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
