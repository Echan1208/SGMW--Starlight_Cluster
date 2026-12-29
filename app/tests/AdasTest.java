package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/** 普通版和辅助驾驶版固件都由 App 自己认出来，车速位置各用各的。参数：模拟器 程序 布局 assets目录 输出json 端口 yes|no(这份固件是不是辅助驾驶版) */
public class AdasTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }
    static String at(Layout l, String n) { Layout.Item i = l.byName.get(n); return i.x + "," + i.y + "," + i.w + "," + i.h; }
    static String read(String dir, String f) throws IOException { return new String(Files.readAllBytes(Paths.get(dir, f)), StandardCharsets.UTF_8); }

    public static void main(String[] a) throws Exception {
        boolean yes = a[6].equals("yes"); int port = Integer.parseInt(a[5]);
        Layout l = Layout.parse(read(a[3], "layout.tsv")); l.parseScenes(read(a[3], "scenes.tsv")); l.parseAdas(read(a[3], "adas.tsv"));
        // ---- 来回切换不走样 ----
        String s0 = at(l, "Speed_dat"), u0 = at(l, "Speed_unit"); Layout.Row road = l.scenes.get("homen").get(l.byName.get("DrivingBg_Lane")), day = l.scenes.get("homedh").get(l.byName.get("DrivingBg_Lane"));
        String pic = road.image, m0 = at(l, "MapArrow"); Layout.Row arrow = l.scenes.get("mapn").get(l.byName.get("MapArrow")), arrowDay = l.scenes.get("mapdh").get(l.byName.get("MapArrow"));
        l.setAdas(true); check("切到辅助驾驶版：车速、单位放高，预览里有路面", at(l, "Speed_dat").equals("480,78,320,184") && at(l, "Speed_unit").equals("611,234,58,32") && road.image.equals("Road1") && day.image.equals("Road2") && road.w == 256 && l.scenes.get("mapdh").get(l.byName.get("Speed_dat")).y == 78, at(l, "Speed_dat"));
        check("转向箭头缩小、放到巡航和限速图标下面", at(l, "MapArrow").equals("944,158,72,72") && arrow.y == 158 && arrow.w == 72 && arrowDay.h == 72 && arrow.image.startsWith("NavArrow_"), at(l, "MapArrow"));
        check("路面图片在素材里", Files.exists(Paths.get(a[3], "img", "Road1.png")) && Files.exists(Paths.get(a[3], "img", "Road2.png")), "");
        l.setAdas(false); check("切回普通版：和原来一样", at(l, "Speed_dat").equals(s0) && at(l, "Speed_unit").equals(u0) && road.image.equals(pic) && road.w == 16 && at(l, "MapArrow").equals(m0) && m0.equals("944,130,96,96") && arrow.w == 96, s0 + " " + u0);
        l.setAdas(!yes);                                       // 故意先记成另一版
        int[] times = new int[1];
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port); t.kind = () -> times[0]++; t.setTime("21:07"); t.link.start();
        Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream in = new PrintStream(p.getOutputStream(), true);
        in.print("boot\ninit\ncar 0 P N 0 0 0 3 1\nhooktick 30\nlive " + port + " 8 33\ndump " + a[4] + "\n"); in.close();
        Proto.Receipt r = null; long t0 = System.currentTimeMillis();
        while (p.isAlive() && System.currentTimeMillis() - t0 < 25000) { Proto.Receipt q = t.link.receipt; if (q != null) r = q; Thread.sleep(40); }
        check("认出是哪一版，只改记一次", r != null && r.adas == yes && l.adas == yes && times[0] == 1 && !r.hybrid, times[0]);
        String d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8);
        for (String[] w : new String[][]{{"Speed_dat", yes ? "78" : "100"}, {"Speed_unit", yes ? "234" : "265"}}) {
            Matcher m = Pattern.compile("\\{[^{}]*\"name\":\\s*\"" + w[0] + "\"[^{}]*").matcher(d); String z = m.find() ? m.group() : "";
            Matcher y = Pattern.compile("\"y\":\\s*(-?\\d+)").matcher(z); check("仪表上 " + w[0] + " 的高度", y.find() && y.group(1).equals(w[1]), z.length() > 120 ? z.substring(0, 120) : z);
        }
        if (yes) { Matcher m = Pattern.compile("\\{[^{}]*\"name\":\\s*\"DrivingBg_Lane\"[^{}]*").matcher(d); String z = m.find() ? m.group() : ""; Matcher x = Pattern.compile("\"x\":\\s*(-?\\d+)").matcher(z), y = Pattern.compile("\"y\":\\s*(-?\\d+)").matcher(z); check("路面图在车模下面，没有跑到左上角", x.find() && y.find() && x.group(1).equals("512") && y.group(1).equals("274"), z.length() > 120 ? z.substring(0, 120) : z); }
        String[] box = System.getProperty("arrow", yes ? "944,158,72" : "944,130,96").split(","); Matcher am = Pattern.compile("\\{[^{}]*\"name\":\\s*\"MapArrow\"[^{}]*").matcher(d); String az = am.find() ? am.group() : ""; boolean same = !az.isEmpty();
        for (int i = 0; i < 3; i++) { Matcher v = Pattern.compile("\"" + "xyw".charAt(i) + "\":\\s*(-?\\d+)").matcher(az); same &= v.find() && v.group(1).equals(box[i]); }
        check("仪表上转向箭头的位置和 App 里记的一样", same, az.length() > 120 ? az.substring(0, 120) : az);
        check("命令没有失败和丢弃", r != null && r.failed == 0 && r.dropped == 0, r == null ? "" : r.applied);
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
}
