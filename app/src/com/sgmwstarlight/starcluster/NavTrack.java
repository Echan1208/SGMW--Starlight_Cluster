package com.sgmwstarlight.starcluster;

/** 原厂地图显示在屏幕上时，不再对外更新导航信息，接口停在切到前台的那一刻。这段时间按仪表报来的车速往前推算。不依赖安卓。 */
final class NavTrack {
    private static final long BLIND_MS = 5000, LONGEST_MS = 10000;
    private Nav base;
    private String mark;
    private double gone;
    private long last, blind;
    /** 不知道手里的数据是多久以前的，转向不能信 */
    private boolean unsure;
    /** 这次导航见过的最长剩余路程；地图不给“已走多远”时用来算进度 */
    private int whole;

    void clear() { base = null; whole = 0; }

    /** mark：这条数据的特征，变了就说明地图给了新的；front：地图正显示在屏幕上；speed：公里/小时，负数表示不知道 */
    Nav next(Nav n, String mark, boolean front, int speed, long now) {
        if (base == null || !front || !mark.equals(this.mark)) {
            unsure = front && base == null;
            base = n; this.mark = mark; gone = 0; blind = 0;
            whole = Math.max(whole, n.remain);
        } else {
            long ms = Math.max(0, Math.min(LONGEST_MS, now - last));
            if (speed < 0) blind += ms; else gone += speed / 3.6 * ms / 1000;
            if (blind > BLIND_MS) unsure = true;
        }
        last = now;
        Nav o = new Nav();
        int done = base.done > 0 ? base.done : whole - base.remain, moved = (int) gone;
        o.road = base.road; o.next = base.next; o.turn = base.turn;
        o.done = Math.min(done + moved, done + base.remain);
        o.remain = Math.max(0, base.remain - moved);
        o.distance = Math.max(0, base.distance - moved);
        o.seconds = base.remain > 0 ? (int) ((long) base.seconds * o.remain / base.remain) : base.seconds;
        o.estimated = moved > 0 || unsure;
        // 车速表和真实车速有几个百分点的差别，走得越远越不准；快到路口时宁可不显示，也不给错的
        o.passed = unsure || moved > 0 && o.distance <= 30 + moved / 20;
        if (o.passed) o.road = "";
        o.limit = o.estimated ? 0 : base.limit;
        return o;
    }
}
