package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 仪表画面预览（1280×480），按仪表自己的画法画；点选元素，按住拖动。 */
final class PreviewView extends View {
    interface Listener { void onPick(String group); void onDragged(List<Layout.Item> items, boolean finished); }

    private static final int ORANGE = 0xffff6900;
    private final Layout layout;
    private final Listener listener;
    private final Map<String, Bitmap> images = new HashMap<>();
    private final Map<String, Typeface> fonts = new HashMap<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path round = new Path();
    /** 正在播放、正在导航时，预览里直接显示真实内容 */
    final Map<String, String> live = new HashMap<>();
    /** 随导航进度变的位置：x、y、宽、高 */
    final Map<String, int[]> place = new HashMap<>();
    Bitmap cover;
    /** 现在看的是哪一页、是不是夜间 */
    String scene = "home";
    boolean night = true;
    private String group;
    private float downX, downY;
    private boolean dragging;
    private List<int[]> start;

    PreviewView(Context c, Layout layout, Listener listener) {
        super(c);
        this.layout = layout;
        this.listener = listener;
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(2);
        frame.setColor(ORANGE);
        frame.setPathEffect(new DashPathEffect(new float[]{10, 6}, 0));
    }
    void select(String g) { group = g; invalidate(); }
    private Map<Layout.Item, Layout.Row> rows() { return layout.scenes.get(scene + (night ? "n" : "d") + (layout.hybrid ? "h" : "")); }
    /** 这一组在当前页面里看得到吗 */
    boolean has(String g) { for (Layout.Item i : layout.group(g)) if (rows().containsKey(i)) return true; return false; }

    Bitmap load(String n) {
        if (n.isEmpty()) return null;
        if (layout.bottom) return file(n);
        Bitmap b = file("old/" + n);                                          // 旧固件的图有些不一样，先找它自己的
        return b != null ? b : file(n);
    }
    private Bitmap file(String n) {
        if (images.containsKey(n)) return images.get(n);
        Bitmap b = null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        try (InputStream in = getContext().getAssets().open((n.startsWith("old/") ? "old/img/" + n.substring(4) : "img/" + n) + ".png")) { b = BitmapFactory.decodeStream(in, null, o); } catch (IOException ignored) {}
        images.put(n, b);
        return b;
    }
    private Typeface font(String n) {
        Typeface t = fonts.get(n);
        if (t == null) {
            try { t = n.startsWith("Montserrat") ? Typeface.createFromAsset(getContext().getAssets(), n + ".ttf") : Typeface.DEFAULT; } catch (RuntimeException e) { t = Typeface.DEFAULT; }
            fonts.put(n, t);
        }
        return t;
    }

    @Override protected void onMeasure(int w, int h) {
        int x = MeasureSpec.getSize(w), most = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? x : MeasureSpec.getSize(h);
        if (x * 480 / 1280 > most) x = most * 1280 / 480;
        setMeasuredDimension(x, x * 480 / 1280);
    }

