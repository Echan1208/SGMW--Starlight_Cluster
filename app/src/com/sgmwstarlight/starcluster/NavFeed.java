package com.sgmwstarlight.starcluster;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.text.format.DateFormat;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** 每秒向原厂高德地图问一次导航信息；没有这个接口的老车机（安卓 9）和高德地图车机版，改为听它们的导航广播；第三方的高德地图不出声时，再主动问它一次。只读，不控制导航。 */
final class NavFeed implements ServiceConnection {
    private static final String TAG = "StarCluster", MAP = "com.sgmw.navi", BASE = "com.sgmw.navi.external.";
    /** 会发导航广播的地图：高德地图车机版，和安卓 9 车机的两种原厂地图 */
    private static final String[] CAR_MAPS = {"com.autonavi.amapauto", "com.autonavi.amapClone", "com.desaysv.psmap", "com.sgmw.psmap"};
    /** 向高德地图要信息用的广播 */
    private static final String ASK = "AUTONAVI_STANDARD_BROADCAST_RECV";
    /** 正常导航时每秒都有新消息；停这么久就当它不出声了 */
    private static final long QUIET_MS = 2500, STALE_MS = 6000;
    private static final int GET_NAVI_INFO = 2, IS_NAVIGATING = 4, GET_INFO = 6, IS_FOREGROUND = 11;
    private static final long EVERY_MS = 1000, IDLE_MS = 2000, BIND_AGAIN_MS = 15000;
    private static final int GIVE_UP = 3;

