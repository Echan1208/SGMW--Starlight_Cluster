package com.sgmwstarlight.starcluster;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** 把“用户的调整”“音乐和导航”和“仪表连接”接在一起：仪表每次连上都从头补发，仪表自己改回去的也补上。不依赖安卓。 */
final class Tuner implements Link.Events {
    static final int MUSIC_PAGE = 3, MAP_PAGE = 4;
    /** 歌名、歌手、路名在仪表上的字高（像素）和最宽多少 */
    private static final int TITLE_PX = 28, ARTIST_PX = 21, ROAD_PX = 24, SMALL_PX = 18, WIDE = 284;
    /** 封面约半分钟重发一次，防止仪表重建页面后变空 */
    private static final long COVER_AGAIN_MS = 30000;

    /** 仪表固件里 5 个平时隐藏的图片框（V2.71 起就有）和它们原来的位置大小。它们隐藏时也每秒要求重画约 60 次，
     *  占满仪表的处理器：升级极慢，仪表还可能自己重启。缩到 1×1 后就不再占用。仪表重启或重建页面会还原，所以每次收到状态都补一遍 */
    private static final String COVER = "JpegCardL";
    private static final Map<String, int[]> HIDDEN = new LinkedHashMap<>();
    static {
        HIDDEN.put("JpegCardR", new int[]{836, 106, 410, 330});
        HIDDEN.put("LyricBgImg", new int[]{140, 86, 1000, 180});
        HIDDEN.put("NavBgImg", new int[]{0, 0, 410, 240});
        HIDDEN.put("NavLaneStrip", new int[]{464, 300, 352, 48});
        HIDDEN.put(COVER, new int[]{30, 106, 410, 330});
    }

    final Layout layout;
    final Link link;
    final Texts texts;
    volatile Runnable listener = () -> {};
    /** 换了车型（纯电、混动）或固件（普通版、辅助驾驶版，新旧两代布局）时叫一声，好记下来 */
    volatile Runnable kind = () -> {};
    /** 仪表最后停在第几页（-1 = 还不知道）。仪表断电就忘，由 App 记着，下次开机翻回去 */
    volatile int lastPage = -1;
    volatile Runnable pageKept = () -> {};
    private long pageAt = -PAGE_MS;
    private static final long PAGE_MS = 3000;
    volatile String time = "";
    volatile int pictureGap = 10;
    /** 每按一次方向盘按键都当作“下一页” */
    volatile boolean everyPress;
    private Proto.Status lastStatus;
    private Proto.Receipt lastReceipt;

    // ---- 音乐 ----
    volatile boolean playing;
    volatile String title = "", artist = "";
    private byte[] cover;
    /** 没有封面的歌用这张：0 白天、1 夜间 */
    final byte[][] noCover = new byte[2][];
    private boolean coverReady, coverDue, testing;
    private long coverSent;
    // ---- 导航 ----
    volatile Nav nav;
    volatile String eta = "";
    /** 导航已开始，但地图还没给任何信息 */
    volatile boolean navWaiting;
    private boolean idleTouched, hidden;
    /** 音乐和地图两页已经发过的内容。只发变了的：仪表每收到一条“显示/隐藏”都要整屏重画（约 0.15 秒），原来 3 秒全部重发一遍，开车时就会一顿一顿 */
    private final Map<String, byte[]> sent = new HashMap<>();
    private static final long AGAIN_MS = 5000, SILENT_MS = 9000;
    private static final int STALL_MS = 800, BEHIND = 8;
    private boolean five, due;
    private long againAt = -AGAIN_MS, statusAt;
    /** 仪表可能重开过行车页（熄火再点火、连上时还没点火），或丢过命令：车主调过的位置和字号都没了，等它能处理命令了全部补一遍 */
    private boolean torn;
    private int busy;
    private long wholeAt = -AGAIN_MS, wholeGap = AGAIN_MS;
    private static final long WHOLE_MAX_MS = 60000, OWN_MS = 10000;
    /** 停车挂 P 挡时顺便轮流补几个元素的位置和字号，这是下一个该轮到的 */
    private int turn;
    private static final int TURN = 6;
    /** 全部补发过几次，写进诊断 */
    volatile int restored;
    /** 仪表连上时叫一声 */
    volatile Runnable linked = () -> {};

