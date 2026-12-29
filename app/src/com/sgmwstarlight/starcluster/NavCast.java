package com.sgmwstarlight.starcluster;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 地图导航时对外广播的信息（AUTONAVI_STANDARD_BROADCAST_SEND）。安卓 9 的车机用它。只旁听，不控制导航。不依赖安卓。
 * 高德地图车机版把每一项分开放；安卓 9 五菱星光的原厂地图把全部内容装在一段叫 DATA_JSON 的文字里。两种都认。
 */
final class NavCast {
    static final String ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND";
    private static final int GUIDE = 10001, STATE = 10019;
    /** 这么久没有新消息就不再显示：地图可能已经被关掉，来不及说“导航结束”。等红灯时有的地图不发消息，所以留得长一些 */
    private static final long OLD_MS = 180000;
    private Nav nav;
    private long at;
    /** 地图说导航开始了，但还没收到路线信息 */
    private boolean started;
    /** 这次导航见过的最长剩余路程；地图不给全程长度时用来算进度 */
    private int whole;
    /** 收到过的广播，按种类各留最后一条，给“导航诊断”看 */
    private final Map<String, String> last = new TreeMap<>();
    private final Map<String, Integer> times = new HashMap<>();

    synchronized void take(Map<String, Object> extras, long now) {
        Map<String, Object> f = open(extras);
        int kind = number(f, "KEY_TYPE", -1), state = number(f, "EXTRA_STATE", number(f, "STATE", -1));
        note(kind, extras);
        boolean route = f.containsKey(plain("ROUTE_REMAIN_DIS")) || f.containsKey(plain("ROUTE_REMAIN_DIS_AUTO"));
        if (kind == STATE || kind != GUIDE && !route && state >= 0) {
            if (state == 2 || state == 9 || state == 12) clear();   // 退出地图、导航结束、模拟导航结束
            else if (state == 8 || state == 10) { started = true; at = now; }
            return;
        }
        if (kind != GUIDE && (kind >= 0 || !route)) return;
        int turn = number(f, "NEW_ICON", 0), remain = metres(f, "ROUTE_REMAIN_DIS");
        if (turn == 0) turn = number(f, "ICON", 0);
        if (remain < 0 || remain > 20000000 || (turn == 0 || remain == 0) && (number(f, "TYPE", 0) == 2 || turn == remain)) return;   // 2 是没有目的地的巡航
        Nav n = new Nav();
        n.turn = turn > 10000 ? 11 : turn;                    // 五位数的都是环岛的细分
        n.remain = remain;
        n.distance = Math.max(0, Math.min(metres(f, "SEG_REMAIN_DIS"), remain));
        n.seconds = Math.max(0, seconds(f, "ROUTE_REMAIN_TIME"));
        int limit = number(f, "LIMITED_SPEED", 0);
        n.limit = limit > 0 && limit <= 120 ? limit : 0;
        n.road = words(f, "CUR_ROAD_NAME");
        n.next = words(f, "NEXT_ROAD_NAME");
        whole = Math.max(whole, remain);
        n.done = Math.max(0, Math.max(number(f, "ROUTE_ALL_DIS", 0), whole) - remain);
        nav = n;
        at = now;
    }
    /** 正在进行的导航；没有就是 null */
    synchronized Nav nav(long now) { if ((nav != null || started) && now - at > OLD_MS) clear(); return nav; }
    synchronized boolean started() { return started && nav == null; }
    synchronized void clear() { nav = null; whole = 0; started = false; }

