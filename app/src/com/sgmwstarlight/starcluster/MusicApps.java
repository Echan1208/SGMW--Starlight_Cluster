package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.session.MediaController;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** 哪些 App 算“在放歌”。规则和名单照搬 MusicDock：原厂音源、视频、导航、浏览器、聊天不算。 */
final class MusicApps {
    private static final Set<String> STOCK = set(
            "com.sgmw.local.media", "com.android.bluetooth", "com.android.car.media.localmediaplayer", "com.sgmw.local.video", "com.sgmw.voicecontrol", "com.sgmw.voice_engine",
            "com.aispeech.lyra.daemon", "com.sgmw.navi", "com.sgmw.phone", "com.android.server.telecom", "com.sgmw.dlna", "com.sgmw.launcher", "com.android.systemui",
            "com.sgmwstarlight.amdock", "com.sgmwstarlight.musicdock", "com.sgmwstarlight.starcluster", "com.sgmwstarlight.stardash", "com.sgmwstarlight.gearvoice",
            "com.sgmwstarlight.chargepower", "com.sgmwstarlight.dashlab");
    private static final Set<String> MUSIC = set(
            "com.apple.android.music", "com.netease.cloudmusic", "com.netease.cloudmusic.iot", "com.netease.cloudmusic.lite", "com.tencent.qqmusic", "com.tencent.qqmusiccar",
            "com.tencent.qqmusicpad", "com.luna.music", "com.spotify.music", "com.spotify.lite", "com.google.android.apps.youtube.music", "cn.kuwo.player", "cn.kuwo.kwmusiccar",
            "com.kugou.android", "com.kugou.android.auto", "com.kugou.android.lite", "com.ximalaya.ting.android", "com.ximalaya.ting.android.car", "com.moriafly.salt.music",
            "com.salt.music", "com.maxmpz.audioplayer", "com.foobar2000.foobar2000", "com.hiby.music", "com.fiio.music", "com.neutroncode.mp", "cn.toside.music.mobile",
            "cn.wenyu.bodian", "cmccwm.mobilemusic", "fm.qingting.qtradio", "com.xs.fm", "com.dragon.read", "com.luojilab.player", "app.podcast.cosmos", "bubei.tingshu",
            "com.audible.application", "com.pocketcasts.android", "com.aspiro.tidal", "com.qobuz.music", "deezer.android.app", "com.soundcloud.android", "tv.plex.labs.plexamp",
            "com.amazon.mp3", "com.huawei.music", "com.miui.player", "com.heytap.music", "com.oppo.music", "com.vivo.music");
    private static final Set<String> OTHER = set(
            "com.bilibili.bilithings", "tv.danmaku.bili", "com.bilibili.app.in", "com.arcvideo.car.iqy.video", "com.google.android.youtube", "com.netflix.mediaclient", "mark.via",
            "com.android.chrome", "com.microsoft.emmx", "org.mozilla.firefox", "com.tencent.mtt", "com.quark.browser", "com.tencent.mm", "com.tencent.mobileqq",
            "com.ccffee.shaolegebing", "com.zzh.lingfansinstaller", "com.yunpan.appmanage");
    private static final String[] OTHER_PREFIX = {"com.qiyi.video", "com.tencent.qqlive", "com.youku.", "com.ss.android.ugc.aweme", "com.smile.gifmaker", "com.hunantv.", "com.UCMobile",
            "com.baidu.searchbox", "com.autonavi.", "com.baidu.BaiduMap", "com.baidu.naviauto", "com.tencent.map", "com.vidure."};
    private static final String[] NOT_WORDS = {"video", "movie", "browser", "navi", "map", "dash", "installer", "manage"}, WORDS = {"music", "audio", "radio", "podcast", "tingshu", ".fm"};

    private MusicApps() {}
    private static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }
    private static boolean any(String s, String[] words) { for (String w : words) if (s.contains(w)) return true; return false; }

    static boolean allowed(Context c, MediaController m) {
        String p = m.getPackageName();
        if (p == null || p.isEmpty() || STOCK.contains(p) || p.startsWith("com.sgmw.") || p.startsWith("com.car.sgmw.") || p.startsWith("com.android.") || p.equals("android")) return false;
        if (OTHER.contains(p)) return false;
        for (String s : OTHER_PREFIX) if (p.startsWith(s)) return false;
        if (MUSIC.contains(p)) return true;
        try {
            switch (c.getPackageManager().getApplicationInfo(p, 0).category) {
                case ApplicationInfo.CATEGORY_AUDIO: return true;
                case ApplicationInfo.CATEGORY_VIDEO: case ApplicationInfo.CATEGORY_GAME: case ApplicationInfo.CATEGORY_MAPS:
                case ApplicationInfo.CATEGORY_SOCIAL: case ApplicationInfo.CATEGORY_NEWS: case ApplicationInfo.CATEGORY_IMAGE: return false;
                default: break;
            }
        } catch (PackageManager.NameNotFoundException ignored) {}
        MediaController.PlaybackInfo info = m.getPlaybackInfo();
        AudioAttributes a = info == null ? null : info.getAudioAttributes();
        if (a != null && a.getContentType() == AudioAttributes.CONTENT_TYPE_MOVIE) return false;
        if (a != null && a.getContentType() == AudioAttributes.CONTENT_TYPE_MUSIC) return true;
        String s = p.toLowerCase(Locale.ROOT);
        return !any(s, NOT_WORDS) && any(s, WORDS);
    }
    static String label(Context c, String p) {
        try { return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(p, 0)).toString(); }
        catch (PackageManager.NameNotFoundException e) { return p; }
    }
}