    @Override protected void onDraw(Canvas c) {
        c.save();
        round.reset();
        round.addRoundRect(0, 0, getWidth(), getHeight(), 18, 18, Path.Direction.CW);
        c.clipPath(round);
        float s = getWidth() / 1280f;
        c.scale(s, s);
        c.drawColor(Color.BLACK);
        Set<Layout.Item> chosen = new LinkedHashSet<>(layout.group(group));
        for (Layout.Row r : rows().values()) {
            boolean off = false, mine = false;             // 整块藏起来时，里面的元素也一起
            for (Layout.Item i = r.item; i != null; i = i.up) { off |= layout.hidden(i); mine |= chosen.contains(i); }
            if (off && !mine) continue;
            draw(c, r.item, r, off ? .3f : 1);       // 藏起来的，只在选中时淡淡画出来，方便找回
            chosen.remove(r.item);
        }
        Layout.Item one = layout.byName.get("MusicT1"), two = layout.byName.get("MusicT2");
        Layout.Row like = rows().get(two);
        if (like != null && live.containsKey(one.name) && !live.get(one.name).isEmpty() && !layout.hidden(one)) {   // 歌名较长时的第一行，示例画面里没有，样子和第二行一样
            Layout.Row r = new Layout.Row();
            r.item = one; r.x = one.x; r.y = one.y; r.w = one.w; r.h = one.h; r.alpha = like.alpha; r.text = r.image = r.fill = ""; r.color = like.color;
            draw(c, one, r, 1);
        }
        if (group != null) {
            if (!has(group)) for (Layout.Item i : chosen) draw(c, i, null, 1);     // 平时不显示的提示和警告，选中时画出来看位置
            Rect r = bounds(group);
            r.inset(-5, -5);
            r.intersect(2, 2, 1278, 478);
            frame.setStyle(Paint.Style.FILL);
            frame.setAlpha(22);
            c.drawRoundRect(new RectF(r), 8, 8, frame);
            frame.setStyle(Paint.Style.STROKE);
            frame.setAlpha(255);
            c.drawRoundRect(new RectF(r), 8, 8, frame);
        }
        c.restore();
    }
    /** 在上一层里的位置：用户改过就用改过的，否则用这一页本来的 */
    private int[] rect(Layout.Item i, Layout.Row r) {
        int[] q = r == null || layout.edits.containsKey(i.name) ? layout.rect(i) : new int[]{r.x, r.y, r.w, r.h};
        Layout.Item digits = !layout.bottom ? null : layout.byName.get(i.name.equals("BatSoc_unit") ? "BatSoc_dat" : i.name.equals("FuelOilRange_unit") ? "FuelOilRange_dat" : "");
        if (digits != null) { Layout.Row d = rows().get(digits); q[0] = layout.follow(i, d != null ? d.text : digits.text); }   // 仪表自己把单位摆在数字后面
        return q;
    }

    private void draw(Canvas c, Layout.Item i, Layout.Row row, float fade) {
        int[] r = place.containsKey(i.name) ? place.get(i.name) : rect(i, row), o = layout.origin(i);
        Layout.Edit e = layout.edits.get(i.name);
        int x = o[0] + r[0], y = o[1] + r[1], w = r[2], h = r[3];
        int alpha = Math.round((e != null && e.alpha != null ? e.alpha : row != null ? row.alpha : i.alpha) * fade);
        for (Layout.Item p = i.up; p != null; p = p.up) { Layout.Edit q = layout.edits.get(p.name); if (q != null && q.alpha != null) alpha = alpha * q.alpha / 255; }   // 整块调淡
        String picture = row != null ? row.image : i.image, text = live.get(i.name);
        if (text == null) text = row != null ? row.text : i.text;
        paint.setShader(null);
        paint.setColor(Color.BLACK);
        paint.setAlpha(alpha);
        switch (i.type) {
            case "image": {
                Bitmap b = load(live.containsKey(i.name) ? live.get(i.name) : picture);
                if (b != null && i.name.equals("MapArrow")) c.drawBitmap(b, null, new RectF(x, y, x + w, y + h), paint);   // 辅助驾驶版的箭头小四分之一，图片是同一张
                else if (b != null) part(c, b, x, y, Math.min(w, b.getWidth()), Math.min(h, b.getHeight()), 0, 0);
                break;
            }
            case "mutable_image":
                if (cover != null) c.drawBitmap(cover, null, new RectF(x, y, x + w, y + h), paint);
                else {
                    paint.setShader(new LinearGradient(x, y, x + w, y + h, new int[]{0xffff7a59, 0xff8a2be2, 0xff1b1f6b}, null, Shader.TileMode.CLAMP));
                    paint.setAlpha(alpha);
                    c.drawRect(x, y, x + w, y + h, paint);
                    paint.setShader(null);
                }
                break;
            case "progress_bar": {
                Bitmap b = load(picture), f = row != null ? load(row.fill) : null;
                if (b != null) part(c, b, x, y, Math.min(w, b.getWidth()), Math.min(h, b.getHeight()), 0, 0);
                if (f == null || row.value <= 0) return;
                if (i.vertical) { int n = Math.round(h * row.value / 100); part(c, f, x, i.reverse ? y : y + h - n, Math.min(w, f.getWidth()), n, 0, i.reverse ? 0 : f.getHeight() - n); }
                else { int n = Math.round(w * row.value / 100); part(c, f, i.reverse ? x + w - n : x, y, n, Math.min(h, f.getHeight()), i.reverse ? Math.max(0, f.getWidth() - n) : 0, 0); }
                break;
            }
            case "view": {
                String v = row != null ? row.color : i.color;
                if (v.length() == 7 && !(row == null && i.w >= 1280)) { paint.setColor(Color.parseColor(v)); paint.setAlpha(alpha); float q = Math.min(i.radius, Math.min(w, h) / 2f); c.drawRoundRect(x, y, x + w, y + h, q, q, paint); }
                Bitmap b = row != null ? load(picture) : null;
                if (b != null) part(c, b, x, y, Math.min(w, b.getWidth()), Math.min(h, b.getHeight()), 0, 0);
                break;
            }
            case "label": {
                if (text.isEmpty()) return;
                int size = layout.size(i);
                if (h < size) return;                 // 和仪表一样：框比字矮就不画
                float em = size / 1.219f;
                paint.setTypeface(font(i.font));
                paint.setTextSize(em);
                paint.setColor(Color.parseColor(e != null && e.color != null || row == null || row.color.length() != 7 ? layout.color(i, night) : row.color));
                paint.setAlpha(alpha);
                paint.setTextAlign(i.align.equals("left") ? Paint.Align.LEFT : i.align.equals("right") ? Paint.Align.RIGHT : Paint.Align.CENTER);
                c.drawText(text, i.align.equals("left") ? x : i.align.equals("right") ? x + w : x + w / 2f, y + (h - size) / 2f + .968f * em, paint);
                break;
            }
            default: break;
        }
    }
    private void part(Canvas c, Bitmap b, int x, int y, int w, int h, int sx, int sy) { if (w > 0 && h > 0) c.drawBitmap(b, new Rect(sx, sy, sx + w, sy + h), new RectF(x, y, x + w, y + h), paint); }

