package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 自动减负：平时把隐藏的图片框缩到 1×1，投图测试前恢复、测完再缩。参数：模拟器 程序 布局 assets目录 输出.json 端口 固件(1|2) 场景(idle|on|off) */
public class RelaxTest {
    static final String[][] BOX = {{"JpegCardR", "836,106,410,330"}, {"LyricBgImg", "140,86,1000,180"}, {"NavBgImg", "0,0,410,240"}, {"NavLaneStrip", "464,300,352,48"}, {"JpegCardL", "30,106,410,330"}};
    static String box(String d, String n) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"name\":\"" + n + "\"[^{}]*?\"x\":(-?\\d+),\"y\":(-?\\d+),\"w\":(-?\\d+),\"h\":(-?\\d+)").matcher(d);
        return m.find() ? m.group(1) + "," + m.group(2) + "," + m.group(3) + "," + m.group(4) : "没找到";
    }
    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[5]); boolean two = a[6].equals("2"); int bad = 0; String who = "第" + a[6] + "版/" + a[7] + "  ";
        Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3], "layout.tsv")), StandardCharsets.UTF_8)); l.parseScenes(new String(Files.readAllBytes(Paths.get(a[3], "scenes.tsv")), StandardCharsets.UTF_8));
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.setTime("21:07"); if (two) t.setMusic(true, "歌", "手", new byte[]{1}); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream in = new PrintStream(p.getOutputStream(), true); in.print("boot\ninit\ng 2207dd60 1\nhooktick 30\nlive " + port + " 14 33\ndump " + a[4] + "\n"); in.close();
        long t0 = System.currentTimeMillis(); int step = 0; Proto.Receipt r = null;
        while (p.isAlive() && System.currentTimeMillis() - t0 < 30000) {
            long s = System.currentTimeMillis() - t0; if (t.link.receipt != null) r = t.link.receipt;
            if (step == 0 && s > 5000 && !a[7].equals("idle")) { t.pictureArea(true, 60, 110, 320, 240); step = 1; }
            if (step == 1 && s > 8500 && a[7].equals("off")) { t.pictureArea(false, 60, 110, 320, 240); step = 2; }
            Thread.sleep(20);
        }
        p.waitFor(); String d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8);
        for (String[] b : BOX) {
            String want = a[7].equals("on") ? b[1] : "0,0,1,1"; if (two && b[0].equals("JpegCardL")) want = "72,138,224,224";
            String got = box(d, b[0]); boolean ok = got.equals(want); if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + who + b[0] + " " + got + (ok ? "" : " 应为 " + want));
        }
        boolean clean = r != null && r.failed == 0 && r.dropped == 0 && !new String(Files.readAllBytes(Paths.get(a[4] + ".log")), StandardCharsets.UTF_8).contains("FAULT"); if (!clean) bad++;
        System.out.println((clean ? "通过  " : "失败  ") + who + "没有失败、丢弃和出错 " + (r == null ? "无回执" : r.applied + "/" + r.failed + "/" + r.dropped));
        String sp = box(d, "Speed_dat"); if (!sp.matches("480,100,(319|320),184")) { bad++; System.out.println("失败  " + who + "车速位置 " + sp); }
        System.out.println(who + (bad == 0 ? "全部通过" : bad + " 项失败")); System.exit(bad == 0 ? 0 : 1);
    }
}
