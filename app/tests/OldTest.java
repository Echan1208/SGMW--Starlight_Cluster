package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 新 App 连第 1 版主题固件：只发车速和时间，不发它不认识的。参数：模拟器 第1版程序 第1版布局 assets目录 输出.json 端口 */
public class OldTest {
    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[5]); Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3], "layout.tsv")), StandardCharsets.UTF_8)); l.parseScenes(new String(Files.readAllBytes(Paths.get(a[3], "scenes.tsv")), StandardCharsets.UTF_8));
        l.setColor(l.byName.get("Trip_text"), "#FF8800");
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.setTime("21:07"); t.setMusic(true, "歌", "手", new byte[]{1}); Nav n = new Nav(); n.remain = 900; t.setNav(n, "18:05"); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream in = new PrintStream(p.getOutputStream(), true); in.print("boot\ninit\ng 2207dd60 1\nhooktick 30\nlive " + port + " 10 33\ndump " + a[4] + "\n"); in.close();
        Proto.Receipt r = null; long end = System.currentTimeMillis() + 25000; boolean five = false;
        while (p.isAlive() && System.currentTimeMillis() < end) { if (t.link.receipt != null) r = t.link.receipt; five |= t.link.five(); Thread.sleep(50); }
        p.waitFor(); String d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8);
        boolean ok = r != null && r.feature == 1 && !five && r.failed == 0 && r.dropped == 0 && r.applied > 5 && d.contains("\"text\":\"21:07\"") && d.contains("\"name\":\"Speed_dat\",\"type\":\"label\",\"x\":480,\"y\":100,\"w\":320,\"h\":184") && !d.contains("#FF8800") && t.link.picturesSent == 0;
        System.out.println((ok ? "通过" : "失败") + "  第 1 版固件兼容：" + (r == null ? "无回执" : "版本 " + r.feature + " 生效 " + r.applied + " 失败 " + r.failed + " 丢弃 " + r.dropped) + " 图片 " + t.link.picturesSent); System.exit(0);
    }
}
