package com.sgmwstarlight.starcluster;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** 分清歌名和歌词。网易云车机版等播放器开着“车载歌词”时，把正在唱的那一句放进歌名一栏：换歌时先给真歌名，约半秒后就被歌词顶掉。
 * 办法：先判断还是不是同一首（歌手、专辑、时长、编号），同一首里歌名又变了就是歌词，仍用这首歌最开始的名字。每个播放器一份，只在一个线程里用。 */
final class SongName {
    /** 已知会这么做的播放器，见到第一句就认；别的播放器要在同一首歌里变两次才认，免得把“先占位、后补歌名”当成歌词 */
    private static final Set<String> KNOWN = new HashSet<>(Arrays.asList("com.netease.cloudmusic", "com.netease.cloudmusic.iot", "com.netease.cloudmusic.lite", "com.luna.music",
            "com.tencent.qqmusic", "com.tencent.qqmusiccar", "com.tencent.qqmusicpad", "com.kugou.android", "com.kugou.android.auto", "com.kugou.android.lite", "cn.kuwo.player", "cn.kuwo.kwmusiccar", "cmccwm.mobilemusic"));
    /** 歌词开头的制作名单，不可能是歌名 */
    private static final Pattern CREDIT = Pattern.compile("^\\s*(作?词|作?曲|词曲|填词|谱曲|编曲|制作|监制|混音|母带|录音|和声|出品|发行|企划|统筹|吉他|贝斯|鼓|键盘|弦乐|配唱|原唱|翻唱|OP|SP|Lyrics|Composed|Composer|Written|Produced|Producer|Arranged|Arranger)[^:：]{0,12}[:：].*", Pattern.CASE_INSENSITIVE);
    /** 离开头这么近才算“刚开始放”；位置倒退超过 JUMP 才算重新开始 */
    private static final long START_MS = 3000, JUMP_MS = 10000, LATE_MS = 3000;

