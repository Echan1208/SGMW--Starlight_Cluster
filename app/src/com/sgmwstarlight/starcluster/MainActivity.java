package com.sgmwstarlight.starcluster;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 左边选元素，右上看仪表预览，右下改这个元素。 */
public final class MainActivity extends Activity implements PreviewView.Listener {
    private static final String PRESETS = "方案与恢复", LINKS = "连接与数据", DEMO = "动画演示", PICTURE = "图像传输测试", ABOUT = "关于";
    private static final String[] COLORS = {"#FFFFFF", "#8D939C", "#FF6900", "#FFC400", "#35C46A", "#3C8CFF", "#FF5A4F"};
    private static final long TEST_MS = 30000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Ui.Entry> entries = new LinkedHashMap<>();
    private final Map<String, TextView> heads = new HashMap<>();
    private final Map<String, Ui.IconKey> pages = new LinkedHashMap<>();
    private final Runnable refresh = this::refresh;
    private Ui ui;
    private Ui.Fit fit;
    private Tuner tuner;
    private Layout layout;
    private PreviewView preview;
    private ScrollView list;
    private LinearLayout panel;
    private TextView dot, status, connect, day, open;
    /** 当前选中的元素组，或者下面几个工具页之一 */
    private String chosen = "车速";
    private Runnable update = () -> {};
    private byte[] shownCover;
    private volatile boolean testing;
    private boolean wide;
    private long testStart;
    private Thread tester;
    private TextView testKey;
    private int demoRun;
    /** 界面现在按哪种车型排的 */
    private boolean hybrid, adas, bottom;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        tuner = Hub.get(this);
        layout = tuner.layout;
        // 一整张背景铺到屏幕最顶上和左边快捷栏后面，系统状态栏那一条不再单独露出来；内容位置不变
        getWindow().setBackgroundDrawable(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.TOP, Ui.BG, Ui.BG}));
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        LinearLayout root = ui.column();
        root.setPadding(20, 6, 20, 14);
        root.addView(header(), Ui.at(-1, 60));
        LinearLayout body = ui.row();
        body.setGravity(Gravity.TOP);
        root.addView(body, Ui.at(-1, 0, 1, 0, 8, 0, 0));
        body.addView(side(), Ui.at(330, -1));

        LinearLayout right = ui.column();
        body.addView(right, Ui.at(0, -1, 1, 14, 0, 0, 0));
        LinearLayout top = ui.row();
        top.setGravity(Gravity.TOP);
        top.setBackground(Ui.round(Ui.CARD, 22));
        top.setPadding(12, 12, 12, 12);
        preview = new PreviewView(this, layout, this);
        top.addView(preview, Ui.at(1280, 480));           // 和仪表一比一
        top.addView(pageKeys(), Ui.at(0, 480, 1, 12, 0, 0, 0));
        right.addView(top, Ui.at(-1, -2));
        panel = ui.row();
        panel.setGravity(Gravity.TOP);
        right.addView(panel, Ui.at(-1, 0, 1, 0, 14, 0, 0));
        fit = new Ui.Fit(this, root, Hub.bars(this));
        setContentView(fit);
        preview.night = layout.night;
        scene("home", false);
        pick(chosen);
        Hub.note(this, "打开界面");
        Watch.plan(this);
        if (Hub.prefs(this).getBoolean(Hub.ON, true)) Hub.start(this);
        if (needsFile()) askFile();
    }
    @Override protected void onResume() { super.onResume(); Hub.visible = true; tuner.listener = () -> { main.removeCallbacks(refresh); main.post(refresh); }; refresh(); }
    @Override protected void onPause() { Hub.visible = false; tuner.listener = () -> {}; demoRun++; stopTest(); Hub.save(this); super.onPause(); }
    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) { refresh(); }
    private boolean canRead() { return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED; }

    /** 存储权限只用来读原厂地图存下的限速，没有原厂地图的车机不需要 */
    private boolean needsFile() { return !canRead() && NavFeed.factory(this); }
    private void askFile() {
        try { requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1); }
        catch (ActivityNotFoundException e) { toast("车机系统不支持此授权"); }
    }

    // ---- 顶栏 ----
    private View header() {
        LinearLayout r = ui.row();
        r.addView(ui.bold("仪表调试", 30, Ui.TEXT), Ui.at(-2, -2, 0, 6, 0, 24, 0));
        LinearLayout pill = ui.row();
        pill.setBackground(Ui.round(Ui.CARD, 23));
        pill.setPadding(20, 0, 24, 0);
        dot = ui.text("●", 17, Ui.DIM);
        pill.addView(dot, Ui.at(-2, -2, 0, 0, 0, 12, 0));
        status = ui.text("", 20, Ui.SOFT);
        status.setSingleLine();
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        status.setMaxWidth(1050);
        pill.addView(status);
        r.addView(pill, Ui.at(-2, 46));
        r.addView(new View(this), Ui.at(0, 1, 1));
        connect = ui.key("", Ui.KEY, () -> {
            boolean on = !ClusterService.running;
            if (on) { Hub.on(this); Hub.start(this); } else { stopTest(); Hub.off(this); Hub.stop(this); }
            main.postDelayed(refresh, 300);
        });
        r.addView(connect, Ui.at(-2, 48, 0, 12, 0, 0, 0));
        return r;
    }
    private void refresh() {
        Link l = tuner.link;
        Proto.Status s = l.status;
        boolean run = ClusterService.running, ok = run && l.connected() && s != null;
        dot.setTextColor(ok ? Ui.GREEN : run ? Ui.ORANGE : Ui.DIM);
        status.setText(ok ? "已连接仪表 · " + s.version : run ? "正在连接仪表中..." : "未连接到仪表");
        connect.setText(run ? "断开连接" : "连接仪表");
        open.setAlpha(l.five() ? 1 : .4f);
        if (hybrid != layout.hybrid || adas != layout.adas || bottom != layout.bottom) kind();
        live();
        update.run();
        preview.invalidate();
        askMusic();
    }
    /** 车机不让 App 给自己授权时，第一次打开界面就提醒，不用车主自己去找按钮 */
    private void askMusic() {
        MusicFeed m = ClusterService.music;
        if (m == null || !m.refused || !Hub.visible || MusicListener.allowed(this) || Hub.prefs(this).getBoolean(ASKED, false)) return;
        Hub.prefs(this).edit().putBoolean(ASKED, true).apply();
        new AlertDialog.Builder(this).setTitle("授权音乐识别").setMessage("仪表显示歌曲名称和封面，以及重启车机后自动连接仪表，都需要“通知使用权”。\n请在接下来的页面中开启“仪表调试”。").setPositiveButton("前往授权", (d, w) -> access()).setNegativeButton("暂不", null).show();
    }
    private static final String ASKED = "musicAsked";
    /** 正在放歌、正在导航时，预览里换成真实内容 */
    private void live() {
        Map<String, String> m = preview.live;
        m.clear();
        preview.place.clear();
        if (!tuner.time.isEmpty()) m.put("ClockTime", tuner.time);
        if (tuner.range >= 0) m.put(Tuner.RANGE, "" + tuner.range);
        byte[] c = null;
        if (tuner.playing) {
            List<String> two = tuner.texts.two(tuner.title, 28, 284);
            m.put("MusicT1", two.size() > 1 ? two.get(0) : "");
            m.put("MusicT2", two.get(two.size() - 1));
            m.put("MusicArtist", tuner.texts.fit(tuner.artist, 21, 284));
            c = tuner.cover();
        }
        if (c != shownCover) { shownCover = c; preview.cover = c == null ? null : BitmapFactory.decodeByteArray(c, 0, c.length); }
        Nav n = tuner.nav;
        if (n != null) {
            String[] d = n.distanceText();
            m.put("MapLimit", n.limit > 0 ? "" + n.limit : "--");
            m.put("MapRoad", tuner.texts.fit(n.road, 24, 284));
            m.put("MapArrow", n.passed ? "" : "NavArrow_" + Nav.arrow(n.turn) + (preview.night ? "W1" : "B1"));
            m.put("MapDist", d[0]);
            m.put("MapDistU", d[1]);
            m.put("MapNext", tuner.texts.fit(n.nextText(), 24, 284));
            m.put("MapRemain", n.remainText());
            m.put("MapEta", "预计 " + tuner.eta + " 到达");
            if (n.hasProgress()) { preview.place.put("MapBar", n.barRect()); preview.place.put("MapMark", n.markRect()); }
        }
    }

    // ---- 左边：元素列表 ----
    private View side() {
        LinearLayout box = ui.column();
        box.setBackground(Ui.round(Ui.CARD, 22));
        box.setPadding(12, 8, 12, 10);
        LinearLayout in = ui.column();
        for (String s : Layout.SECTIONS.keySet()) {
            TextView h = ui.bold(s, 18, Ui.DIM);
            h.setPadding(14, 16, 0, 8);
            heads.put(s, h);
            in.addView(h);
            for (String g : Layout.GROUPS.keySet()) if (s.equals(Layout.sectionOf(g))) entry(in, g);
        }
        list = new ScrollView(this);
        list.setVerticalFadingEdgeEnabled(true);
        list.setFadingEdgeLength(40);
        list.addView(in);
        box.addView(list, Ui.at(-1, 0, 1));
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        box.addView(line, Ui.at(-1, 2, 0, 8, 8, 8, 8));
        for (String t : new String[]{PRESETS, LINKS, DEMO, PICTURE, ABOUT}) entry(box, t);
        kinds();
        return box;
    }
    /** 混动和纯电、新旧固件的元素不完全一样，列表里只留这辆车有的 */
    private void kinds() { hybrid = layout.hybrid; adas = layout.adas; bottom = layout.bottom; for (String g : Layout.GROUPS.keySet()) entries.get(g).setVisibility(layout.fits(g) ? View.VISIBLE : View.GONE); }
    private void kind() { kinds(); pick(tool() || layout.fits(chosen) ? chosen : "车速"); }
    private void entry(LinearLayout to, String name) {
        Ui.Entry e = new Ui.Entry(ui, name, () -> pick(name));
        entries.put(name, e);
        to.addView(e, Ui.at(-1, 50, 0, 0, 1, 0, 1));
    }
    private boolean tool() { return !Layout.GROUPS.containsKey(chosen); }
    private void marks() {
        for (Map.Entry<String, Ui.Entry> e : entries.entrySet()) {
            String n = e.getKey(), t = "";
            if (Layout.GROUPS.containsKey(n)) t = off(n) ? "已隐藏" : layout.changed(n) ? "已调整" : "";
            e.getValue().show(n.equals(chosen), t);
        }
    }
    private boolean off(String g) { for (Layout.Item i : layout.group(g)) if (!layout.hidden(i)) return false; return true; }

    private void pick(String name) {
        if (!name.equals(PICTURE)) stopTest();
        chosen = name;
        preview.select(tool() ? null : name);
        if (!tool() && !preview.has(name)) scene(Layout.SECTIONS.get(Layout.sectionOf(name)), false);
        marks();
        panel.removeAllViews();
        testKey = null;
        update = () -> {};
        switch (name) {
            case PRESETS: presetPanel(); break;
            case LINKS: linkPanel(); break;
            case DEMO: demoPanel(); break;
            case PICTURE: picturePanel(); break;
            case ABOUT: aboutPanel(); break;
            default: itemPanel(); break;
        }
        update.run();
        Ui.Entry e = entries.get(name);
        if (!tool()) list.post(() -> { int y = list.getScrollY(); if (e.getTop() < y + 40) list.smoothScrollTo(0, Math.max(0, e.getTop() - 60)); else if (e.getBottom() > y + list.getHeight() - 40) list.smoothScrollTo(0, e.getBottom() - list.getHeight() + 60); });
    }
    @Override public void onPick(String g) { pick(g); }
    @Override public void onDragged(List<Layout.Item> items, boolean finished) { for (Layout.Item i : items) tuner.apply(i); if (finished) done(); else update.run(); }

    // ---- 右上：预览旁边的页面按钮 ----
    private View pageKeys() {
        LinearLayout r = ui.column();
        for (int n = 0; n < Layout.SCENES.length; n++) {
            final String[] s = Layout.SCENES[n];
            // 图标从仪表自己的页面指示条里裁（取这一页没选中时的样子），和仪表上的一模一样
            Bitmap strip = preview.load("SubpageNum5_" + (n == 0 ? 2 : 1) + "_1");
            Ui.IconKey k = new Ui.IconKey(ui, Bitmap.createBitmap(strip, 54 * n + 9, 2, 30, 30), s[1], () -> scene(s[0], true));
            pages.put(s[0], k);
            r.addView(k, Ui.at(-1, 0, 1, 0, 0, 0, 7));
        }
        day = ui.key("", Ui.KEY, () -> { preview.night = !preview.night; scene(preview.scene, false); refresh(); });
        r.addView(day, Ui.at(-1, 0, 1, 0, 6, 0, 7));
        open = ui.key("将仪表屏\n切换为此页\n用于预览", Ui.ORANGE, () -> {
            if (!tuner.link.five()) { toast(needs()); return; }
            tuner.page(new ArrayList<>(pages.keySet()).indexOf(preview.scene));
        });
        open.setSingleLine(false);
        open.setTextSize(TypedValue.COMPLEX_UNIT_PX, 19);
        open.setPadding(4, 0, 4, 0);
        day.setPadding(4, 0, 4, 0);
        r.addView(open, Ui.at(-1, 0, 1.7f));
        return r;
    }
    /** byUser：点了页面按钮，左边列表也跟着滚到这一页的元素 */
    private void scene(String s, boolean byUser) {
        preview.scene = s;
        for (Map.Entry<String, Ui.IconKey> e : pages.entrySet()) e.getValue().choose(e.getKey().equals(s));
        day.setText(preview.night ? "夜间预览" : "日间预览");
        if (byUser) for (Map.Entry<String, String> q : Layout.SECTIONS.entrySet()) if (q.getValue().equals(s) && !q.getKey().equals("通用元素") || s.equals("home") && q.getKey().equals("通用元素")) { list.smoothScrollTo(0, heads.get(q.getKey()).getTop()); break; }
        preview.invalidate();
    }

    // ---- 右下：单个元素 ----
    private LinearLayout block(String title, float weight) {
        LinearLayout c = card(title);
        panel.addView(c, Ui.at(0, -1, weight, panel.getChildCount() > 0 ? 14 : 0, 0, 0, 0));
        return c;
    }
    private LinearLayout card(String title) {
        LinearLayout c = ui.card(18);
        if (title != null) c.addView(ui.bold(title, 20, Ui.SOFT), Ui.at(-1, -2, 0, 2, 0, 0, 8));
        return c;
    }
    private void itemPanel() {
        final String g = chosen;
        List<Layout.Item> items = layout.group(g);
        boolean safety = false, text = false;
        for (Layout.Item i : items) { safety |= i.protectedItem(); text |= i.type.equals("label"); }
        final boolean locked = safety, words = text;

        LinearLayout a = block(null, 23);
        a.addView(ui.bold(g, 30, Ui.TEXT));
        a.addView(new View(this), Ui.at(1, 0, 1));
        // 不能改的项目照样显示控件，只是变灰、不能点，这样每一项的布局都一样
        final Ui.Toggle shown = new Ui.Toggle(ui, "仪表显示", !off(g), (v, d) -> { for (Layout.Item i : layout.group(g)) tuner.show(i, v == 1); done(); });
        a.addView(Ui.usable(shown, !locked), Ui.at(-1, 56));
        a.addView(ui.key("恢复默认", Ui.KEY, () -> { for (Layout.Item i : layout.group(g)) tuner.reset(i); if (g.equals("时间")) tuner.sendTime(); done(); pick(g); }), Ui.at(-1, 56, 0, 0, 10, 0, 0));

        LinearLayout b = block("位置", 32);
        TextView x = number(), y = number();
        b.addView(stepper("水平", x, "−10", "−1", "+1", "+10", n -> move(n, 0)), Ui.at(-1, 62, 0, 0, 4, 0, 0));
        b.addView(stepper("垂直", y, "−10", "−1", "+1", "+10", n -> move(0, n)), Ui.at(-1, 62, 0, 0, 10, 0, 0));

        LinearLayout c = block(words ? "字号与透明度" : "透明度", 27);
        final TextView st = ui.text("", 20, Ui.TEXT), ft = ui.text("", 20, Ui.TEXT);
        final int base = words ? word(g).size : 50;
        final SeekBar sb = ui.slider(Math.max(12, base / 2), Math.min(200, Math.max(base + 12, base * 2)), base, (v, d) -> { resize(v); if (d) done(); else update.run(); });
        if (words) { c.addView(st, Ui.at(-1, -2, 0, 2, 4, 0, 0)); c.addView(Ui.usable(sb, !Layout.sizeLocked(g)), Ui.at(-1, 54)); }
        c.addView(Ui.usable(ft, !locked), Ui.at(-1, -2, 0, 2, 8, 0, 0));
        final SeekBar fb = ui.slider(10, 100, 100, (v, d) -> { for (Layout.Item i : layout.group(g)) tuner.fade(i, Math.round(i.alpha * v / 100f)); if (d) done(); else update.run(); });
        c.addView(Ui.usable(fb, !locked), Ui.at(-1, 54));

        LinearLayout e = block("文字颜色", 24);
        final boolean paint = words && !Layout.colorLocked(g);
        List<Ui.Swatch> dots = new ArrayList<>();
        LinearLayout line = null;
        for (int k = 0; k < COLORS.length; k++) {
            if (k % 4 == 0) { line = ui.row(); e.addView(line, Ui.at(-1, 64)); }
            String v = COLORS[k];
            Ui.Swatch s = new Ui.Swatch(this, Color.parseColor(v), () -> { for (Layout.Item i : layout.group(g)) if (i.type.equals("label")) { layout.setColor(i, v); tuner.apply(i); } done(); });
            s.setContentDescription("颜色 " + v);
            dots.add(s);
            line.addView(Ui.usable(s, paint), Ui.at(0, -1, 1));
        }
        line.addView(new View(this), Ui.at(0, 1, 1));
        e.addView(new View(this), Ui.at(1, 0, 1));
        e.addView(Ui.usable(ui.key("恢复默认颜色", Ui.KEY, () -> { for (Layout.Item i : layout.group(g)) if (i.type.equals("label")) tuner.resetColor(i); if (g.equals("时间")) tuner.sendTime(); done(); }), paint), Ui.at(-1, 56));
        update = () -> {
            Layout.Item first = layout.group(g).get(0);
            int[] r = layout.rect(first), o = layout.origin(first);
            x.setText("" + (o[0] + r[0]));
            y.setText("" + (o[1] + r[1]));
            if (words) { Layout.Item w = word(g); st.setText("字号  " + layout.size(w) + (layout.size(w) == w.size ? "" : "（默认 " + w.size + "）")); if (!sb.isPressed()) sb.setProgress(layout.size(w)); }
            int p = Math.round(100f * layout.alpha(first) / Math.max(1, first.alpha));
            ft.setText("不透明度  " + p + "%");
            if (!fb.isPressed()) fb.setProgress(p);
            shown.set(!off(g));
            String now = null;
            for (Layout.Item i : layout.group(g)) { Layout.Edit q = layout.edits.get(i.name); if (i.type.equals("label") && q != null) now = q.color; }
            for (int k = 0; k < dots.size(); k++) dots.get(k).choose(COLORS[k].equalsIgnoreCase(now));
        };
    }
    private TextView number() { TextView t = ui.bold("", 26, Ui.TEXT); t.setGravity(Gravity.CENTER); return t; }
    private interface Step { void by(int n); }
    private View stepper(String name, TextView value, String far1, String one1, String one2, String far2, Step s) {
        LinearLayout r = ui.row();
        r.addView(ui.text(name, 20, Ui.DIM), Ui.at(56, -2));
        r.addView(ui.hold(far1, () -> s.by(-10)), Ui.at(0, -1, 1));
        r.addView(ui.hold(one1, () -> s.by(-1)), Ui.at(0, -1, 1, 8, 0, 0, 0));
        r.addView(value, Ui.at(92, -2));
        r.addView(ui.hold(one2, () -> s.by(1)), Ui.at(0, -1, 1));
        r.addView(ui.hold(far2, () -> s.by(10)), Ui.at(0, -1, 1, 8, 0, 0, 0));
        return r;
    }
    /** 一组里字最大的那个，字号以它为准 */
    private Layout.Item word(String g) { Layout.Item w = null; for (Layout.Item i : layout.group(g)) if (i.type.equals("label") && (w == null || i.size > w.size)) w = i; return w; }
    private void move(int dx, int dy) { List<Layout.Item> l = layout.group(chosen); layout.moveGroup(l, dx, dy); for (Layout.Item i : l) tuner.apply(i); done(); }
    /** 组里几个字一起变，差多少保持不变 */
    private void resize(int v) { int d = v - word(chosen).size; for (Layout.Item i : layout.group(chosen)) if (i.type.equals("label")) { layout.scaleText(i, i.size + d); tuner.apply(i); } }
    private void done() { if ("时间".equals(chosen)) tuner.sendTime(); Hub.save(this); marks(); update.run(); preview.invalidate(); }

    // ---- 右下：方案与恢复 ----
    private void presetPanel() {
        for (int k = 1; k <= 3; k++) {
            final int n = k;
            final String key = "preset2_" + n;
            String saved = Hub.prefs(this).getString(key, null);
            LinearLayout b = block("方案 " + n, 1);
            b.addView(new View(this), Ui.at(1, 0, 1));
            TextView use = ui.key("应用方案", saved == null ? Ui.KEY : Ui.ORANGE, () -> { if (saved == null) { toast("方案 " + n + " 尚未保存"); return; } tuner.load(saved); done(); toast("已应用方案 " + n); });
            use.setAlpha(saved == null ? .4f : 1);
            b.addView(use, Ui.at(-1, 58));
            b.addView(ui.key("保存当前设置", Ui.KEY, () -> {
                Runnable put = () -> { Hub.prefs(this).edit().putString(key, layout.save()).apply(); toast("已保存至方案 " + n); pick(PRESETS); };
                if (saved == null) put.run(); else ask("覆盖方案 " + n, "该方案中已保存的设置将被当前设置替换。", "覆盖", put);
            }), Ui.at(-1, 58, 0, 0, 10, 0, 0));
        }
        LinearLayout b = block("默认设置", 1);
        b.addView(new View(this), Ui.at(1, 0, 1));
        b.addView(ui.key("恢复默认设置", Ui.KEY, () -> ask("恢复默认设置", "所有元素将恢复为默认设置，已保存的方案不受影响。", "恢复", () -> { tuner.resetAll(); done(); })), Ui.at(-1, 58));
    }
    private void ask(String title, String what, String yes, Runnable act) { new AlertDialog.Builder(this).setTitle(title).setMessage(what).setPositiveButton(yes, (d, w) -> act.run()).setNegativeButton("取消", null).show(); }

    /** 一行数据：左边名称，右边数值。返回右边的文字框 */
    private TextView fact(LinearLayout to, String name) {
        LinearLayout r = ui.row();
        r.addView(ui.text(name, 20, Ui.DIM), Ui.at(134, -2));
        TextView v = ui.text("", 20, Ui.TEXT);
        v.setSingleLine();
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(v, Ui.at(0, -2, 1));
        to.addView(r, Ui.at(-1, 34, 0, 2, 0, 0, 0));
        return v;
    }
    /** 开着这一页时每秒更新一次 */
    private void ticking() {
        final String mine = chosen;
        main.postDelayed(new Runnable() { @Override public void run() { if (Hub.visible && mine.equals(chosen)) { update.run(); main.postDelayed(this, 1000); } } }, 1000);
    }
    private String linkState() {
        Link l = tuner.link;
        return !ClusterService.running ? "未连接" : l.ready() ? "已连接" : !l.connected() && !l.problem.isEmpty() ? l.problem : "正在连接";
    }
    private String needs() { return tuner.link.ready() ? "当前仪表固件不支持此功能" : "请先连接仪表"; }

    // ---- 右下：连接与数据 ----
    private void linkPanel() {
        LinearLayout a = block("仪表连接", 1);
        TextView link = fact(a, "连接状态"), page = fact(a, "当前页面"), frame = fact(a, "画面间隔"), count = fact(a, "指令统计");
        a.addView(new View(this), Ui.at(1, 0, 1));
        a.addView(new Ui.Toggle(ui, "开机自动连接", Hub.auto(this), (v, d) -> { Hub.prefs(this).edit().putBoolean(Hub.AUTO, v == 1).apply(); Watch.plan(this); }), Ui.at(-1, 56));
        LinearLayout b = block("音乐与导航", 1.25f);
        TextView app = fact(b, "音乐来源"), song = fact(b, "当前歌曲"), navi = fact(b, "导航状态"), limit = fact(b, "道路限速");
        b.addView(new View(this), Ui.at(1, 0, 1));
        LinearLayout r = ui.row();
        b.addView(r, Ui.at(-1, 56));
        TextView music = ui.key("授权音乐识别", Ui.ORANGE, () -> { MusicFeed m = ClusterService.music; if (m == null) { toast("请先连接仪表"); return; } toast("正在授权"); m.grant(() -> main.post(() -> { if (MusicListener.allowed(this)) toast("授权成功"); else access(); update.run(); })); });
        TextView file = ui.key("授权访问存储", Ui.ORANGE, this::askFile);
        r.addView(music, Ui.at(0, -1, 1));
        r.addView(file, Ui.at(0, -1, 1, 10, 0, 0, 0));
        if (Hub.OLD_UNIT) r.addView(ui.key("导航诊断", Ui.KEY, this::diagnose), Ui.at(0, -1, 1, 10, 0, 0, 0));
        // 第三列上下两个方框：剩余里程、方向盘控制
        LinearLayout side = ui.column();
        panel.addView(side, Ui.at(0, -1, 1, 14, 0, 0, 0));
        LinearLayout e = card("剩余里程");
        side.addView(e, Ui.at(-1, 0, 1));
        final Ui.Toggle range = new Ui.Toggle(ui, "仪表屏剩余里程显示\n里程记录App中的预估续航", false, (v, d) -> {
            Hub.prefs(this).edit().putBoolean(Hub.RANGE, v == 1).apply();
            RangeFeed f = ClusterService.range;
            if (f != null) f.check();
        });
        e.addView(range, Ui.at(-1, 62));
        e.addView(new View(this), Ui.at(1, 0, 1));
        TextView rangeNote = ui.text("", 17, Ui.DIM);
        rangeNote.setSingleLine();
        e.addView(rangeNote, Ui.at(-1, -2, 0, 2, 0, 0, 0));
        LinearLayout c = card("方向盘控制");
        side.addView(c, Ui.at(-1, -2, 0, 0, 14, 0, 0));
        c.addView(new Ui.Toggle(ui, "按键循环切换页面", tuner.everyPress, (v, d) -> { tuner.setEveryPress(v == 1); Hub.save(this); }), Ui.at(-1, 56));
        update = () -> {
            Proto.Receipt q = tuner.link.ready() ? tuner.link.receipt : null;
            boolean five = q != null && q.feature >= 2;
            link.setText(linkState());
            page.setText(five && q.page < 5 ? Layout.SCENES[q.page][1] : "—");
            frame.setText(five ? q.frameMs + " 毫秒" : "—");
            count.setText(q == null ? "—" : "成功 " + q.applied + "  失败 " + q.failed + "  丢弃 " + q.dropped);
            MusicFeed m = ClusterService.music;
            NavFeed n = ClusterService.navi;
            boolean may = MusicListener.allowed(this);
            app.setText(!may ? "未授权" : m == null ? "未启动" : m.app.isEmpty() ? "未播放" : m.app);
            song.setText(m == null || m.song.isEmpty() ? "—" : m.song);
            navi.setText(n == null ? "未启动" : n.state);
            limit.setText(n == null ? "暂无数据" : n.limits);
            music.setVisibility(may ? View.GONE : View.VISIBLE);
            file.setVisibility(needsFile() ? View.VISIBLE : View.GONE);
            int has = RangeFeed.state(this);
            Ui.usable(range, has == RangeFeed.READY);
            range.set(RangeFeed.on(this));
            rangeNote.setText(has == RangeFeed.MISSING ? "安装里程记录App后即可使用此功能" : has == RangeFeed.OLD ? "更新里程记录App后即可使用此功能" : RangeFeed.on(this) && ClusterService.range != null && tuner.range < 0 ? "暂无预估续航数据，仪表屏显示原车续航" : "");
        };
        ticking();
    }

    /** 车机不让 App 给自己授权时（安卓 9 的车机都是这样），打开系统的授权页，由车主自己打开 */
    private void access() {
        if (!Hub.visible) return;
        try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); toast("请在此页面中开启“仪表调试”"); }
        catch (ActivityNotFoundException | SecurityException e) {
            new AlertDialog.Builder(this).setTitle("授权音乐识别").setMessage("此车机没有通知使用权的设置页面，请用电脑连接车机后执行：\n\nadb shell cmd notification allow_listener " + MusicListener.name(this).flattenToShortString()).setPositiveButton("知道了", null).show();
        }
    }

    /** 安卓 9 的车机型号和地图版本多，没有导航信息时拍下这一页就能看出原因 */
    private void diagnose() {
        NavFeed n = ClusterService.navi;
        if (n == null) { toast("请先连接仪表"); return; }
        toast("正在询问地图");
        n.askNow();
        main.postDelayed(() -> { if (!isFinishing() && !isDestroyed()) diagnosis(n); }, 2500);     // 等地图回答
    }
    private void diagnosis(NavFeed n) {
        TextView t = ui.text(n.report() + "\n\n" + Hub.notes(this), 18, Ui.SOFT);
        t.setPadding(32, 16, 32, 8);
        ScrollView v = new ScrollView(this);
        v.addView(t);
        new AlertDialog.Builder(this).setTitle("导航诊断").setView(v).setPositiveButton("关闭", null).show();
    }

    // ---- 右下：关于 ----
    private void aboutPanel() {
        LinearLayout a = block(ABOUT, 1);
        TextView firmware = fact(a, "仪表固件版本"), theme = fact(a, "仪表主题版本"), car = fact(a, "车辆类型"), app = fact(a, "应用版本");
        a.addView(new View(this), Ui.at(1, 0, 1));
        LinearLayout r = ui.row();
        r.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_github);
        mark.setImageTintList(ColorStateList.valueOf(Ui.SOFT));
        r.addView(mark, Ui.at(26, 26));
        r.addView(ui.text("Echan1208", 20, Ui.SOFT), Ui.at(-2, -2, 0, 12, 0, 0, 0));
        a.addView(r, Ui.at(-1, 34));
        String mine;
        try { mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { mine = "—"; }
        app.setText(mine);
        if (Hub.OLD_UNIT) barPanel();
        update = () -> {
            Proto.Status s = tuner.link.ready() ? tuner.link.status : null;
            Proto.Receipt q = s == null ? null : tuner.link.receipt;
            firmware.setText(s == null ? linkState() : s.version);
            theme.setText(q == null ? "—" : "v" + q.feature);
            car.setText(q == null || q.feature < 11 ? "—" : (q.hybrid ? "插电混动" : "纯电动") + (q.adas ? " · 辅助驾驶版" : ""));
        };
        ticking();
    }

    /** 只有安卓 9 的车机才有：各款车机的系统栏宽窄可能不同，被挡住或空得太多时可以自己调 */
    private void barPanel() {
        LinearLayout b = block("界面边距", 1);
        String[] names = {"左侧", "顶部", "底部"};
        for (int k = 0; k < 3; k++) {
            final int n = k;
            TextView v = number();
            v.setText("" + Hub.bars(this)[n]);
            b.addView(stepper(names[n], v, "−10", "−1", "+1", "+10", d -> { Hub.bar(this, n, Hub.bars(this)[n] + d); int[] all = Hub.bars(this); v.setText("" + all[n]); fit.keep(all); }), Ui.at(-1, 0, 1, 0, k == 0 ? 0 : 8, 0, 0));
        }
    }

    // ---- 右下：动画演示 ----
    private void demoPanel() {
        LinearLayout a = block(DEMO, 1);
        a.addView(new View(this), Ui.at(1, 0, 1));
        LinearLayout r = ui.row();
        a.addView(r, Ui.at(-1, 66));
        r.addView(ui.key("车速刻度", Ui.KEY, () -> demo('N', 8000, p -> new int[]{Math.round(120 * p), 30})), Ui.at(0, -1, 1));
        r.addView(ui.key("运动模式", Ui.KEY, () -> demo('S', 7000, p -> new int[]{60, Math.round(p < .5f ? 80 * p : 80 * (1 - p))})), Ui.at(0, -1, 1, 12, 0, 0, 0));
        r.addView(ui.key("高能输出", Ui.ORANGE, () -> demo('S', 8000, p -> new int[]{Math.round(40 + 80 * p), 110})), Ui.at(0, -1, 1, 12, 0, 0, 0));
        r.addView(ui.key("动能回收", Ui.KEY, () -> demo('N', 6000, p -> new int[]{Math.round(80 * (1 - p)), -Math.round(70 * (1 - p))})), Ui.at(0, -1, 1, 12, 0, 0, 0));
        r.addView(ui.key("停止演示", Ui.KEY, () -> { demoRun++; tuner.demo(0, 0, 0, 'N'); }), Ui.at(0, -1, .6f, 12, 0, 0, 0));
    }
    private interface Script { int[] at(float part); }
    private void demo(char mode, int ms, Script s) {
        Proto.Receipt r = tuner.link.receipt;
        if (r == null || !tuner.link.five()) { toast(needs()); return; }
        if (r.gear != 'P') { toast("请停车并挂入 P 挡后再演示"); return; }
        final int run = ++demoRun;
        final long start = SystemClock.elapsedRealtime();
        main.post(new Runnable() {
            @Override public void run() {
                float p = (SystemClock.elapsedRealtime() - start) / (float) ms;
                if (run != demoRun) return;
                if (p >= 1) { tuner.demo(0, 0, 0, mode); return; }
                int[] v = s.at(p);
                tuner.demo(400, v[0], v[1], mode);
                main.postDelayed(this, 100);
            }
        });
    }

    // ---- 右下：图像传输测试 ----
    private void picturePanel() {
        LinearLayout a = block(PICTURE, 1.2f);
        a.addView(ui.text(" ", 19, Ui.DIM));                                 // 原来这里有一行说明，留着它的高度，下面的控件就不会挪动
        TextView label = ui.text("", 20, Ui.TEXT);
        a.addView(label, Ui.at(-1, -2, 0, 2, 12, 0, 0));
        Runnable show = () -> label.setText(String.format(Locale.US, "图像更新间隔  %.2f 秒", tuner.pictureGap * .03));
        a.addView(ui.slider(3, 50, tuner.pictureGap, (v, d) -> { tuner.setPictureGap(v); show.run(); if (d) Hub.save(this); }), Ui.at(-1, 54));   // 比 3 更快没有实车验证过
        show.run();
        a.addView(new View(this), Ui.at(1, 0, 1));
        LinearLayout r = ui.row();
        a.addView(r, Ui.at(-1, 56));
        TextView area = ui.key(wide ? "全屏显示" : "左侧区域", Ui.KEY, () -> {});
        area.setOnClickListener(v -> { if (testing) return; wide = !wide; area.setText(wide ? "全屏显示" : "左侧区域"); });
        r.addView(area, Ui.at(0, -1, 1));
        testKey = ui.key(testing ? "停止测试" : "开始测试", Ui.ORANGE, () -> { if (testing) stopTest(); else startTest(); });
        r.addView(testKey, Ui.at(0, -1, 1, 12, 0, 0, 0));
        LinearLayout b = block("测试结果", 1);
        TextView rate = fact(b, "更新速率"), sent = fact(b, "已发送图像"), bad = fact(b, "校验失败"), code = fact(b, "错误代码");
        update = () -> {
            Link l = tuner.link;
            Proto.Status s = l.ready() ? l.status : null;
            rate.setText(s == null || l.picturesPerSecond < 0 ? "—" : String.format(Locale.US, "%.1f 张/秒", l.picturesPerSecond));
            sent.setText("" + l.picturesSent);
            bad.setText(s == null ? "—" : "" + s.badFrames);
            code.setText(s == null ? "—" : "" + s.pictureError);
        };
    }
    private void startTest() {
        if (!tuner.link.ready()) { toast("请先连接仪表"); return; }
        if (tuner.link.five() && !tuner.link.pictures()) { toast("当前仪表固件不支持图像显示"); return; }
        testing = true;
        testStart = SystemClock.elapsedRealtime();
        testKey.setText("停止测试");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        final int w = wide ? 1280 : 320, h = wide ? 480 : 240;
        tuner.pictureArea(true, wide ? 0 : 60, wide ? 0 : 110, w, h);
        tester = new Thread(() -> {
            Bitmap m = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(m);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try {
                for (int n = 1; testing && SystemClock.elapsedRealtime() - testStart < TEST_MS; n++) {
                    c.drawColor(0xff10222e);
                    p.setColor(Ui.ORANGE);
                    c.drawRect(n * 12 % w, 0, n * 12 % w + 16, h, p);
                    p.setColor(Ui.TEXT);
                    p.setTextSize(h * .4f);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText("" + n, w / 2f, h * .65f, p);
                    o.reset();
                    m.compress(Bitmap.CompressFormat.JPEG, 75, o);
                    if (o.size() <= Proto.MAX_PICTURE) tuner.link.picture(o.toByteArray());
                    Thread.sleep(Math.max(60, tuner.pictureGap * 30L));
                }
            } catch (InterruptedException ignored) {
            } finally { m.recycle(); }
            main.post(this::stopTest);
        }, "picture-test");
        tester.start();
    }
    private void stopTest() {
        if (!testing) return;
        testing = false;
        if (tester != null) tester.interrupt();
        tuner.pictureArea(false, 60, 110, 320, 240);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (testKey != null) testKey.setText("开始测试");
    }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
