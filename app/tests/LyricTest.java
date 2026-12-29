package com.sgmwstarlight.starcluster;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.service.notification.StatusBarNotification;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/** 播放器把歌词放进歌名一栏（网易云车机版）：仪表要一直是真歌名，封面要出得来、不闪。用 界面截图/gen.py 生成的假安卓类。参数：assets 情形 端口 */
public class LyricTest {
    static int bad;
    static void ok(String n, boolean v, String d) { System.out.println((v ? "通过 " : "失败 ") + n + (v ? "" : "   " + d)); if (!v) bad++; }
    static byte[] jpeg(int c, int w) throws Exception { BufferedImage i = new BufferedImage(w, w, 1); for (int y = 0; y < w; y++) for (int x = 0; x < w; x++) i.setRGB(x, y, c); ByteArrayOutputStream o = new ByteArrayOutputStream(); ImageIO.write(i, "jpg", o); return o.toByteArray(); }
    static Bitmap flat(int c) { BufferedImage i = new BufferedImage(300, 300, 1); for (int y = 0; y < 300; y++) for (int x = 0; x < 300; x++) i.setRGB(x, y, c); return new Bitmap(i); }
    static String seen(byte[] c) throws Exception { if (c == null) return "没有"; int v = ImageIO.read(new ByteArrayInputStream(c)).getRGB(112, 112); int r = v >> 16 & 255, g = v >> 8 & 255, b = v & 255; return r > 150 && g < 90 && b < 90 ? "红" : g > 150 && r < 90 && b < 90 ? "绿" : b > 150 && r < 90 && g < 90 ? "蓝" : "别的"; }
    static MediaMetadata song(String t, String a, long ms) { MediaMetadata m = new MediaMetadata().put("android.media.metadata.TITLE", t).put("android.media.metadata.ARTIST", a); return ms > 0 ? m.put("android.media.metadata.DURATION", ms) : m; }

    /** 每 60 毫秒记一次仪表那边的歌名、歌手和封面 */
    static final class Log extends Thread {
        final Tuner t; final List<String> names = new ArrayList<>(), covers = new ArrayList<>(); volatile boolean stop; byte[] last = {}; boolean any;
        Log(Tuner t) { this.t = t; setDaemon(true); start(); }
        @Override public void run() { try { while (!stop) { String n = t.playing ? t.title + "|" + t.artist : "收起"; if (names.isEmpty() || !names.get(names.size() - 1).equals(n)) names.add(n); byte[] c = t.playing ? t.cover() : null; if (c != last || !any) { any = true; last = c; String s = seen(c); if (covers.isEmpty() || !covers.get(covers.size() - 1).equals(s)) covers.add(s); } Thread.sleep(20); } } catch (Exception e) { e.printStackTrace(System.out); } }
    }

