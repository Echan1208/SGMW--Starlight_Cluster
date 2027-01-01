package com.sgmwstarlight.starcluster;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 在车机上等仪表连进来（仪表主动连 10004 或 10005），并负责收发。不依赖安卓。 */
final class Link implements Proto.Sink {
    interface Events {
        /** 仪表刚连上并报了版本：此时可以重发全部调整 */
        void onReady(Proto.Status s);
        void onChange();
    }

    /** 仪表每 30 毫秒最多处理 4 条命令（第 2 版 6 条）、最多排 16 条，所以每 50 毫秒只发 4 条 */
    private static final int BURST = 4, GAP_MS = 50, SLOW_MS = 200;
    /** 仪表来不及处理、丢了命令时放慢 */
    private volatile int pace = GAP_MS;

    private final int[] ports;
    private final Events events;
    private final Object lock = new Object();
    /** 待发命令；同一个键只留最新的一条，拖动时不会越积越多 */
    private final LinkedHashMap<String, byte[]> commands = new LinkedHashMap<>();
    private byte[] picture;
    private byte[] pictureSetup;
    /** 投图设置之前要先送到的命令 */
    private byte[][] beforeSetup = {};
    /** 歌词的总开关（只用来关），等前面的命令都发完才发 */
    private Boolean overlay;
    private int pictureId, seq;
    private volatile boolean running;
    private volatile Socket peer;
    private ServerSocket[] servers = new ServerSocket[0];

    volatile String problem = "";
    volatile Proto.Status status;
    volatile Proto.Receipt receipt;
    volatile double picturesPerSecond = -1;
    volatile int picturesSent;
    private long rateTime, rateCount;

    Link(Events events, int... ports) { this.events = events; this.ports = ports; }

    synchronized void start() {
        if (running) return;
        running = true;
        servers = new ServerSocket[ports.length];
        for (int i = 0; i < ports.length; i++) {
            final int k = i;
            Thread t = new Thread(() -> listen(k), "cluster-" + ports[i]);
            t.setDaemon(true);
            t.start();
        }
    }

    synchronized void stop() {
        running = false;
        for (ServerSocket s : servers) close(s);
        close(peer);
        synchronized (lock) { lock.notifyAll(); }
    }

    boolean connected() { return peer != null; }
    boolean ready() { return peer != null && status != null; }
    /** 第 2 版主题：五个页面、音乐和地图。要等第一条回执才知道 */
    boolean five() { Proto.Receipt r = receipt; return themed() && r != null && r.feature >= 2; }
    /** 封面修正版固件（功能版本 3）：图片框能正常显示。功能版本 2 要靠歌词开关才显示图片，而那个开关一开仪表就一直整页重画，所以不用 */
    boolean pictures() { Proto.Receipt r = receipt; return five() && r != null && r.feature >= 3; }
    /** 功能版本 5：地图页有进度条 */
    boolean progress() { Proto.Receipt r = receipt; return five() && r != null && r.feature >= 5; }
    boolean themed() { Proto.Status s = status; return peer != null && s != null && s.themed(); }

    void command(String key, byte[] payload) {
        synchronized (lock) { commands.remove(key); commands.put(key, payload); lock.notifyAll(); }
    }
    void overlay(boolean on) { synchronized (lock) { overlay = on; lock.notifyAll(); } }
    void cancel(String key) { synchronized (lock) { commands.remove(key); } }
    /** 仪表开着画面还丢了命令：发得太快了 */
    void slower() { pace = Math.min(SLOW_MS, pace * 2); }
    int pending() { synchronized (lock) { return commands.size(); } }

    /** 投一张图；上一张还没发完时直接换成最新的 */
    void picture(byte[] jpeg) {
        if (jpeg.length > Proto.MAX_PICTURE) throw new IllegalArgumentException("图片太大");
        synchronized (lock) { picture = jpeg; lock.notifyAll(); }
    }
    void pictureArea(boolean on, int x, int y, int w, int h, byte[]... before) {
        synchronized (lock) { beforeSetup = before; pictureSetup = Proto.pictureConfig(on, x, y, w, h); if (!on) picture = null; rateTime = 0; picturesPerSecond = -1; lock.notifyAll(); }
    }

    /** 音乐封面的位置；和投图共用一条通道，同一时间只能有一样 */
    void coverArea(int x, int y, int w, int h) { synchronized (lock) { beforeSetup = new byte[0][]; pictureSetup = Proto.coverConfig(x, y, w, h); lock.notifyAll(); } }