    // ---- 诊断 ----
    private void note(int kind, Map<String, Object> f) {
        String k = kind < 0 ? "未注明种类" : "" + kind;
        if (last.size() >= 40 && !last.containsKey(k)) return;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Object> e : new TreeMap<>(f).entrySet()) b.append(b.length() > 0 ? "，" : "").append(e.getKey()).append('=').append(e.getValue());
        last.put(k, b.length() > 1200 ? b.substring(0, 1200) + "……" : b.toString());
        Integer n = times.get(k);
        times.put(k, n == null ? 1 : n + 1);
    }
    synchronized String report() {
        if (last.isEmpty()) return "没有收到过导航广播";
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : last.entrySet()) b.append(b.length() > 0 ? "\n\n" : "").append(e.getKey()).append("（").append(times.get(e.getKey())).append(" 条）\n").append(e.getValue());
        return b.toString();
    }

    // ---- 取值 ----
    /** 不同地图的写法不一样：ROUTE_REMAIN_DIS、routeRemainDis 都算同一项 */
    private static String plain(String k) { return k.replace("_", "").toUpperCase(Locale.ROOT); }
    private static final Pattern PAIR = Pattern.compile("\"((?:[^\"\\\\]++|\\\\.)*+)\"\\s*+:\\s*+(?:\"((?:[^\"\\\\]++|\\\\.)*+)\"|(-?[0-9][0-9.eE+-]*+|true|false))");   // “++”“*+”不能去掉：否则几千字的内容会让 Java 堆栈溢出、App 闪退
    private static Map<String, Object> open(Map<String, Object> extras) {
        Map<String, Object> f = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : extras.entrySet()) if (e.getValue() != null) f.put(plain(e.getKey()), e.getValue());
        for (Object v : extras.values()) if (v instanceof String) json((String) v, f, 0);
        return f;
    }
    /** 把一段 JSON 里的每一项摊平，不管套了几层；先出现的算数 */
    private static void json(String s, Map<String, Object> f, int depth) {
        s = s.trim();
        if (depth > 3 || s.length() > 200000 || !s.startsWith("{") && !s.startsWith("[")) return;
        Matcher m = PAIR.matcher(s);
        while (m.find()) {
            String k = plain(bare(m.group(1))), v = m.group(2) != null ? bare(m.group(2)) : m.group(3);
            if (!f.containsKey(k)) f.put(k, v);
            if (m.group(2) != null) json(v, f, depth + 1);
        }
    }
    private static String bare(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { b.append(c); continue; }
            c = s.charAt(++i);
            if (c == 'u' && i + 4 < s.length() && s.substring(i + 1, i + 5).matches("[0-9a-fA-F]{4}")) { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
            else b.append(c == 'n' || c == 't' || c == 'r' || c == 'b' || c == 'f' ? ' ' : c);
        }
        return b.toString();
    }
    /** 不同版本的地图给的类型不一样，有整数也有文字 */
    private static int number(Map<String, Object> f, String k, int none) {
        Object v = f.get(plain(k));
        if (v instanceof Number) return ((Number) v).intValue();
        try { return v == null ? none : (int) Double.parseDouble(v.toString().trim()); } catch (NumberFormatException e) { return none; }
    }
    private static String words(Map<String, Object> f, String k) { Object v = f.get(plain(k)); return v == null || v.toString().equals("null") ? "" : v.toString().trim(); }
    private static final Pattern LONG = Pattern.compile("([0-9.]+)\\s*(公里|千米|km|KM|米|m|M)"), TIME = Pattern.compile("([0-9]+)\\s*(天|小时|分|秒)");
    /** 多少米；有的版本只给“1.2公里”这样的文字。没有就是 -1 */
    private static int metres(Map<String, Object> f, String k) {
        int n = number(f, k, -1);
        if (n >= 0) return n;
        Matcher m = LONG.matcher(words(f, k + "_AUTO"));
        try { return !m.find() ? -1 : (int) Math.round(Double.parseDouble(m.group(1)) * (m.group(2).equals("米") || m.group(2).equalsIgnoreCase("m") ? 1 : 1000)); } catch (NumberFormatException e) { return -1; }
    }
    private static int seconds(Map<String, Object> f, String k) {
        int n = number(f, k, -1);
        if (n >= 0) return n;
        Matcher m = TIME.matcher(words(f, k + "_AUTO"));
        for (n = 0; m.find() && m.group(1).length() < 6; ) n += Integer.parseInt(m.group(1)) * (m.group(2).equals("天") ? 86400 : m.group(2).equals("小时") ? 3600 : m.group(2).equals("分") ? 60 : 1);
        return n;
    }
}
