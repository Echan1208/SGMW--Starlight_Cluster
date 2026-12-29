package com.sgmwstarlight.starcluster;

import java.util.ArrayList;
import java.util.List;

/** 按仪表自己的中文字库整理文字：剔掉它显示不出来的字、按宽度折行。不依赖安卓。 */
final class Texts {
    private final byte[] bits;
    private final int[] width = new int[0x250];

    /** glyphs.bin：前 8192 字节是字库里有哪些字，后面是前 0x250 个字符的宽度（千分之一字高） */
    Texts(byte[] glyphs) {
        bits = glyphs;
        for (int i = 0; i < width.length; i++) width[i] = (glyphs[8192 + 2 * i] & 255) << 8 | glyphs[8193 + 2 * i] & 255;
    }
    private boolean has(char c) { return (bits[c >> 3] >> (c & 7) & 1) != 0; }

    String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u3000' || c == '\u00a0' || c == '\n' || c == '\t' || c == '\r') c = ' ';
            if (Character.isSurrogate(c) || c < 32 || !has(c)) continue;
            if (c == ' ' && (b.length() == 0 || b.charAt(b.length() - 1) == ' ')) continue;
            b.append(c);
        }
        return b.toString().trim();
    }
    /** px：字的实际高度（像素），不是仪表的字号 */
    float measure(String s, float px) { int w = 0; for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); w += c < width.length ? width[c] : 1000; } return w * px / 1000; }

    /** 截到放得下，末尾加省略号。仪表单条命令最多 196 字节，所以也限制字数 */
    String fit(String s, float px, int max) {
        s = clean(s);
        if (measure(s, px) <= max && s.length() <= 48) return s;
        int n = Math.min(s.length(), 48);
        while (n > 0 && measure(s.substring(0, n) + "…", px) > max) n--;
        return s.substring(0, n).trim() + "…";
    }
    /** 折成最多两行；只有一行时返回一项 */
    List<String> two(String s, float px, int max) {
        s = clean(s);
        List<String> l = new ArrayList<>();
        if (measure(s, px) <= max) { l.add(s); return l; }
        int n = s.length();
        while (n > 1 && measure(s.substring(0, n), px) > max) n--;
        int cut = n;                                  // 英文尽量不从单词中间断开
        if (n < s.length() && letter(s.charAt(n - 1)) && letter(s.charAt(n))) { int k = n; while (k > n / 2 && letter(s.charAt(k - 1))) k--; if (k > n / 2) cut = k; }
        l.add(s.substring(0, cut).trim());
        l.add(fit(s.substring(cut), px, max));
        return l;
    }
    private static boolean letter(char c) { return c < 0x250 && Character.isLetterOrDigit(c) || c == '\''; }
}
