package com.sgmwstarlight.starcluster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** 仪表上的全部元素、出厂位置，以及用户的调整。不依赖安卓。 */
final class Layout {
    static final class Item {
        String name, type, text, image, font, color, nightColor, dayColor, align;
        int parent, x, y, w, h, size, alpha, radius;
        /** 上一层元素 */
        Item up;
        boolean shown, vertical, reverse;

        /** 警示灯、辅助驾驶提示、弹窗、车速、挡位：只许挪动，不许隐藏或调淡 */
        boolean protectedItem() { return name.startsWith("ICON_") || name.startsWith("ADAS_") || name.contains("Popups") || name.equals("Speed_dat") || name.equals("MainGear") || name.startsWith("Bg_Mask") || name.startsWith("radar_") || name.startsWith("BatSoc_") || name.equals("driving_page"); }
    }
    /** 一项调整；为 null 的字段表示不改 */
    static final class Edit {
        int[] rect; Integer size, alpha; String color, text; Boolean show;
        boolean empty() { return rect == null && size == null && alpha == null && color == null && text == null && show == null; }
    }

    /** 正在用的那一套（见 bottom）的全部元素 */
    volatile List<Item> items = new ArrayList<>();
    volatile Map<String, Item> byName = new LinkedHashMap<>();
    final Map<String, Edit> edits = Collections.synchronizedMap(new TreeMap<>());