    Tuner(Layout layout, Texts texts, int... ports) { this.layout = layout; this.texts = texts; this.link = new Link(this, ports); }

    private void send(Map<String, byte[]> m) {
        if (!link.five()) return;
        boolean mine = false;
        for (Map.Entry<String, byte[]> e : m.entrySet()) if (covered && e.getKey().startsWith(RANGE + "/")) mine = true; else link.command(e.getKey(), e.getValue());
        if (mine) pushRange();                        // 续航数字正由借用的文字框显示：调整都落到那个框上
    }
    private void send(String key, byte[] command) { send(java.util.Collections.singletonMap(key, command)); }
    void apply(Layout.Item i) { send(layout.commands(i, false)); if (i.name.equals("JpegCardL")) recover(); }
    void reset(Layout.Item i) { send(layout.reset(i)); if (i.name.equals("JpegCardL")) recover(); }
    void resetAll() { for (Layout.Item i : layout.items) if (layout.edits.containsKey(i.name)) reset(i); speed(); sendTime(); }
    void resetColor(Layout.Item i) { layout.setColor(i, null); send(i.name + "/c", Proto.style(i.name, "text_color", layout.baseColor(i))); }
    void show(Layout.Item i, boolean on) { layout.setShown(i, on); if (!i.protectedItem()) send(i.name + "/v", Proto.visible(i.name, on)); }
    void fade(Layout.Item i, int v) { layout.setAlpha(i, v); if (!i.protectedItem()) send(i.name + "/a", Proto.opacity(i.name, layout.alpha(i))); }
    /** 换成另一套方案：先把现在的恢复，再套新的 */
    void load(String saved) { resetAll(); layout.restore(saved); send(layout.allCommands(false)); speed(); sendTime(); recover(); }

