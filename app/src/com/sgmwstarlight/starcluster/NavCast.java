package com.sgmwstarlight.starcluster;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 地图导航时对外广播的信息（AUTONAVI_STANDARD_BROADCAST_SEND）。安卓 9 的车机用它。不控制导航。不依赖安卓。
 * 高德地图车机版把每一项分开放；安卓 9 五菱星光的原厂地图把全部内容装在一段叫 DATA_JSON 的文字里。两种都认。
 */
final class NavCast {
    static final String ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND";
    private static final int GUIDE = 10001, STATE = 10019;
    /** 这么久没有新消息就不再显示：地图可能已经被关掉，来不及说“导航结束”。等红灯时有的地图不发消息，所以留得长一些 */
    private static final long OLD_MS = 180000;
    /** 主动问地图以后，这么久之内收到的算是“答复”：可能是上一次导航留下的旧内容，不能直接当真 */
    private static final long REPLY_MS = 1500;
    /** 一种地图的导航。原厂地图（打包）和高德地图（分开放）各记各的：一个说“导航结束”，不能把另一个的收掉 */
    private static final class Source {
        Nav nav;
        long at, heard = Long.MIN_VALUE / 2;
        /** 地图说导航开始了，但还没收到路线信息 */
        boolean started;
        /** 只是答复里的内容，还没证实正在导航 */
        boolean doubt;
        /** 这次导航见过的最长剩余路程；地图不给全程长度时用来算进度 */
        int whole, marks;
        String was = "";
        void clear() { nav = null; whole = 0; started = doubt = false; }
        boolean shown() { return nav != null && !doubt; }
    }
    private final Source packed = new Source(), open = new Source();
    private Source now = open;
    private long asked = Long.MIN_VALUE / 2;
    /** 收到过的广播，按格式和种类各留最后一条，给“导航诊断”看 */
    private final Map<String, String> last = new TreeMap<>();
    private final Map<String, Integer> times = new HashMap<>();
    private final Map<String, Long> when = new HashMap<>();
    /** 最近的状态变化：时刻和内容 */
    private final java.util.ArrayDeque<Object[]> states = new java.util.ArrayDeque<>();