    /** 整组占的范围：先只算这一页看得到的，都看不到再全算 */
    private Rect bounds(String g) {
        Rect all = new Rect();
        boolean seen = has(g);
        for (Layout.Item i : layout.group(g)) {
            Layout.Row q = rows().get(i);
            if (seen && q == null) continue;
            if (i.type.equals("view") && i.w >= 1280) {      // 整屏容器：按里面的内容算
                for (Layout.Item k : layout.items) if (inside(k, i) && !k.type.equals("view") && k.w > 20) add(all, k, null);
            } else add(all, i, q);
        }
        return all;
    }
    private static boolean inside(Layout.Item k, Layout.Item box) { for (Layout.Item p = k.up; p != null; p = p.up) if (p == box) return true; return false; }
    private void add(Rect all, Layout.Item i, Layout.Row q) { int[] r = rect(i, q), o = layout.origin(i); all.union(o[0] + r[0], o[1] + r[1], o[0] + r[0] + r[2], o[1] + r[1] + r[3]); }

    private String hit(float x, float y) {
        String best = null;
        long area = Long.MAX_VALUE;
        for (String g : Layout.GROUPS.keySet()) {
            if (!layout.fits(g)) continue;
            boolean any = false;
            for (Layout.Item i : layout.group(g)) any |= rows().containsKey(i) && !layout.hidden(i);
            if (!any && !g.equals(group)) continue;
            Rect r = bounds(g);
            r.inset(-10, -10);
            if (!r.contains((int) x, (int) y)) continue;
            if (g.equals(group)) return g;
            long a = (long) r.width() * r.height();
            if (a < area) { area = a; best = g; }
        }
        return best;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float s = getWidth() / 1280f, x = e.getX() / s, y = e.getY() / s;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                String g = hit(x, y);
                if (g == null) return true;
                if (!g.equals(group)) { group = g; listener.onPick(g); }
                downX = x; downY = y; dragging = false;
                start = new ArrayList<>();
                for (Layout.Item i : layout.group(g)) start.add(layout.rect(i));
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (start == null) return true;
                int dx = Math.round(x - downX), dy = Math.round(y - downY);
                if (!dragging && Math.abs(dx) + Math.abs(dy) < 8) return true;   // 点一下不算拖动
                dragging = true;
                List<Layout.Item> l = layout.group(group);
                for (int k = 0; k < l.size(); k++) { int[] r = start.get(k); layout.setRect(l.get(k), r[0], r[1], r[2], r[3]); }
                layout.moveGroup(l, dx, dy);
                listener.onDragged(l, false);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (start != null && dragging) listener.onDragged(layout.group(group), true);
                start = null;
                return true;
            default: return true;
        }
    }
}