    void setTime(String t) { time = t; sendTime(); }
    /** 时间的内容和外观一起发。约 3 秒重发一次：仪表切换日夜主题时会给它换颜色和透明度 */
    void sendTime() {
        if (time.isEmpty()) return;
        Layout.Item i = layout.byName.get("ClockTime");
        int[] r = layout.rect(i);
        link.command("ClockTime/r", Proto.rect(i.name, r[0], r[1], r[2], r[3]));
        link.command("ClockTime/s", Proto.style(i.name, "normal:font_size", "" + layout.size(i)));
        link.command("ClockTime/f", Proto.style(i.name, "normal:font_name", i.font));
        link.command("ClockTime/h", Proto.style(i.name, "normal:text_align_h", i.align));
        link.command("ClockTime/c", Proto.style(i.name, "text_color", layout.color(i)));
        link.command("ClockTime/a", Proto.opacity(i.name, layout.alpha(i)));
        link.command("ClockTime/t", Proto.text(i.name, time));
        link.command("ClockTime/v", Proto.visible(i.name, layout.shown(i)));
    }
    void setPictureGap(int ticks) { pictureGap = Math.max(3, Math.min(50, ticks)); link.command("gap", Proto.pictureGap(pictureGap)); }
    /** 给仪表减负。封面框在第 2 版主题里要用来放音乐封面，只有确认是第 1 版才缩小 */
    private synchronized void relax() {
        if (testing || !link.themed()) return;
        Proto.Receipt r = link.receipt;
        for (String n : HIDDEN.keySet()) if (!n.equals(COVER) || r != null && r.feature < 2) link.command("small/" + n, Proto.rect(n, 0, 0, 1, 1));
    }
    synchronized boolean relaxed() { Proto.Receipt r = link.receipt; return !testing && link.themed() && r != null && r.applied >= 5; }
    /** 投图要用到这些图片框，测试前先恢复原来的大小 */
    private byte[][] restored() {
        java.util.List<byte[]> l = new java.util.ArrayList<>();
        for (Map.Entry<String, int[]> e : HIDDEN.entrySet()) if (!e.getKey().equals(COVER) || !link.five()) { int[] r = e.getValue(); l.add(Proto.rect(e.getKey(), r[0], r[1], r[2], r[3])); }
        return l.toArray(new byte[0][]);
    }
    /** 投图测试。测试时封面让位，测完再放回来 */
    void pictureArea(boolean on, int x, int y, int w, int h) {
        synchronized (this) { testing = on; for (String n : HIDDEN.keySet()) link.cancel("small/" + n); }
        if (on) link.pictureArea(true, x, y, w, h, restored()); else link.pictureArea(false, x, y, w, h);
        speedAgain();
        if (!on) { recover(); relax(); }
    }
    /** 车速每次都明确发位置和字号：固件 v1 自带的框太矮，不发就看不到数字；投图和封面设置也会把它改回去 */
    private void speed() {
        for (String n : new String[]{"Speed_dat", "Speed_unit"}) {
            Layout.Item i = layout.byName.get(n);
            int[] r = layout.rect(i);
            link.command(n + "/r", Proto.rect(n, r[0], r[1], r[2], r[3]));
            link.command(n + "/s", Proto.style(n, "normal:font_size", "" + layout.size(i)));
        }
    }
    /** 辅助驾驶版第 11 版固件的毛病：仪表程序开机后把路面图挪到了左上角，看着像两条斜线（第 12 版已修好）。连上后给它摆回原位，隔一会儿补一次 */
    private synchronized void road() {
        Proto.Receipt r = link.receipt;
        Layout.Item i = layout.byName.get("DrivingBg_Lane");
        if (!link.five() || r == null || !r.adas || r.feature >= 12 || i == null || now() - roadAt < ROAD_MS) return;
        roadAt = now();
        link.command("road", Proto.rect(i.name, i.x, i.y, i.w, i.h));
    }
    /** 只适合白天或只适合夜间的颜色多久重发一次。仪表约 3 秒才报一次现在是白天还是夜间，重发正好撞上切换时，看不见的颜色会留到下一次报告 */
    private static final long ONE_SIDED_MS = 60000;
    private long oneSidedAt = -ONE_SIDED_MS;
    private static final long ROAD_MS = 15000;
    private long roadAt = -ROAD_MS;
    private final ScheduledExecutorService later = Executors.newSingleThreadScheduledExecutor(q -> { Thread t = new Thread(q, "cluster-later"); t.setDaemon(true); return t; });
    /** 图片区域一变，仪表过一会儿会把车速摆回默认，所以稍后再补两次 */
    private void speedAgain() { speed(); later.schedule(this::speed, 500, TimeUnit.MILLISECONDS); later.schedule(this::speed, 1500, TimeUnit.MILLISECONDS); }
    // ---- 剩余里程 ----
    /** 仪表的续航数字，和借来代替它的文字框（作者留的车道文字，一直没用上，仪表程序也不会去动它）。
     *  车辆自己的续航一变，仪表程序就会重写并重新显示它的数字，直接改会来回跳；透明度它从来不动，所以把它调成全透明，在同一位置用另一个框显示 */
    static final String RANGE = "BatRange_dat", RANGE_BOX = "NavLaneTxt7";
    private static final long RANGE_AGAIN_MS = 15000;
    /** 要显示的预估续航（公里）；小于 0 表示用仪表自己的 */
    volatile int range = -1;
    /** 仪表上现在是借用的框在显示 */
    private volatile boolean covered;
    private long rangeSent;
    synchronized void setRange(int km) {
        if (km == range) return;
        range = km;
        pushRange();
        listener.run();
    }
    private synchronized void pushRange() {
        if (!link.five()) return;
        Layout.Item i = layout.byName.get(RANGE);
        Map<String, byte[]> m = new LinkedHashMap<>();
        int[] r = layout.rect(i);
        if (range >= 0) {
            if (!covered || !sent.containsKey("range/r")) rangeSent = now();   // 这一次就是完整的，下次补发从现在算起
            covered = true;
            m.put("range/r", Proto.rect(RANGE_BOX, r[0], r[1], r[2], r[3]));
            m.put("range/s", Proto.style(RANGE_BOX, "normal:font_size", "" + layout.size(i)));
            m.put("range/f", Proto.style(RANGE_BOX, "normal:font_name", i.font));
            m.put("range/h", Proto.style(RANGE_BOX, "normal:text_align_h", i.align));
            m.put("range/c", Proto.style(RANGE_BOX, "text_color", layout.color(i)));
            m.put("range/a", Proto.opacity(RANGE_BOX, layout.alpha(i)));
            m.put("range/t", Proto.text(RANGE_BOX, "" + range));
            m.put(RANGE + "/a", Proto.opacity(RANGE, 0));
            m.put("range/v", Proto.visible(RANGE_BOX, layout.shown(i)));
        } else {
            if (covered) {                            // 借用期间的调整没有发给它，这里补上
                covered = false;
                m.put(RANGE + "/r", Proto.rect(RANGE, r[0], r[1], r[2], r[3]));
                m.put(RANGE + "/s", Proto.style(RANGE, "normal:font_size", "" + layout.size(i)));
                m.put(RANGE + "/c", Proto.style(RANGE, "text_color", layout.color(i)));
                m.put(RANGE + "/v", Proto.visible(RANGE, layout.shown(i)));
            }
            m.put("range/v", Proto.visible(RANGE_BOX, false));
            m.put(RANGE + "/a", Proto.opacity(RANGE, layout.alpha(i)));
        }
        changed(m);
    }
    /** 平时只发变了的；隔一会儿完整补一次，防止仪表重开过行车页 */
    private synchronized void keepRange() {
        if (range < 0 || now() - rangeSent < RANGE_AGAIN_MS) { pushRange(); return; }
        for (java.util.Iterator<String> k = sent.keySet().iterator(); k.hasNext(); ) { String n = k.next(); if (n.startsWith("range/") || n.startsWith(RANGE + "/")) k.remove(); }
        pushRange();
    }
    /** 要断开了：先把续航还给仪表自己显示，免得留着一个不再更新的数 */
    void leave() {
        setRange(-1);
        try { for (int k = 0; k < 20 && link.ready() && link.pending() > 0; k++) Thread.sleep(20); if (link.ready()) Thread.sleep(60); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    // ---- 只有第 2 版主题固件才认识的几条 ----
    /** 仪表刚开机、还没人翻过页：翻回上次那页。已经翻过就只记下现在是第几页，不跟方向盘按键抢 */
    private void keepPage(Proto.Receipt r) {
        if (r.fresh) { if (lastPage > 0 && r.page == 0 && now() - pageAt >= PAGE_MS) { pageAt = now(); page(lastPage); } }
        else if (r.feature >= 11 && r.page >= 0 && r.page != lastPage) { lastPage = r.page; pageKept.run(); }
    }
    void page(int n) { if (link.five()) link.command("page", Proto.page(n)); }
    void demo(int ms, int speed, int kw, char mode) { if (link.five()) link.command("demo", Proto.demo(ms, speed, kw, mode)); }
    void setEveryPress(boolean on) { everyPress = on; if (link.five()) link.command("wheel", Proto.wheel(on)); }

    // ---- 音乐页 ----
    synchronized byte[] cover() { return cover; }
    synchronized void setMusic(boolean on, String newTitle, String newArtist, byte[] newCover) {
        newTitle = texts.clean(newTitle); newArtist = texts.clean(newArtist);
        on &= !newTitle.isEmpty();
        boolean same = on == playing && newTitle.equals(title) && newArtist.equals(artist), fresh = on && (!playing || !Arrays.equals(newCover, cover));
        if (fresh) { cover = newCover; coverDue = true; }
        playing = on; title = newTitle; artist = newArtist;
        if (!same) pushMusic();
        pushCover();
        if (!same || fresh) listener.run();
    }
    private synchronized void changed(Map<String, byte[]> m) {
        for (Map.Entry<String, byte[]> e : m.entrySet()) if (!Arrays.equals(sent.get(e.getKey()), e.getValue())) { link.command(e.getKey(), e.getValue()); sent.put(e.getKey(), e.getValue()); }
    }
    /** 仪表那边可能已经不是上次发的样子：音乐和地图从头补发一遍 */
    private synchronized void again() { due = false; againAt = now(); sent.clear(); pushMusic(); pushNav(); pushRange(); }
    /** 从回执看仪表有没有丢命令、收起过内容或重开过行车页（重开后元素全是出厂样子）。刚翻到这两页时反正要整屏重画，顺便补一遍 */
    private static boolean lost(Proto.Receipt r, Proto.Receipt old) {
        if (r.feature < 2) return false;
        if (!r.live || r.received - r.handled >= BEHIND || r.stallMs > STALL_MS) return true;
        return old != null && (r.dropped != old.dropped || r.failed != old.failed || r.received < old.received || r.page != old.page && (r.page == MUSIC_PAGE || r.page == MAP_PAGE));
    }
    /** 行车页关着时，仪表还收命令但不处理，排满 16 条后面的就丢掉；关得短的，看两次刷新之间停了多久。刚全部补发过的那几秒画面本来就会停顿，不算 */
    private static boolean torn(Proto.Receipt r, Proto.Receipt old, long gone) { return r.received - r.handled >= BEHIND || r.stallMs > STALL_MS && gone > OWN_MS || old != null && r.dropped > old.dropped; }
    /** 从头补发车主的全部调整。仪表又在处理命令了才发，不然发了也是丢掉；一直丢的话越隔越久 */
    private void mend(Proto.Receipt r, Proto.Receipt old) {
        synchronized (this) {
            long gone = now() - wholeAt;
            if (torn(r, old, gone)) torn = true;
            // 一边处理一边丢，说明画面开着、只是忙不过来。刚开关行车页时也会碰上一次，所以连着两次才放慢
            busy = old != null && r.dropped > old.dropped && r.handled - old.handled > BEHIND ? busy + 1 : 0;
            if (busy > 1) link.slower();
            if (gone > 2 * WHOLE_MAX_MS) wholeGap = AGAIN_MS;
            if (!torn || r.received - r.handled >= BEHIND || gone < wholeGap) return;
            torn = false; wholeAt = now(); wholeGap = Math.min(WHOLE_MAX_MS, wholeGap * 2); restored++;
        }
        speed(); sendTime();
        send(layout.allCommands(false));
        again(); recover();
    }
    /** 上面靠仪表的回执判断，万一没看出来，停着的时候也会慢慢补齐 */
    private void sweep(Proto.Receipt r) {
        if (r.feature < 2 || r.gear != 'P' || r.speed != 0) return;
        List<String> n = layout.edited();
        for (int k = 0; k < TURN && k < n.size(); k++) {
            if (turn >= n.size()) turn = 0;
            Layout.Item i = layout.byName.get(n.get(turn++));
            if (i != null) send(layout.places(i));
        }
    }
    private synchronized void pushMusic() {
        if (!link.five()) return;
        Map<String, byte[]> m = new LinkedHashMap<>();
        if (playing) {
            List<String> l = texts.two(title, TITLE_PX, WIDE);
            m.put("m/1", Proto.text("MusicT1", l.size() > 1 ? l.get(0) : ""));   // 只有一行时放在横线上方那一行
            m.put("m/2", Proto.text("MusicT2", l.get(l.size() - 1)));
            m.put("m/3", Proto.text("MusicArtist", texts.fit(artist, ARTIST_PX, WIDE)));
        }
        m.put("m/on", Proto.visible("MusicOn", playing));
        m.put("m/off", Proto.visible("MusicOff", !playing));
        changed(m);
    }
    private synchronized void recover() { coverReady = false; coverDue = true; pushCover(); }
    private synchronized void pushCover() {
        if (!playing || testing || !link.pictures()) return;
        byte[] jpeg = cover != null ? cover : noCover[layout.night ? 1 : 0];
        if (jpeg == null || jpeg.length > Proto.MAX_PICTURE) return;
        if (!coverReady) {
            Layout.Item i = layout.byName.get("JpegCardL");
            int[] r = layout.rect(i);
            link.coverArea(r[0], r[1], r[2], r[3]);
            speedAgain();
            coverReady = true; coverDue = true;
        }
        if (!coverDue && now() - coverSent < COVER_AGAIN_MS) return;
        link.picture(jpeg);
        coverDue = false;
        coverSent = now();
    }
    private static long now() { return System.nanoTime() / 1000000; }

    // ---- 地图页 ----
    /** n 为 null 表示没在导航；eta 是到达时间，例如 18:05 */
    synchronized void setNav(Nav n, String eta) {
        boolean change = (n == null) != (nav == null) || navWaiting;
        navWaiting = false; nav = n; this.eta = eta;
        pushNav();
        if (change || n != null) listener.run();
    }
    synchronized void waitNav() {
        if (navWaiting) return;
        nav = null; eta = ""; navWaiting = idleTouched = true;
        pushNav();
        listener.run();
    }
    private String idle(String name) { Layout.Item i = layout.byName.get(name); Layout.Edit e = layout.edits.get(name); return e != null && e.text != null ? e.text : i.text; }
    private synchronized void pushNav() {
        if (!link.five()) return;
        Nav n = nav;
        Map<String, byte[]> m = new LinkedHashMap<>();
        if (n != null) {
            String[] d = n.distanceText();
            m.put("n/limit", Proto.text("MapLimit", n.limit > 0 ? "" + n.limit : "--"));
            m.put("n/road", Proto.text("MapRoad", texts.fit(n.road, ROAD_PX, WIDE)));
            Layout.Item arrow = layout.byName.get("MapArrow");
            if (n.passed || hidden) { m.put("n/arrowOn", Proto.visible("MapArrow", !n.passed && layout.shown(arrow))); hidden = true; }
            m.put("n/arrow", Proto.image("MapArrow", "NavArrow_" + Nav.arrow(n.turn) + (layout.night ? "W1" : "B1")));
            m.put("n/dist", Proto.text("MapDist", d[0]));
            m.put("n/unit", Proto.text("MapDistU", d[1]));
            m.put("n/next", Proto.text("MapNext", texts.fit(n.nextText(), ROAD_PX, WIDE)));
            m.put("n/remain", Proto.text("MapRemain", texts.fit(n.remainText(), SMALL_PX, WIDE)));
            m.put("n/eta", Proto.text("MapEta", eta.isEmpty() ? "" : "预计 " + eta + " 到达"));
            if (link.progress() && n.hasProgress()) {
                int[] b = n.barRect(), k = n.markRect();
                m.put("n/bar", Proto.rect("MapBar", b[0], b[1], b[2], b[3]));
                m.put("n/mark", Proto.rect("MapMark", k[0], k[1], k[2], k[3]));
                m.put("n/barOn", Proto.visible("MapBar", true));
                m.put("n/markOn", Proto.visible("MapMark", true));
            }
        } else if (idleTouched) {                       // 只有改过这两行字才需要改回来
            m.put("n/idleL", Proto.text("MapIdleL", navWaiting ? "导航已开始" : idle("MapIdleL")));
            m.put("n/idleR", Proto.text("MapIdleR", navWaiting ? "切到后台后显示" : idle("MapIdleR")));
        }
        m.put("n/on", Proto.visible("MapOn", n != null));
        m.put("n/off", Proto.visible("MapOff", n == null));
        changed(m);
    }

    @Override public void onReady(Proto.Status s) {
        synchronized (this) { five = covered = coverReady = torn = false; wholeAt = -AGAIN_MS; wholeGap = AGAIN_MS; sent.clear(); roadAt = -ROAD_MS; }
        linked.run();
        speed();                                      // 车速最要紧，排在最前面；新旧两版主题的位置一样
        relax();                                      // 越早减负越好
        sendTime();
        link.command("gap", Proto.pictureGap(pictureGap));
    }
    /** 第一条回执到了，确认是第 2 版主题：把其余的都补上 */
    private void onFive() {
        send(layout.allCommands(false));
        link.command("wheel", Proto.wheel(everyPress));
        link.overlay(false);                          // 别的 App 或旧版可能把歌词打开过
        again(); recover();
    }
    @Override public void onChange() {
        Proto.Receipt r = link.receipt;
        if (r != null && r != lastReceipt) {
            Proto.Receipt old = lastReceipt;
            lastReceipt = r;
            boolean car = r.feature >= 11 && layout.hybrid != r.hybrid, kit = r.feature >= 2 && layout.adas != r.adas, face = r.feature >= 2 && layout.bottom != r.feature >= Layout.BOTTOM_SINCE;
            if (car) layout.hybrid = r.hybrid;
            if (face) layout.setBottom(r.feature >= Layout.BOTTOM_SINCE);   // 新旧固件的底栏和混动电能页不一样，车主的调整也各存各的
            if (kit) layout.setAdas(r.adas);
            if (face || kit) { speed(); sendTime(); }       // 普通版和辅助驾驶版的车速位置不同
            if (car || kit || face) kind.run();
            keepPage(r);
            boolean first;
            synchronized (this) { first = !five && r.feature >= 2; if (first) five = true; }
            if (layout.night != r.night) { layout.night = r.night; if (five) send(layout.allCommands(true)); sendTime(); again(); if (cover == null) recover(); }
            synchronized (this) { due |= lost(r, old); }
            if (old == null || r.page != old.page || lost(r, old)) oneSidedAt = -ONE_SIDED_MS;   // 仪表可能把颜色改回去了，下一次状态就补
            road();
            if (first) onFive();
            if (five && r.feature >= 2) mend(r, first ? null : old);
            else if (r.page == MUSIC_PAGE && (old == null || old.page != MUSIC_PAGE)) recover();   // 刚翻到音乐页，封面再发一次
        }
        Proto.Status s = link.status;
        if (s != null && s != lastStatus) {           // 约 3 秒一次：换日夜主题、换页后仪表会改回颜色和显隐；超过 12 秒没消息，仪表会自己收起音乐和导航。音乐和地图两页只发变了的
            lastStatus = s;
            synchronized (this) { if (now() - statusAt > SILENT_MS) due = true; statusAt = now(); }
            speed();
            relax();
            road();
            sendTime();
            if (link.five()) {
                Map<String, byte[]> m = layout.allCommands(true);
                if (now() - oneSidedAt < ONE_SIDED_MS) m.keySet().removeAll(layout.oneSided()); else oneSidedAt = now();
                send(m); pushMusic(); pushNav(); pushCover(); keepRange(); if (r != null) sweep(r);
            }
        }
        synchronized (this) { if (due && five && link.five() && r != null && r.received - r.handled < BEHIND && now() - againAt >= AGAIN_MS) again(); }   // 补发本身也要整屏重画，所以隔 5 秒以上才再补；行车页关着时发了也是丢掉，等它打开
        listener.run();
    }
}