    synchronized void take(Map<String, Object> extras, long t) {
        Map<String, Object> f = open(extras);
        int kind = number(f, "KEY_TYPE", -1), state = number(f, "EXTRA_STATE", number(f, "STATE", -1));
        boolean route = f.containsKey(plain("ROUTE_REMAIN_DIS")) || f.containsKey(plain("ROUTE_REMAIN_DIS_AUTO")), box = boxed(extras);
        Source s = box ? packed : open;
        s.heard = t;
        note(box, kind, extras, t);
        if (kind == STATE || kind != GUIDE && !route && state >= 0) {
            states.add(new Object[]{t, (box ? "原厂 " : "高德 ") + state});
            if (states.size() > 12) states.poll();
            if (state == 2 || state == 9 || state == 12) s.clear();   // 退出地图、导航结束、模拟导航结束
            else if (state == 8 || state == 10) { s.started = true; s.at = t; }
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
        n.limit = limit(f);
        n.road = words(f, "CUR_ROAD_NAME");
        n.next = words(f, "NEXT_ROAD_NAME");
        String is = remain + "/" + n.distance + "/" + turn + "/" + n.next;
        boolean reply = !box && t - asked < REPLY_MS, same = is.equals(s.was);
        if (reply && same) return;                            // 问一次答一次同样的内容：车没动，或者导航早就结束了
        s.doubt = reply && !s.shown() && !s.started && (s.nav == null || s.was.isEmpty());   // 头一次答复先记下，内容变了或者地图自己又发了才显示
        s.was = is;
        s.whole = Math.max(s.whole, remain);
        n.done = Math.max(0, Math.max(number(f, "ROUTE_ALL_DIS", 0), s.whole) - remain);
        s.nav = n;
        s.at = t;
        s.marks++;
    }
    /** 正在进行的导航；没有就是 null */
    synchronized Nav nav(long t) {
        for (Source s : new Source[]{packed, open}) if ((s.nav != null || s.started) && t - s.at > OLD_MS) s.clear();
        Source other = now == open ? packed : open;
        // 两个地图都在导航时认定一个，不来回跳；它停了一会儿、另一个还在更新，才换过去
        if (other.shown() && (!now.shown() || t - now.at > 5000 && t - other.at < 2000)) now = other;
        return now.shown() ? now.nav : null;
    }
    synchronized boolean started() { return !packed.shown() && !open.shown() && (packed.started || open.started); }
    synchronized void clear() { packed.clear(); open.clear(); }
    /** 正在用的这条数据是多久以前的、是第几条 */
    synchronized long age(long t) { return t - now.at; }
    synchronized String mark() { return (now == open ? "o" : "p") + now.marks; }
    synchronized boolean boxed() { return now == packed; }
    /** 刚刚问过高德地图 */
    synchronized void asked(long t) { asked = t; }
    /** 高德地图十分钟内发过广播：它正开着，可以放心问，不会把没开的地图叫起来 */
    synchronized boolean awake(long t) { return t - open.heard < 600000; }

    // ---- 诊断 ----
    private void note(boolean box, int kind, Map<String, Object> f, long t) {
        String k = (box ? "原厂地图 " : "高德地图 ") + (kind < 0 ? "未注明种类" : "" + kind);
        if (last.size() >= 40 && !last.containsKey(k)) return;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Object> e : new TreeMap<>(f).entrySet()) b.append(b.length() > 0 ? "，" : "").append(e.getKey()).append('=').append(e.getValue());
        last.put(k, b.length() > 1200 ? b.substring(0, 1200) + "……" : b.toString());
        Integer n = times.get(k);
        times.put(k, n == null ? 1 : n + 1);
        when.put(k, t);
    }
    private static String ago(long ms) { long s = Math.max(0, ms / 1000); return s < 60 ? s + " 秒前" : s / 60 + " 分 " + s % 60 + " 秒前"; }
    synchronized String report(long t) {
        if (last.isEmpty()) return "没有收到过导航广播";
        StringBuilder b = new StringBuilder("状态变化：");
        for (Object[] s : states) b.append(s[1]).append("（").append(ago(t - (Long) s[0])).append("） ");
        if (states.isEmpty()) b.append("无");
        for (Map.Entry<String, String> e : last.entrySet()) b.append("\n\n").append(e.getKey()).append("（").append(times.get(e.getKey())).append(" 条，").append(ago(t - when.get(e.getKey()))).append("）\n").append(e.getValue());
        return b.toString();
    }

    /** 路线或状态是不是装在一段文字里（原厂地图），而不是一项一项分开放（高德地图车机版） */
    private static boolean boxed(Map<String, Object> extras) {
        boolean text = false;
        for (Map.Entry<String, Object> e : extras.entrySet()) {
            String k = plain(e.getKey());
            if (k.startsWith("ROUTEREMAIN") || k.equals("EXTRASTATE") || k.equals("STATE") || k.equals("ICON") || k.equals("NEWICON")) return false;
            if (e.getValue() instanceof String && ((String) e.getValue()).trim().startsWith("{") && !k.startsWith("EXTRA")) text = true;
        }
        return text;
    }
    /** 道路限速。高德地图叫 LIMITED_SPEED；安卓 9 的原厂地图没有这一项，道路限速放在 CUR_ROAD_SPEED（车速是另一项 CUR_SPEED） */
    private static int limit(Map<String, Object> f) {
        for (String k : new String[]{"LIMITED_SPEED", "CUR_ROAD_SPEED"}) { int v = number(f, k, 0); if (v >= 5 && v <= 120 && v % 5 == 0) return v; }
        return 0;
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
