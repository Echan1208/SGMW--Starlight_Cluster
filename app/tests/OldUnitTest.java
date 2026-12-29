package com.sgmwstarlight.starcluster;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 安卓 9 老车机：原厂地图把导航内容打包在 DATA_JSON 里的广播、字段写法不同的广播；选的颜色和底色一样时的处理。参数：assets目录 */
public class OldUnitTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    static Map<String, Object> map(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }
    static String read(String dir, String f) throws Exception { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        NavCast c = new NavCast();
        check("还没收到过", c.report().startsWith("没有收到过") && !c.started(), "");
        c.take(map("DATA_JSON", "{\"EXTRA_STATE\":8}"), 0); check("打包的“开始导航”", c.started() && c.nav(1000) == null, "");
        String j = "{\"KEY_TYPE\":10001,\"TYPE\":0,\"NEW_ICON\":2,\"ROUTE_REMAIN_DIS\":12400,\"SEG_REMAIN_DIS\":350,\"ROUTE_REMAIN_TIME\":1260,\"ROUTE_ALL_DIS\":20000,\"LIMITED_SPEED\":60,\"CUR_ROAD_NAME\":\"\\u67f3\\u5de5大道\",\"NEXT_ROAD_NAME\":\"桂中\\/大道\"}";
        c.take(map("DATA_JSON", j), 2000); Nav n = c.nav(2000);
        check("打包的导航信息读全", n != null && n.turn == 2 && n.remain == 12400 && n.distance == 350 && n.seconds == 1260 && n.limit == 60 && n.done == 7600 && n.road.equals("柳工大道") && n.next.equals("桂中/大道"), n == null ? "没有" : n.road + " " + n.next);
        check("有了导航信息就不算等待", !c.started(), "");
        c.take(map("DATA_JSON", "{\"KEY_TYPE\":13011,\"SEG\":[{\"ROUTE_REMAIN_DIS\":1}]}"), 2500); check("别的种类里同名的字段不当导航信息", c.nav(2500).remain == 12400, c.nav(2500).remain);
        c.take(map("DATA_JSON", "{\"EXTRA_STATE\":9}"), 3000); check("打包的“结束导航”", c.nav(3000) == null && !c.started(), "");
        c.take(map("DATA_JSON", "{\"code\":0,\"data\":{\"newIcon\":\"4\",\"routeRemainDis\":\"900\",\"segRemainDis\":\"120\",\"routeRemainTime\":\"95.0\",\"nextRoadName\":\"迎宾路\"}}"), 4000); n = c.nav(4000);
        check("多套一层、换一种字段写法、没写种类", n != null && n.turn == 4 && n.remain == 900 && n.distance == 120 && n.seconds == 95 && n.next.equals("迎宾路"), n == null ? "没有" : n.next);
        c.clear();
        c.take(map("DATA_JSON", "{\"data\":\"{\\\"KEY_TYPE\\\":10001,\\\"ICON\\\":3,\\\"ROUTE_REMAIN_DIS\\\":700}\"}"), 5000); n = c.nav(5000); check("文字里面又是一段打包的", n != null && n.turn == 3 && n.remain == 700, "");
        c.clear();
        c.take(map("KEY_TYPE", 10001, "ICON", 2, "ROUTE_REMAIN_DIS_AUTO", "1.2公里", "SEG_REMAIN_DIS_AUTO", "300米", "ROUTE_REMAIN_TIME_AUTO", "1小时5分钟"), 6000); n = c.nav(6000);
        check("只给文字的路程和时间", n != null && n.remain == 1200 && n.distance == 300 && n.seconds == 3900, n == null ? "没有" : n.remain + " " + n.distance + " " + n.seconds);
        check("等红灯两分钟没有新消息，继续显示", c.nav(6000 + 120000) != null, "");
        check("三分钟没有新消息就收起", c.nav(6000 + 180001) == null, "");
        c.take(map("DATA_JSON", "{\"EXTRA_STATE\":8}"), 300000); c.nav(300000 + 180001); check("只说开始却一直没有信息，不会一直等", !c.started(), "");
        c.take(map("KEY_TYPE", 10001, "TYPE", 2, "ICON", 0, "ROUTE_REMAIN_DIS", 0), 500000); check("巡航不算导航", c.nav(500000) == null, "");
        c.take(map("DATA_JSON", "{{{[[\"\\u12"), 500000); c.take(map("DATA_JSON", null, "X", new int[3]), 500000); c.take(new HashMap<>(), 500000);
        StringBuilder big = new StringBuilder("{"); for (int i = 0; i < 9000; i++) big.append("\"K").append(i).append("\":\"\\\"").append(i).append("\","); long t0 = System.nanoTime(); c.take(map("DATA_JSON", big + "\"E\":1}"), 500000); long ms = (System.nanoTime() - t0) / 1000000;
        check("残缺的、空的、特别长的都不出错", c.nav(500000) == null && ms < 1500, ms + " 毫秒");
        String r = c.report(); check("诊断里有每种广播的次数和内容", r.contains("10001（") && r.contains("13011（1 条）") && r.contains("未注明种类（") && r.length() < 8000, r.length() + " 字");

        // ---- 颜色 ----
        Layout l = Layout.parse(read(a[0], "layout.tsv")); l.parseScenes(read(a[0], "scenes.tsv"));
        Layout.Item v = l.byName.get("Speed_dat"); l.setColor(v, "#FFFFFF");
        check("白色车速：夜间照旧，白天换成本来的深色", l.color(v, true).equals("#FFFFFF") && !l.color(v, false).equals("#FFFFFF"), l.color(v, true) + " " + l.color(v, false));
        l.night = true; String cn = new String(all(l), StandardCharsets.UTF_8); l.night = false; String cd = new String(all(l), StandardCharsets.UTF_8);
        check("发给仪表的也跟着昼夜换", cn.toUpperCase().contains("FFFFFF") && !cn.equals(cd), "");
        for (String k : new String[]{"#8D939C", "#FF6A00", "#FFC400", "#34C46A", "#3E8BFF", "#FF5A52"}) { l.setColor(v, k); check("别的颜色昼夜都照用 " + k, l.color(v, true).equals(k) && l.color(v, false).equals(k), ""); }
        l.setColor(v, null); check("没改过的不受影响", l.color(v, true).equals(l.byName.get("Speed_dat").nightColor == null ? v.color : v.nightColor), l.color(v, true) + " " + l.color(v, false));
        for (int k : new int[]{3000, 60000}) {                               // 地图把整条路线的坐标也放进来时，内容有几万字：0.1.2 会闪退
            char[] z = new char[k]; java.util.Arrays.fill(z, 'x'); Map<String, Object> m = new LinkedHashMap<>(); m.put("KEY_TYPE", 10001); m.put("DATA_JSON", "{\"POLY\":\"" + new String(z) + "\\\"\",\"ROUTE_REMAIN_DIS\":1200,\"NEW_ICON\":2,\"SEG_REMAIN_DIS\":30}");
            NavCast q = new NavCast(); boolean fine; try { q.take(m, 1000); fine = q.nav(1000) != null && q.nav(1000).remain == 1200; } catch (StackOverflowError e) { fine = false; } check("很长的内容 " + k + " 字", fine, "");
        }
        l.setColor(v, "#FFFFFF"); check("白色只适合夜间，不跟着每 3 秒重发", l.oneSided().contains("Speed_dat/c"), l.oneSided()); l.setColor(v, "#FF6A00"); check("橙色昼夜都行，照常重发", l.oneSided().isEmpty(), l.oneSided());
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
    static byte[] all(Layout l) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); for (Map.Entry<String, byte[]> e : l.commands(l.byName.get("Speed_dat"), false).entrySet()) if (e.getKey().equals("Speed_dat/c")) o.writeBytes(e.getValue()); return o.toByteArray(); }
}
