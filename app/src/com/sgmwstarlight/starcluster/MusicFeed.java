package com.sgmwstarlight.starcluster;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 自己识别现在放的是什么歌：盯着系统里所有正在播放的 App，按 MusicDock 的规则挑出音乐 App，取歌名、歌手和封面。只读，不控制播放。 */
final class MusicFeed {
    private static final String TAG = "StarCluster", TRIED = Hub.OLD_UNIT ? "musicGrant9" : "musicGrant";   // 0.1.0 在安卓 9 上还不会自己授权，更新后再试一次
    private static final long SETTLE_MS = 120, RETRY_MS = 5000, AGAIN_MS = 5000, REBIND_MS = 10000;
    /** 封面在仪表上的大小 */
    private static final int COVER_PX = 224;

    private final Context context;
    private final Tuner tuner;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final List<Watched> watched = new ArrayList<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::sessions;
    private final Runnable refresh = this::refresh, open = this::openNow, rebind = this::rebind;
    private MediaSessionManager manager;
    private Handler work;
    private boolean opened, stopped;
    private MediaController active;
    private byte[] cover;
    /** 每个播放器正在放的那首歌 */
    private final Map<String, Track> tracks = new HashMap<>();
    /** 给界面看的：是否在识别、哪个 App、什么歌 */
    volatile boolean ready;
    /** 试过给自己授权，车机没让 */
    volatile boolean refused;
    volatile String app = "", song = "";

    MusicFeed(Context c, Tuner t) { context = c; tuner = t; }

    void start() {
        HandlerThread t = new HandlerThread("music");
        t.start();
        work = new Handler(t.getLooper());
        manager = context.getSystemService(MediaSessionManager.class);
        loader.execute(LocalAdb::stopListening);                         // 上次授权到一半被关掉时留下的，先收好
        if (!MusicListener.allowed(context) && !Hub.prefs(context).getBoolean(TRIED, false)) grant(() -> tuner.listener.run());
        work.post(open);
    }
    void stop() {
        work.removeCallbacksAndMessages(null);
        work.post(() -> { stopped = true; close(); tuner.setMusic(false, "", "", null); work.getLooper().quitSafely(); });
        loader.shutdown();
    }
    /** 给自己开“通知使用权”。第一次启动时自动做一次；之后车主在系统里关掉的话不再自动打开，只能按界面上的按钮 */
    void grant(Runnable then) {
        Hub.prefs(context).edit().putBoolean(TRIED, true).apply();
        loader.execute(() -> {
            LocalAdb.Result r = LocalAdb.run("cmd notification allow_listener " + MusicListener.name(context).flattenToShortString() + " 0", 15);
            Log.i(TAG, "music access: " + r.outcome + " via " + r.via + " rc=" + r.code + " " + r.out);
            refused = !MusicListener.allowed(context);
            open();
            then.run();
        });
    }
    void open() { work.post(open); }
    /** 系统断开了通知使用权（重启服务或被关掉）：重新来过 */
    void again() { work.post(() -> { close(); openNow(); }); }

    private void openNow() {
        work.removeCallbacks(open);
        if (stopped || opened) return;
        try {
            manager.addOnActiveSessionsChangedListener(sessions, MusicListener.name(context), work);
            opened = ready = true;
            work.postDelayed(rebind, REBIND_MS);
            sessions(manager.getActiveSessions(MusicListener.name(context)));
        } catch (SecurityException e) {
            close();
            work.postDelayed(open, RETRY_MS);
        }
    }
    /** 有的车机在 App 更新后不再连回通知服务，歌名和封面就少一个来源：过一会儿还没连上就提醒系统一次 */
    private void rebind() { if (!stopped && opened && !MusicListener.connected()) MusicListener.reconnect(context); }
    private void close() {
        work.removeCallbacks(rebind);
        if (opened) manager.removeOnActiveSessionsChangedListener(sessions);
        opened = ready = false;
        for (Watched w : watched) w.controller.unregisterCallback(w);
        watched.clear();
        active = null;
    }

