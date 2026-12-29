package com.sgmwstarlight.starcluster;

import android.os.Parcel;

/** 按原厂高德地图对外接口的字段顺序，手工读出一条导航信息。只取仪表要用的，其余按长度跳过。 */
final class NavParcel {
    int segment, link, linkRemain;
    long path;
    final Nav nav = new Nav();
    private String cross = "";
    private int crossTurn, crossDistance;

    static NavParcel read(Parcel p) {
        NavParcel r = new NavParcel();
        r.path = p.readLong();
        p.readInt();                                  // 类型
        if (p.readString() != null) { r.nav.seconds = p.readInt(); r.nav.remain = p.readInt(); }
        skipList(p); skipList(p);                     // 途经点、充电站
        p.readInt();                                  // 剩余红绿灯
        r.linkRemain = p.readInt(); r.segment = p.readInt(); r.link = p.readInt();
        p.readInt(); p.readInt();                     // 点序号、道路等级
        r.nav.road = text(p);
        for (int i = 0; i < 3; i++) p.readInt();      // 环岛出口、角度、已行驶时间
        int done = p.readInt();
        r.nav.done = done < 0 || done > 20000000 ? 0 : done;
        for (int i = 0; i < 3; i++) p.readInt();      // 城市、模拟车速、提示距离
        if (p.readString() != null) {                 // 绕不开的限行
            p.readInt(); p.readInt();
            if (p.readString() != null) { p.readDouble(); p.readDouble(); }
            if (p.readString() != null) { p.readDouble(); p.readDouble(); p.readDouble(); }
            p.readInt(); p.readByte();
        }
        p.readInt();
        r.first(p, true);                             // 后面几个路口
        p.readInt();
        r.first(p, false);                            // 导航面板：最近的转向
        Nav n = r.nav;
        if (n.next.isEmpty()) n.next = r.cross;
        if (n.turn == 0) { n.turn = r.crossTurn; if (n.distance == 0) n.distance = r.crossDistance; }
        if (n.distance < 0 || n.remain < 0 || n.seconds < 0 || n.remain > 20000000 || n.distance > n.remain + 1000 || n.seconds > 1000000 || n.turn < 0 || n.turn > 1000) throw new IllegalStateException("数值不合理");
        return r;
    }
    /** 两次读到的一样，说明地图没有更新 */
    String mark() { return path + " " + segment + " " + link + " " + linkRemain + " " + nav.remain + " " + nav.distance + " " + nav.seconds + " " + nav.done + " " + nav.turn; }
    private static String text(Parcel p) { String s = p.readString(); return s == null ? "" : s; }
    private static void skipList(Parcel p) { each(p, null); }
    private interface Item { void read(Parcel p); }
    private void first(Parcel p, boolean crossing) {
        boolean[] done = new boolean[1];
        each(p, q -> {
            if (done[0]) return;
            done[0] = true;
            if (crossing) {
                q.readLong(); q.readInt(); q.readInt(); q.readInt();
                crossTurn = q.readInt(); q.readInt(); cross = text(q); crossDistance = q.readInt();
            } else {
                nav.turn = q.readInt();
                if (q.readString() != null) { q.readInt(); nav.distance = q.readInt(); }
                nav.next = text(q);
            }
        });
    }
    /** 安卓 13 的列表：个数，然后每项是 类型、长度、类名、内容。有长度就能准确跳到下一项 */
    private static void each(Parcel p, Item what) {
        int n = p.readInt();
        if (n < -1 || n > 2000) throw new IllegalStateException("列表个数不对 " + n);
        for (int i = 0; i < n; i++) {
            int type = p.readInt();
            if (type == -1) continue;                 // 空项
            if (type != 4) throw new IllegalStateException("列表里的类型不对 " + type);
            int size = p.readInt(), end = p.dataPosition() + size;
            if (size < 0 || end > p.dataSize()) throw new IllegalStateException("列表项长度不对 " + size);
            if (what != null && p.readString() != null) what.read(p);
            p.setDataPosition(end);
        }
    }
}
