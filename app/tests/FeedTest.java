package com.sgmwstarlight.starcluster;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 路线限速、文字折行、导航文字、地图数据解析。参数：路线文件 assets目录 */
public class FeedTest {
    static int bad;
    static void check(String what, boolean ok, Object extra) { System.out.println((ok ? "通过  " : "失败  ") + what + "  " + extra); if (!ok) bad++; }

    // ---- 自己拼路线文件 ----
    static byte[] cat(byte[]... p) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); for (byte[] b : p) o.write(b, 0, b.length); return o.toByteArray(); }
    static byte[] vi(long v) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); do { int c = (int) (v & 127); v >>>= 7; o.write(v != 0 ? c | 128 : c); } while (v != 0); return o.toByteArray(); }
    static byte[] n(int f, long v) { return v == 0 ? new byte[0] : cat(vi(f << 3), vi(v)); }
    static byte[] m(int f, byte[] b) { return cat(vi(f << 3 | 2), vi(b.length), b); }
    static byte[] link(int id, int len, int cls, String name, int limit, byte[]... marks) { return m(8, cat(n(1, id), n(2, len), n(3, cls), m(6, name.getBytes(StandardCharsets.UTF_8)), n(8, limit), cat(marks))); }
    static byte[] sign(int toEnd, int v) { return m(20, cat(n(1, toEnd), n(2, 10), n(3, v))); }
    static byte[] camera(int toEnd, int type, int v) { return m(19, cat(n(1, toEnd), n(2, type), n(3, v))); }

    public static void main(String[] a) throws Exception {
        Route r = Route.parse(cat(n(1, 9), n(2, 777),
            m(6, cat(n(1, 0), link(0, 1000, 7, "甲路", 0, sign(600, 40)), link(1, 800, 7, "甲路", 0), link(2, 500, 7, "乙路", 0))),
            m(6, cat(n(1, 1), link(0, 4000, 7, "乙路", 0, camera(1000, 7, 60)), link(1, 300, 7, "丙路", 70, sign(100, 30)), link(2, 300, 7, "丙路", 0, sign(200, 33)), link(3, 9000, 0, "丁高速", 0, sign(8900, 120))))));
        check("没到限速牌时不显示", r.limit(0, 0, 900) == 0, r.limit(0, 0, 900));
        check("过了限速牌显示 40", r.limit(0, 0, 500) == 40, r.limit(0, 0, 500));
        check("同名道路下一段仍是 40", r.limit(0, 1, 100) == 40, r.limit(0, 1, 100));
        check("换了路就清掉", r.limit(0, 2, 100) == 0, r.limit(0, 2, 100));
        check("测速摄像头前 500 米显示 60", r.limit(1, 0, 1530) == 0 && r.limit(1, 0, 1400) == 60 && r.limit(1, 0, 900) == 60, r.limit(1, 0, 1400));
        check("过了测速点不再显示", r.limit(1, 0, 500) == 0, r.limit(1, 0, 500));
        check("道路自带限速优先", r.limit(1, 1, 50) == 70, r.limit(1, 1, 50));
        check("不合理的数值不要", r.limit(1, 2, 10) == 30, r.limit(1, 2, 10));
        check("高速上牌子管得更远", r.limit(1, 3, 100) == 120, r.limit(1, 3, 100));
        check("编号一致才认", r.matches(777, 0, 0, 900, "") && !r.matches(5, 0, 0, 900, "别的路") && r.matches(5, 0, 0, 900, "甲路") && !r.matches(777, 9, 0, 1, "甲路"), "");
        byte[] real = Files.readAllBytes(Paths.get(a[0])); Route q = Route.parse(real); check("真实路线文件能读", q.signs() > 5, q.signs() + " 处");
        int crash = 0, wrong = 0; Random x = new Random(5);
        for (int i = 0; i < 4000; i++) { byte[] b = i % 2 == 0 ? Arrays.copyOf(real, x.nextInt(real.length)) : real.clone(); if (i % 2 == 1) for (int k = 0; k < 5; k++) b[x.nextInt(b.length)] = (byte) x.nextInt(); try { Route z = Route.parse(b); for (int k = 0; k < 20; k++) { int v = z.limit(x.nextInt(12), x.nextInt(10), x.nextInt(500)); if (v != 0 && !Route.sane(v)) wrong++; } } catch (IllegalArgumentException e) { crash++; } }
        check("写到一半或损坏的文件不会出乱子", wrong == 0, "4000 次里拒绝 " + crash + " 次");
        // ---- 文字 ----
        Texts t = new Texts(Files.readAllBytes(Paths.get(a[1], "glyphs.bin")));
        check("去掉仪表显示不出的字", t.clean("夜曲🎵 \u3000（한）\n现场").equals("夜曲 （）现场") || t.clean("夜曲🎵 \u3000（한）\n现场").equals("夜曲 （） 现场"), t.clean("夜曲🎵 \u3000（한）\n现场"));
        check("短歌名一行", t.two("晴天", 28, 284).size() == 1, t.two("晴天", 28, 284));
        List<String> l = t.two("Somebody That I Used To Know", 28, 284); check("英文不从单词中间断", l.size() == 2 && l.get(0).equals("Somebody That I"), l);
        for (String s : new String[]{"这是一首名字特别特别特别特别特别特别特别特别特别长的歌", "Supercalifragilisticexpialidocious Supercalifragilistic", "A", "", "…………", "混合 mixed 文字 text 很长 very long 的歌名 title 现场版"}) for (String z : t.two(s, 28, 284)) check("每行都放得下", t.measure(z, 28) <= 284.5, z);
        check("最长文字也不超过仪表一条命令", Proto.text("MapNext", t.fit(String.join("", Collections.nCopies(80, "啊")), 1, 100000)).length <= 196, "");
        check("距离写法", String.join("", Nav.metres(87)).equals("87米") && String.join("", Nav.metres(456)).equals("450米") && String.join("", Nav.metres(1000)).equals("1.0公里") && String.join("", Nav.metres(99949)).equals("99.9公里") && String.join("", Nav.metres(120400)).equals("120公里"), "");
        check("时间写法", Nav.duration(20).equals("1 分钟") && Nav.duration(3600).equals("1 小时") && Nav.duration(5000).equals("1 小时 23 分"), Nav.duration(5000));
        Set<String> img = new HashSet<>(); for (java.io.File f : new java.io.File(a[1], "img").listFiles()) img.add(f.getName());
        boolean all = true; for (int i = 0; i < 80; i++) for (String s : new String[]{"W", "B"}) all &= img.contains("NavArrow_" + Nav.arrow(i) + s + "1.png"); check("每种转向都有对应箭头图片", all, "");
        parcels();
        track();
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad == 0 ? 0 : 1);
    }

    /** 按地图写出数据的顺序拼一条，再用 App 的读法读回来 */
    static void parcels() {
        for (int k = 0; k < 4; k++) {
            android.os.Parcel p = new android.os.Parcel();
            boolean lists = k != 1, avoid = k >= 2;
            p.writeLong(777); p.writeInt(1); p.writeString("x.TimeAndDist"); p.writeInt(1500); p.writeInt(12600);
            if (lists) { p.writeInt(2); for (int i = 0; i < 2; i++) item(p, "x.TimeAndDist", q -> { q.writeInt(5); q.writeInt(6); }); } else p.writeInt(-1);
            p.writeInt(lists ? 0 : -1); p.writeInt(4); p.writeInt(210); p.writeInt(3); p.writeInt(7); p.writeInt(2); p.writeInt(7); p.writeString("当前道路");
            for (int i = 0; i < 7; i++) p.writeInt(100 + i);
            if (avoid) { p.writeString("x.NotAvoid"); p.writeInt(1); p.writeInt(2); if (k == 3) { p.writeString("x.C2"); p.writeDouble(1); p.writeDouble(2); p.writeString("x.C3"); p.writeDouble(1); p.writeDouble(2); p.writeDouble(3); } else { p.writeString(null); p.writeString(null); } p.writeInt(9); p.writeByte((byte) 1); } else p.writeString(null);
            p.writeInt(0);
            p.writeInt(2); for (int i = 0; i < 2; i++) { final int j = i; item(p, "x.Cross", q -> { q.writeLong(777); q.writeInt(j); q.writeInt(2); q.writeInt(0); q.writeInt(3 + j); q.writeInt(0); q.writeString("路口路" + j); q.writeInt(450); for (int z = 0; z < 7; z++) q.writeInt(z); }); }
            p.writeInt(1);
            if (k == 1) p.writeInt(-1); else { p.writeInt(1); item(p, "x.Panel", q -> { q.writeInt(2); q.writeString("x.TimeAndDist"); q.writeInt(60); q.writeInt(330); q.writeString("下一条路"); q.writeInt(1); q.writeInt(2); q.writeInt(0); }); }
            p.writeString("门"); p.writeString(null); p.writeInt(0); p.setDataPosition(0);
            NavParcel r = NavParcel.read(p); Nav n = r.nav;
            boolean ok = r.path == 777 && n.done == 103 && r.linkRemain == 210 && r.segment == 3 && r.link == 7 && n.remain == 12600 && n.seconds == 1500 && n.road.equals("当前道路") && (k == 1 ? n.turn == 3 && n.distance == 450 && n.next.equals("路口路0") : n.turn == 2 && n.distance == 330 && n.next.equals("下一条路"));
            check("地图数据解析 " + (k + 1), ok, n.turn + " " + n.distance + " " + n.next);
        }
    }
    static Nav leg(int done, int distance, int remain, int seconds) { Nav n = new Nav(); n.done = done; n.distance = distance; n.remain = remain; n.seconds = seconds; n.turn = 3; n.limit = 60; n.road = "甲路"; n.next = "乙路"; return n; }
    /** 进度条，以及地图在屏幕上（数据停住）时按车速推算 */
    static void track() {
        Nav z = leg(0, 1, 10000, 1), h = leg(5000, 1, 5000, 1), e = leg(10000, 0, 0, 0);
        check("进度条起点、中点、终点都在线内", z.markX() == 958 && h.markX() == 1071 && e.markX() + e.markRect()[2] == 1208, z.markX() + " " + h.markX() + " " + e.markX());
        boolean ok = true; int was = 0; for (int i = 0; i <= 10000; i++) { Nav n = leg(i, 0, 10000 - i, 0); int[] b = n.barRect(), k = n.markRect(); ok &= k[0] >= was && b[2] > 0 && b[0] + b[2] == k[0] + 12; was = k[0]; } check("箭头只往右走，蓝线正好接到箭头", ok, "");
        NavTrack t = new NavTrack(); Nav n = t.next(leg(1000, 2000, 9000, 900), "a", false, 60, 0);
        check("地图在后台：原样显示", !n.estimated && !n.passed && n.distance == 2000 && n.limit == 60 && n.remainText().startsWith("剩余 "), "");
        n = t.next(leg(1000, 2000, 9000, 900), "a", false, 60, 1000); check("在后台时数据没变也不推算", !n.estimated && n.distance == 2000, n.distance);
        n = t.next(leg(1000, 2000, 9000, 900), "a", true, 0, 2000); check("切到前台、车没动：照旧显示", !n.estimated && n.distance == 2000, n.distance);
        for (int i = 3; i <= 62; i++) n = t.next(leg(1000, 2000, 9000, 900), "a", true, 60, i * 1000L);
        check("前台按 60 公里/小时走 1 分钟约 1000 米", Math.abs(n.remain - 8000) < 5 && Math.abs(n.done - 2000) < 5 && Math.abs(n.distance - 1000) < 5 && Math.abs(n.seconds - 800) < 3 && n.estimated && !n.passed && n.limit == 0, n.remain + " " + n.done + " " + n.distance);
        check("推算时写“约”", n.remainText().startsWith("剩余约 8.0 公里"), n.remainText()); check("已走加剩余不变", n.done + n.remain == 10000, n.done + n.remain);
        int left = 0; for (int i = 63; !n.passed && i < 200; i++) { left = n.distance; n = t.next(leg(1000, 2000, 9000, 900), "a", true, 60, i * 1000L); }
        check("到路口前就不再给转向", n.passed && left > 100 && left < 200 && n.distanceText()[0].equals("--") && n.nextText().equals("以车机地图为准") && n.road.isEmpty(), left);
        n = t.next(leg(2900, 700, 7100, 700), "b", true, 60, 300000); check("前台也给了新数据就用新的", !n.estimated && !n.passed && n.distance == 700, n.distance);
        n = t.next(leg(3000, 600, 7000, 690), "c", false, 60, 301000); check("回到后台马上恢复准确值", !n.estimated && n.distance == 600 && n.road.equals("甲路"), n.distance);
        t.clear(); n = t.next(leg(1000, 2000, 9000, 900), "a", true, 0, 400000); check("App 刚启动时地图就在前台：不给转向", n.passed && n.estimated && n.remain == 9000, "");
        t.clear(); t.next(leg(1000, 2000, 9000, 900), "a", false, 0, 0); for (int i = 1; i < 8; i++) n = t.next(leg(1000, 2000, 9000, 900), "a", true, -1, i * 1000L); check("不知道车速超过 5 秒：不给转向", n.passed, "");
        t.clear(); t.next(leg(0, 2000, 9000, 900), "a", false, 0, 0); n = t.next(leg(0, 500, 6000, 600), "b", false, 0, 1000); check("地图不给已走路程时自己算", n.done == 3000, n.done);
        n = t.next(leg(0, 500, 6000, 600), "b", true, 200, 3600000); check("隔很久没跑也不会一下跳很远", n.remain > 5400, n.remain);
        for (int i = 0; i < 4000; i++) n = t.next(leg(0, 500, 6000, 600), "b", true, 200, 3600000 + i * 10000L); check("推算到底也不会变负", n.remain == 0 && n.distance == 0 && n.markX() + 24 <= 1208, n.remain);
        n = leg(0, 432, 9000, 900); n.estimated = true; check("推算的距离只精确到 50 米", n.distanceText()[0].equals("450"), n.distanceText()[0]);
    }
    interface W { void to(android.os.Parcel p); }
    static void item(android.os.Parcel p, String cls, W w) { p.writeInt(4); int at = p.dataPosition(); p.writeInt(-1); int from = p.dataPosition(); p.writeString(cls); w.to(p); int end = p.dataPosition(); p.setDataPosition(at); p.writeInt(end - from); p.setDataPosition(end); }
}
