package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.os.Build;
import android.provider.Settings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** 全 App 共用的一份连接和调整。 */
final class Hub {
    static final String AUTO = "auto", ON = "on", EDITS = "edits2", GAP = "gap", WHEEL = "wheel", RANGE = "range", HYBRID = "hybrid", PAGE = "page", ADAS = "adas";   // 第 2 版主题的位置变了，调整和方案另存，不套用旧的
    /** 界面开着时，没有新固件也去读音乐和导航，方便检查 */
    static volatile boolean visible;
    private static Tuner tuner;

    private Hub() {}

    static synchronized Tuner get(Context c) {
        if (tuner == null) {
            Layout l = Layout.parse(new String(asset(c, "layout.tsv"), StandardCharsets.UTF_8));
            l.parseScenes(new String(asset(c, "scenes.tsv"), StandardCharsets.UTF_8));
            l.parseAdas(new String(asset(c, "adas.tsv"), StandardCharsets.UTF_8));
            l.setAdas(prefs(c).getBoolean(ADAS, false));
            l.restore(prefs(c).getString(EDITS, ""));
            prefs(c).edit().remove("amapKey").remove("amapOn").remove("amapId").apply();                 // 2.8 及以前“道路限速”页留下的，已经用不到
            tuner = new Tuner(l, new Texts(asset(c, "glyphs.bin")), 10004, 10005);
            tuner.everyPress = prefs(c).getBoolean(WHEEL, false);
            tuner.noCover[0] = empty(c, "MusicNone2", 0xffe6e9ec);
            tuner.noCover[1] = empty(c, "MusicNone1", 0xff16191d);
            l.hybrid = prefs(c).getBoolean(HYBRID, false);
            final Context app = c.getApplicationContext();
            tuner.kind = () -> prefs(app).edit().putBoolean(HYBRID, l.hybrid).putBoolean(ADAS, l.adas).apply();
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
    static void save(Context c) { prefs(c).edit().putString(EDITS, get(c).layout.save()).putInt(GAP, get(c).pictureGap).putBoolean(WHEEL, get(c).everyPress).apply(); }
    /** 开机自动连接，默认开 */
    static boolean auto(Context c) { return prefs(c).getBoolean(AUTO, true); }
    static void start(Context c) { c.startForegroundService(new Intent(c, ClusterService.class)); }
    static void stop(Context c) { c.stopService(new Intent(c, ClusterService.class)); }
}