    private void listen(int k) {
        while (running) {
            try (ServerSocket s = new ServerSocket()) {
                servers[k] = s;
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(ports[k]), 2);
                if (k == 0) { problem = ""; events.onChange(); }
                while (running) serve(s.accept());
            } catch (IOException e) {
                if (!running) return;
                if (k == 0 && e instanceof java.net.BindException) { problem = "端口 " + ports[0] + " 被其他应用占用"; events.onChange(); }
                sleep(2000);
            }
        }
    }

    private void serve(Socket s) {
        synchronized (this) {
            if (!running) { close(s); return; }
            close(peer);
            status = null; receipt = null; rateTime = 0; picturesPerSecond = -1;
            peer = s;
        }
        events.onChange();
        Thread w = new Thread(() -> write(s), "cluster-write");
        w.setDaemon(true);
        w.start();
        Thread r = new Thread(() -> read(s), "cluster-read");
        r.setDaemon(true);
        r.start();
    }

    private void read(Socket s) {
        Proto.Parser p = new Proto.Parser(this);
        byte[] b = new byte[2048];
        try {
            s.setTcpNoDelay(true);
            s.setSoTimeout(15000);                    // 仪表正常 3～6 秒就会报一次状态
            InputStream in = s.getInputStream();
            for (int n; (n = in.read(b)) > 0; ) if (peer == s) p.feed(b, n);
        } catch (IOException ignored) {
        } finally { drop(s); }
    }

    private void drop(Socket s) {
        close(s);
        boolean mine;
        synchronized (this) { mine = peer == s; if (mine) { peer = null; status = null; receipt = null; picturesPerSecond = -1; } }
        synchronized (lock) { lock.notifyAll(); }
        if (mine) events.onChange();
    }

    private void write(Socket s) {
        try {
            OutputStream out = s.getOutputStream();
            while (running && peer == s) {
                byte[][] burst = new byte[BURST][];
                int n = 0;
                byte[] setup, pic = null;
                byte[][] before = {};
                Boolean show = null;
                synchronized (lock) {
                    boolean open = status != null;    // 报过版本再发，避免对着陌生固件乱发
                    if (!open || (commands.isEmpty() && pictureSetup == null && picture == null && overlay == null)) { lock.wait(200); continue; }
                    setup = pictureSetup; pictureSetup = null;
                    if (setup != null && themed()) before = beforeSetup;
                    if (setup == null) {
                        if (themed()) for (java.util.Iterator<Map.Entry<String, byte[]>> i = commands.entrySet().iterator(); n < BURST && i.hasNext(); i.remove()) burst[n++] = i.next().getValue();
                        else commands.clear();
                        pic = picture; picture = null;
                        if (n == 0 && pic == null) { show = overlay; overlay = null; }
                    }
                }
                if (setup != null) {                  // 投图设置会把车速改回默认，所以单独发，等仪表处理完再发别的
                    for (byte[] q : before) out.write(Proto.frame(0x4d, ++seq, q));
                    if (before.length > 0) { out.flush(); Thread.sleep(150); }
                    out.write(Proto.frame(6, ++seq, setup));
                    out.flush();
                    Thread.sleep(200);
                    continue;
                }
                if (show != null && themed()) { Thread.sleep(150); out.write(Proto.frame(4, ++seq, Proto.overlay(show))); }
                for (int i = 0; i < n; i++) out.write(Proto.frame(0x4d, ++seq, burst[i]));
                if (pic != null) {
                    pictureId = pictureId % 65535 + 1;
                    List<byte[]> c = Proto.pictureChunks(pictureId, pic);
                    for (byte[] q : c) out.write(Proto.frame(7, ++seq, q));
                    picturesSent++;
                }
                out.flush();
                if (n > 0) Thread.sleep(pace);
            }
        } catch (IOException | InterruptedException ignored) {
        } finally { drop(s); }
    }

    @Override public void onStatus(Proto.Status s) {
        boolean first = status == null;
        long now = System.nanoTime();
        if (rateTime != 0 && s.pictures >= rateCount) {
            double sec = (now - rateTime) / 1e9;
            if (sec > 1) { picturesPerSecond = (s.pictures - rateCount) / sec; rateTime = now; rateCount = s.pictures; }
        } else { rateTime = now; rateCount = s.pictures; }
        status = s;
        if (first) events.onReady(s);
        events.onChange();
        synchronized (lock) { lock.notifyAll(); }
    }
    @Override public void onReceipt(Proto.Receipt r) { receipt = r; events.onChange(); }

    private static void close(java.io.Closeable c) { if (c != null) try { c.close(); } catch (IOException ignored) {} }
    private static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }
}
