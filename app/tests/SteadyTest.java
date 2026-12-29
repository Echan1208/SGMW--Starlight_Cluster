package com.sgmwstarlight.starcluster;

import java.io.*;
import java.net.Socket;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 音乐和地图的内容是不是“有变化才发”，仪表还原过或丢了命令时会不会补发。用假仪表，不跑固件。参数：assets目录 起始端口 平稳时一轮命令存到哪 */
public class SteadyTest {
    static int bad;
    static synchronized void check(String what, boolean ok, Object extra) { System.out.println((ok ? "通过  " : "失败  ") + what + "  " + (ok ? "" : extra)); if (!ok) bad++; }
    static String assets;
    static final List<String> MUSIC = Arrays.asList("4 MusicT1", "4 MusicT2", "4 MusicArtist", "5 MusicOn 1", "5 MusicOff 0"),
        MAP = Arrays.asList("4 MapLimit", "4 MapRoad", "3 MapArrow", "4 MapDist", "4 MapDistU", "4 MapNext", "4 MapRemain", "4 MapEta", "5 MapOn 1", "5 MapOff 0");
    static final class Rig {
        final Tuner t; final int port; Socket s; final List<byte[]> got = new ArrayList<>(); int seq;
        int feature = 4, received = 100, behind, failed, dropped = 6, page, stall = 170, live = 1; boolean night = true;
        Rig(int port) throws Exception {
            this.port = port;
            Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(assets, "layout.tsv")), StandardCharsets.UTF_8)); l.parseScenes(new String(Files.readAllBytes(Paths.get(assets, "scenes.tsv")), StandardCharsets.UTF_8));
            t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(assets, "glyphs.bin"))), port);
            t.setTime("11:01"); song(true); drive(450); t.link.start(); connect(); beat(3); quiet();
        }
        void song(boolean on) { if (on) t.setMusic(true, "Sick Enough to Die (feat. Mellow)", "MC MONG", new byte[]{1, 2, 3}); else t.setMusic(false, "", "", null); }
        void drive(int metres) { if (metres < 0) { t.setNav(null, ""); return; } Nav n = new Nav(); n.distance = metres; n.road = "示例西路"; n.next = "示例西路"; n.remain = 4200; n.seconds = 660; n.turn = 8; t.setNav(n, "11:12"); }
        void connect() throws Exception {
            for (int i = 0; ; i++) try { s = new Socket("127.0.0.1", port); break; } catch (IOException e) { if (i > 40) throw e; Thread.sleep(50); }
            final Socket me = s;
            Thread r = new Thread(() -> { try { DataInputStream in = new DataInputStream(me.getInputStream()); byte[] h = new byte[21]; while (true) { in.readFully(h); ByteBuffer v = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN); byte[] d = new byte[v.getInt(16)]; in.readFully(d); in.readFully(new byte[4]); if (v.getInt(8) == 0x4d) synchronized (got) { got.add(d); received++; } } } catch (IOException ignored) {} });
            r.setDaemon(true); r.start();
        }
        /** 仪表报一次状态和回执；真车 3.4 秒一次，这里 0.35 秒 */
        void beat(int times) throws Exception {
            for (int k = 0; k < times; k++) {
                byte[] d = new byte[144], v = "ic_V2.71/F510M".getBytes(StandardCharsets.UTF_8); System.arraycopy(v, 0, d, 64, v.length);
                ByteBuffer q = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN); int n; synchronized (got) { n = received; }
                q.putInt(0x3130494d).putInt(10).putInt(n).putInt(n - behind).putInt(n - behind).putInt(failed).putInt(dropped).putInt(night ? 0x100 : 0x200);
                q.put((byte) feature).put((byte) page).put((byte) 0).put((byte) 'S').putShort((short) (29 * 16)).putShort((short) 0).putShort((short) 0).put((byte) 'P').put((byte) 0).put((byte) live).putShort((short) stall);
                OutputStream o = s.getOutputStream(); o.write(Proto.frame(0x81, ++seq, d)); o.write(Proto.frame(0x4d, ++seq, q.array())); o.flush(); Thread.sleep(350);
            }
        }
        void quiet() throws Exception { for (int i = 0; i < 100 && t.link.pending() > 0; i++) Thread.sleep(30); Thread.sleep(400); synchronized (got) { got.clear(); } }
        /** 收到的命令：编号 元素 （显隐再带上值）；only 为真时只看音乐和地图 */
        List<String> seen(boolean only) throws Exception {
            for (int i = 0; i < 100 && t.link.pending() > 0; i++) Thread.sleep(30); Thread.sleep(150);
            List<String> o = new ArrayList<>();
            synchronized (got) { for (byte[] d : got) { if (d[1] >= 8) continue; int e = 2; while (d[e] != 0) e++; String n = new String(d, 2, e - 2, StandardCharsets.UTF_8); if (!only || n.startsWith("Music") || n.startsWith("Map")) o.add(d[1] + " " + n + (d[1] == 5 ? " " + d[e + 1] : "")); } }
            return o;
        }
        void end() { t.link.stop(); }
    }
    static boolean same(List<String> a, List<String> b) { List<String> x = new ArrayList<>(a), y = new ArrayList<>(b); Collections.sort(x); Collections.sort(y); return x.equals(y); }
    static List<String> both() { List<String> o = new ArrayList<>(MUSIC); o.addAll(MAP); return o; }
    static void way(Rig r, int done, int remain, boolean passed) { Nav n = new Nav(); n.distance = 450; n.road = n.next = "示例西路"; n.turn = 8; n.seconds = 660; n.done = done; n.remain = remain; n.passed = passed; r.t.setNav(n, "11:12"); }
    interface Job { void run(Rig r) throws Exception; }
    static Thread go(int port, String name, Job j) { Thread t = new Thread(() -> { try { Rig r = new Rig(port); j.run(r); r.end(); } catch (Throwable e) { check(name + "：测试本身出错", false, e); } }); t.start(); return t; }
    /** 平时不发；出现 change 之后完整补发一遍，而且只补一遍 */
    static Job again(String name, Job change, Job after) { return r -> {
        Thread.sleep(5200); r.beat(2); check(name + "：之前不重发", r.seen(true).isEmpty(), r.seen(true));
        r.quiet(); change.run(r); r.beat(1); if (after != null) after.run(r); r.beat(1);
        check(name + "：完整补发一遍", same(r.seen(true), both()), r.seen(true));
        r.quiet(); Thread.sleep(5200); r.beat(3); check(name + "：之后不再重发", r.seen(true).isEmpty(), r.seen(true)); }; }

    public static void main(String[] a) throws Exception {
        assets = a[0]; int p = Integer.parseInt(a[1]); List<Thread> all = new ArrayList<>();
        all.add(go(p++, "平稳", r -> {
            r.beat(6); check("平稳时音乐和地图一条都不发", r.seen(true).isEmpty(), r.seen(true));
            List<String> s = r.seen(false); check("车速和时间照样每轮都发", Collections.frequency(s, "1 Speed_dat") >= 4 && Collections.frequency(s, "4 ODO_text") >= 4 && Collections.frequency(s, "1 NavBgImg") >= 4, s);
            r.quiet(); r.beat(1); r.seen(false); StringBuilder h = new StringBuilder(); synchronized (r.got) { for (byte[] d : r.got) { for (byte b : d) h.append(String.format("%02x", b)); h.append('\n'); } } Files.write(Paths.get(a[2]), h.toString().getBytes());
            r.quiet(); r.song(false); r.beat(2); check("暂停：只发收起音乐", same(r.seen(true), Arrays.asList("5 MusicOn 0", "5 MusicOff 1")), r.seen(true));
            r.quiet(); r.song(true); r.beat(2); check("继续放同一首：只发显示音乐", same(r.seen(true), Arrays.asList("5 MusicOn 1", "5 MusicOff 0")), r.seen(true));
            r.quiet(); r.t.setMusic(true, "晴天", "MC MONG", new byte[]{9}); r.beat(2); check("换歌：只发歌名", same(r.seen(true), Arrays.asList("4 MusicT1", "4 MusicT2")), r.seen(true));
            r.quiet(); r.drive(300); r.beat(2); check("距离变了：只发距离", same(r.seen(true), Arrays.asList("4 MapDist")), r.seen(true));
            r.quiet(); r.drive(-1); r.beat(2); check("导航结束：只发收起地图", same(r.seen(true), Arrays.asList("5 MapOn 0", "5 MapOff 1")), r.seen(true));
        }));
        all.add(go(p++, "收起过", again("仪表收起过内容", r -> r.live = 0, r -> r.live = 1)));
        all.add(go(p++, "丢命令", again("仪表丢了命令", r -> r.dropped++, null)));
        all.add(go(p++, "执行失败", again("有命令没执行成功", r -> r.failed++, null)));
        all.add(go(p++, "计数归零", again("仪表计数重新开始", r -> { synchronized (r.got) { r.received = 1; } }, null)));
        all.add(go(p++, "积压", again("命令积压（行车页关着）", r -> r.behind = 16, r -> r.behind = 0)));
        all.add(go(p++, "长停顿", again("界面停过 1.5 秒", r -> r.stall = 1500, r -> r.stall = 170)));
        all.add(go(p++, "翻到音乐", again("翻到音乐页", r -> r.page = 3, null)));
        all.add(go(p++, "翻到地图", again("翻到地图页", r -> r.page = 4, null)));
        all.add(go(p++, "日夜", again("日夜切换", r -> r.night = false, null)));
        all.add(go(p++, "重连", again("断开重连", r -> { r.s.close(); r.received = 100; Thread.sleep(300); r.connect(); }, null)));
        all.add(go(p++, "长时间没消息", again("超过 9 秒没消息", r -> Thread.sleep(9300), null)));
        all.add(go(p++, "翻到别的页", r -> { r.page = 1; r.beat(2); r.page = 2; r.beat(2); r.page = 0; r.beat(2); check("翻到主页、轮胎、电能页不重发", r.seen(true).isEmpty(), r.seen(true)); }));
        all.add(go(p++, "限速", r -> { Thread.sleep(5200); r.beat(1); r.quiet(); for (int i = 0; i < 8; i++) { r.dropped++; r.beat(1); } int n = Collections.frequency(r.seen(true), "5 MusicOn 1"); check("一直丢命令时 5 秒内最多补发一次", n == 1, n); r.quiet(); Thread.sleep(5000); r.beat(2); n = Collections.frequency(r.seen(true), "5 MusicOn 1"); check("没补上的过后会补", n == 1, n); }));
        all.add(go(p++, "第 3 版固件", r -> { r.feature = 3; r.stall = 5000; Thread.sleep(5200); r.beat(3); check("第 3 版固件没有停顿数据，不误判", r.seen(true).isEmpty(), r.seen(true)); }));
        all.add(go(p++, "第 4 版固件", r -> { way(r, 1000, 9000, false); r.beat(2); r.quiet(); way(r, 5000, 5000, false); r.beat(2); check("固件没有进度条时不发进度命令", r.seen(true).equals(Arrays.asList("4 MapRemain")), r.seen(true)); }));
        all.add(go(p++, "进度条", r -> {
            r.feature = 5; r.beat(2); way(r, 1000, 9000, false); r.beat(2); r.quiet(); r.beat(3); check("进度没变时一条都不发", r.seen(true).isEmpty(), r.seen(true));
            way(r, 1010, 8990, false); r.beat(2); check("走了 10 米、画面看不出变化：不发", r.seen(true).isEmpty(), r.seen(true));
            way(r, 5000, 5000, false); r.beat(2); check("进度变了：只挪横线和箭头", same(r.seen(true), Arrays.asList("4 MapRemain", "1 MapBar", "1 MapMark")), r.seen(true));
            r.quiet(); way(r, 5000, 5000, true); r.beat(2); check("过了路口：收起转向箭头", same(r.seen(true), Arrays.asList("5 MapArrow 0", "4 MapDist", "4 MapDistU", "4 MapNext")), r.seen(true));
            r.quiet(); way(r, 5000, 5000, false); r.beat(2); check("恢复准确值：转向箭头回来", same(r.seen(true), Arrays.asList("5 MapArrow 1", "4 MapDist", "4 MapDistU", "4 MapNext")), r.seen(true));
            r.quiet(); r.t.waitNav(); r.beat(2); check("导航刚开始、地图还没给信息：换提示文字", same(r.seen(true), Arrays.asList("5 MapOn 0", "5 MapOff 1", "4 MapIdleL", "4 MapIdleR")), r.seen(true));
            r.quiet(); r.t.waitNav(); r.beat(2); check("一直等着时不重发", r.seen(true).isEmpty(), r.seen(true));
            r.drive(-1); r.beat(2); check("导航结束：提示文字改回来", same(r.seen(true), Arrays.asList("4 MapIdleL", "4 MapIdleR")), r.seen(true));
        }));
        for (Thread t : all) t.join();
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad == 0 ? 0 : 1);
    }
}