    private final class Watched extends MediaController.Callback {
        final MediaController controller;
        final boolean music;
        Watched(MediaController c) { controller = c; music = MusicApps.allowed(context, c); }
        /** 后开始播放的 App 优先 */
        @Override public void onPlaybackStateChanged(PlaybackState s) {
            if (!music) return;
            track(controller.getPackageName()).name.at(position(s), SystemClock.elapsedRealtime());
            if (playing(s)) active = controller;
            later();
        }
        /** 当场就看，不等 SETTLE_MS：真歌名和封面可能一闪就被歌词顶掉 */
        @Override public void onMetadataChanged(MediaMetadata m) { if (music) look(controller, m); if (same(controller, active)) later(); }
        @Override public void onSessionDestroyed() { if (same(controller, active)) { active = null; later(); } }
    }

    /** 正在播放的音乐 App（原来那个优先）＞ 原来那个 ＞ 最近用过的 */
    private void sessions(List<MediaController> all) {
        if (stopped) return;
        for (Watched w : watched) w.controller.unregisterCallback(w);
        watched.clear();
        MediaController kept = null, first = null;
        if (all != null) for (MediaController c : all) {
            Watched w = new Watched(c);
            c.registerCallback(w, work);
            watched.add(w);
            if (!w.music) continue;
            look(c, c.getMetadata());
            if (same(c, active) && kept == null) kept = c;
            if (first == null) first = c;
        }
        active = kept != null ? kept : first;
        later();
    }
    private void later() { work.removeCallbacks(refresh); work.postDelayed(refresh, SETTLE_MS); }

    private void refresh() {
        if (stopped) return;
        if (!playing(active)) for (Watched w : watched) if (w.music && playing(w.controller)) { active = w.controller; break; }
        MediaController c = active;
        if (!playing(c)) { quiet(); return; }
        work.removeCallbacks(refresh);
        String pkg = c.getPackageName();
        MediaMetadata m = c.getMetadata();
        Track t = look(c, m);
        String title = "", artist = text(m, ARTIST);
        if (text(m, TITLE).isEmpty()) {
            String[] n = MusicListener.words(pkg);
            if (n == null) { quiet(); work.postDelayed(refresh, AGAIN_MS); return; }
            t.name.see(n[0], artist.isEmpty() ? n[1] : artist, "", "", 0, position(c.getPlaybackState()), true, SystemClock.elapsedRealtime());
            if (artist.isEmpty()) artist = n[1];
        }
        app = MusicApps.label(context, pkg);
        if (t.name.lost()) {                                              // 没赶上这首歌的开头，歌名那一栏已经是歌词了：从别处找
            boolean got = t.name.offer(text(m, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)) || t.name.offer(queued(c));
            if (!got) { String[] n = MusicListener.words(pkg); got = n != null && !n[0].equals(app) && t.name.offer(n[0]); }
            if (!got) t.name.split();
        }
        title = t.name.title();
        if (t.name.lyrics() && !t.name.artist().isEmpty()) artist = t.name.artist();
        if (title.isEmpty()) title = app;                                 // 实在不知道：写播放器的名字，到下一首就有了
        song = artist.isEmpty() ? title : title + " - " + artist;
        cover(pkg, t);
        tuner.setMusic(true, title, artist, cover);
        work.removeCallbacks(refresh);
        work.postDelayed(refresh, (t.jpeg == null || t.note) && SystemClock.elapsedRealtime() - t.began < YOUNG_MS ? NOTE_MS : AGAIN_MS);   // 有的 App 播放通知来得晚，播放时隔几秒再核对一次
    }
    private void quiet() { app = song = ""; tuner.setMusic(false, "", "", null); }

    // ---- 歌曲信息 ----
    private static final String[] TITLE = {MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE},
            ARTIST = {MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_AUTHOR},
            PICTURE = {MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON},
            PICTURE_URI = {MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI};
    /** 换歌后这么久还没有新封面，就不再留着上一首的；同一首歌最多换几次封面 */
    private static final long OLD_COVER_MS = 4000, NOTE_MS = 1500, YOUNG_MS = 10000;
    private static final int COVERS = 6;

