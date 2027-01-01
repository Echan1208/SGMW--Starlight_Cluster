package com.sgmwstarlight.starcluster;

/** 什么时候主动问高德地图要导航信息：有的版本要先收到一次请求才往外发，有的切到后台就不再发。不依赖安卓。 */
final class NavAsk {
    static final int GUIDE = 10062, LOOK = 13030;         // 请补发最近一条导航信息；现在是白天还是夜间（用来确认地图肯答话）
    private long at = Long.MIN_VALUE / 2;
    private int tries;
    private boolean was;

    /**
     * fresh：导航信息正常更新着；known：在导航，但信息停了；map：仪表停在地图页；awake：高德地图正开着。
     * 地图没开着时只在车主翻到地图页才问，而且问几次就停：发给它的请求会让系统把它的后台叫起来。
     */
    boolean due(boolean fresh, boolean known, boolean map, boolean awake, long now) {
        if (map && !was || fresh) tries = 0;
        was = map;
        if (fresh || !known && !awake && (!map || tries >= 6)) return false;
        if (now - at < (known ? 3000 : !awake ? 30000 : tries < 10 ? 10000 : 60000)) return false;
        at = now;
        tries++;
        return true;
    }
    /** 头一次先确认地图肯答话，之后隔一阵再确认一次 */
    boolean look() { return tries % 10 == 1; }
}
