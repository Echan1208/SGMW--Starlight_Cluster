package com.sgmwstarlight.starcluster;

import java.util.*;

/** 新旧两代布局之间切换时，车主的调整怎么带过去。参数：assets目录 */
public class FaceTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    static String at(Layout l, String n) { return Arrays.toString(l.rect(l.byName.get(n))); }
    static Layout.Item i(Layout l, String n) { return l.byName.get(n); }
    public static void main(String[] a) {
        String old = "BatSoc_dat\trect\t70,20,42,31\nBatSoc_dat\tcolor\t#FFC400\nBatRange_unit\talpha\t77\nClockTime\trect\t1100,20,112,31\nClockTime\tcolor\t#2F8DFF\nTrip_data\tshow\tfalse\nTrip_text\tsize\t40\nFuelOilRange_dat\tshow\tfalse\nFuelOilRange_dat\tcolor\t#FFC400\nPage3_AvgEngConsp_BatDat\tshow\tfalse\nPage3_AvgEngConsp_BatDat\tcolor\t#33DD66\nModeText\trect\t1000,400,70,28\nODO_data\trect\t300,439,92,30\nODO_data\tcolor\t#33DD66\nMainGear\trect\t880,380,34,34\n";
        Layout l = Shelf.load(a[0]);
        l.begin(false, old, null);
        String o0 = l.save();
        check("旧固件：调整原样读回", !l.bottom && at(l, "BatSoc_dat").equals("[70, 20, 42, 31]") && at(l, "ModeText").equals("[1000, 400, 70, 28]") && !o0.startsWith("layout"), o0.split("\n").length + " 行");
        String saved = l.save();
        l.setBottom(true);
        check("换成新固件：没挪过地方的元素（时间、挡位、字号）照旧", at(l, "ClockTime").equals("[1100, 20, 112, 31]") && at(l, "MainGear").startsWith("[880, 380") && l.size(i(l, "Trip_text")) == 40, at(l, "ClockTime"));
        check("搬到底栏的元素（电量、驾驶模式）回到新位置，颜色还在", at(l, "BatSoc_dat").equals("[210, 434, 44, 31]") && at(l, "ModeText").equals("[1158, 436, 70, 28]") && "#FFC400".equals(l.edits.get("BatSoc_dat").color), at(l, "BatSoc_dat") + at(l, "ModeText"));
        check("以前挪到电量新位置上的总里程放回原位，不会叠住，颜色还在", at(l, "ODO_data").equals("[4, 439, 92, 30]") && "#33DD66".equals(l.edits.get("ODO_data").color), at(l, "ODO_data"));
        check("藏起来的照样藏着", l.hidden(i(l, "Trip_data")) && l.hidden(i(l, "FuelOilRange_dat")), "");
        check("油量百分比跟着油量续航", l.hidden(i(l, "MiFuelPct")) && l.hidden(i(l, "MiFuelPctU")) && "#FFC400".equals(l.edits.get("MiFuelPct").color), "");
        check("混动数字不会留下空格子，颜色还在", !l.hidden(i(l, "Page3_AvgEngConsp_BatDat")) && "#33DD66".equals(l.edits.get("Page3_AvgEngConsp_BatDat").color), "");
        check("调淡按新的底数换算（一半还是一半）", Math.abs(l.alpha(i(l, "BatRange_unit")) - 128) <= 1, l.alpha(i(l, "BatRange_unit")));
        l.setRect(i(l, "BatSoc_dat"), 230, 430, 44, 31);
        String mine = l.save();
        check("新固件的调整带着标记", mine.startsWith("layout\t14\n"), "");
        l.setBottom(false); check("刷回旧固件：旧的调整一点没变", l.save().equals(o0), "");
        l.setBottom(true); check("再刷新固件：新的调整一点没变", l.save().equals(mine), "");
        l.restore(saved); check("旧固件上存的方案，新固件上应用不会乱", at(l, "BatSoc_dat").equals("[210, 434, 44, 31]") && at(l, "ClockTime").equals("[1100, 20, 112, 31]"), at(l, "BatSoc_dat"));
        l.setBottom(false); l.restore(mine); check("新固件上存的方案，旧固件上应用不会乱", at(l, "BatSoc_dat").equals("[59, 7, 42, 31]") && at(l, "ClockTime").equals("[1100, 20, 112, 31]") && Math.abs(l.alpha(i(l, "BatRange_unit")) - 77) <= 1, at(l, "BatSoc_dat"));
        Layout q = Shelf.load(a[0]); q.begin(true, old, mine); check("App 重开：直接用新固件那一份", q.save().equals(mine) && q.bottom, "");
        q = Shelf.load(a[0]); q.setAdas(true); q.begin(false, "", null); String s1 = at(q, "Speed_dat"); q.setBottom(true); check("辅助驾驶版在两套布局里车速都放高", s1.equals("[480, 78, 320, 184]") && at(q, "Speed_dat").equals(s1), s1);
        q.setAdas(false); q.setBottom(false); check("改回普通版也一起改", at(q, "Speed_dat").equals("[480, 100, 320, 184]"), at(q, "Speed_dat"));
        q = Shelf.load(a[0]); q.begin(true, null, null); q.setBottom(false); q.setBottom(true); check("全新安装：来回切换没有多出调整", q.save().isEmpty() && q.edits.isEmpty(), "");
        // 每个可调的元素在自己那一套里都有，而且不在屏幕外
        for (boolean b : new boolean[]{false, true}) for (boolean h : new boolean[]{false, true}) {
            q.setBottom(b); q.hybrid = h; List<String> out = new ArrayList<>();
            for (String g : Layout.GROUPS.keySet()) if (q.fits(g)) { if (q.group(g).isEmpty()) out.add(g); for (Layout.Item k : q.group(g)) { int[] r = q.rect(k), p = q.origin(k); if (p[0] + r[0] < 0 || p[0] + r[0] + r[2] > 1280 || p[1] + r[1] + r[3] > 480) out.add(k.name); } }
            check((b ? "新" : "旧") + "布局" + (h ? "混动" : "纯电") + "：每一项都在屏幕里", out.isEmpty(), out);
        }
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
}
