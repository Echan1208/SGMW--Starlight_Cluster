package com.sgmwstarlight.starcluster;

import java.util.Locale;

/** 一次导航的当前状态。不依赖安卓。 */
final class Nav {
    /** 道路限速，0 表示不知道 */
    int limit;
    /** 高德的转向编号 */
    int turn;
    /** 离下一个路口多远（米）、全程还剩多远（米）和多久（秒） */
    int distance, remain, seconds;
    /** 已经走了多远（米） */
    int done;
    /** 按车速推算出来的；passed 表示推算到路口附近，转向不能再用 */
    boolean estimated, passed;
    String road = "", next = "";

    /** 仪表里有的箭头图片：NavArrow_名字 + W（夜间）或 B（白天）+ 1 */
    static String arrow(int turn) {
        switch (turn) {
            case 2: return "left";
            case 3: return "right";
            case 4: case 65: return "leftfront";       // 65 靠左、66 靠右
            case 5: case 66: return "rightfront";
            case 6: return "leftback";
            case 7: return "rightback";
            case 8: case 19: return "uturn";
            case 10: case 15: return "arrive";
            case 11: case 12: case 17: case 18: case 21: case 22: case 23: case 24: case 25: case 26: case 27: case 28: return "roundabout";
            default: return "straight";
        }
    }
    /** 数字和单位分开：仪表上是两个大小不同的文字框 */
    static String[] metres(int m) {
        m = Math.max(0, m);
        if (m >= 99950) return new String[]{"" + Math.round(m / 1000f), "公里"};
        if (m >= 1000) return new String[]{String.format(Locale.US, "%.1f", m / 1000f), "公里"};
        if (m >= 100) m = m / 10 * 10;
        return new String[]{"" + m, "米"};
    }
    static String duration(int s) {
        int m = Math.max(1, Math.round(s / 60f));
        return m < 60 ? m + " 分钟" : m % 60 == 0 ? m / 60 + " 小时" : m / 60 + " 小时 " + m % 60 + " 分";
    }
    /** 离路口的距离：数字、单位。推算的只精确到 50 米 */
    String[] distanceText() { return passed ? new String[]{"--", ""} : metres(estimated && distance < 1000 ? (distance + 25) / 50 * 50 : distance); }
    String nextText() { return passed ? "以车机地图为准" : next.isEmpty() ? "" : "进入 " + next; }

    /** 右边横线：x 958 到 1208。箭头图宽 24，整个留在线内 */
    private static final int LINE_X = 958, LINE_W = 250, MARK_W = 24;
    boolean hasProgress() { return done + remain > 0; }
    int markX() { return LINE_X + (int) Math.round((double) (LINE_W - MARK_W) * done / Math.max(1, done + remain)); }
    int[] barRect() { return new int[]{LINE_X, 241, markX() + MARK_W / 2 - LINE_X, 5}; }
    int[] markRect() { return new int[]{markX(), 232, MARK_W, 22}; }

    String remainText() { String[] d = metres(remain); return (estimated ? "剩余约 " : "剩余 ") + d[0] + " " + d[1] + " · " + duration(seconds); }
}