    /** 一个播放器正在放的那首歌。封面找到后一直用到换歌：歌词一句句地换、或者播放器后来又不给图了，都不影响 */
    private static final class Track {
        final SongName name;
        int serial, batch, tries;                                         // batch：换了封面来源就加一，之前没下完的就不要了
        long began, next;
        Bitmap fresh;                                                     // 刚收到、还没用上的图
        final Set<String> used = new HashSet<>();
        String uri = "";
        byte[] jpeg;
        boolean loading, missed, moved, note;                             // moved：图片地址又换了；note：封面来自播放通知，换歌时它常常比歌名慢一步，要再核对
        String print = "";
        Track(String pkg) { name = new SongName(pkg); }
    }
    private Track track(String pkg) { Track t = tracks.get(pkg); if (t == null) tracks.put(pkg, t = new Track(pkg)); return t; }

    private Track look(MediaController c, MediaMetadata m) {
        Track t = track(c.getPackageName());
        long now = SystemClock.elapsedRealtime();
        t.name.see(text(m, TITLE), text(m, ARTIST), text(m, MediaMetadata.METADATA_KEY_ALBUM), text(m, MediaMetadata.METADATA_KEY_MEDIA_ID), m == null ? 0 : Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION)), position(c.getPlaybackState()), playing(c), now);
        String u = m == null ? "" : text(m, PICTURE_URI);
        if (t.serial != t.name.serial) {
            t.serial = t.name.serial; t.began = now; t.fresh = null; t.used.clear();
            if (u.isEmpty() || !u.equals(t.uri)) { t.batch++; t.tries = 0; t.next = 0; t.uri = ""; t.jpeg = null; t.loading = t.missed = t.moved = t.note = false; }   // 地址没变（同一张专辑）就接着用
        }
        if (m == null) return t;
        if (!u.isEmpty() && t.used.size() < COVERS && t.used.add(u) && !u.equals(t.uri)) { t.uri = u; t.tries = 0; t.next = 0; t.moved = t.loading || t.jpeg != null; }
        Bitmap b = bitmap(m, PICTURE);
        if (b != null && t.used.size() < COVERS && t.used.add(print(b))) t.fresh = b;
        return t;
    }
    private static long position(PlaybackState s) {
        if (s == null || s.getPosition() < 0) return -1;
        long at = s.getLastPositionUpdateTime();
        return playing(s) && at > 0 ? s.getPosition() + (long) ((SystemClock.elapsedRealtime() - at) * s.getPlaybackSpeed()) : s.getPosition();
    }
    private static String queued(MediaController c) {
        List<MediaSession.QueueItem> q = c.getQueue();
        PlaybackState s = c.getPlaybackState();
        if (q != null && s != null) for (MediaSession.QueueItem i : q) if (i.getQueueId() == s.getActiveQueueItemId()) { CharSequence n = i.getDescription().getTitle(); return n == null ? "" : n.toString(); }
        return "";
    }

    /** 封面依次从歌曲信息里的图片、图片地址、播放通知里找，没找到就隔一会儿再试。换歌后找到新封面之前，先留着上一张 */
    private void cover(String pkg, Track t) {
        long now = SystemClock.elapsedRealtime();
        if (t.jpeg != null) cover = t.jpeg; else if (t.missed || now - t.began > OLD_COVER_MS) cover = null;
        if (t.loading || t.fresh == null && !t.moved && (t.jpeg != null && !t.note || now < t.next)) return;
        Bitmap in = t.fresh;
        String uri = t.note && !t.moved ? "" : t.uri;
        int batch = t.batch;
        String was = t.note ? t.print : "";
        t.fresh = null;
        t.moved = false;
        t.loading = true;
        loader.execute(() -> {
            byte[] jpeg = null;
            boolean note = false;
            String print = "";
            try {
                Bitmap b = in != null ? in : uri.isEmpty() ? null : load(uri);
                if (b == null && (b = MusicListener.art(context, pkg)) != null) { note = true; print = print(b); }
                if (b != null && !(note && print.equals(was))) jpeg = square(b);
            } catch (RuntimeException | OutOfMemoryError e) { Log.w(TAG, "cover: " + e); }
            byte[] done = jpeg;
            boolean fromNote = note;
            String seen = print;
            work.post(() -> {
                if (batch != t.batch) return;                             // 已经换歌了
                t.loading = false;
                if (done != null) { t.jpeg = done; t.note = fromNote; t.print = seen; }
                else if (t.jpeg == null) { t.missed = true; t.next = SystemClock.elapsedRealtime() + Math.min(60000, 2000L << Math.min(t.tries++, 5)); }
                if (t.note) t.next = SystemClock.elapsedRealtime() + NOTE_MS - 200;
                refresh();
            });
        });
    }
    /** 原图可能有好几兆，车机的网一慢，一首歌都放完了还没下完。网易云的图片地址可以直接要小图 */
    private Bitmap load(String uri) {
        Bitmap b = uri.contains(".music.126.net/") && uri.indexOf('?') < 0 ? fetch(uri + "?param=300y300") : null;
        return b != null ? b : fetch(uri);
    }
    private Bitmap fetch(String uri) {
        Uri u = Uri.parse(uri);
        HttpURLConnection net = null;
        try {
            InputStream in;
            if ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme())) {
                net = (HttpURLConnection) new URL(uri).openConnection();
                net.setConnectTimeout(5000);
                net.setReadTimeout(5000);
                in = net.getInputStream();
            } else in = context.getContentResolver().openInputStream(u);
            if (in == null) return null;
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try { byte[] b = new byte[16384]; for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > MAX_FILE) return null; } } finally { in.close(); }
            byte[] all = o.toByteArray();
            BitmapFactory.Options p = new BitmapFactory.Options();
            p.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(all, 0, all.length, p);
            p.inJustDecodeBounds = false;
            p.inSampleSize = 1;
            while (Math.min(p.outWidth, p.outHeight) / (p.inSampleSize * 2) >= COVER_PX) p.inSampleSize *= 2;
            return BitmapFactory.decodeByteArray(all, 0, all.length, p);
        } catch (Exception e) { Log.w(TAG, "cover: " + e); return null; }
        finally { if (net != null) net.disconnect(); }
    }
    private static final int MAX_FILE = 20 << 20;
    /** 每次取到的都是同一张图的新副本，按大小和 64 个点的颜色判断是不是同一张 */
    private static String print(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), mix = 0;
        try { for (int i = 0; i < 64; i++) mix = mix * 31 + b.getPixel(w * (i % 8 * 2 + 1) / 16, h * (i / 8 * 2 + 1) / 16); }
        catch (IllegalStateException e) { mix = b.getGenerationId(); }       // 显存里的图读不了颜色
        return w + "x" + h + ":" + mix;
    }
    private static byte[] square(Bitmap b) {
        if (b.getConfig() == Bitmap.Config.HARDWARE) b = b.copy(Bitmap.Config.ARGB_8888, false);
        int side = Math.min(b.getWidth(), b.getHeight()), x = (b.getWidth() - side) / 2, y = (b.getHeight() - side) / 2;
        Bitmap o = Bitmap.createBitmap(COVER_PX, COVER_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(o);
        c.drawColor(0xff202327);
        c.drawBitmap(b, new Rect(x, y, x + side, y + side), new Rect(0, 0, COVER_PX, COVER_PX), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        o.compress(Bitmap.CompressFormat.JPEG, 88, s);
        o.recycle();
        return s.toByteArray();
    }

    private static boolean same(MediaController a, MediaController b) { return a == b || a != null && b != null && a.getSessionToken().equals(b.getSessionToken()); }
    private static boolean playing(MediaController c) { return c != null && playing(c.getPlaybackState()); }
    private static boolean playing(PlaybackState s) {
        if (s == null) return false;
        switch (s.getState()) {
            case PlaybackState.STATE_PLAYING: case PlaybackState.STATE_BUFFERING: case PlaybackState.STATE_CONNECTING: case PlaybackState.STATE_FAST_FORWARDING: case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT: case PlaybackState.STATE_SKIPPING_TO_PREVIOUS: case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM: return true;
            default: return false;
        }
    }
    private static String text(MediaMetadata m, String... keys) {
        if (m != null) for (String k : keys) { CharSequence v = m.getText(k); if (v != null && v.length() > 0) return v.toString(); }
        return "";
    }
    private static Bitmap bitmap(MediaMetadata m, String... keys) { for (String k : keys) { Bitmap b = m.getBitmap(k); if (b != null && !b.isRecycled()) return b; } return null; }
}