    private final Context context;
    private final Tuner tuner;
    private Handler work;
    private boolean bound, stopped, heard;
    private long boundAt;
    private volatile IBinder service;
    private IBinder info;
    private int failures;
    private Route route;
    private long routeTime = -1;
    private final NavTrack track = new NavTrack();
    /** 原厂地图给的数据按安卓 13 的格式打包，以前的系统读不了 */
    private static final boolean READABLE = Build.VERSION.SDK_INT >= 33;
    private final NavCast cast = new NavCast();
    private final NavAsk ask = new NavAsk();
    private String mark = "";
    private volatile int askedTimes;
    private final BroadcastReceiver ears = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            try { Bundle b = i.getExtras(); if (b == null) return; Map<String, Object> m = new LinkedHashMap<>(); for (String k : b.keySet()) m.put(k, b.get(k)); cast.take(m, now()); }
            catch (RuntimeException | StackOverflowError | OutOfMemoryError e) { Log.w(TAG, "navi broadcast", e); }                     // 别的 App 发来的，读不懂就当没收到
        }
    };
    /** 给界面看的说明 */
    volatile String state = "未启动", limits = "暂无数据";

    NavFeed(Context c, Tuner t) { context = c; tuner = t; }

    void start() {
        HandlerThread t = new HandlerThread("navi");
        t.start();
        work = new Handler(t.getLooper());
        context.registerReceiver(ears, new IntentFilter(NavCast.ACTION), null, work);
        work.post(this::tick);
    }
    /** 车机上有没有原厂地图 */
    static boolean factory(Context c) { return installed(c, MAP); }
    private static boolean installed(Context c, String name) { try { c.getPackageManager().getPackageInfo(name, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; } }
    void stop() {
        Handler w = work;
        context.unregisterReceiver(ears);
        w.removeCallbacksAndMessages(null);
        w.post(() -> { stopped = true; unbind(); off(); w.getLooper().quitSafely(); });
    }

    private void tick() {
        if (stopped) return;
        boolean moving = false;
        try { moving = step(); }
        catch (Exception e) {                         // 读不懂时宁可显示“暂未开启导航”，也不显示错的
            info = null;
            state = "导航数据读取失败";
            if (++failures == GIVE_UP) { Log.w(TAG, "navi", e); off(); }
            if (e instanceof RemoteException) unbind();
        }
        try { wonder(moving); } catch (RuntimeException e) { Log.w(TAG, "navi ask", e); }
        if (!stopped) work.postDelayed(this::tick, moving ? EVERY_MS : IDLE_MS);
    }
    /** 返回是否正在导航 */
    private boolean step() throws Exception {
        if (!tuner.link.five() && !Hub.visible) { state = "等待仪表连接"; unbind(); off(); return false; }
        if ((!bound || !READABLE) && heard()) return true;
        if (!bound) {
            if (boundAt != 0 && now() - boundAt < BIND_AGAIN_MS) { if (cast.started()) state = "导航已开始，等待地图数据"; return false; }
            boundAt = now();
            Intent i = new Intent("com.sgmw.navi.INaviExternalService").setComponent(new ComponentName(MAP, "com.sgmw.navi.NaviExternalService"));
            // 只是旁听，不抬高地图的优先级
            try { bound = context.bindService(i, this, Context.BIND_AUTO_CREATE | Context.BIND_WAIVE_PRIORITY | Context.BIND_NOT_FOREGROUND); }
            catch (SecurityException e) { state = "原厂地图拒绝连接"; return false; }
            if (!bound) { try { context.unbindService(this); } catch (IllegalArgumentException ignored) {} state = cast.started() ? "导航已开始，等待地图数据" : anyMap() ? "未开启导航" : "未检测到车机地图"; }
            else state = "正在连接原厂地图";
            return false;
        }
        IBinder s = service;
        if (s == null) { if (now() - boundAt > BIND_AGAIN_MS) unbind(); off(); return false; }
        if (info == null || !info.isBinderAlive()) {
            Parcel r = ask(s, "INaviExternalService", GET_NAVI_INFO);
            try { info = r.readStrongBinder(); } finally { r.recycle(); }
            if (info == null) { state = "正在连接原厂地图"; return false; }
        }
        boolean on;
        Parcel r = ask(info, "INaviInfo", IS_NAVIGATING);
        try { on = r.readInt() != 0; } finally { r.recycle(); }
        if (!on) {                                    // 原厂地图没在导航，再看看是不是在用高德地图车机版
            failures = 0;
            if (READABLE && heard()) return true;
            state = "未开启导航"; off(); return false;
        }
        if (!READABLE) { state = "当前系统不支持读取原厂地图"; off(); return false; }
        if (heard) { heard = false; track.clear(); }  // 刚才显示的是广播里的，现在换成原厂地图
        boolean front = foreground();
        r = ask(info, "INaviInfo", GET_INFO);
        NavParcel p;
        try { p = r.readInt() != 0 ? NavParcel.read(r) : null; } finally { r.recycle(); }
        failures = 0;
        if (p == null) {
            track.clear();
            tuner.waitNav();
            state = "导航已开始，等待地图数据";
            return true;
        }
        p.nav.limit = limit(p);
        Proto.Receipt seen = tuner.link.receipt;
        show(track.next(p.nav, p.mark(), front, seen == null ? -1 : seen.speed, now()));
        return true;
    }
    /** 广播里有没有正在进行的导航，有就显示出来 */
    private boolean heard() {
        Nav n = cast.nav(now());
        if (n != null) {
            long t = now(), age = cast.age(t);
            Proto.Receipt seen = tuner.link.receipt;
            String m = cast.mark();
            Nav guess = track.next(n, m, m.equals(mark), seen == null ? -1 : seen.speed, t);   // 地图不出声时按车速往前推算
            mark = m;
            if (age > STALE_MS) n = guess;
            show(n);
            limits = n.limit > 0 ? n.limit + " km/h" : "暂无数据";
            heard = true;
            return true;
        }
        if (heard) { heard = false; state = "未开启导航"; off(); }
        return false;
    }
    private boolean anyMap() { for (String m : CAR_MAPS) if (installed(context, m)) return true; return !amaps().isEmpty(); }

    // ---- 主动问高德地图 ----
    /** 车机上装的第三方高德地图，改过包名的也算：能收这种请求的就是。原厂地图自己会说，不用问 */
    private Set<String> amaps() {
        Set<String> all = new TreeSet<>();
        PackageManager q = context.getPackageManager();
        for (ResolveInfo i : q.queryBroadcastReceivers(new Intent(ASK), 0)) if (i.activityInfo != null) all.add(i.activityInfo.packageName);
        for (String m : CAR_MAPS) if (installed(context, m)) all.add(m);
        all.removeIf(m -> m.startsWith("com.sgmw") || m.startsWith("com.desaysv"));
        return all;
    }
    private void wonder(boolean moving) {
        long t = now();
        boolean old = moving && heard && cast.boxed();
        if (!tuner.link.five() || moving && !heard || old && cast.age(t) < STALE_MS) return;       // 原厂地图正在导航
        Proto.Receipt r = tuner.link.receipt;
        boolean map = r != null && r.page == 4;
        if (!ask.due(moving && cast.age(t) < QUIET_MS, moving && !old, map, cast.awake(t), t)) return;     // 原厂地图停了：可能换用高德了，照常去问
        put(ask.look());
    }
    /** 没有回答也不要紧：不出声的地图不会因此有任何动作 */
    private void put(boolean look) {
        Set<String> to = amaps();
        if (to.isEmpty()) return;
        cast.asked(now());
        askedTimes++;
        for (String m : to) {
            if (look) context.sendBroadcast(new Intent(ASK).setPackage(m).putExtra("KEY_TYPE", NavAsk.LOOK));
            context.sendBroadcast(new Intent(ASK).setPackage(m).putExtra("KEY_TYPE", NavAsk.GUIDE));
        }
    }
    /** 车主点“导航诊断”时立刻问一次 */
    void askNow() { Handler w = work; if (w != null) w.post(() -> { if (!stopped) put(true); }); }

    /** 车机上装了哪些地图、收到过什么广播。拍照发给作者就能看出为什么没有导航信息 */
    String report() {
        StringBuilder b = new StringBuilder("安卓 " + Build.VERSION.RELEASE + "，车型 " + Hub.model(context));
        PackageManager q = context.getPackageManager();
        Set<String> amaps = amaps(), all = new LinkedHashSet<>(Arrays.asList(CAR_MAPS));
        all.addAll(amaps);
        all.add(MAP);
        for (String m : all) {
            try {
                String v = q.getPackageInfo(m, 0).versionName;
                b.append("\n").append(m).append(" ").append(v);
                try { b.append(q.getServiceInfo(new ComponentName(m, "com.sgmw.navigation.NavigationAidlService"), 0).exported ? "，有桌面接口" : "，桌面接口不开放"); } catch (PackageManager.NameNotFoundException ignored) {}
            } catch (PackageManager.NameNotFoundException ignored) {}
        }
        return b.append("\n当前状态：").append(state).append("\n向高德地图请求过 ").append(askedTimes).append(" 次").append(MusicListener.maps(amaps)).append("\n\n").append(cast.report(now())).toString();
    }
    private void show(Nav n) {
        state = "导航中，剩余 " + String.join(" ", Nav.metres(n.remain));
        tuner.setNav(n, new SimpleDateFormat(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm", Locale.US).format(new Date(System.currentTimeMillis() + n.seconds * 1000L)));
    }
    private void off() { limits = "暂无数据"; track.clear(); if (tuner.nav != null || tuner.navWaiting) tuner.setNav(null, ""); }
    /** 地图是不是正显示在屏幕上。老版本地图没有这一项，当作不在 */
    private boolean foreground() throws RemoteException {
        try { Parcel r = ask(info, "INaviInfo", IS_FOREGROUND); try { return r.readInt() != 0; } finally { r.recycle(); } }
        catch (RuntimeException e) { return false; }
    }
    private static Parcel ask(IBinder b, String name, int what) throws RemoteException {
        Parcel q = Parcel.obtain(), r = Parcel.obtain();
        boolean ok = false;
        try {
            q.writeInterfaceToken(BASE + name);
            if (!b.transact(what, q, r, 0)) throw new IllegalStateException("地图不认识这个请求");
            r.readException();
            ok = true;
            return r;
        } finally { q.recycle(); if (!ok) r.recycle(); }
    }

    /** 限速来自地图规划路线时存下的文件。只有车辆配置里带辅助驾驶时地图才会存，没带的车这里一直没有 */
    private int limit(NavParcel p) {
        File f = new File(Environment.getExternalStorageDirectory(), "autoivi/NOHD/NaviPlanningRoute.bin");
        long t = f.lastModified();
        if (t != routeTime) {
            routeTime = t;
            route = null;
            try { if (t != 0 && f.length() < 30000000) route = Route.parse(Files.readAllBytes(f.toPath())); }
            catch (IOException e) { limits = "未授权访问存储"; routeTime = -1; return 0; }
            catch (RuntimeException e) { routeTime = -1; }        // 可能正写到一半，下一秒再读
        }
        if (route == null) { limits = "暂无数据"; return 0; }
        if (!route.matches(p.path, p.segment, p.link, p.linkRemain, p.nav.road)) { limits = "暂无数据"; return 0; }
        int v = route.limit(p.segment, p.link, p.linkRemain);
        limits = v > 0 ? v + " km/h" : "暂无数据";
        return v;
    }
    private static long now() { return System.nanoTime() / 1000000; }

    private void unbind() {
        if (!bound) return;
        bound = false; service = null; info = null;
        try { context.unbindService(this); } catch (IllegalArgumentException ignored) {}
    }
    @Override public void onServiceConnected(ComponentName n, IBinder b) { service = b; }
    @Override public void onServiceDisconnected(ComponentName n) { service = null; }
    @Override public void onBindingDied(ComponentName n) { work.post(this::unbind); }
    @Override public void onNullBinding(ComponentName n) { state = "未检测到车机地图"; }
}
