package com.sgmwstarlight.starcluster;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** 电脑上的联调：真正的仪表程序在模拟器里跑，App 的通信代码和它对接。参数：模拟器 程序 布局 layout.tsv 输出.json */
public class LinkTest {
    static int bad, P = 20000; static byte[] glyphs;
    static void check(String what, boolean ok, Object extra) { System.out.println((ok ? "通过  " : "失败  ") + what + "  " + extra); if (!ok) bad++; }
    static boolean until(java.util.function.BooleanSupplier c, long ms) throws Exception { long end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (c.getAsBoolean()) return true; Thread.sleep(20); } return c.getAsBoolean(); }

    static String clock(String d) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\{[^{}]*\"name\":\"ODO_text\".*?(?=\\{\"|$)", java.util.regex.Pattern.DOTALL).matcher(d);
        if (!m.find()) return "没找到"; String q = m.group(), o = "" + (field(q, "visible").matches("1|true"));
        for (String f : new String[]{"x", "y", "w", "h", "text"}) o += " " + field(q, f); return o;
    }
    static String field(String q, String f) { java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + f + "\":\"?([^\",}]*)").matcher(q); return m.find() ? m.group(1) : "?"; }

    public static void main(String[] a) throws Exception {
        Path res = Paths.get(a[3]).getParent(); glyphs = Files.readAllBytes(res.resolve("glyphs.bin")); String scenes = new String(Files.readAllBytes(res.resolve("scenes.tsv")), StandardCharsets.UTF_8);
        Layout l = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3])), StandardCharsets.UTF_8)); l.parseScenes(scenes);
        if (a.length > 5) P = Integer.parseInt(a[5]);   // 端口起点，几份测试可以同时跑
        // ---- 只测逻辑 ----
        Layout.Item sp = l.byName.get("Speed_dat"), trip = l.byName.get("Trip_text");
        l.setAlpha(sp, 0); l.setShown(sp, false); l.setShown(l.byName.get("ICON_BrakeSystem"), false);
        check("车速和警示灯不能被隐藏或调淡", l.edits.isEmpty(), l.edits.size());
        l.setRect(sp, 5000, -900, 320, 128); check("拖不出屏幕", Arrays.equals(l.rect(sp), new int[]{960, 0, 320, 184}), Arrays.toString(l.rect(sp)));
        l.reset(sp); check("恢复后没有残留", l.edits.isEmpty(), "");
        List<Layout.Item> g = new ArrayList<>(); for (String n : Layout.GROUPS.get("小计里程")) g.add(l.byName.get(n));
        l.moveGroup(g, -500, 0); check("整组挪动保持相对位置", l.rect(g.get(1))[0] - l.rect(g.get(0))[0] == g.get(1).x - g.get(0).x, Arrays.toString(l.rect(g.get(0)))); for (Layout.Item i : g) l.reset(i);
        for (Map.Entry<String, String[]> q : Layout.GROUPS.entrySet()) for (String n : q.getValue()) if (l.byName.get(n) == null) check("分组里的元素存在 " + n, false, "");
        l.scaleText(sp, 100); check("改字号时框跟着变、中心不动", Arrays.equals(l.rect(sp), new int[]{552, 141, 175, 101}), Arrays.toString(l.rect(sp))); l.scaleText(sp, 183); check("字号改回来等于出厂", l.edits.isEmpty(), l.save());
        l.setRect(sp, 470, 100, 330, 170); l.setSize(sp, 160); l.setColor(trip, "#FF8800"); l.setAlpha(trip, 200); l.setShown(l.byName.get("ODO_unit"), false);
        String saved = l.save(); Layout l2 = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3])), StandardCharsets.UTF_8)); l2.restore("坏行\nSpeed_dat\trect\t1,2\nNoSuch\tsize\t9\n" + saved); check("保存再读回一致", saved.equals(l2.save()), saved.split("\n").length + " 行");
        for (Layout.Item i : l.items) if (i.type.equals("label") && i.h > 1 && (l.rect(i)[3] < l.size(i) || i.h < i.size)) check("文字框不能比字矮 " + i.name, false, "");
        // ---- 拆包：每次只给一个字节，前面夹乱码 ----
        int[] n = new int[1]; Proto.Parser p = new Proto.Parser(new Proto.Sink() { public void onStatus(Proto.Status s) { n[0]++; } public void onReceipt(Proto.Receipt r) {} });
        byte[] st = Proto.frame(0x81, 1, new byte[144]); ByteArrayOutputStream mix = new ByteArrayOutputStream(); mix.write(new byte[]{1, (byte) 0xa5, (byte) 0xff, 0x5a}); mix.write(st); mix.write(new byte[]{(byte) 0xa5, (byte) 0xff, 0x5a, (byte) 0xff, 9, 9}); mix.write(st);
        for (byte b : mix.toByteArray()) p.feed(new byte[]{b}, 1); check("半截和乱码中仍能拆出消息", n[0] == 2, n[0]);
        // ---- 和模拟仪表对接 ----
        Tuner t = new Tuner(l, new Texts(glyphs), P + 4, P + 5); t.setTime("21:07"); Link[] k = {t.link};
        k[0].start();
        Process sim = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).start();
        StringBuilder log = new StringBuilder(); Thread rd = new Thread(() -> { try (BufferedReader r = new BufferedReader(new InputStreamReader(sim.getInputStream()))) { for (String s; (s = r.readLine()) != null; ) synchronized (log) { log.append(s).append('\n'); } } catch (IOException ignored) {} }); rd.start();
        PrintStream in = new PrintStream(sim.getOutputStream(), true); in.print("boot\ninit\ng 2207dd60 1\nhooktick 30\nlive " + (P + 4) + " 21 33\ndump " + a[4] + "\n"); in.close();
        check("仪表连上并报版本", until(k[0]::ready, 6000), k[0].status == null ? "" : k[0].status.version); check("认出是小米主题固件", k[0].themed(), "");
        check("调整自动补发完", until(() -> k[0].pending() == 0, 3000), k[0].pending());
        check("回执：全部生效", until(() -> k[0].receipt != null && k[0].receipt.applied >= 8, 7000) && k[0].receipt.failed == 0 && k[0].receipt.dropped == 0, k[0].receipt == null ? "无回执" : "生效 " + k[0].receipt.applied + " 失败 " + k[0].receipt.failed + " 丢弃 " + k[0].receipt.dropped); check("回执带日夜状态", k[0].receipt != null && k[0].receipt.night, ""); check("认出第 2 版主题", k[0].five(), k[0].receipt.feature);
        t.page(3); t.setMusic(true, "夜曲 (Live at 测试现场) 特别加长版现场录音", "歌手\u3000A", new byte[]{1, 2, 3}); Nav nav = new Nav(); nav.limit = 60; nav.turn = 3; nav.distance = 1260; nav.remain = 12600; nav.done = 8400; nav.seconds = 1500; nav.road = "当前道路"; nav.next = "下一条道路"; t.setNav(nav, "18:05");
        check("切页命令生效", until(() -> k[0].receipt.page == 3, 7000), "第 " + k[0].receipt.page + " 页");
        long t0 = k[0].receipt.applied; for (int i = 0; i < 300; i++) { l.setRect(sp, 400 + i % 60, 90 + i % 20, 330, 170); t.apply(sp); Thread.sleep(8); }
        l.setRect(sp, 480, 100, 330, 170); t.apply(sp);
        t.setPictureGap(3); until(() -> k[0].pending() == 0, 3000);
        check("连续拖动不丢命令", until(() -> k[0].receipt.gap == 3 && k[0].receipt.applied > t0, 7000) && k[0].receipt.dropped == 0 && k[0].receipt.failed == 0, "又生效 " + (k[0].receipt.applied - t0));
        check("图片间隔已改成 3", k[0].receipt.gap == 3, k[0].receipt.gap);
        check("封面已发出", k[0].picturesSent > 0, k[0].picturesSent); t.pictureArea(true, 30, 106, 400, 300); byte[] junk = new byte[40000]; new Random(3).nextBytes(junk); for (int i = 0; i < 20; i++) { junk[0] = (byte) i; k[0].picture(junk.clone()); Thread.sleep(60); }
        boolean bar = k[0].progress();
        check("投图数据送达且没有坏包", until(() -> k[0].picturesSent > 5, 3000) && k[0].status.badFrames == 0, "发出 " + k[0].picturesSent + " 坏包 " + k[0].status.badFrames);
        // ---- 仪表断开、别的 App 占端口 ----
        check("仪表断开后能发现", until(() -> !k[0].connected(), 26000), ""); sim.waitFor(); rd.join(2000);
        check("模拟仪表没有出错", !log.toString().contains("FAULT") && new File(a[4]).exists(), log.toString().contains("FAULT") ? log : "");
        try (Socket s = new Socket("127.0.0.1", P + 5)) { check("备用端口也能连", until(k[0]::connected, 2000), ""); s.getOutputStream().write(st); check("老固件不会收到调试命令", until(k[0]::ready, 2000) && !k[0].themed(), ""); k[0].command("x", Proto.pictureGap(5)); Thread.sleep(500); check("老固件一个字节都没收到", s.getInputStream().available() == 0, s.getInputStream().available()); }
        Link other = new Link(new Link.Events() { public void onReady(Proto.Status s) {} public void onChange() {} }, P + 4); other.start(); check("端口被占会提示", until(() -> other.problem.contains("占用"), 3000), other.problem); other.stop(); k[0].stop();
        String d = new String(Files.readAllBytes(Paths.get(a[4])), StandardCharsets.UTF_8); String[] want = {"\"name\":\"Speed_dat\",\"type\":\"label\",\"x\":480,\"y\":100,\"w\":330,\"h\":170", "\"text_color\":\"#FF8800\"", "\"normal:font_size\":\"160\"", "\"text\":\"21:07\"", "\"text\":\"歌手 A\"", "NavArrow_rightW1", "\"text\":\"1.3\"", "\"text\":\"公里\"", "\"text\":\"进入 下一条道路\"", "\"text\":\"剩余 12.6 公里 · 25 分钟\"", "\"text\":\"预计 18:05 到达\""};
        if (bar) { want = Arrays.copyOf(want, want.length + 2); want[want.length - 2] = "\"name\":\"MapBar\",\"type\":\"view\",\"x\":958,\"y\":241,\"w\":102,\"h\":5,\"visible\":1"; want[want.length - 1] = "\"name\":\"MapMark\",\"type\":\"image\",\"x\":1048,\"y\":232,\"w\":24,\"h\":22,\"visible\":1"; }
        for (String w : want) check("仪表里的最终结果 " + w.replace("\"", ""), d.contains(w), "");
        check("时间没有被仪表自己藏掉，位置正确", clock(d).equals("true 1168 13 112 31 21:07"), clock(d));
        // ---- 白天主题：时间要变深色 ----
        Layout dl = Layout.parse(new String(Files.readAllBytes(Paths.get(a[3])), StandardCharsets.UTF_8)); dl.parseScenes(scenes); Tuner dt = new Tuner(dl, new Texts(glyphs), P + 6); dt.setTime("08:30"); dt.link.start();
        Process day = new ProcessBuilder(a[0], a[1], a[2]).redirectErrorStream(true).redirectOutput(new File(a[4] + ".log")).start(); PrintStream di = new PrintStream(day.getOutputStream(), true); di.print("boot\ninit\ng 2207dd60 2\nhooktick 5\nlive " + (P + 6) + " 5 33\ndump " + a[4] + ".day\n"); di.close();
        check("白天主题能认出来", until(() -> !dl.night, 6000), ""); day.waitFor(); dt.link.stop(); String dd = new String(Files.readAllBytes(Paths.get(a[4] + ".day")), StandardCharsets.UTF_8); int at = dd.indexOf("\"name\":\"ODO_text\""); check("什么都没调时，车速框够高、看得见", dd.contains("\"name\":\"Speed_dat\",\"type\":\"label\",\"x\":480,\"y\":100,\"w\":320,\"h\":184"), ""); check("白天主题下时间看得见", clock(dd).matches("true 1168 13 112 31 08:30"), clock(dd)); check("白天主题下时间是深色", dd.substring(at, at + 500).contains("#080D11"), "");
        System.out.println(bad == 0 ? "全部通过" : bad + " 项失败"); System.exit(bad == 0 ? 0 : 1);
    }
}
