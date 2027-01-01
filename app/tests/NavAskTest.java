package com.sgmwstarlight.starcluster;

import java.util.*;

/** 第三方高德地图导航：车友照片里的真实数据、两个地图同时在、主动请求和答复、地图不出声时的推算。没有参数 */
public class NavAskTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    static Map<String, Object> map(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }
    /** 2026-12-30 车友照片，安卓 9 原厂地图；路名换成示例 */
    static final String PHOTO = "{\"CUR_ROAD_NAME\":\"示例路\",\"CUR_ROAD_SPEED\":60,\"CUR_SEG_NUM\":4,\"CUR_SPEED\":31,\"ICON\":3,\"NEW_ICON\":3,\"NEXT_NEXT_TURN_ICON\":-1,\"NEXT_ROAD_NAME\":\"示例二路\",\"NEXT_SEG_REMAIN_DIS\":-1,\"NEXT_SEG_REMAIN_TIME\":-1,\"ROAD_TYPE\":7,\"ROUTE_ALL_DIS\":1999,\"ROUTE_ALL_TIME\":240,\"ROUTE_REMAIN_DIS\":1547,\"ROUTE_REMAIN_TIME\":212,\"SEG_REMAIN_DIS\":80,\"SEG_REMAIN_TIME\":6,\"TRAFFIC_LIGHT_NUM\":4,\"TYPE\":-1}";
    static Map<String, Object> photo() { return map("DATA_JSON", PHOTO, "KEY_TYPE", 10001); }
    static Map<String, Object> packed(int state) { return map("DATA_JSON", "{\"EXTRA_CROSS_MAP\":0,\"EXTRA_STATE\":" + state + "}", "KEY_TYPE", 10019); }
    static Map<String, Object> state(int s) { return map("KEY_TYPE", 10019, "EXTRA_STATE", s, "EXTRA_STATUS_DETAILS", -1); }
    static Map<String, Object> amap(int remain, int next) { return map("KEY_TYPE", 10001, "TYPE", 0, "ICON", 2, "NEW_ICON", 2, "ROUTE_REMAIN_DIS", remain, "SEG_REMAIN_DIS", next, "ROUTE_REMAIN_TIME", 600, "LIMITED_SPEED", -1, "CUR_ROAD_NAME", "甲路", "NEXT_ROAD_NAME", "乙路", "SAPA_NAME", "null"); }

    public static void main(String[] a) {
        NavCast c = new NavCast(); c.take(photo(), 0); Nav n = c.nav(100);
        check("照片里的数据读全", n != null && n.turn == 3 && n.remain == 1547 && n.distance == 80 && n.done == 452 && n.seconds == 212 && n.road.equals("示例路") && n.next.equals("示例二路"), n == null ? "没有" : n.remain);
        check("原厂地图的道路限速", n != null && n.limit == 60, n == null ? "" : n.limit);
        c.take(packed(4), 500); check("地图进后台不算结束", c.nav(600) != null, "");
        c.take(packed(9), 700); check("导航结束就收起", c.nav(800) == null, "");

        c = new NavCast(); c.take(amap(5000, 300), 0); n = c.nav(100); check("高德分开放的数据，限速 -1 是不知道", n != null && n.turn == 2 && n.limit == 0, "");
        c.take(packed(9), 200); c.take(packed(2), 300); check("原厂地图说结束，不影响高德的导航", c.nav(400) != null && c.nav(400).remain == 5000, "");
        c.take(photo(), 500); check("两个都在发，不来回跳", c.nav(600).remain == 5000, c.nav(600).remain);
        c.take(amap(4990, 290), 1000); c.take(photo(), 1100); check("继续用原来那个", c.nav(1200).remain == 4990, c.nav(1200).remain);
        c.take(photo(), 7000); check("它停了 6 秒，另一个还在发，换过去", c.nav(7100).remain == 1547, c.nav(7100).remain);
        c.take(state(9), 7200); check("高德结束，原厂的还在", c.nav(7300) != null && c.nav(7300).remain == 1547, "");

        // 主动请求的答复
        c = new NavCast(); c.asked(0); c.take(amap(1500, 80), 200); check("头一次答复可能是上次导航留下的，先不显示", c.nav(300) == null, "");
        c.asked(10000); c.take(amap(1500, 80), 10100); c.asked(20000); c.take(amap(1500, 80), 20100); check("一直是同样的内容，不显示", c.nav(20200) == null, "");
        c.asked(30000); c.take(amap(1420, 0), 30100); check("内容变了，说明真的在导航", c.nav(30200) != null && c.nav(30200).remain == 1420, "");
        c.asked(33000); c.take(amap(1420, 0), 33100); check("等红灯时答复不变，继续显示", c.nav(33200) != null, "");
        check("一直不变也不会永远挂着", c.nav(30100 + 180001) == null, "");
        c = new NavCast(); c.asked(0); c.take(amap(1500, 80), 100); c.take(amap(1500, 80), 3000); check("地图自己又发了一条，算数", c.nav(3100) != null, "");
        c.take(state(9), 4000); c.asked(5000); c.take(amap(1500, 80), 5100); check("结束以后又被答复旧内容，不再冒出来", c.nav(5200) == null, "");
        c.asked(15000); c.take(amap(1490, 70), 15100); check("旧内容稍有不同也先不信", c.nav(15200) == null, "");
        c = new NavCast(); c.take(state(8), 0); c.asked(1000); c.take(amap(900, 50), 1100); check("地图说过导航开始，答复直接用", c.nav(1200) != null, "");

        // 什么时候问
        NavAsk k = new NavAsk(); int times = 0; for (long t = 0; t < 600000; t += 1000) if (k.due(false, false, false, false, t)) times++; check("没开地图、也不在地图页：从不打扰", times == 0, times);
        k = new NavAsk(); times = 0; for (long t = 0; t < 600000; t += 1000) if (k.due(false, false, true, false, t)) times++; check("停在地图页：问 6 次就停", times == 6, times);
        k.due(false, false, false, false, 600000); check("再翻到地图页，重新问", k.due(false, false, true, false, 640000) && k.look(), "");
        k = new NavAsk(); times = 0; for (long t = 0; t < 60000; t += 1000) if (k.due(true, true, true, true, t)) times++; check("导航正常更新时不问", times == 0, times);
        k = new NavAsk(); times = 0; for (long t = 0; t < 60000; t += 1000) if (k.due(false, true, true, true, t)) times++; check("在导航但不出声：3 秒问一次", times == 20, times);
        k = new NavAsk(); times = 0; for (long t = 0; t < 3600000; t += 1000) if (k.due(false, false, false, true, t)) times++; check("地图开着、没导航：先勤后疏，一小时不到 80 次", times > 50 && times < 80, times);

        // 不出声时按车速推算（NavFeed 里的用法：同一条数据就推算）
        NavTrack tr = new NavTrack(); c = new NavCast(); c.take(amap(5000, 600), 0); String mark = ""; Nav g = null;
        for (long t = 0; t <= 20000; t += 1000) { String m = c.mark(); g = tr.next(c.nav(t), m, m.equals(mark), 36, t); mark = m; }
        check("20 秒没有新消息，车速 36，推算走了 200 米", Math.abs(g.distance - 400) <= 1 && Math.abs(g.remain - 4800) <= 1 && g.estimated && !g.passed, g.distance + " " + g.remain);
        c.take(amap(4790, 390), 20500); String m = c.mark(); g = tr.next(c.nav(21000), m, m.equals(mark), 36, 21000); check("来了新消息，立刻以它为准", g.distance == 390 && !g.estimated, g.distance);
        String r = c.report(30000); check("诊断写明是哪种地图、多久以前", r.contains("高德地图 10001（2 条，9 秒前）"), r.substring(0, Math.min(60, r.length())).replace('\n', ' '));
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
}
