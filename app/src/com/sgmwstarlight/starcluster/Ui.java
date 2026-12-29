package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** 界面的颜色、字号和基础控件。车机屏幕 1920×1080、密度 1，所以直接用像素。 */
final class Ui {
    static final int BG = 0xff090b0e, TOP = 0xff10151b, CARD = 0xff14181d, KEY = 0xff222931, LINE = 0xff252c34, TEXT = 0xfff2f5f7, SOFT = 0xffb4bdc6, DIM = 0xff7f8a95;
    static final int ORANGE = 0xffff6900, GREEN = 0xff35c46a, RED = 0xffff5a4f, BLUE = 0xff3c8cff;

    private final Context c;
    Ui(Context c) { this.c = c; }

    LinearLayout row() { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    LinearLayout card(int pad) { LinearLayout l = column(); l.setBackground(round(CARD, 22)); l.setPadding(pad, pad, pad, pad); return l; }

    static LinearLayout.LayoutParams at(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams at(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }
    static LinearLayout.LayoutParams at(int w, int h, float weight, int l, int t, int r, int b) { LinearLayout.LayoutParams p = at(w, h, weight); p.setMargins(l, t, r, b); return p; }

    TextView text(String s, int px, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        t.setTextColor(color);
        return t;
    }
    TextView bold(String s, int px, int color) { TextView t = text(s, px, color); t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); return t; }
    /** 现在用不了的控件：变灰、不能点 */
    static <T extends View> T usable(T v, boolean on) { v.setEnabled(on); v.setAlpha(on ? 1 : .35f); return v; }

    TextView key(String s, int color, Runnable act) {
        TextView t = bold(s, 21, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(20, 0, 20, 0);
        t.setSingleLine();
        t.setBackground(ripple(color, 14));
        t.setClickable(true);
        t.setOnClickListener(v -> act.run());
        return t;
    }
    /** 按住会连续执行的小按钮 */
    TextView hold(String s, Runnable act) {
        TextView t = key(s, KEY, act);
        t.setPadding(0, 0, 0, 0);
        Runnable again = new Runnable() { @Override public void run() { if (t.isPressed()) { act.run(); t.postDelayed(this, 70); } } };
        t.setOnLongClickListener(v -> { t.post(again); return true; });
        return t;
    }

    static GradientDrawable round(int color, int radius) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(radius); return g; }
    static RippleDrawable ripple(int color, int radius) { return new RippleDrawable(ColorStateList.valueOf(0x38ffffff), round(color, radius), round(Color.WHITE, radius)); }

    interface Change { void to(int value, boolean done); }
    SeekBar slider(int min, int max, int value, Change change) {
        SeekBar b = new SeekBar(c);
        b.setMax(max);
        b.setMin(min);
        b.setProgress(value);
        b.setProgressTintList(ColorStateList.valueOf(ORANGE));
        b.setThumbTintList(ColorStateList.valueOf(ORANGE));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(0xff56616c));
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) { if (user) change.to(v, false); }
            @Override public void onStartTrackingTouch(SeekBar s) { ViewGroup p = (ViewGroup) s.getParent(); if (p != null) p.requestDisallowInterceptTouchEvent(true); }
            @Override public void onStopTrackingTouch(SeekBar s) { change.to(s.getProgress(), true); }
        });
        return b;
    }

    /** 界面按 1832×912 排版。车机留给 App 的地方比这还小时，整个界面等比缩小，不会缺一块；够大就原样显示。
     *  安卓 9 的老车机把左侧快捷栏和顶栏盖在 App 上面，却不告诉 App：这里看自己在屏幕上的位置，被盖住多少就往里让多少，系统已经让开的不重复让 */
    static final class Fit extends ViewGroup {
        private static final float W = 1832, H = 912;
        private final View in;
        /** 屏幕左、上、下三条系统栏各多宽；null = 不用让 */
        private int[] bars;
        private int left, top, bottom;
        Fit(Context c, View in, int[] bars) { super(c); this.in = in; addView(in); keep(bars); }
        void keep(int[] b) {
            bars = b;
            if (b == null) return;
            if (getHeight() == 0) { left = b[0]; top = b[1]; } else clear();
        }
        /** 重新算一遍要让开多少 */
        private void clear() {
            int[] at = new int[2];
            Point full = new Point();
            getLocationOnScreen(at);
            getDisplay().getRealSize(full);
            int l = Math.max(0, bars[0] - at[0]), t = Math.max(0, bars[1] - at[1]), b = Math.max(0, bars[2] - (full.y - at[1] - getHeight()));
            if (l == left && t == top && b == bottom) return;
            left = l; top = t; bottom = b;
            requestLayout();
        }
        @Override protected void onMeasure(int w, int h) {
            int allX = MeasureSpec.getSize(w), allY = MeasureSpec.getSize(h), x = Math.max(1, allX - left), y = Math.max(1, allY - top - bottom);
            float s = Math.min(1, Math.min(x / W, y / H));
            if (s <= 0 || s > .985f) s = 1;                 // 只差几个像素就不缩，免得字发虚
            in.measure(MeasureSpec.makeMeasureSpec(Math.round(x / s), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(y / s), MeasureSpec.EXACTLY));
            in.setPivotX(0);
            in.setPivotY(0);
            in.setScaleX(s);
            in.setScaleY(s);
            setMeasuredDimension(allX, allY);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            in.layout(left, top, left + in.getMeasuredWidth(), top + in.getMeasuredHeight());
            if (bars != null) post(() -> { if (isAttachedToWindow()) clear(); });
        }
    }

    /** 开关：左边文字，右边滑块，整行都能点 */
    static final class Toggle extends LinearLayout {
        private final Knob knob;
        Toggle(Ui ui, String name, boolean on, Change change) {
            super(ui.c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(18, 0, 16, 0);
            setBackground(ripple(KEY, 14));
            addView(ui.bold(name, 21, TEXT), at(0, -2, 1));
            knob = new Knob(ui.c);
            addView(knob, at(58, 32));
            set(on);
            setOnClickListener(v -> { set(!knob.on); change.to(knob.on ? 1 : 0, true); });
        }
        void set(boolean on) { knob.on = on; knob.invalidate(); }
    }
    private static final class Knob extends View {
        boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Knob(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth();
            p.setColor(on ? ORANGE : 0xff46515c);
            c.drawRoundRect(0, 0, w, h, h / 2, h / 2, p);
            p.setColor(Color.WHITE);
            c.drawCircle(on ? w - h / 2 : h / 2, h / 2, h / 2 - 4, p);
        }
    }

    /** 图标 + 文字的按钮；图标跟着文字一起变色 */
    static final class IconKey extends LinearLayout {
        private final ImageView icon;
        private final TextView name;
        IconKey(Ui ui, Bitmap b, String s, Runnable act) {
            super(ui.c);
            setGravity(Gravity.CENTER);
            icon = new ImageView(ui.c);
            icon.setImageBitmap(b);
            addView(icon, at(b.getWidth(), b.getHeight(), 0, 0, 0, 8, 0));
            name = ui.bold(s, 21, TEXT);
            name.setSingleLine();
            addView(name, at(-2, -2));
            setOnClickListener(v -> act.run());
            choose(false);
        }
        void choose(boolean on) {
            setBackground(ripple(on ? 0x33ff6900 : KEY, 14));
            name.setTextColor(on ? ORANGE : TEXT);
            icon.setImageTintList(ColorStateList.valueOf(on ? ORANGE : TEXT));
        }
    }

    /** 左侧列表的一行：名字 + 右边的小提示 */
    static final class Entry extends LinearLayout {
        private final TextView name, tag;
        private final View bar;
        Entry(Ui ui, String s, Runnable act) {
            super(ui.c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(14, 0, 14, 0);
            bar = new View(ui.c);
            bar.setBackground(round(ORANGE, 3));
            addView(bar, at(5, 24, 0, 0, 0, 13, 0));
            name = ui.text(s, 22, SOFT);
            name.setSingleLine();
            addView(name, at(0, -2, 1));
            tag = ui.text("", 17, DIM);
            addView(tag);
            setOnClickListener(v -> act.run());
            show(false, "");
        }
        void show(boolean chosen, String t) {
            setBackground(ripple(chosen ? 0x33ff6900 : 0, 14));
            bar.setVisibility(chosen ? VISIBLE : INVISIBLE);
            name.setTextColor(chosen ? TEXT : SOFT);
            tag.setText(t);
            tag.setTextColor(t.equals("已调整") ? ORANGE : DIM);
        }
    }

    /** 圆形色块，选中的外面有一圈 */
    static final class Swatch extends View {
        private final int color;
        private boolean chosen;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Swatch(Context c, int color, Runnable act) { super(c); this.color = color; setOnClickListener(v -> act.run()); }
        void choose(boolean on) { if (on != chosen) { chosen = on; invalidate(); } }
        @Override public boolean onTouchEvent(MotionEvent e) { if (!isEnabled()) return false; setAlpha(e.getActionMasked() == MotionEvent.ACTION_DOWN ? .6f : e.getActionMasked() == MotionEvent.ACTION_MOVE ? getAlpha() : 1); return super.onTouchEvent(e); }
        @Override protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) - 7;
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawCircle(x, y, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(chosen ? 3 : 1);
            p.setColor(chosen ? ORANGE : 0x40ffffff);
            c.drawCircle(x, y, chosen ? r + 5 : r, p);
        }
    }
}
