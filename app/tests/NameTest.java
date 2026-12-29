package com.sgmwstarlight.starcluster;

/** 分清歌名和歌词的规则，一条条试。不用安卓类 */
public class NameTest {
    static int bad, good;
    static final String WYY = "com.netease.cloudmusic.iot", X = "org.example.player";
    SongName n; long now = 1000000; long pos; String artist = "", album = ""; long ms; boolean known = true;
    NameTest(String pkg) { n = new SongName(pkg); }
    NameTest song(String artist, long ms) { this.artist = artist; this.ms = ms; return this; }
    /** 过了 wait 毫秒，歌名一栏变成 t */
    NameTest see(long wait, String t) { now += wait; pos += wait; n.see(t, artist, album, "", ms, known ? pos : -1, true, now); return this; }
    NameTest jump(long p) { pos = p; return this; }
    void is(String what, String want) { String got = n.title(); boolean ok = got.equals(want); if (ok) good++; else bad++; System.out.println((ok ? "通过 " : "失败 ") + what + (ok ? "" : "   得到“" + got + "”")); }
    static void ok(String what, boolean v) { if (v) good++; else bad++; System.out.println((v ? "通过 " : "失败 ") + what); }

    public static void main(String[] v) {
        NameTest a = new NameTest(WYY).song("Syence/LUX", 201000).see(0, "Mr Emotional"); a.is("网易云：刚换歌", "Mr Emotional");
        a.see(450, "作词 : Brayden James"); a.is("网易云：制作名单", "Mr Emotional"); int s = a.n.serial;
        a.see(1000, "作曲 : Zachary Montoya").see(9000, "Don't make this complicated").see(4000, "Mr Emotional").see(4000, "Oh"); a.is("网易云：歌词里正好唱到歌名", "Mr Emotional"); ok("网易云：整首都算同一首", a.n.serial == s && a.n.lyrics());
        a.song("Herme4", 180000).jump(0).see(0, "losing myself"); a.is("网易云：下一首", "losing myself"); ok("网易云：换歌算新的一首", a.n.serial == s + 1);
        a.see(3000, "leaving the ghost behind").jump(500).see(0, "leaving again"); a.is("网易云：拖回开头，还是同一首", "losing myself");
        a.jump(170000).see(0, "last line").jump(200).see(0, "losing myself").see(500, "作词 : A").see(3000, "leaving"); a.is("网易云：单曲循环", "losing myself");
        a.song("Syence/LUX", 201000).jump(60000).see(0, "作曲 : Zachary Montoya"); a.is("网易云：切回听过的歌，一来就是歌词", "Mr Emotional");
        a.song("新歌手", 99000).jump(0).see(0, "作曲 : Zachary Montoya"); a.is("网易云：换歌时先带着上一首的最后一句", ""); a.see(300, "新歌").see(500, "作词 : B").see(2000, "la la"); a.is("网易云：随后给出真歌名", "新歌");

        NameTest b = new NameTest(WYY).song("张叶蕾", 230000).jump(80000).see(0, "让我放下伪装"); b.is("半路打开：只有一句，先照样显示", "让我放下伪装");
        b.see(3000, "可你把我留在这个房间"); b.is("半路打开：认出是歌词，不当歌名", ""); ok("别处给的也是歌词：不要", !b.n.offer("让我放下伪装") && !b.n.offer("可你把我留在这个房间") && !b.n.offer("") && !b.n.offer(null));
        ok("播放通知里有真歌名：用它", b.n.offer("还是分开")); b.see(3000, "重回到过去"); b.is("之后一直用它", "还是分开");
        NameTest c = new NameTest(WYY).song("Toca Toca - Project X", 150000).jump(50000).see(0, "Te toca toca").see(3000, "Hey hey"); ok("歌名和歌手合在一栏：拆开", c.n.split()); c.is("拆出歌名", "Toca Toca"); ok("拆出歌手", c.n.artist().equals("Project X"));
        NameTest c2 = new NameTest(WYY).song("Project X", 150000).see(0, "Toca Toca").song("Toca Toca — Project X", 150000).see(500, "Te toca toca").see(2000, "Hey"); c2.is("歌手一栏中途变成“歌名 — 歌手”", "Toca Toca"); ok("歌手仍是原来的", c2.n.artist().equals("Project X"));
        NameTest c3 = new NameTest(WYY).song("甲", 100000); c3.known = false; c3.see(0, "歌一"); c3.is("第一次见到、还没有播放位置", "歌一"); c3.n.at(300, c3.now + 20); c3.see(500, "第一句").see(3000, "第二句"); c3.is("位置随后报上来：认得是开头", "歌一");
        NameTest c4 = new NameTest(WYY); c4.n.see("歌一", "甲", "", "", 100000, 65000, false, c4.now); c4.n.see("第一句", "甲", "", "", 100000, 66000, true, c4.now + 1000); c4.is("车机刚启动，停在半路的歌接着放", "歌一");

        NameTest c5 = new NameTest(WYY).song("甲", 200000).see(0, "歌一").see(5000, "一句").see(3000, "两句").jump(198000).see(0, "三句").jump(100).see(0, "歌二").see(500, "作词 : A").see(4000, "新句"); c5.is("网易云：同歌手、时长碰巧一样的下一首", "歌二");
        c5.jump(199000).see(0, "尾句").jump(100).see(0, "新句"); c5.is("网易云：单曲循环，一开头就是唱过的词", "歌二");

        NameTest d = new NameTest(X).song("The Weeknd", 200000).see(0, "Die For You").see(90000, "Die For You"); d.is("普通播放器", "Die For You");
        d.song("The Weeknd", 210000).jump(0).see(0, "Starboy"); d.is("普通播放器：同一歌手的下一首", "Starboy");
        d.jump(180000).see(0, "Starboy").jump(0).see(0, "Reminder"); d.is("普通播放器：时长碰巧一样的下一首", "Reminder"); ok("也算新的一首", d.n.serial == 3);
        NameTest e = new NameTest(X).song("The Weeknd", 0); e.known = false; e.see(0, "A").see(2000, "B").see(2000, "C").see(2000, "D"); e.is("不给时长和位置、连着切歌", "D"); ok("每首都算新的", e.n.serial == 4);
        NameTest f = new NameTest(X).song("FM 107.5", 0).see(0, "早间新闻").see(600000, "音乐早餐").see(600000, "路况"); f.is("电台换节目", "路况");
        NameTest f2 = new NameTest(WYY).song("播客", 0); f2.known = false; f2.see(0, "第一期").see(5000, "第二期"); f2.is("网易云里不给时长和位置的内容", "第二期");
        NameTest g = new NameTest(X).song("甲", 100000).see(0, "正在载入").see(800, "真歌名").see(90000, "真歌名"); g.is("先占位、后补歌名的播放器", "真歌名");
        NameTest h = new NameTest(X).song("甲", 100000).see(0, "歌一").see(9000, "第一句").see(4000, "第二句"); h.is("没见过的播放器放歌词：第二句起认出来", "歌一");
        h.song("乙", 120000).jump(0).see(0, "歌二").see(5000, "一句"); h.is("认出来以后，下一首不再闪歌词", "歌二");
        NameTest i = new NameTest(X).song("甲", 100000).jump(95000).see(0, "歌一"); i.see(1000, "歌二"); i.n.at(100, i.now + 200); i.is("先给新歌名、后给位置", "歌二"); i.pos = 100; i.see(30000, "歌二"); i.is("保持", "歌二");
        for (String q : new String[]{"作词 : A", "作曲：B", "词：C", "曲:D", "编曲 : E", "制作人：F", "Lyrics by：G", "Produced by: H", "OP: I", "混音师 : J"}) ok("制作名单：" + q, SongName.credit(q));
        for (String q : new String[]{"曲终人散", "词不达意", "Opera #2", "鼓励", "制作一个梦", "Mr Emotional", "Re: Stacks", "OP", "致词：你好".substring(0, 2), "Spirit"}) ok("不是制作名单：" + q, !SongName.credit(q));
        System.out.println(bad == 0 ? "全部通过 " + good : bad + " 项失败"); System.exit(bad == 0 ? 0 : 1);
    }
}
