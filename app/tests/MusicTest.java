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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** 自己识别音乐：授权、换歌、换 App、暂停、封面三种来源、原厂音源不算。用 界面截图/gen.py 生成的假安卓类。参数：assets */
public class MusicTest {
    static int bad;
    static void ok(String n, boolean v) { System.out.println((v ? "通过 " : "失败 ") + n); if (!v) bad++; }
    static boolean until(BooleanSupplier s, int ms) throws Exception { for (long e = System.currentTimeMillis() + ms; System.currentTimeMillis() < e; Thread.sleep(10)) if (s.getAsBoolean()) return true; return s.getAsBoolean(); }
    static BufferedImage flat(int c, int w, int h) { BufferedImage i = new BufferedImage(w, h, 1); for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) i.setRGB(x, y, c); return i; }
    static MediaMetadata song(String t, String a) { return new MediaMetadata().put("android.media.metadata.TITLE", t).put("android.media.metadata.ARTIST", a); }
    /** 仪表那边拿到的封面中间是什么颜色；没有封面是 -1 */
    static int seen(Tuner t) { try { byte[] c = t.cover(); if (c == null) return -1; BufferedImage i = ImageIO.read(new ByteArrayInputStream(c)); return i.getWidth() == 224 && i.getHeight() == 224 ? i.getRGB(112, 112) & 0xffffff : -2; } catch (Exception e) { return -3; } }
    static boolean near(int a, int b) { if (a < 0) return false; for (int s = 0; s < 24; s += 8) if (Math.abs((a >> s & 255) - (b >> s & 255)) > 12) return false; return true; }
    static byte[] jpeg(int c) throws Exception { ByteArrayOutputStream o = new ByteArrayOutputStream(); ImageIO.write(flat(c, 600, 400), "jpg", o); return o.toByteArray(); }

    public static void main(String[] v) throws Exception {
        String d = v[0] + "/";
        Context x = new Context();
        Tuner t = new Tuner(Layout.parse(new String(Files.readAllBytes(new File(d + "layout.tsv").toPath()), StandardCharsets.UTF_8)), new Texts(Files.readAllBytes(new File(d + "glyphs.bin").toPath())), 39990);
        MediaSessionManager s = x.getSystemService(MediaSessionManager.class);
        x.getPackageManager().labels.put("com.apple.android.music", "Apple Music");
        x.getPackageManager().labels.put("com.netease.cloudmusic.iot", "网易云音乐");
        MediaController apple = new MediaController("com.apple.android.music"), wy = new MediaController("com.netease.cloudmusic.iot"), radio = new MediaController("com.sgmw.local.media"), bt = new MediaController("com.android.bluetooth"), video = new MediaController("tv.danmaku.bili");
        apple.song(song("Die For You", "The Weeknd").put("android.media.metadata.ALBUM_ART", new Bitmap(flat(0xd02040, 800, 800))));
        apple.state(2);
        s.set(radio, apple, bt);

        NotificationManager.ok = false; LocalAdb.grants = false;
        MusicFeed f = new MusicFeed(x, t);
        ClusterService.music = f;
        f.start();
        ok("第一次启动自动授权一次", until(() -> LocalAdb.asked == 1, 1000) && LocalAdb.command.equals("cmd notification allow_listener com.sgmwstarlight.starcluster/.MusicListener 0"));
        Thread.sleep(200);
        ok("没授权成时不出错，仪表不显示音乐", !f.ready && !t.playing);
        f.stop(); Thread.sleep(100);
        f = new MusicFeed(x, t); ClusterService.music = f; f.start(); Thread.sleep(300);
        ok("之后启动不再自动授权（车主可能是故意关的）", LocalAdb.asked == 1);
        LocalAdb.grants = true;
        boolean[] told = new boolean[1];
        f.grant(() -> told[0] = true);
        final MusicFeed m = f;
        ok("按钮授权后马上开始识别", until(() -> m.ready && told[0] && s.listening(), 1500));
        Thread.sleep(300);
        ok("暂停着的歌不显示", !t.playing && m.song.isEmpty());

        apple.state(3);
        ok("开始播放：歌名、歌手", until(() -> t.playing && t.title.equals("Die For You") && t.artist.equals("The Weeknd"), 1000));
        ok("封面来自歌曲信息里的图片，裁成 224×224", until(() -> near(seen(t), 0xd02040), 1500));
        ok("界面显示来源和歌曲", m.app.equals("Apple Music") && m.song.equals("Die For You - The Weeknd"));
        x.getContentResolver().files.put("content://cover/2", jpeg(0x2060d0));
        apple.song(song("Starboy", "The Weeknd").put("android.media.metadata.ALBUM_ART_URI", "content://cover/2"));
        ok("换歌：歌名跟着换，封面从图片地址读", until(() -> t.title.equals("Starboy") && near(seen(t), 0x2060d0), 1500));
        apple.state(6);
        Thread.sleep(300);
        ok("缓冲时不闪回“暂未播放”", t.playing);

        MusicListener n = new MusicListener();
        n.onListenerConnected();
        Notification k = new Notification();
        k.category = "transport"; k.icon = new Icon(new Bitmap(flat(0x30b060, 256, 256)));
        k.extras.m.put("android.title", "晴天"); k.extras.m.put("android.text", "周杰伦");
        StatusBarNotification b = new StatusBarNotification(); b.p = "com.netease.cloudmusic.iot"; b.n = k;
        n.all = new StatusBarNotification[]{b};
        s.set(wy, apple, radio);
        wy.song(new MediaMetadata());
        Thread.sleep(300);
        ok("另一个 App 只是打开，不抢", t.title.equals("Starboy"));
        wy.state(3);
        ok("后开始播放的 App 优先；没有歌曲信息时从播放通知取歌名和封面", until(() -> t.title.equals("晴天") && t.artist.equals("周杰伦") && near(seen(t), 0x30b060), 1500));
        apple.state(2); wy.state(2);
        ok("都暂停：仪表收起", until(() -> !t.playing, 1000) && m.song.isEmpty());
        radio.song(song("FM107.5", "")); radio.state(3); s.set(radio, wy, apple, bt); bt.state(3); video.state(3); s.set(video, radio, bt, apple);
        Thread.sleep(400);
        ok("原厂电台、蓝牙和视频不算", !t.playing);
        apple.state(3);
        ok("再播放：恢复歌名和封面", until(() -> t.playing && t.title.equals("Starboy") && near(seen(t), 0x2060d0), 1500));
        apple.song(song("No Cover", "X").put("android.media.metadata.ALBUM_ART_URI", "content://missing"));
        ok("找不到封面时不留上一张", until(() -> t.title.equals("No Cover") && seen(t) == -1, 1500));
        s.set(radio); apple.gone();
        ok("App 退出：仪表收起", until(() -> !t.playing, 1000));
        s.set(apple); apple.state(3);
        ok("App 重新打开", until(() -> t.playing, 1000));
        NotificationManager.ok = false; n.onListenerDisconnected();
        ok("通知使用权被关掉：停止识别", until(() -> !m.ready, 1000) && !s.listening());
        NotificationManager.ok = true; n.onListenerConnected();
        ok("重新打开后自动恢复", until(() -> m.ready && s.listening(), 1000));
        f.stop();
        ok("断开连接：仪表收起，不再监听", until(() -> !t.playing && !s.listening() && apple.cb.isEmpty(), 1000));
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败");
        System.exit(bad == 0 ? 0 : 1);
    }
}