    public static void main(String[] v) throws Exception {
        String d = v[0] + "/", kase = v[1]; int port = Integer.parseInt(v[2]);
        AtomicInteger asked = new AtomicInteger(), fail = new AtomicInteger(); int wait = kase.equals("slow") ? 1500 : 200;
        HttpServer web = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0); web.setExecutor(Executors.newCachedThreadPool(r -> { Thread q = new Thread(r); q.setDaemon(true); return q; }));
        web.createContext("/", x -> { asked.incrementAndGet(); try { Thread.sleep(wait); byte[] b = jpeg(x.getRequestURI().getPath().equals("/red") ? 0xe01010 : x.getRequestURI().getPath().equals("/green") ? 0x10d010 : 0x1010e0, 1200); if (fail.getAndDecrement() > 0) { x.sendResponseHeaders(503, -1); } else { x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); } } catch (Exception e) { } x.close(); });
        web.start(); String at = "http://127.0.0.1:" + port, URI = "android.media.metadata.ALBUM_ART_URI", ART = "android.media.metadata.ALBUM_ART";
        Context c = new Context(); String wyy = "com.netease.cloudmusic.iot"; c.getPackageManager().labels.put(wyy, "网易云音乐");
        Tuner t = new Tuner(Layout.parse(new String(Files.readAllBytes(new File(d + "layout.tsv").toPath()), StandardCharsets.UTF_8)), new Texts(Files.readAllBytes(new File(d + "glyphs.bin").toPath())), port + 1);
        MediaSessionManager s = c.getSystemService(MediaSessionManager.class); MediaController m = new MediaController(wyy); NotificationManager.ok = true;
        MusicFeed f = new MusicFeed(c, t); ClusterService.music = f; f.start(); Thread.sleep(200);
        String[] one = {"作词 : Brayden James", "作曲 : Zachary Montoya", "Don't make this complicated", "I thought that you were worth saving", "I had my head above the clouds", "Now my heart is cold"}, two = {"让我放下伪装", "可你把我留在这个房间", "重回到过去"};
        s.set(m); Log g = new Log(t);
        switch (kase) {
            case "slow": case "fail": {                                    // 首页：只有图片网址，下载比一句歌词还慢；fail 是前两次下载失败
                if (kase.equals("fail")) fail.set(2);
                m.song(song("Mr Emotional", "Syence/LUX", 201000).put(URI, at + "/red")); m.state(3, 0); Thread.sleep(400);
                int p = 400; for (String l : one) { m.song(song(l, "Syence/LUX", 201000).put(URI, at + "/red")); m.state(3, p); Thread.sleep(900); p += 900; }
                if (kase.equals("fail")) Thread.sleep(6000);
                ok("第一首：封面出来了", g.covers.contains("红"), g.covers.toString());
                ok("第一首：最后还是真歌名", t.title.equals("Mr Emotional") && t.artist.equals("Syence/LUX"), g.names.toString());
                int n = asked.get(); ok("封面没有反复下载", n <= (kase.equals("fail") ? 4 : 2), n + " 次");
                m.song(song("还是分开", "张叶蕾", 230000).put(URI, at + "/blue")); m.state(3, 0); Thread.sleep(400);
                for (String l : two) { m.song(song(l, "张叶蕾", 230000).put(URI, at + "/blue")); Thread.sleep(900); }
                ok("第二首：从头到尾只有真歌名，没有闪过歌词", g.names.stream().filter(q -> q.endsWith("张叶蕾")).allMatch(q -> q.equals("还是分开|张叶蕾")) && t.title.equals("还是分开"), g.names.toString());
                ok("第二首：封面换了，中间没有掉回音符图", g.covers.get(g.covers.size() - 1).equals("蓝") && (kase.equals("fail") || !g.covers.subList(g.covers.indexOf("红"), g.covers.size()).contains("没有")), g.covers.toString());
                break; }
            case "blink": {                                                // 每句歌词先给一份没有图的，再给有图的
                m.song(song("Alone", "SHaDow（影）/NCTM", 158000)); m.state(3, 0); Thread.sleep(150); m.song(song("Alone", "SHaDow（影）/NCTM", 158000).put(ART, flat(0xe01010))); Thread.sleep(400);
                for (String l : one) { m.song(song(l, "SHaDow（影）/NCTM", 158000)); Thread.sleep(400); if (!l.startsWith("I ")) m.song(song(l, "SHaDow（影）/NCTM", 158000).put(ART, flat(0xe01010))); Thread.sleep(300); }
                ok("封面出来后不再闪", g.covers.indexOf("红") >= 0 && g.covers.indexOf("红") == g.covers.size() - 1, g.covers.toString());
                ok("歌名是真歌名", t.title.equals("Alone"), g.names.toString()); break; }
            case "first": {                                                // 只有换歌那一下带图，120 毫秒内就被歌词顶掉
                m.song(song("旧歌", "甲", 100000).put(ART, flat(0x10d010))); m.state(3, 0); Thread.sleep(500);
                m.song(song("Alone", "乙", 158000).put(ART, flat(0xe01010))); Thread.sleep(40); for (String l : one) { m.song(song(l, "乙", 158000)); Thread.sleep(300); }
                ok("一闪而过的真歌名和封面也抓得到", t.title.equals("Alone") && seen(t.cover()).equals("红"), g.names + " " + g.covers); break; }
            case "note": case "uri": {                                     // 换歌那一下，播放通知（或图片地址）还是上一首的，过一会儿才换
                boolean note = kase.equals("note"); MusicListener l = new MusicListener(); StatusBarNotification b = new StatusBarNotification(); b.p = wyy; b.n = new Notification(); b.n.category = "transport"; b.n.extras.m.put("android.title", "Mr Emotional"); b.n.extras.m.put("android.mediaSession", m.getSessionToken()); b.n.icon = new Icon(flat(0xe01010)); if (note) { l.all = new StatusBarNotification[]{b}; l.onListenerConnected(); }
                MediaMetadata x = song("Mr Emotional", "Syence/LUX", 201000); if (!note) x.put(URI, at + "/red"); m.song(x); m.state(3, 0); Thread.sleep(1500);
                ok("第一首的封面", seen(t.cover()).equals("红"), g.covers.toString());
                x = song("还是分开", "张叶蕾", 230000); if (!note) x.put(URI, at + "/red"); m.song(x); m.state(3, 0); Thread.sleep(note ? 900 : 100); b.n.icon = new Icon(flat(0x1010e0));
                for (int i = 0; i < 5; i++) { x = song(two[i % 3] + i, "张叶蕾", 230000); if (!note) x.put(URI, at + "/blue"); m.song(x); Thread.sleep(700); }
                ok("第二首：最后是自己的封面", seen(t.cover()).equals("蓝"), g.covers.toString()); ok("第二首：歌名", t.title.equals("还是分开"), g.names.toString());
                Thread.sleep(2500); ok("之后不再变", seen(t.cover()).equals("蓝") && g.covers.indexOf("蓝") == g.covers.size() - 1, g.covers.toString()); break; }
            case "bare": {                                                 // 播放器不给时长也不给位置：歌词没法和歌名分开，但封面要在
                m.song(song("Alone", "乙", 0).put(URI, at + "/red")); m.state(3); for (int i = 0; i < 8; i++) { Thread.sleep(300); m.song(song("第" + i + "句", "乙", 0).put(URI, at + "/red")); }
                Thread.sleep(400); ok("封面在，只下载一次", seen(t.cover()).equals("红") && asked.get() == 1, g.covers + " " + asked.get()); break; }
            case "album": {                                                // 普通播放器：同一张专辑连着放，封面不闪、不重下
                for (int i = 0; i < 4; i++) { m.song(song("歌" + i, "甲", 200000 + i * 5000).put(URI, at + "/green")); m.state(3, 0); Thread.sleep(700); }
                ok("歌名跟着换", t.title.equals("歌3") && g.names.size() == 5, g.names.toString()); ok("封面一直在，只下载一次", asked.get() == 1 && g.covers.indexOf("绿") == g.covers.size() - 1, g.covers + " " + asked.get()); break; }
            default: break;
        }
        System.out.println("  歌名 " + g.names); System.out.println("  封面 " + g.covers + "，下载 " + asked.get() + " 次");
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad == 0 ? 0 : 1);
    }
}