    /** 夜间主题。仪表换主题时会自己改文字颜色，预览和“恢复颜色”要跟着 */
    volatile boolean night = true;
    /** 混动车。由新固件的回执告诉，App 记住上次连的是哪种 */
    volatile boolean hybrid;
    /** 仪表刷的是不是辅助驾驶版固件。由回执告诉，App 记住上次连的是哪种 */
    volatile boolean adas;
    /** 辅助驾驶版位置不同的几个元素：另一版的位置和图片（切换时和现在的对调） */
    private static final class Other { Item item; int[] rect; String[] image; }
    private List<Other> others = new ArrayList<>();
    void parseAdas(String tsv) {
        for (String line : tsv.split("\n")) {
            String[] c = line.split("\t", -1);
            if (c.length != 7) continue;
            Other o = new Other();
            o.item = byName.get(c[0]);
            o.rect = new int[]{Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]), Integer.parseInt(c[4])};
            o.image = c[5].isEmpty() ? null : new String[]{c[5], c[6]};
            others.add(o);
        }
    }
    void setAdas(boolean on) {
        if (spare != null) spare.setAdas(on);
        if (on == adas) return;
        adas = on;
        for (Other o : others) {
            Item i = o.item;
            int[] was = {i.x, i.y, i.w, i.h}, r = o.rect;
            String[] pic = {null, null};
            i.x = r[0]; i.y = r[1]; i.w = r[2]; i.h = r[3];
            for (Map.Entry<String, Map<Item, Row>> e : scenes.entrySet()) {
                Row w = e.getValue().get(i);
                if (w == null) continue;
                int k = e.getKey().endsWith("d") || e.getKey().endsWith("dh") ? 1 : 0;
                pic[k] = w.image;
                w.x = r[0]; w.y = r[1]; w.w = r[2]; w.h = r[3];
                if (o.image != null) w.image = o.image[k];
            }
            o.rect = was;
            if (o.image != null) o.image = pic;
        }
    }

    // ---- 新旧两代固件的布局 ----
    /** 第 14 版固件起：电量和油量在底栏，混动电能页有能量流图。更早的固件用原来那一套（assets/old） */
    static final int BOTTOM_SINCE = 14;
    private static final String TAG = "layout\t14";
    /** 现在用的是不是第 14 版起的布局。由回执告诉，App 记住上次连的是哪种 */
    volatile boolean bottom = true;
    /** 暂时不用的另一套 */
    private Layout spare;
    /** 两套布局各存一份调整：0 旧固件，1 第 14 版起；null 表示还没有自己的一份 */
    final String[] kept = new String[2];

    /** 读入两套布局。file：给出文件名，返回内容 */
    static Layout load(java.util.function.Function<String, String> file) {
        Layout[] l = new Layout[2];
        for (int k = 0; k < 2; k++) {
            String dir = k == 0 ? "old/" : "";
            l[k] = parse(file.apply(dir + "layout.tsv"));
            l[k].parseScenes(file.apply(dir + "scenes.tsv"));
            l[k].parseAdas(file.apply(dir + "adas.tsv"));
        }
        l[1].spare = l[0];
        return l[1];
    }
    private void swap() {
        List<Item> i = items; items = spare.items; spare.items = i;
        Map<String, Item> n = byName; byName = spare.byName; spare.byName = n;
        Map<String, Map<Item, Row>> s = scenes; scenes = spare.scenes; spare.scenes = s;
        List<Other> o = others; others = spare.others; spare.others = o;
        bottom = !bottom;
    }
    /** App 刚打开时：上次连的是哪种固件，两套布局存过的调整 */
    void begin(boolean on, String old, String now) {
        kept[0] = old; kept[1] = now;
        if (spare != null && on != bottom) swap();
        take();
    }
    /** 换成另一代固件的布局，调整也换成那一套自己的。那一套还没有存过时，从现在这份带过去 */
    void setBottom(boolean on) {
        if (spare == null || on == bottom) return;
        kept[bottom ? 1 : 0] = save();
        swap();
        take();
    }
    private void take() {
        String own = kept[bottom ? 1 : 0], other = kept[bottom ? 0 : 1];
        restore(own != null ? own : other != null ? other : "");
    }

    String baseColor(Item i) { return baseColor(i, night); }
    private static String baseColor(Item i, boolean night) { String c = night ? i.nightColor : i.dayColor; return c != null ? c : i.color; }

    /** 一页画面里某个元素当时的样子（由真正的仪表程序在模拟器里画出来后导出） */
    static final class Row { Item item; int x, y, w, h, alpha; float value; String text, image, fill, color; }
    /** 画面名（home、tyre、power、music、map，另有 sport、boost 两种状态）+ n 夜间 / d 白天；混动车的后面再加 h */
    volatile Map<String, Map<Item, Row>> scenes = new LinkedHashMap<>();
    /** 五个页面，顺序和仪表上的页码一致 */
    static final String[][] SCENES = {{"home", "主页"}, {"tyre", "轮胎"}, {"power", "电能"}, {"music", "音乐"}, {"map", "地图"}};

    /** 左侧列表：分类 → 对应的画面 */
    static final Map<String, String> SECTIONS = new LinkedHashMap<>();
    static final Map<String, String[]> GROUPS = new LinkedHashMap<>();
    private static final Map<String, String> SECTION_OF = new java.util.HashMap<>();
    private static void section(String name, String scene) { SECTIONS.put(name, scene); }
    private static void group(String section, String name, String... widgets) { GROUPS.put(name, widgets); SECTION_OF.put(name, section); }
    static String sectionOf(String group) { return SECTION_OF.get(group); }
    private static final java.util.Set<String> ONLY_EV = new java.util.HashSet<>(), ONLY_HYBRID = new java.util.HashSet<>(), ONLY_OLD = new java.util.HashSet<>(), ONLY_NEW = new java.util.HashSet<>();
    /** 这一项在这辆车现在的仪表上有没有：分纯电和混动，也分新旧固件 */
    boolean fits(String group) { return !(hybrid ? ONLY_EV : ONLY_HYBRID).contains(group) && !(bottom ? ONLY_OLD : ONLY_NEW).contains(group); }
    /** 名称和单位画在同一张底图上，数字单独放大会压到旁边 */
    static boolean sizeLocked(String group) { return "能耗与里程".equals(group); }
    /** 颜色由仪表按模式自己定，改了也会被马上改回去 */
    static boolean colorLocked(String group) { return "驾驶模式".equals(group) || "EV/HEV 标识".equals(group); }
    static {
        section("通用元素", "home"); section("主页", "home"); section("轮胎页", "tyre"); section("电能页", "power"); section("音乐页", "music"); section("地图页", "map"); section("提示与警告", "home");
        String c = "通用元素";
        group(c, "车速", "Speed_dat");
        group(c, "车速单位", "Speed_unit");
        group(c, "挡位", "MainGear");
        group(c, "车辆模型", "radar_D");
        group(c, "模式氛围光", "DriveMode_EV", "DriveMode_PHEV");
        group(c, "电量与续航", "BatterySoc_ICON", "BatSoc_dat", "BatSoc_unit", "BatRange_dat", "BatRange_unit", "BatSoc_bar");
        group(c, "油量与续航", "FuelOil_ICON", "MiFuelPct", "MiFuelPctU", "FuelOilRange_dat", "FuelOilRange_unit", "FuelOil_bar");
        group(c, "EV/HEV 标识", "ICON_EVorHEV");
        group(c, "时间", "ClockTime");
        group(c, "总里程", "ODO_data", "ODO_unit");
        group(c, "页面指示图标", "MiTabs");
        group(c, "驾驶模式", "ModeText", "ModeLine");
        c = "主页";
        group(c, "小计里程", "Trip_text", "Trip_unit", "Trip_data");
        group(c, "输出功率", "Power_text", "Power_unit", "Power_data");
        String[][] t = {{"左前轮胎", "LF"}, {"左后轮胎", "LR"}, {"右前轮胎", "RF"}, {"右后轮胎", "RR"}};
        for (String[] q : t) group("轮胎页", q[0], "TirePressure_" + q[1], "TirePressure_" + q[1] + "data", "TirePressure_" + q[1] + "unit", "TireTemp_" + q[1] + "data", "TireTemp_" + q[1] + "unit");
        c = "电能页";
        String[][] e = {{"功率占比", "PowerPct"}, {"电压", "Voltage"}, {"电流", "Current"}, {"电机转速", "MotorSpeed"}};
        for (String[] q : e) { group(c, q[0], q[1] + "_text", q[1] + "_unit", q[1] + "_data"); ONLY_EV.add(q[0]); }
        String[][] p = {{"近50km电耗", "Page3_AvgEngConsp_Bat"}, {"近50km油耗", "Page3_AvgEngConsp_Fuel"}, {"总续航", "Page5_TotalRange_"}, {"HEV里程", "Page5_HEVOdo_"}};
        for (String[] q : p) { group(c, q[0], q[1] + "Text", q[1] + "Unit", q[1] + "Dat"); ONLY_HYBRID.add(q[0]); ONLY_OLD.add(q[0]); }
        group(c, "能量流图", "MiFlow");
        group(c, "能耗与里程", "MiHevT", "Page3_AvgEngConsp_Dat", "Page3_AvgEngConsp_BatDat", "Page3_AvgEngConsp_FuelDat", "Page5_PowerPct_Dat", "Page5_TotalRange_Dat", "Page5_HEVOdo_Dat");
        for (String q : new String[]{"能量流图", "能耗与里程"}) { ONLY_HYBRID.add(q); ONLY_NEW.add(q); }
        ONLY_HYBRID.add("油量与续航"); ONLY_HYBRID.add("EV/HEV 标识");
        c = "音乐页";
        group(c, "专辑封面", "JpegCardL", "MusicFrame", "MusicNone");
        group(c, "歌曲名称", "MusicT1", "MusicT2");
        group(c, "歌手名称", "MusicArtist");
        group(c, "未播放提示", "MusicIdle");
        c = "地图页";
        group(c, "限速标志", "MapSign", "MapLimit", "MapLimitT");
        group(c, "当前道路", "MapRoad");
        group(c, "转向指引", "MapArrow");
        group(c, "路口距离", "MapDist", "MapDistU");
        group(c, "下一道路", "MapNext");
        group(c, "行程信息", "MapRemain", "MapEta");
        group(c, "未导航提示", "MapIdleL", "MapIdleR");
        c = "提示与警告";
        group(c, "READY 指示灯", "ICON_READY");
        group(c, "左转向指示灯", "ICON_TrunLeft");
        group(c, "右转向指示灯", "ICON_TrunRight");
        group(c, "倒车雷达", "radar_R");
        group(c, "顶部提示窗", "ADAS_Popups", "ADAS_PopupsText", "ADAS_Popups_DrTakovRqst", "ADAS_Popups_DrTakovRqstICON", "ADAS_Popups_DrTakovRqstText");
        group(c, "故障提示窗", "Motormeter_Popups", "Motormeter_PopupsText");
    }

    static Layout parse(String tsv) {
        Layout l = new Layout();
        for (String line : tsv.split("\n")) {
            if (line.isEmpty()) continue;
            String[] c = line.split("\t", -1);
            Item i = new Item();
            i.parent = Integer.parseInt(c[0]); i.name = c[1]; i.type = c[2];
            i.x = Integer.parseInt(c[3]); i.y = Integer.parseInt(c[4]); i.w = Integer.parseInt(c[5]); i.h = Integer.parseInt(c[6]);
            i.shown = c[7].equals("1"); i.alpha = Integer.parseInt(c[8]); i.text = c[9]; i.image = c[10];
            i.size = Integer.parseInt(c[11]); i.font = c[12]; i.color = c[13]; i.align = c[14];
            i.vertical = c[15].equals("1"); i.reverse = c[16].equals("1"); i.radius = Integer.parseInt(c[17]);
            if (i.name.equals("ClockTime") || i.name.equals("JpegCardL")) i.shown = true;   // 布局里是藏着的，用到时由固件或 App 打开
            int[] r = tall(i, new int[]{i.x, i.y, i.w, i.h}, i.size);
            i.y = r[1]; i.h = r[3];
            l.items.add(i);
            l.byName.put(i.name, i);
        }
        for (Item i : l.items) i.up = i.parent < 0 ? null : l.items.get(i.parent);
        return l;
    }

    /** 读入各页画面；顺便得到每个元素白天和夜间本来的颜色 */
    void parseScenes(String tsv) {
        Map<Item, Row> m = null;
        boolean day = false;
        for (String line : tsv.split("\n")) {
            if (line.isEmpty()) continue;
            String[] c = line.split("\t", -1);
            if (c[0].equals("S")) { scenes.put(c[1] + c[2] + (c.length > 3 ? c[3] : ""), m = new LinkedHashMap<>()); day = c[2].equals("d"); continue; }
            Row r = new Row();
            r.item = items.get(Integer.parseInt(c[0]));
            r.x = Integer.parseInt(c[1]); r.y = Integer.parseInt(c[2]); r.w = Integer.parseInt(c[3]); r.h = Integer.parseInt(c[4]); r.alpha = Integer.parseInt(c[5]); r.value = Float.parseFloat(c[6]);
            r.text = c[7]; r.image = c[8]; r.fill = c[9]; r.color = c[10];
            int[] q = tall(r.item, new int[]{r.x, r.y, r.w, r.h}, r.item.size);
            r.y = q[1]; r.h = q[3];
            m.put(r.item, r);
            if (r.item.type.equals("label") && r.color.length() == 7) { if (day) { if (r.item.dayColor == null) r.item.dayColor = r.color; } else if (r.item.nightColor == null) r.item.nightColor = r.color; }
        }
        Item one = byName.get("MusicT1"), two = byName.get("MusicT2");   // 示例歌名只有一行，第一行的颜色照第二行
        if (one != null && two != null) { if (one.dayColor == null) one.dayColor = two.dayColor; if (one.nightColor == null) one.nightColor = two.nightColor; }
    }

    /** 仪表的规则：文字框比字号矮，这行字就整个不画。所以框太矮时上下一起加高，字的位置不变（1 像素的是故意藏起来的） */
    private static int[] tall(Item i, int[] r, int size) {
        if (i.type.equals("label") && r[3] > 1 && r[3] < size) { int h = size + 1; r[1] -= (h - r[3]) / 2; r[3] = h; }
        return r;
    }
    int[] rect(Item i) { Edit e = edits.get(i.name); return tall(i, e != null && e.rect != null ? e.rect.clone() : new int[]{i.x, i.y, i.w, i.h}, size(i)); }
    int size(Item i) { Edit e = edits.get(i.name); return e != null && e.size != null ? e.size : i.size; }
    int alpha(Item i) { Edit e = edits.get(i.name); return e != null && e.alpha != null ? e.alpha : i.alpha; }
    String color(Item i) { return color(i, night); }
    /** 车主选的颜色白天和夜间共用。在当前底色上完全看不出来时（例如白字配白天的浅色底），这时候先用本来的颜色 */
    String color(Item i, boolean night) {
        Edit e = edits.get(i.name);
        String base = baseColor(i, night), c = e == null ? null : e.color;
        return c == null || contrast(base, night) >= 3 && contrast(c, night) < 1.3 ? base : c;
    }
    /** 车主选的颜色只在白天或只在夜间能用的那几项（见上面的 color）：切换昼夜时发错了就看不见，所以不能每 3 秒跟着重发 */
    List<String> oneSided() {
        List<String> l = new ArrayList<>();
        synchronized (edits) { for (Map.Entry<String, Edit> q : edits.entrySet()) { Item i = byName.get(q.getKey()); String c = q.getValue().color; if (i != null && c != null && (!c.equals(color(i, true)) || !c.equals(color(i, false)))) l.add(q.getKey() + "/c"); } }
        return l;
    }
    /** 和仪表底色的明暗差别，1 是完全一样 */
    private static double contrast(String c, boolean night) {
        double v = 0, back = night ? 0 : .93;                      // 夜间底色是黑的，白天是很浅的灰
        for (int k = 0; k < 3; k++) { double q = Integer.parseInt(c.substring(1 + 2 * k, 3 + 2 * k), 16) / 255.0; v += (k == 0 ? .2126 : k == 1 ? .7152 : .0722) * (q <= .04045 ? q / 12.92 : Math.pow((q + .055) / 1.055, 2.4)); }
        return (Math.max(v, back) + .05) / (Math.min(v, back) + .05);
    }
    boolean shown(Item i) { Edit e = edits.get(i.name); return e != null && e.show != null ? e.show : i.shown; }
    /** 元素在屏幕上的左上角（父元素位置也算进去） */
    int[] origin(Item i) { int x = 0, y = 0; for (Item p = i.up; p != null; p = p.up) { int[] r = rect(p); x += r[0]; y += r[1]; } return new int[]{x, y}; }
    /** 第 14 版起，仪表自己把电量的“%”和油量续航的“km”摆在数字后面，数字变长变短、放大缩小都跟着走。算法和固件里的 follow 一样；不归它管的返回 -1 */
    int follow(Item unit, String digits) {
        boolean soc = unit.name.equals("BatSoc_unit");
        if (!bottom || !soc && !unit.name.equals("FuelOilRange_unit")) return -1;
        int s = 0;
        for (int k = 0; k < digits.length(); k++) { int c = digits.charAt(k) - '0'; s += c >= 0 && c < 10 ? WIDTH[c] : 372; }
        int[] r = rect(byName.get(soc ? "BatSoc_dat" : "FuelOilRange_dat"));
        return r[0] + (s * r[3] * (soc ? 710 : 680) + 500000) / 1000000 + (soc ? 1 : 2);
    }
    /** 数字 0–9 的宽度，千分之几个字高 */
    private static final int[] WIDTH = {699, 404, 596, 552, 622, 589, 627, 586, 637, 627};

    /** 仪表程序对封面位置的限制，超出就不显示 */
    private static final int COVER_RIGHT = 480, COVER_TOP = 96;
    /** 用户自己藏起来的；仪表按情况显示隐藏的不算 */
    boolean hidden(Item i) { Edit e = edits.get(i.name); return e != null && e.show != null && !e.show; }
    private Edit edit(String name) { Edit e = edits.get(name); if (e == null) edits.put(name, e = new Edit()); return e; }
    private void tidy(String name) { Edit e = edits.get(name); if (e != null && e.empty()) edits.remove(name); }

    void setRect(Item i, int x, int y, int w, int h) {
        int[] t = tall(i, new int[]{x, y, w, h}, size(i));
        y = t[1]; h = t[3];
        w = clamp(w, 1, 1280); h = clamp(h, 1, 480);
        if (i.type.equals("view") && i.w >= 1280) { x = clamp(x, -640, 640); y = clamp(y, -240, 240); }
        else if (i.name.equals("JpegCardL")) { x = clamp(x, 0, COVER_RIGHT - w); y = clamp(y, COVER_TOP, 480 - h); }
        else { int[] o = origin(i); x = clamp(x, -o[0], Math.max(-o[0], 1280 - o[0] - w)); y = clamp(y, -o[1], Math.max(-o[1], 480 - o[1] - h)); }
        edit(i.name).rect = x == i.x && y == i.y && w == i.w && h == i.h ? null : new int[]{x, y, w, h};
        tidy(i.name);
    }
    boolean changed(String group) { for (String n : GROUPS.get(group)) if (edits.containsKey(n)) return true; return false; }
    List<Item> group(String g) {
        List<Item> l = new ArrayList<>();
        if (g != null) for (String n : GROUPS.get(g)) if (byName.containsKey(n) && !n.equals(hybrid ? "DriveMode_EV" : "DriveMode_PHEV")) l.add(byName.get(n));   // 两种车的氛围光是两个元素，只取这辆车用的；油量百分比旧固件没有
        return l;
    }
    /** 整组一起挪：任何一个碰到边就整组停住，不会挤成一团 */
    void moveGroup(List<Item> g, int dx, int dy) {
        for (Item i : g) {
            int[] r = rect(i), o = origin(i);
            boolean full = i.type.equals("view") && i.w >= 1280;
            int loX = full ? -640 - r[0] : -o[0] - r[0], hiX = full ? 640 - r[0] : 1280 - o[0] - r[0] - r[2];
            int loY = full ? -240 - r[1] : -o[1] - r[1], hiY = full ? 240 - r[1] : 480 - o[1] - r[1] - r[3];
            if (i.name.equals("JpegCardL")) { hiX = COVER_RIGHT - r[0] - r[2]; loY = COVER_TOP - r[1]; }
            dx = clamp(dx, Math.min(loX, 0), Math.max(hiX, 0)); dy = clamp(dy, Math.min(loY, 0), Math.max(hiY, 0));
        }
        for (Item i : g) { int[] r = rect(i); setRect(i, r[0] + dx, r[1] + dy, r[2], r[3]); }
    }
    void setSize(Item i, int v) { v = clamp(v, 10, 200); edit(i.name).size = v == i.size ? null : v; tidy(i.name); }
    /** 改字号，文字框按比例一起变，中心不动，字才不会被框裁掉 */
    void scaleText(Item i, int v) {
        v = clamp(v, 10, 200);
        int[] r = rect(i);
        int w = Math.max(1, Math.round((float) i.w * v / i.size)), h = Math.max(v + 1, Math.round((float) i.h * v / i.size));
        int x = i.align.equals("left") ? r[0] : i.align.equals("right") ? r[0] + r[2] - w : r[0] + (r[2] - w) / 2;
        setSize(i, v);
        setRect(i, x, r[1] + (r[3] - h) / 2, w, h);
    }
    void setAlpha(Item i, int v) { if (i.protectedItem()) return; v = clamp(v, 0, 255); edit(i.name).alpha = v == i.alpha ? null : v; tidy(i.name); }
    void setShown(Item i, boolean v) { if (i.protectedItem()) return; edit(i.name).show = v == i.shown ? null : v; tidy(i.name); }
    void setColor(Item i, String v) { edit(i.name).color = v; tidy(i.name); }

    /** 恢复出厂：返回要发给仪表的命令 */
    Map<String, byte[]> reset(Item i) {
        Edit e = edits.remove(i.name);
        Map<String, byte[]> m = new LinkedHashMap<>();
        if (e == null) return m;
        if (e.rect != null) m.put(i.name + "/r", Proto.rect(i.name, i.x, i.y, i.w, i.h));
        if (e.size != null) m.put(i.name + "/s", Proto.style(i.name, "normal:font_size", "" + i.size));
        if (e.alpha != null) m.put(i.name + "/a", Proto.opacity(i.name, i.alpha));
        if (e.color != null) m.put(i.name + "/c", Proto.style(i.name, "text_color", baseColor(i)));
        if (e.show != null) m.put(i.name + "/v", Proto.visible(i.name, i.shown));
        return m;
    }
    Map<String, byte[]> commands(Item i, boolean onlyVolatile) {
        Map<String, byte[]> m = new LinkedHashMap<>();
        Edit e = edits.get(i.name);
        if (e == null) return m;
        if (e.rect != null && !onlyVolatile) { int[] r = rect(i); m.put(i.name + "/r", Proto.rect(i.name, r[0], r[1], r[2], r[3])); }
        if (e.size != null && !onlyVolatile) m.put(i.name + "/s", Proto.style(i.name, "normal:font_size", "" + e.size));
        if (e.color != null) m.put(i.name + "/c", Proto.style(i.name, "text_color", color(i)));
        if (e.alpha != null) m.put(i.name + "/a", Proto.opacity(i.name, e.alpha));
        if (e.show != null) m.put(i.name + "/v", Proto.visible(i.name, e.show));
        return m;
    }
    /** 只要位置和字号：仪表重开画面后会丢，平时不会自己变 */
    Map<String, byte[]> places(Item i) {
        Map<String, byte[]> m = commands(i, false);
        m.keySet().retainAll(java.util.Arrays.asList(i.name + "/r", i.name + "/s"));
        return m;
    }
    List<String> edited() { synchronized (edits) { return new ArrayList<>(edits.keySet()); } }
    /** 全部调整。onlyVolatile：只取仪表切换日夜主题时会被它自己改回去的那几样 */
    Map<String, byte[]> allCommands(boolean onlyVolatile) {
        Map<String, byte[]> m = new LinkedHashMap<>();
        List<String> names;
        synchronized (edits) { names = new ArrayList<>(edits.keySet()); }
        for (String n : names) { Item i = byName.get(n); if (i != null) m.putAll(commands(i, onlyVolatile)); }
        return m;
    }

    String save() {
        StringBuilder b = new StringBuilder();
        if (bottom && !edits.isEmpty()) b.append(TAG).append('\n');
        synchronized (edits) {
            for (Map.Entry<String, Edit> q : edits.entrySet()) {
                Edit e = q.getValue();
                if (e.rect != null) b.append(q.getKey()).append("\trect\t").append(e.rect[0]).append(',').append(e.rect[1]).append(',').append(e.rect[2]).append(',').append(e.rect[3]).append('\n');
                if (e.size != null) b.append(q.getKey()).append("\tsize\t").append(e.size).append('\n');
                if (e.alpha != null) b.append(q.getKey()).append("\talpha\t").append(e.alpha).append('\n');
                if (e.color != null) b.append(q.getKey()).append("\tcolor\t").append(e.color).append('\n');
                if (e.show != null) b.append(q.getKey()).append("\tshow\t").append(e.show).append('\n');
            }
        }
        return b.toString();
    }
    /** 读回保存的调整；坏行直接跳过。这份调整是在另一代固件上存的时候，只有两代里位置大小都一样的元素才沿用位置和字号，颜色、显隐、深浅照样沿用 */
    void restore(String s) {
        edits.clear();
        boolean foreign = spare != null && ("\n" + s).contains("\n" + TAG) != bottom;
        for (String line : s.split("\n")) {
            String[] c = line.split("\t");
            if (c.length != 3) continue;
            Item i = byName.get(c[0]);
            if (i == null) continue;
            Item was = foreign ? spare.byName.get(c[0]) : null;
            if (foreign && was == null) continue;
            try {
                if (was != null && !same(i, was) && (c[1].equals("rect") || c[1].equals("size") || c[0].startsWith("Page") && !c[1].equals("color"))) continue;   // 混动电能页的数字换了排法，名称也不再能单独藏
                switch (c[1]) {
                    case "rect": { String[] q = c[2].split(","); setRect(i, Integer.parseInt(q[0]), Integer.parseInt(q[1]), Integer.parseInt(q[2]), Integer.parseInt(q[3])); break; }
                    case "size": setSize(i, Integer.parseInt(c[2])); break;
                    case "alpha": { int v = Integer.parseInt(c[2]); setAlpha(i, was == null || was.alpha < 1 ? v : Math.round((float) v * i.alpha / was.alpha)); break; }
                    case "color": if (c[2].matches("#[0-9A-Fa-f]{6}")) setColor(i, c[2]); break;
                    case "show": setShown(i, Boolean.parseBoolean(c[2])); break;
                    default: break;
                }
            } catch (RuntimeException ignored) {}
        }
        if (foreign && bottom) clear();
        Edit fuel = foreign && bottom ? edits.get("FuelOilRange_dat") : null;      // 油量百分比是新加的，跟着油量续航的颜色和显隐
        if (fuel != null) for (String n : new String[]{"MiFuelPct", "MiFuelPctU"}) { if (fuel.show != null) setShown(byName.get(n), fuel.show); if (fuel.color != null) setColor(byName.get(n), fuel.color); }
    }
    /** 第 14 版起底栏多了电量、油量，驾驶模式也挪了：以前挪到这些地方的别的元素会叠在一起，整组放回原位 */
    private static final int[][] BAR = {{170, 430, 342, 474}, {938, 430, 1110, 474}, {1154, 430, 1234, 474}};
    private void clear() {
        for (String g : GROUPS.keySet()) {
            boolean hit = false;
            for (Item i : group(g)) {
                Edit e = edits.get(i.name);
                if (e == null || e.rect == null) continue;
                int[] r = rect(i), o = origin(i);
                for (int k = 0; k < 3; k++) hit |= (k != 1 || hybrid) && !i.type.equals("view") && o[0] + r[0] < BAR[k][2] && o[0] + r[0] + r[2] > BAR[k][0] && o[1] + r[1] < BAR[k][3] && o[1] + r[1] + r[3] > BAR[k][1];
            }
            if (hit) for (Item i : group(g)) { Edit e = edits.get(i.name); if (e != null) { e.rect = null; e.size = null; tidy(i.name); } }
        }
    }
    /** 出厂时在屏幕上的位置、大小、字号都一样 */
    private static boolean same(Item a, Item b) {
        int x = 0, y = 0;
        for (Item p = a; p != null; p = p.up) { x += p.x; y += p.y; }
        for (Item p = b; p != null; p = p.up) { x -= p.x; y -= p.y; }
        return x == 0 && y == 0 && a.w == b.w && a.h == b.h && a.size == b.size && a.align.equals(b.align);
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
