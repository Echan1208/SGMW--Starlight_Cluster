package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** 全 App 共用的一份连接和调整。 */
final class Hub {
    static final String AUTO = "auto", ON = "on", EDITS = "edits2", EDITS14 = "edits14", BOTTOM = "bottom", GAP = "gap", WHEEL = "wheel", RANGE = "range", HYBRID = "hybrid", PAGE = "page", ADAS = "adas";   // 位置变过两次（第 2 版主题、第 14 版固件），每种布局的调整各存一份
    /** 界面开着时，没有新固件也去读音乐和导航，方便检查 */
    static volatile boolean visible;
    private static Tuner tuner;

    private Hub() {}

    static synchronized Tuner get(Context c) {
        if (tuner == null) {
            Layout l = Layout.load(n -> new String(asset(c, n), StandardCharsets.UTF_8));
            l.setAdas(prefs(c).getBoolean(ADAS, false));
            l.begin(prefs(c).getBoolean(BOTTOM, !prefs(c).contains(EDITS)), prefs(c).getString(EDITS, null), prefs(c).getString(EDITS14, null));   // 从 0.1.3 及以前升级上来的，仪表多半还是旧固件
            prefs(c).edit().remove("amapKey").remove("amapOn").remove("amapId").apply();                 // 2.8 及以前“道路限速”页留下的，已经用不到
            tuner = new Tuner(l, new Texts(asset(c, "glyphs.bin")), 10004, 10005);
            tuner.everyPress = prefs(c).getBoolean(WHEEL, false);
            tuner.noCover[0] = empty(c, "MusicNone2", 0xffe6e9ec);
            tuner.noCover[1] = empty(c, "MusicNone1", 0xff16191d);
            l.hybrid = prefs(c).getBoolean(HYBRID, false);
            final Context app = c.getApplicationContext();
            tuner.kind = () -> { prefs(app).edit().putBoolean(HYBRID, l.hybrid).putBoolean(ADAS, l.adas).putBoolean(BOTTOM, l.bottom).apply(); save(app); };
            tuner.lastPage = prefs(c).getInt(PAGE, -1);
            final Tuner t = tuner;
            t.pageKept = () -> prefs(app).edit().putInt(PAGE, t.lastPage).apply();
            tuner.pictureGap = prefs(c).getInt(GAP, 10);
        }
        return tuner;
    }
    private static byte[] asset(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        } catch (IOException e) { throw new IllegalStateException(e); }
    }
    /** 正在播放但没有封面时用的图：空封面垫上底色，存成仪表认识的 JPEG */
    private static byte[] empty(Context c, String name, int back) {
        byte[] png = asset(c, "img/" + name + ".png");
        Bitmap b = BitmapFactory.decodeByteArray(png, 0, png.length), m = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas q = new Canvas(m);
        q.drawColor(back);
        q.drawBitmap(b, 0, 0, null);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        m.compress(Bitmap.CompressFormat.JPEG, 90, o);
        return o.toByteArray();
    }
    // ---- 安卓 9 的老车机 ----
    /** 老车机（23/24 款）是安卓 9，新车机（2025 款）是安卓 13 */
    static final boolean OLD_UNIT = Build.VERSION.SDK_INT <= 28;
    static String model(Context c) {
        String m = null;
        try { m = Settings.Global.getString(c.getContentResolver(), "tice_car_model"); } catch (RuntimeException ignored) {}
        return m == null || m.isEmpty() ? "未知" : m;
    }
    static final String[] BARS = {"barLeft", "barTop", "barBottom"};
    /** 五菱星光安卓 9 车机的左侧快捷栏宽 90、顶栏高 96、底部空调栏高 102。它们盖在 App 上面，系统却不告诉 App */
    private static final int[] BAR = {90, 96, 102};
    /** 界面左、上、下各要让开多少像素；null = 这台车机不用让 */
    static int[] bars(Context c) {
        if (!OLD_UNIT) return null;
        int[] v = new int[3];
        for (int i = 0; i < 3; i++) v[i] = prefs(c).getInt(BARS[i], Math.round(BAR[i] * c.getResources().getDisplayMetrics().density));
        return v;
    }
    static void bar(Context c, int which, int px) { prefs(c).edit().putInt(BARS[which], Math.max(0, Math.min(300, px))).apply(); }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cluster", Context.MODE_PRIVATE); }
    static void save(Context c) { prefs(c).edit().putString(get(c).layout.bottom ? EDITS14 : EDITS, get(c).layout.save()).putInt(GAP, get(c).pictureGap).putBoolean(WHEEL, get(c).everyPress).apply(); }
    /** 开机自动连接，默认开 */
    static boolean auto(Context c) { return prefs(c).getBoolean(AUTO, true); }
    static void start(Context c) { c.startForegroundService(new Intent(c, ClusterService.class)); }
    // ---- 自己启动 ----
    private static final String OFF_BOOT = "offBoot", OFF_UP = "offUp", WAKES = "wakes";
    private static int boots(Context c) { return Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT, -1); }
    /** 车主按了“断开连接”：这次开机内不再自己连，车机重启后照常 */
    static void off(Context c) { prefs(c).edit().putBoolean(ON, false).putInt(OFF_BOOT, boots(c)).putLong(OFF_UP, SystemClock.elapsedRealtime()).apply(); }
    static void on(Context c) { prefs(c).edit().putBoolean(ON, true).apply(); }
    private static boolean parted(Context c) {
        SharedPreferences p = prefs(c);
        return !p.getBoolean(ON, true) && p.contains(OFF_BOOT) && p.getInt(OFF_BOOT, -1) == boots(c) && SystemClock.elapsedRealtime() >= p.getLong(OFF_UP, 0);
    }
    /** 有机会就把后台连接拉起来。安卓 9 的车机有的收不到开机广播，有的清理后台时把 App 整个停掉，所以不能只靠一条路。
     *  why 是谁叫醒的，记下来写进诊断；always：刚开机或刚更新，不管之前有没有按过“断开连接” */
    static void wake(Context c, String why, boolean always) {
        note(c, why);
        Watch.plan(c);
        if (ClusterService.running || !auto(c) || !always && parted(c)) return;
        try { start(c); } catch (RuntimeException e) { note(c, "没能启动 " + e.getClass().getSimpleName()); }
    }
    /** 这次开机后发生过什么、在开机后第几秒，同一件事只记第一次。上一次开机的也留着 */
    static synchronized void note(Context c, String what) {
        SharedPreferences p = prefs(c);
        long up = SystemClock.elapsedRealtime() / 1000;
        String[] old = p.getString(WAKES, "").split("\n", 3);        // 第几次开机、这次的、上次的
        String boot = "" + boots(c), now = old.length > 1 ? old[1] : "", before = old.length > 2 ? old[2] : "";
        if (!boot.equals(old[0])) { before = now; now = ""; }
        if (("，" + now).contains("，" + what + " ") || now.length() > 400) return;
        p.edit().putString(WAKES, boot + "\n" + now + (now.isEmpty() ? "" : "，") + what + " " + up + " 秒" + "\n" + before).apply();
    }
    static String notes(Context c) {
        String[] v = prefs(c).getString(WAKES, "").split("\n", 3);
        return "本次开机后：" + (v.length < 2 || v[1].isEmpty() ? "无" : v[1]) + "\n上次开机后：" + (v.length < 3 || v[2].isEmpty() ? "无" : v[2])
                + "\n开机自动连接：" + (auto(c) ? "开" : "关") + "，通知使用权：" + (MusicListener.allowed(c) ? "有" : "无") + "，补发调整 " + get(c).restored + " 次";
    }
    static void stop(Context c) { c.stopService(new Intent(c, ClusterService.class)); }
}
