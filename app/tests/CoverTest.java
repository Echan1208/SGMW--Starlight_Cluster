package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** 封面能不能真的显示，显示时仪表会不会反复整页重画。参数：模拟器 程序 布局 assets目录 输出.json 端口 场景(play|pause|test|testoff|never) 固件功能版本(2|3)
 * 功能版本 2 的固件显示不了封面，App 应该什么都不做；3 才显示 */
public class CoverTest {
    static String field(String d, String n, String f) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"name\":\"" + n + "\"[^{}]*?\"" + f + "\":(-?\\d+)").matcher(d);
        return m.find() ? m.group(1) : "没找到";
    }
    static String rect(String d, String n) { return field(d, n, "x") + "," + field(d, n, "y") + "," + field(d, n, "w") + "," + field(d, n, "h"); }
    static int bad = 0;
    static void check(String t, boolean ok, String d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[5]); String c = a[6]; boolean three = a[7].equals("3");
        Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3], "layout.tsv")), StandardCharsets.UTF_8)); l.parseScenes(new String(Files.readAllBytes(Paths.get(a[3], "scenes.tsv")), StandardCharsets.UTF_8));
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.setTime("21:07"); if (three) l.setRect(l.byName.get("Speed_dat"), 470, 70, 320, 184);   /* 挪过的车速不能被图片设置拉回去 */ if (!c.equals("never")) t.setMusic(true, "歌", "手", new byte[]{1}); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream in = new PrintStream(p.getOutputStream(), true);
        in.print("boot\ninit\ng 2207dd60 1\nhooktick 30\ng 20292c7c 1 1\nlive " + port + " 16 33\ng 20292c7c 1 1\nhooktick 10\necho 联机时\nlog\nhooktick 60\necho 平稳后\nlog\necho 完\npeek 20291c18 1\ndump " + a[4] + "\n"); in.close();   // 模拟器不会解码图片，直接标成“已解码”
        long t0 = System.currentTimeMillis(); int step = 0; Proto.Receipt r = null;
        while (p.isAlive() && System.currentTimeMillis() - t0 < 35000) {
            long s = System.currentTimeMillis() - t0; if (t.link.receipt != null) r = t.link.receipt;
            if (step == 0 && s > 7000) { step = 1; if (c.equals("pause")) t.setMusic(false, "", "", null); if (c.startsWith("test")) t.pictureArea(true, 60, 110, 320, 240); }
            if (step == 1 && s > 11000) { step = 2; if (c.equals("testoff")) t.pictureArea(false, 60, 110, 320, 240); }
            Thread.sleep(20);
        }
        p.waitFor(); String d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8), log = new String(Files.readAllBytes(Paths.get(a[4] + ".log")), StandardCharsets.UTF_8);
        boolean play = c.equals("play") || c.equals("testoff"), cover = three && play, test = three && c.equals("test"); c = "固件" + a[7] + "/" + c;
        String box = rect(d, "JpegCardL"), right = rect(d, "JpegCardR");
        boolean seen = field(d, "JpegCardL", "visible").equals("1") && field(d, "MusicOn", "visible").equals("1");   // 封面框在“音乐内容”那一组里，整组收起时看不见
        check(c + "：封面" + (cover ? "显示" : "不显示"), seen == cover, box);
        if (cover) check(c + "：封面框位置大小", box.equals("72,138,224,224"), box);
        check(c + "：投图框" + (test ? "显示" : "不显示"), field(d, "JpegCardR", "visible").equals(test ? "1" : "0") && (!test || right.equals("60,110,320,240")), right);
        check(c + "：音乐内容" + (play || c.endsWith("/test") ? "显示" : "收起"), field(d, "MusicOn", "visible").equals(play || c.endsWith("/test") ? "1" : "0"), "");
        check(c + "：看不到歌词", !field(d, "LyricCur", "visible").equals("1"), "显示 " + field(d, "LyricCur", "visible"));
        String[] q = log.trim().split("\n"); check(c + "：歌词总开关一直关着", q[q.length - 1].trim().equals("00"), q[q.length - 1]);
        String live = log.substring(log.indexOf("联机时"), log.indexOf("平稳后")), calm = log.substring(log.indexOf("平稳后"), log.indexOf("完"));
        int most = 0; String who = ""; java.util.regex.Matcher m = java.util.regex.Pattern.compile("visible (\\w+) x(\\d+)").matcher(live); while (m.find()) if (Integer.parseInt(m.group(2)) > most) { most = Integer.parseInt(m.group(2)); who = m.group(1); }
        check(c + "：联机 16 秒里没有元素反复显示又隐藏", most <= 8, who + " " + most + " 次");
        if (!three) calm = calm.replaceAll("(move Speed_unit|move Speed_dat|resize Speed_dat) x1\\b", "");   // 旧固件收到图片设置后会把车速摆回默认一次；界面上旧固件已经不能开始投图测试
        check(c + "：平稳后没有任何重画", !calm.matches("(?s).*(visible|move|resize|invalidate).*"), calm.replace('\n', ' ').trim());
        check(c + "：没有失败和出错", r != null && r.failed == 0 && !log.contains("FAULT"), r == null ? "无回执" : r.applied + "/" + r.failed + "/" + r.dropped);
        check(c + "：车速位置", (field(d, "Speed_dat", "x") + "," + field(d, "Speed_dat", "y")).matches(three ? "470,70" : "480,(78|100)"), field(d, "Speed_dat", "x") + "," + field(d, "Speed_dat", "y"));
        System.out.println(c + (bad == 0 ? " 全部通过" : " " + bad + " 项失败")); System.exit(bad == 0 ? 0 : 1);
    }
}
