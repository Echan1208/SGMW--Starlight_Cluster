package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 车主把车速改成白色后切换昼夜：白天不能白底白字。连着真正的仪表程序跑。参数：模拟器 程序 布局 assets目录 日志 端口 情形，用逗号连起来：颜色(#FFFFFF)、cover 放着有封面的歌、moved 挪过车速、size 改过字号、alpha 改过透明度、battery 挪过电量、test 用过投图测试、gap 改过图片间隔、saved 设置存下再读回（等于升级 App 后接着用）、none */
public class NightTest {
    static String read(String dir, String f) throws IOException { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }
    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[5]);
        Layout l = Layout.parse(read(a[3], "layout.tsv")); l.parseScenes(read(a[3], "scenes.tsv")); l.parseAdas(read(a[3], "adas.tsv"));
        List<String> k = Arrays.asList(a[6].split(",")); Layout.Item v = l.byName.get("Speed_dat");
        for (String c : k) if (c.startsWith("#")) l.setColor(v, c);
        if (k.contains("moved")) l.setRect(v, 470, 70, 320, 184);
        if (k.contains("size")) l.scaleText(v, 160);
        if (k.contains("alpha")) l.setAlpha(v, 240);
        if (k.contains("battery")) l.moveGroup(l.group("电量与续航"), 700, 380);
        if (k.contains("saved")) { String q = l.save(); l.restore(q); System.out.print(q.replaceAll("(?m)^", "  保存的设置 ")); System.out.println(); }
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.setTime("21:07"); if (k.contains("cover")) t.setMusic(true, "Headlights", "Eminem", new byte[]{1}); if (k.contains("gap")) t.setPictureGap(20); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4])).start(); PrintStream in = new PrintStream(p.getOutputStream(), true);
        in.print("boot\ninit\ncar 0 P N 0 0 0 6 1\ntheme\nhooktick 30\ng 20292c7c 1 1\ncolorof " + (a.length > 8 ? a[8] : "Speed_dat") + "\nswap 6.5 2 13 1 " + (a.length > 7 ? a[7] : "18.2") + " 2\nlive " + port + " 26 99\n"); in.close();
        if (k.contains("test")) { Thread.sleep(3000); t.pictureArea(true, 60, 110, 320, 240); Thread.sleep(2500); t.pictureArea(false, 60, 110, 320, 240); }
        p.waitFor();
        double day = -1, white = 0, longest = 0, from = -1, dayAll = 0, end = 26; String now = ""; int bad = 0;
        for (String s : new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8).split("\n")) {
            if (!s.matches("[0-9.]+ (切换到|颜色).*")) continue;
            System.out.println("  " + s); double at = Double.parseDouble(s.split(" ")[0]);
            if (from >= 0) { white += at - from; longest = Math.max(longest, at - from); from = -1; }
            if (s.contains("切换到")) day = s.contains("白天") ? at : -1; else now = s.substring(s.lastIndexOf(' ') + 1);
            if (day >= 0 && now.toUpperCase().startsWith("#FFFFFF")) from = at;
        }
        if (from >= 0) { white += end - from; longest = Math.max(longest, end - from); }
        boolean ok = longest < .5;
        System.out.printf("%s  白天里车速是白色（看不见）共 %.2f 秒，最长一段 %.2f 秒%n", ok ? "通过" : "失败", white, longest); System.exit(ok ? 0 : 1);
    }
}
