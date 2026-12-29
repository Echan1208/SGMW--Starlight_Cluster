package com.sgmwstarlight.starcluster;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 记住上次的页面，连着真正的仪表程序跑。参数：模拟器 程序 布局 assets目录 日志前缀 端口 情形(back|home|pressed|old) */
public class PageTest {
    static int bad;
    static void check(String t, boolean ok, Object d) { if (!ok) bad++; System.out.println((ok ? "通过  " : "失败  ") + t + "  " + d); }

    public static void main(String[] a) throws Exception {
        int port = Integer.parseInt(a[5]); String c = a[6];
        Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3], "layout.tsv")), StandardCharsets.UTF_8)); l.parseScenes(new String(Files.readAllBytes(Paths.get(a[3], "scenes.tsv")), StandardCharsets.UTF_8));
        Tuner t = new Tuner(l, new Texts(Files.readAllBytes(Paths.get(a[3], "glyphs.bin"))), port);
        List<Integer> saved = Collections.synchronizedList(new ArrayList<>()), seen = new ArrayList<>();
        t.lastPage = c.equals("home") ? -1 : 3; t.pageKept = () -> saved.add(t.lastPage); t.setTime("08:00"); t.link.start();
        File log = new File(a[4] + ".log"); Process p = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(log).start(); PrintStream in = new PrintStream(p.getOutputStream(), true);
        // 开机时方向盘档位在第 3 档；pressed：App 连上之前车主已经往前翻了一页
        in.print("boot\ninit\ncar 0 P N 0 0 2 3 1\nhooktick 30\n" + (c.equals("pressed") ? "car 0 P N 0 0 0 3 1\nhooktick 5\n" : "") + "live " + port + " 11 33\n"); in.close();
        long t0 = System.currentTimeMillis(); Proto.Receipt last = null; boolean turned = false;
        while (p.isAlive() && System.currentTimeMillis() - t0 < 25000) {
            Proto.Receipt q = t.link.receipt;
            if (q != null) { last = q; if (seen.isEmpty() || seen.get(seen.size() - 1) != q.page) seen.add(q.page); if (c.equals("back") && q.page == 3 && !turned) { turned = true; t.page(1); } }
            Thread.sleep(30);
        }
        check("收到回执", last != null, seen);
        if (last != null) switch (c) {
            case "back": check("先在首页，再翻回上次的第 4 页，之后翻到别页也听", seen.equals(Arrays.asList(0, 3, 1)), seen); check("新的一页记下了", t.lastPage == 1 && !last.fresh && !saved.contains(0), saved); break;
            case "home": check("没有记录时留在首页", seen.equals(Arrays.asList(0)) && last.fresh && t.lastPage == -1, seen); break;
            case "pressed": check("车主已经翻过页：不抢，改记现在这页", seen.equals(Arrays.asList(1)) && t.lastPage == 1, seen + " " + saved); break;
            default: check("旧固件不报这一项：不翻页", !last.fresh && !seen.contains(3), seen + " " + last.feature);
        }
        if (last != null) check("命令没有失败和丢弃", last.failed == 0 && last.dropped == 0, last.applied + " " + last.failed + " " + last.dropped);
        check("仪表程序没出错", !new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).contains("FAULT"), "");
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad);
    }
}
