package com.sgmwstarlight.starcluster;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/** 和仪表（V2.71 系列固件）说话的格式。不依赖安卓，可在电脑上测试。 */
final class Proto {
    static final int MAX_PICTURE = 262000;
    private static final int CHUNK = 1000;

    private Proto() {}

    static byte[] frame(int type, int seq, byte[] payload) {
        ByteBuffer b = ByteBuffer.allocate(payload.length + 25).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{(byte) 0xa5, (byte) 0xff, 0x5a, (byte) 0xff}).putInt(32).putInt(type).putInt(seq).putInt(payload.length);
        int sum = 0;
        for (int i = 4; i < 20; i++) sum += b.get(i) & 255;
        b.put((byte) -sum).put(payload).put(new byte[]{0x5a, (byte) 0xff, (byte) 0xa5, (byte) 0xff});
        return b.array();
    }

    // ---- 小米主题固件才认识的调试命令（类型 0x4D） ----
    /** 固件自己的 ClockTime 会被仪表程序每次刷新都藏起来（除非打开歌词，那会在车速上方冒出“等待歌词”），所以时间借用停用的“总计里程”文字框 */
    static final String CLOCK_BOX = "ODO_text";
    private static byte[] cmd(int op, String name, byte[] args) {
        byte[] n = (name.equals("ClockTime") ? CLOCK_BOX : name).getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(3 + n.length + args.length);
        b.put((byte) 1).put((byte) op).put(n).put((byte) 0).put(args);
        return b.array();
    }
    static byte[] rect(String name, int x, int y, int w, int h) {
        return cmd(1, name, ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putShort((short) x).putShort((short) y).putShort((short) w).putShort((short) h).array());
    }
    static byte[] style(String name, String key, String value) { return cmd(2, name, (key + "\0" + value + "\0").getBytes(StandardCharsets.UTF_8)); }
    static byte[] image(String name, String value) { return cmd(3, name, (value + "\0").getBytes(StandardCharsets.UTF_8)); }
    static byte[] text(String name, String value) { return cmd(4, name, (value + "\0").getBytes(StandardCharsets.UTF_8)); }
    static byte[] visible(String name, boolean on) { return cmd(5, name, new byte[]{(byte) (on ? 1 : 0)}); }
    static byte[] opacity(String name, int v) { return cmd(6, name, new byte[]{(byte) v}); }
    static byte[] pictureGap(int ticks) { return new byte[]{1, 8, (byte) ticks}; }
    // 以下三条第 2 版主题固件才有
    /** 切到第几页：0 主页、1 轮胎、2 电能、3 音乐、4 地图 */
    /** 仪表里歌词的总开关（类型 4）。30 是歌词字号的默认值。App 只会把它关上：打开后功能版本 2 的固件会一直整页重画 */
    static byte[] overlay(boolean on) { return new byte[]{1, 30, (byte) (on ? 1 : 0)}; }
    static byte[] page(int n) { return new byte[]{1, 9, (byte) n}; }
    /** 让仪表自己演示一段动画。固件只在 P 挡、车速为 0 时执行 */
    static byte[] demo(int ms, int speed, int kw, char mode) {
        return ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN).put((byte) 1).put((byte) 10).putShort((short) ms).putShort((short) speed).putShort((short) (kw * 10)).put((byte) mode).array();
    }
    /** 方向盘切页的认法：false 按页码（默认）；true 每按一次都当作“下一页”，切不到音乐和地图页时用 */
    static byte[] wheel(boolean everyPress) { return new byte[]{1, 11, (byte) (everyPress ? 1 : 0)}; }

    // ---- 投图（类型 6 设置、7 分块），V2.71 原有 ----
    static byte[] pictureConfig(boolean on, int x, int y, int w, int h) {
        ByteBuffer b = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 1).put((byte) (on ? 1 : 0)).put((byte) 2).put((byte) 0).put((byte) 0);
        b.putShort((short) x).putShort((short) y).putShort((short) w).putShort((short) h).putShort((short) 0).putShort((short) 0).put((byte) 150).put((byte) 0);
        return b.array();
    }
    /** 音乐封面：放进音乐页的封面框（方式 1），不限页（255）——显示不显示由音乐页自己决定 */
    static byte[] coverConfig(int x, int y, int w, int h) { byte[] b = pictureConfig(true, x, y, w, h); b[2] = 1; b[3] = (byte) 255; return b; }
    static List<byte[]> pictureChunks(int id, byte[] jpeg) {
        CRC32 c = new CRC32();
        c.update(jpeg);
        int n = (jpeg.length + CHUNK - 1) / CHUNK;
        List<byte[]> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int off = i * CHUNK, len = Math.min(CHUNK, jpeg.length - off);
            out.add(ByteBuffer.allocate(15 + len).order(ByteOrder.LITTLE_ENDIAN).put((byte) 1).putShort((short) id).putShort((short) i).putShort((short) n).putInt(jpeg.length).putInt((int) c.getValue()).put(jpeg, off, len).array());
        }
        return out;
    }

    /** 仪表状态（类型 0x81，空闲时约 3 秒一条） */
    static final class Status {
        String version = "";
        long ticks, badFrames, pictures;
        int pictureError;
        /** 小米主题固件的版本号以 M 结尾，只有它认识调试命令 */
        boolean themed() { return version.endsWith("M"); }
    }
    /** 调试命令回执（类型 0x4D） */
    static final class Receipt {
        long gap, received, handled, applied, failed, dropped;
        boolean night;
        /** 主题固件的功能版本：第 1 版没有这一项，记作 1；下面几项第 2 版起才有 */
        int feature = 1, page = -1, frameMs, speed, wheelIndex;
        /** 两次刷新之间最长隔了多少毫秒，功能版本 4 起才有 */
        int stallMs;
        boolean ripple, live;
        /** 混动车：仪表多一条油量，电能页是另外四项。功能版本 11 起才有 */
        boolean hybrid;
        /** 仪表开机后还没翻过页，正停在首页。2026-12-29 之后的 v11 固件才报 */
        boolean fresh;
        /** 辅助驾驶版固件：有路面和车道线，车速放得高一些 */
        boolean adas;
        char mode = '?', gear = '?';
        float kw;
    }

    private static char letter(byte b) { return b > 32 && b < 127 ? (char) b : '?'; }

    interface Sink { void onStatus(Status s); void onReceipt(Receipt r); }

    /** 从字节流里拆消息；允许半截、粘连和夹杂乱码 */
    static final class Parser {
        private final Sink sink;
        private byte[] buf = new byte[0];
        Parser(Sink sink) { this.sink = sink; }
        void feed(byte[] data, int len) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(buf.length + len);
            o.write(buf, 0, buf.length);
            o.write(data, 0, len);
            byte[] b = o.toByteArray();
            ByteBuffer v = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            int p = 0;
            while (b.length - p >= 4) {
                if (v.getInt(p) != 0xff5affa5) { p++; continue; }
                if (b.length - p < 21) break;
                int n = v.getInt(p + 16);
                if (n < 0 || n > 1024) { p++; continue; }
                if (b.length - p < n + 25) break;
                if (v.getInt(p + 21 + n) != 0xffa5ff5a) { p++; continue; }
                dispatch(v.getInt(p + 8), v, p + 21, n);
                p += n + 25;
            }
            buf = java.util.Arrays.copyOfRange(b, p, b.length);
        }
        private void dispatch(int type, ByteBuffer v, int at, int n) {
            if (type == 0x81 && n >= 144) {
                Status s = new Status();
                StringBuilder t = new StringBuilder();
                for (int i = 64; i < 80 && v.get(at + i) != 0; i++) t.append((char) (v.get(at + i) & 255));
                s.version = t.toString().trim();
                s.ticks = v.getInt(at + 4) & 0xffffffffL;
                s.badFrames = v.getInt(at + 20) & 0xffffffffL;
                s.pictures = v.getInt(at + 128) & 0xffffffffL;
                s.pictureError = v.get(at + 141) & 255;
                sink.onStatus(s);
            } else if (type == 0x4d && n >= 32 && v.getInt(at) == 0x3130494d) {
                Receipt r = new Receipt();
                long[] q = new long[6];
                for (int i = 0; i < 6; i++) q[i] = v.getInt(at + 4 + 4 * i) & 0xffffffffL;
                r.gap = q[0]; r.received = q[1]; r.handled = q[2]; r.applied = q[3]; r.failed = q[4]; r.dropped = q[5];
                r.night = (v.get(at + 29) & 63) == 1;
                if (n >= 48 && v.get(at + 32) >= 2) {
                    r.feature = v.get(at + 32); r.page = v.get(at + 33); r.ripple = v.get(at + 34) != 0; r.mode = letter(v.get(at + 35));
                    r.frameMs = Math.round((v.getShort(at + 36) & 0xffff) / 16f); r.speed = v.getShort(at + 38) & 0xffff; r.kw = v.getShort(at + 40) / 10f;
                    r.gear = letter(v.get(at + 42)); r.wheelIndex = v.get(at + 43) & 255; r.live = v.get(at + 44) != 0;
                    if (r.feature >= 4) r.stallMs = v.getShort(at + 45) & 0xffff;
                    if (r.feature >= 11) r.hybrid = v.get(at + 47) != 0;
                    if (r.feature >= 11 && n >= 56) { r.fresh = (v.get(at + 55) & 1) != 0; r.adas = (v.get(at + 55) & 2) != 0; }
                }
                sink.onReceipt(r);
            }
        }
    }
}
