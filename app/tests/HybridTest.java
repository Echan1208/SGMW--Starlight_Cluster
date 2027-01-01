package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 混动车：回执认出车型，油量和混动电能页的元素能调，连着真正的仪表程序跑一遍。新旧两代固件都要跑。参数：模拟器 程序 布局 assets目录 输出.json 端口 车型(hy|ev|广播) [old：第 13 版及以前的固件] */
public class HybridTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    static String field(String d, String n, String f) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"name\":\"" + n + "\"[^{}]*?\"" + f + "\":(-?\\w+)").matcher(d); return m.find() ? m.group(1) : "没找到"; }
    static Map<String, Object> map(Object... kv) { Map<String, Object> m = new HashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    static void cast() {
        NavCast c = new NavCast();
        c.take(map("KEY_TYPE", 10001, "TYPE", 2, "ICON", 0, "LIMITED_SPEED", 60), 0); check("没有目的地的巡航不算导航", c.nav(0) == null, "");
        c.take(map("KEY_TYPE", 10001, "NEW_ICON", 2, "ICON", 9, "ROUTE_REMAIN_DIS", 8000, "SEG_REMAIN_DIS", 320, "ROUTE_REMAIN_TIME", 900, "ROUTE_ALL_DIS", 10000, "LIMITED_SPEED", 70, "CUR_ROAD_NAME", " 甲路 ", "NEXT_ROAD_NAME", "乙路"), 1000);
        Nav n = c.nav(1500);
        check("读出转向、路名和路程", n != null && n.turn == 2 && n.distance == 320 && n.remain == 8000 && n.seconds == 900 && n.done == 2000 && n.limit == 70 && n.road.equals("甲路") && n.next.equals("乙路"), n == null ? "" : n.remainText());
        c.take(map("KEY_TYPE", "10001", "ICON", "11125", "ROUTE_REMAIN_DIS", "7000", "SEG_REMAIN_DIS", "99999", "LIMITED_SPEED", "-1"), 2000); n = c.nav(2000);
        check("文字类型的数字也认，环岛细分当环岛，离路口不会超过全程", n.turn == 11 && Nav.arrow(n.turn).equals("roundabout") && n.distance == 7000 && n.limit == 0 && n.road.isEmpty(), n.turn + " " + n.distance);
        check("地图没给全程长度时，用见过的最长路程算进度", n.done == 1000, n.done);
        c.take(map("KEY_TYPE", 10001, "ICON", "乱码", "ROUTE_REMAIN_DIS", "?"), 3000); check("读不懂的整条忽略", c.nav(3000) == n, "");
        c.take(map("KEY_TYPE", 10019, "EXTRA_STATE", 3), 3000); check("切到前台不算结束", c.nav(3000) != null, "");
        c.take(map("KEY_TYPE", 10019, "EXTRA_STATE", 9), 3000); check("导航结束马上收起", c.nav(3000) == null, "");
        c.take(map("KEY_TYPE", 10001, "ICON", 3, "ROUTE_REMAIN_DIS", 500), 4000); check("重新导航不沿用上次的进度", c.nav(4000).done == 0, c.nav(4000).done);
        check("三分钟没新消息就不再显示", c.nav(183000) != null && c.nav(184001) == null, "");
    }

    public static void main(String[] a) throws Exception {
        String kind = a[6];
        if (kind.equals("广播")) { cast(); System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad); }
        boolean hy = kind.equals("hy"), low = a.length < 8; int port = Integer.parseInt(a[5]);
        Layout l = Shelf.load(a[3]);
        // ---- 只测画面数据：每种车每页都有，左边每一项都能在它的页里看到或属于平时不显示的提示 ----
        for (boolean b : new boolean[]{true, false}) for (boolean h : new boolean[]{false, true}) {
            l.setBottom(b); l.hybrid = h; List<String> lost = new ArrayList<>();
            for (String g : Layout.GROUPS.keySet()) {
                if (!l.fits(g) || Layout.sectionOf(g).equals("提示与警告") || g.startsWith("未")) continue;
                for (String t : new String[]{"n", "d"}) { Map<Layout.Item, Layout.Row> m = l.scenes.get(Layout.SECTIONS.get(Layout.sectionOf(g)) + t + (h ? "h" : "")); boolean any = false; for (Layout.Item i : l.group(g)) any |= m != null && m.containsKey(i); if (!any) lost.add(g + t); }
            }
            check((b ? "新布局 " : "旧布局 ") + (h ? "混动" : "纯电") + "：列表里每一项在预览里都有", lost.isEmpty(), lost);
        }
        for (boolean b : new boolean[]{true, false}) {
            l.setBottom(b); l.hybrid = true; boolean m1 = l.fits("油量与续航") && !l.fits("电压") && l.fits("车速") && l.fits("能量流图") == b && l.fits("能耗与里程") == b && l.fits("总续航") == !b;
            l.hybrid = false; boolean m2 = !l.fits("油量与续航") && l.fits("电压") && l.fits("车速") && !l.fits("能量流图") && !l.fits("能耗与里程") && !l.fits("总续航");
            check((b ? "新" : "旧") + "布局：两种车的列表不同", m1 && m2, "");
        }
        l.setBottom(low);
        l.hybrid = !hy;                                        // 故意先记成另一种车
        int[] times = new int[1];
        String[] pick = hy ? new String[]{"FuelOilRange_dat", "FuelOil_ICON", "Page3_AvgEngConsp_BatDat", "DriveMode_PHEV"} : new String[]{"BatRange_dat", "BatterySoc_ICON", "Voltage_data", "DriveMode_EV"};
        Layout.Item m = l.byName.get(pick[0]), hide = l.byName.get(pick[1]), cell = l.byName.get(pick[2]), glow = l.byName.get(pick[3]);
        l.setRect(m, m.x + 7, m.y + 3, m.w, m.h); l.setShown(hide, false); l.setColor(cell, "#FFC400"); l.setAlpha(glow, 100);
        Layout.Item soc = l.byName.get("BatSoc_dat"), flow = l.byName.get("MiFlow"), sheet = l.byName.get("MiHevT");
        if (low) { l.scaleText(soc, 34); if (hy) { l.setShown(flow, false); l.setRect(sheet, sheet.x - 20, sheet.y + 5, sheet.w, sheet.h); } }
        l.setBottom(!low); l.restore("");                      // 故意先记成另一代固件，那一套没有调整
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.kind = () -> times[0]++; t.setTime("21:07"); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream in = new PrintStream(p.getOutputStream(), true);
        in.print("boot\ninit\ndata 0 0x" + (hy ? 100 : 0) + "\ncar 0 P N 0 0 0 " + (hy ? 6 : 3) + " 1\nhooktick 30\nlive " + port + " 12 33\ndump " + a[4] + "\n"); in.close();
        Set<Integer> pages = new TreeSet<>(); Proto.Receipt r = null; long t0 = System.currentTimeMillis(); int step = 0;
        while (p.isAlive() && System.currentTimeMillis() - t0 < 30000) {
            Proto.Receipt q = t.link.receipt; if (q != null) { r = q; pages.add(q.page); }
            if (r != null && System.currentTimeMillis() - t0 > 4000 + 1300 * step && step < 5) t.page((++step) % 5);
            Thread.sleep(40);
        }
        String log = new String(Files.readAllBytes(Paths.get(a[4] + ".log")), StandardCharsets.UTF_8), d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8);
        check("仪表报的功能版本不低于 11，车型认对了", r != null && r.feature >= 11 && r.hybrid == hy && l.hybrid == hy, r == null ? "没收到回执" : r.feature + " " + r.hybrid);
        check("车型只记一次", times[0] == 1, times[0]);
        check("五页都能切到", pages.containsAll(Arrays.asList(0, 1, 2, 3, 4)), pages);
        check("命令没有失败和丢弃", r != null && r.failed == 0 && r.dropped == 0, r == null ? "" : r.applied + " " + r.failed + " " + r.dropped);
        check("挪动生效", field(d, pick[0], "x").equals("" + (m.x + 7)) && field(d, pick[0], "y").equals("" + (m.y + 3)), pick[0] + " " + field(d, pick[0], "x") + "," + field(d, pick[0], "y"));
        check("隐藏生效", field(d, pick[1], "visible").matches("0|false"), field(d, pick[1], "visible"));
        check("调淡生效", field(d, pick[3], "opacity").equals("100"), field(d, pick[3], "opacity"));
        check("改色生效", java.util.regex.Pattern.compile("\"name\":\"" + pick[2] + "\".{0,400}?FFC400", java.util.regex.Pattern.DOTALL).matcher(d).find(), pick[2]);
        check("认对了新旧布局，调整还在", l.bottom == low && r != null && r.feature >= 14 == low && l.rect(m)[0] == m.x + 7, l.bottom + " " + (r == null ? "" : r.feature));
        if (low && hy) check("能量流图能整块藏起来，能耗底图能挪", field(d, "MiFlow", "visible").matches("0|false") && field(d, "MiHevT", "x").equals("" + (sheet.x - 20)), field(d, "MiFlow", "visible") + " " + field(d, "MiHevT", "x"));
        check("仪表程序没出错", !log.contains("FAULT"), "");
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
}
