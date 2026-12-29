package com.sgmwstarlight.starcluster;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 原厂地图每次规划路线时存下的路线文件（autoivi/NOHD/NaviPlanningRoute.bin）。里面有每段路的名字、长度，
 * 以及沿途限速牌和测速摄像头的位置与数值，据此算出“当前道路限速”。不依赖安卓。
 */
final class Route {
    private static final int SIGN = 10, SPEED_CAMERA = 7, ZONE_START = 25, ZONE_END = 26, ZONE = 27;
    /** 过了限速牌多远还算数（米）；高速和快速路上牌子隔得远 */
    private static final int KEEP = 5000, KEEP_FAST = 15000;
    /** 测速摄像头的限速，提前多少米开始算数 */
    private static final int CAMERA_AHEAD = 500;

    private static final class Road { int step, index, length, roadClass, limit, start; String name = ""; }
    private static final class Mark { int at, limit; Road road; boolean camera; }

    long pathId;
    private final List<Road> roads = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private int length;

    static Route parse(byte[] data) {
        Route r = new Route();
        Reader in = new Reader(data);
        while (in.next()) {
            if (in.field == 2 && in.wire == 0) r.pathId = in.number;
            else if (in.field == 6 && in.wire == 2) r.step(in.sub());
        }
        if (r.roads.isEmpty()) throw new IllegalArgumentException("路线文件里没有道路");
        r.marks.sort((a, b) -> a.at - b.at);
        return r;
    }
    private void step(Reader in) {
        int id = 0;
        List<Reader> links = new ArrayList<>();
        while (in.next()) { if (in.field == 1 && in.wire == 0) id = (int) in.number; else if (in.field == 8 && in.wire == 2) links.add(in.sub()); }
        for (Reader l : links) link(id, l);
    }
    private void link(int step, Reader in) {
        Road r = new Road();
        r.step = step;
        List<Reader> found = new ArrayList<>();
        List<Boolean> cameras = new ArrayList<>();
        while (in.next()) {
            if (in.wire == 0) switch (in.field) {
                case 1: r.index = (int) in.number; break;
                case 2: r.length = Math.max(0, (int) in.number); break;
                case 3: r.roadClass = (int) in.number; break;
                case 8: r.limit = (int) in.number; break;
                default: break;
            } else if (in.wire == 2) {
                if (in.field == 6) r.name = in.text();
                else if (in.field == 19 || in.field == 20) { found.add(in.sub()); cameras.add(in.field == 19); }
            }
        }
        r.start = length;
        length += r.length;
        roads.add(r);
        for (int i = 0; i < found.size(); i++) {
            Reader q = found.get(i);
            boolean camera = cameras.get(i);
            int toEnd = 0, type = 0, value = 0;
            while (q.next()) if (q.wire == 0) { if (q.field == 1) toEnd = (int) q.number; else if (q.field == 2) type = (int) q.number; else if (q.field == 3) value = (int) q.number; }
            boolean ok = camera ? type == SPEED_CAMERA || type >= ZONE_START && type <= ZONE : type == SIGN;
            if (!ok || !sane(value)) continue;
            Mark m = new Mark();
            m.road = r; m.limit = value; m.camera = camera;
            m.at = r.start + r.length - Math.max(0, Math.min(r.length, toEnd)) - (camera && type != ZONE_END ? CAMERA_AHEAD : 0);
            marks.add(m);
        }
    }
    static boolean sane(int v) { return v >= 5 && v <= 130 && v % 5 == 0; }

    private Road road(int step, int link) { for (Road r : roads) if (r.step == step && r.index == link) return r; return null; }

    /** 这份文件是不是现在这条路线：编号一致，或者所在的路段、路名、长度都对得上 */
    boolean matches(long id, int step, int link, int remain, String name) {
        Road r = road(step, link);
        if (r == null) return false;
        if (id == pathId || (id & 0xffffffffL) == (pathId & 0xffffffffL)) return true;
        return remain <= r.length + 30 && !r.name.isEmpty() && r.name.equals(name);
    }
    /** 当前道路限速；不知道时返回 0。step/link 是现在走到第几步第几段，remain 是这一段还剩多少米 */
    int limit(int step, int link, int remain) {
        Road now = road(step, link);
        if (now == null) return 0;
        if (sane(now.limit)) return now.limit;
        int at = now.start + now.length - Math.max(0, Math.min(now.length, remain)), keep = now.roadClass == 0 || now.roadClass == 6 ? KEEP_FAST : KEEP, best = 0;
        for (Mark m : marks) {
            if (m.at > at + 15) break;
            if (at - m.at > keep || m.camera && at - m.at > CAMERA_AHEAD + 200) continue;
            if (m.road.name.equals(now.name) && (!now.name.isEmpty() || m.road == now)) best = m.limit;   // 换了路，上一条路的限速就不算了
        }
        return best;
    }
    int signs() { return marks.size(); }

    /** 够用的 protobuf 读取 */
    private static final class Reader {
        private final byte[] b;
        private int p;
        private final int end;
        int field, wire, from, size;
        long number;
        Reader(byte[] b) { this(b, 0, b.length); }
        private Reader(byte[] b, int p, int end) { this.b = b; this.p = p; this.end = end; }
        private long varint() {
            long v = 0;
            for (int s = 0; s < 64; s += 7) { if (p >= end) throw new IllegalArgumentException("路线文件不完整"); int c = b[p++]; v |= (long) (c & 127) << s; if (c >= 0) return v; }
            throw new IllegalArgumentException("路线文件坏了");
        }
        boolean next() {
            if (p >= end) return false;
            long k = varint();
            field = (int) (k >>> 3); wire = (int) k & 7;
            switch (wire) {
                case 0: number = varint(); return true;
                case 1: skip(8); return true;
                case 2: { long n = varint(); if (n < 0 || n > end - p) throw new IllegalArgumentException("路线文件不完整"); from = p; size = (int) n; p += size; return true; }
                case 5: skip(4); return true;
                default: throw new IllegalArgumentException("路线文件坏了");
            }
        }
        private void skip(int n) { if (n > end - p) throw new IllegalArgumentException("路线文件不完整"); p += n; }
        Reader sub() { return new Reader(b, from, from + size); }
        String text() { return new String(b, from, size, StandardCharsets.UTF_8); }
    }
}
