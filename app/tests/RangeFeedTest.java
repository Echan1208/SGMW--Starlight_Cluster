package com.sgmwstarlight.starcluster;

import android.content.ContentProviderClient;
import android.content.Context;
import android.content.pm.PackageManager;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 剩余里程改用“里程记录”的预估续航。参数：模拟器 程序 布局 assets目录 输出.json 起始端口 哪一段（协议、取数、仪表）；三段可以同时跑 */
public class RangeFeedTest {
    static void check(String what, boolean ok, Object extra) { SteadyTest.check(what, ok, extra); }
    static boolean until(java.util.function.BooleanSupplier c, long ms) throws Exception { long end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (c.getAsBoolean()) return true; Thread.sleep(20); } return c.getAsBoolean(); }
    /** 收到的、和续航有关的命令，带上值 */
    static List<String> got(SteadyTest.Rig r) throws Exception {
        for (int i = 0; i < 100 && r.t.link.pending() > 0; i++) Thread.sleep(30);
        Thread.sleep(200);
        List<String> o = new ArrayList<>();
        synchronized (r.got) {
            for (byte[] d : r.got) {
                if (d[1] >= 8) continue;
                int e = 2; while (d[e] != 0) e++;
                String n = new String(d, 2, e - 2, StandardCharsets.UTF_8);
                if (!n.equals("BatRange_dat") && !n.equals("NavLaneTxt7")) continue;
                n = n.equals("BatRange_dat") ? "原" : "借"; e++;
                String v = "";
                if (d[1] == 1) for (int k = 0; k < 4; k++) v += (k > 0 ? "," : "") + (short) (d[e + 2 * k] & 255 | d[e + 2 * k + 1] << 8);
                else if (d[1] == 5 || d[1] == 6) v = "" + (d[e] & 255);
                else v = new String(d, e, d.length - e - 1, StandardCharsets.UTF_8).replace("normal:", "").replace('\0', '=');
                o.add(n + new String[]{"", "框", "", "图", "字", "显示", "透明度"}[d[1]] + " " + v);
            }
            r.got.clear();
        }
        return o;
    }
    static final List<String> ON = Arrays.asList("借框 120,11,46,25", "借 font_size=21", "借 font_name=Montserrat_Semi_Bold", "借 text_align_h=right", "借 text_color=#FFFFFF", "借透明度 255", "借字 212", "原透明度 0", "借显示 1");
    static boolean same(List<String> a, String... b) { return a.equals(Arrays.asList(b)); }

    public static void main(String[] a) throws Exception {
        SteadyTest.assets = a[3];
        int p = Integer.parseInt(a[5]);
        if (a[6].equals("协议")) fake(p); else if (a[6].equals("取数")) feed(a[3]); else real(a, p);
        System.out.println(SteadyTest.bad == 0 ? "全部通过" : SteadyTest.bad + " 项失败"); System.exit(SteadyTest.bad == 0 ? 0 : 1);
    }
    // ---- 假仪表：该发的发，不该发的不发 ----
    static void fake(int p) throws Exception {
        SteadyTest.Rig r = new SteadyTest.Rig(p);
        Layout l = r.t.layout;
        r.beat(2); check("没打开时不碰续航", got(r).isEmpty(), "");
        r.t.setRange(212); List<String> s = got(r); check("打开：先摆好借用的框，最后才换上", s.equals(ON), s);
        r.beat(3); s = got(r); check("数值不变就不重发", s.isEmpty(), s);
        r.t.setRange(212); s = got(r); check("同一个数再来一次也不发", s.isEmpty(), s);
        r.t.setRange(211); s = got(r); check("变一公里只发一条", same(s, "借字 211"), s);
        List<Layout.Item> g = l.group("电量与续航"); l.moveGroup(g, 10, 5); for (Layout.Item i : g) r.t.apply(i);
        s = got(r); check("挪动位置：只挪借用的框，不动原来的", same(s, "借框 130,16,46,25"), s);
        Layout.Item item = l.byName.get("BatRange_dat"); l.setColor(item, "#FF6900"); r.t.apply(item); s = got(r); check("改颜色跟着变", same(s, "借 text_color=#FF6900"), s);
        r.t.fade(item, 128); s = got(r); check("改透明度落在借用的框上，原来的仍然透明", same(s, "借透明度 128"), s);
        r.t.show(item, false); s = got(r); check("隐藏跟着隐藏", same(s, "借显示 0"), s);
        r.beat(2); s = got(r); check("有调整时，定时补发也不会把原来的数字露出来", s.isEmpty(), s);
        r.t.setRange(-1); s = got(r); check("关掉：借用期间的调整补给原来的数字，再还给它", same(s, "原框 130,16,46,25", "原 font_size=21", "原 text_color=#FF6900", "原显示 0", "原透明度 128"), s);   // 借用的框本来就藏着，不用再发
        r.beat(2); s = got(r); check("关掉后补会被仪表改回去的那几样；停在 P 挡，顺便补位置", new HashSet<>(s).equals(new HashSet<>(Arrays.asList("原 text_color=#FF6900", "原透明度 128", "原显示 0", "原框 130,16,46,25"))), s);
        r.t.resetAll(); s = got(r); check("恢复默认", new HashSet<>(s).containsAll(Arrays.asList("原框 120,11,46,25", "原 text_color=#FFFFFF", "原透明度 255", "原显示 1")), s);
        r.t.setRange(212); s = got(r); check("再打开：只发变了的，最后才换上", s.containsAll(Arrays.asList("借框 120,11,46,25", "借字 212", "借透明度 255", "借 text_color=#FFFFFF")) && s.indexOf("原透明度 0") == s.size() - 2 && s.indexOf("借显示 1") == s.size() - 1, s);
        r.night = false; r.beat(2); s = got(r); check("换到白天主题：字变深色", s.contains("借 text_color=#080D11") && s.contains("原透明度 0"), s); r.night = true; r.beat(1); got(r);
        r.beat(46); s = got(r); check("约 15 秒完整补一次，只补一次", s.equals(ON), s);
        r.beat(3); s = got(r); check("补完又安静", s.isEmpty(), s);
        r.s.close(); Thread.sleep(300); r.connect(); r.beat(2); s = got(r); check("重新连上后自动换回预估续航", s.size() >= 9 && s.containsAll(ON) && s.lastIndexOf("原透明度 0") > s.lastIndexOf("原透明度 255"), s);
        r.s.close(); Thread.sleep(300); r.t.setRange(-1); r.connect(); r.beat(2); s = got(r); check("断开期间关掉：连上后收回借用的框", s.contains("借显示 0") && s.contains("原透明度 255") && !s.contains("借显示 1"), s);
        r.t.setRange(212); got(r); r.t.leave(); r.t.link.stop(); Thread.sleep(200); s = got(r); check("断开连接前先还给仪表自己", s.contains("原透明度 255") && s.contains("借显示 0"), s);
    }
    // ---- 从“里程记录”取数 ----
    static void feed(String assets) throws Exception {
        android.content.res.AssetManager.DIR = assets;
        Context c = new Context(); Tuner t = Hub.get(c); PackageManager.range = 0;
        Hub.prefs(c).edit().putBoolean(Hub.RANGE, true).apply();
        check("没装：用不了", RangeFeed.state(c) == RangeFeed.MISSING && !RangeFeed.on(c), RangeFeed.state(c));
        PackageManager.range = 1; check("版本太旧：用不了", RangeFeed.state(c) == RangeFeed.OLD && !RangeFeed.on(c), RangeFeed.state(c));
        PackageManager.range = 0;
        RangeFeed f = new RangeFeed(c, t); f.start(); Thread.sleep(300); check("没装时用仪表自己的", t.range == -1, t.range);
        PackageManager.range = 2; f.check(); check("装上以后取到", until(() -> t.range == 212, 1000), t.range);
        ContentProviderClient.km = 199; f.check(); check("数值变了跟着变", until(() -> t.range == 199, 1000), t.range);
        ContentProviderClient.age = 31000; f.check(); check("半分钟没有新数据：还给仪表自己", until(() -> t.range == -1, 1000), t.range);
        ContentProviderClient.age = 100; ContentProviderClient.km = -1; f.check(); Thread.sleep(200); check("对方暂时没有数：用仪表自己的", t.range == -1, t.range);
        ContentProviderClient.km = 188; check("没有通知也会定时去看", until(() -> t.range == 188, 6500), t.range);
        Hub.prefs(c).edit().putBoolean(Hub.RANGE, false).apply(); f.check(); check("关掉开关", until(() -> t.range == -1, 1000), t.range);
        Hub.prefs(c).edit().putBoolean(Hub.RANGE, true).apply(); f.check(); until(() -> t.range == 188, 1000); f.stop(); t.setRange(-1); Thread.sleep(5500); check("停了以后不会再改", t.range == -1, t.range);
    }
    // ---- 真正的仪表程序 ----
    static void real(String[] a, int p) throws Exception {
        for (int day = 0; day < 2; day++) {
            Layout q = Shelf.load(a[3]);
            int port = p + 10 + day; String out = a[4] + (day == 1 ? ".day" : ""); Tuner m = new Tuner(q, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); m.setTime("21:07"); m.setRange(212); m.link.start();
            Process sim = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(out + ".log")).start();
            PrintStream in = new PrintStream(sim.getOutputStream(), true); in.print("boot\ninit\ng 2207dd60 " + (day + 1) + "\nhooktick 30\nlive " + port + " 9 33\ndump " + out + "\n"); in.close();
            check("真程序：连上并生效", until(() -> m.link.receipt != null && m.link.receipt.applied >= 20, 7000) && m.link.receipt.failed == 0 && m.link.receipt.dropped == 0, m.link.receipt == null ? "无回执" : m.link.receipt.failed + "/" + m.link.receipt.dropped);
            m.setRange(210); sim.waitFor(); m.link.stop();
            String d = new String(Files.readAllBytes(Paths.get(out)), StandardCharsets.UTF_8);
            String box = item(d, "NavLaneTxt7"), stock = item(d, "BatRange_dat");
            Layout.Item own = q.byName.get("BatRange_dat"); String at = "\"x\":" + own.x + ",\"y\":" + own.y + ",\"w\":" + own.w + ",\"h\":" + own.h;   // 新旧固件的续航位置不同，App 应该已经换到这版固件的布局
            check("真程序：布局跟着固件换了", q.bottom == (own.y > 400), at);
            check("真程序：借用的框显示 210，位置和颜色正确", box.contains(at + ",\"visible\":1") && box.contains("\"text\":\"210\"") && box.contains("\"text_color\":\"" + (day == 1 ? "#080D11" : "#FFFFFF") + "\"") && box.contains("Montserrat_Semi_Bold") && box.contains("\"right\""), box);
            check("真程序：原来的数字全透明，位置没动", stock.contains("\"opacity\":0,") && stock.contains(at), stock);
        }
    }
    static String item(String d, String n) { int i = d.indexOf("\"name\":\"" + n + "\""), e = d.indexOf("\"name\":", i + 10); return i < 0 ? "没找到" : d.substring(i, e < 0 ? d.length() : e); }
}