    private String artist = "", album = "", id = "", name = "", raw = "", old = "";
    private long duration, last = -1, beganAt, changedAt;
    private boolean sure, habit, lyric, solid;
    private int changes;
    private final Set<String> lines = new HashSet<>();
    private final Map<String, String> known = new LinkedHashMap<String, String>(64, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 200; } };
    /** 第几首歌，换歌就加一；封面跟着它走，不跟歌名走 */
    int serial;

    SongName(String pkg) { habit = KNOWN.contains(pkg); }

    /** 播放器给了一份歌曲信息。时长、位置单位毫秒，不知道时长填 0、不知道位置填 -1；playing 是正在播放 */
    void see(String title, String artist, String album, String id, long duration, long position, boolean playing, long now) {
        if (title.isEmpty()) return;
        boolean back = back(position), went = position >= 0 && last >= 0 && position < last - 500;
        boolean solid = this.solid = duration > 0 && duration == this.duration || !id.isEmpty() && id.equals(this.id);   // 有凭据是同一首；否则只是“看不出不同”
        long before = last;
        boolean ended = duration > 0 && last >= duration - JUMP_MS;
        if (position >= 0) last = position;
        if (serial == 0 || !fits(this.artist, artist) || !this.album.isEmpty() && !album.isEmpty() && !album.equals(this.album)
                || duration > 0 && this.duration > 0 && duration != this.duration && Math.abs(duration - this.duration) > 1000 || !solid && !id.isEmpty() && !this.id.isEmpty() && !id.equals(this.id)) {
            begin(title, artist, album, id, duration, serial > 0 || !playing || position >= 0 && position < START_MS, now);   // 第一次见到就已经放到半路：分不清是歌名还是歌词
            return;
        }
        if (this.artist.isEmpty()) this.artist = artist;
        if (this.album.isEmpty()) this.album = album;
        if (this.id.isEmpty()) this.id = id;
        if (duration > 0) this.duration = duration;
        if (title.equals(raw)) return;
        boolean credit = credit(title);
        if (back && !credit && (!(solid && habit) || ended && !lines.contains(title)) || !solid && went && !credit) { begin(title, artist, album, id, duration, true, now); return; }   // 位置回到开头：换了一首（或重放），歌手碰巧一样
        if (!sure && !old.isEmpty() && now - beganAt < 2000 && !credit && raw.equals(old)) { raw = name = title; sure = true; old = ""; return; }   // 刚换歌时还带着上一首的最后一句，现在才是真歌名
        if (!solid && !lyric && !credit && !(habit && before >= 0 && position >= 0)) { begin(title, artist, album, id, duration, true, now); return; }   // 没有凭据是同一首（电台节目、不给时长的播放器）：当作换歌
        lines.add(title);
        if (!sure || lyric) lines.add(raw);
        raw = title; changedAt = now;
        if (!lyric && (credit || habit || ++changes >= 2)) lyric = habit = true;
        if (lyric && sure) lines.remove(name);
    }
    /** 只有播放位置更新了。有的播放器先给新歌的信息、后给位置：位置一回到开头，就知道刚才那次是换歌 */
    void at(long position, long now) {
        if (position < 0) return;
        if (serial > 0 && !credit(raw)) {
            if (back(position) && now - changedAt < LATE_MS && !raw.equals(name) && !(solid && habit)) { String t = raw; raw = ""; begin(t, artist, album, id, duration, true, now); }
            else if (!sure && old.isEmpty() && changedAt == beganAt && position < START_MS) { sure = true; name = raw; }   // 第一次见到时还没报位置，现在知道是刚开始放
        }
        last = position;
    }
    private boolean back(long position) { return position >= 0 && position < START_MS && last > position + JUMP_MS; }
    private void begin(String title, String artist, String album, String id, long duration, boolean start, long now) {
        old = serial > 0 && title.equals(raw) ? raw : "";
        this.artist = artist; this.album = album; this.id = id; this.duration = duration;
        serial++;
        lines.clear(); changes = 0; lyric = false; beganAt = changedAt = now;
        raw = title;
        sure = start && old.isEmpty() && !credit(title);
        name = sure ? title : "";
        String k = known.get(key());
        if (!sure && k != null) { name = k; sure = true; }
        if (credit(title)) { lyric = habit = true; lines.add(title); }
        else if (sure && k == null && (duration > 0 || !id.isEmpty())) known.put(key(), title);
    }
    private String key() { return artist + "\n" + album + "\n" + duration + "\n" + id; }

    /** 正在放歌词，但没赶上这首歌的开头，需要别处的歌名来补 */
    boolean lost() { return lyric && !sure; }
    /** 从别处（显示标题、播放队列、播放通知）找到的歌名；是歌词就不要 */
    boolean offer(String title) {
        if (!lost() || title == null || title.isEmpty() || lines.contains(title) || title.equals(raw) || credit(title)) return false;
        name = title; sure = true;
        return true;
    }
    /** 有的播放器显示歌词时把“歌名 - 歌手”合在歌手一栏 */
    boolean split() {
        int n = 0;
        for (String s : new String[]{" - ", " — ", " – "}) if (n <= 0 && (n = artist.indexOf(s)) > 0 && offer(artist.substring(0, n).trim())) { artist = artist.substring(n + s.length()).trim(); return true; }
        return false;
    }
    /** 该显示的歌名；空的是还不知道 */
    String title() { return lost() ? "" : lyric ? name : raw; }
    String artist() { return artist; }
    boolean lyrics() { return lyric; }
    String raw() { return raw; }

    static boolean credit(String s) { return CREDIT.matcher(s).matches(); }
    /** 同一首歌里歌手一栏可能从“歌手”变成“歌名 - 歌手” */
    private static boolean fits(String a, String b) { return a.isEmpty() || b.isEmpty() || a.equals(b) || a.endsWith(" " + b) || b.endsWith(" " + a); }
}
