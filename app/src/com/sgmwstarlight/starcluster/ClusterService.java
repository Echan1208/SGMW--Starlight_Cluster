package com.sgmwstarlight.starcluster;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;
import android.text.format.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 在后台等仪表连进来，更新仪表上的时间、音乐和导航。 */
public final class ClusterService extends Service {
    private static final String CHANNEL = "cluster";
    static volatile boolean running;
    static volatile MusicFeed music;
    static volatile NavFeed navi;
    static volatile RangeFeed range;
    private final BroadcastReceiver clock = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { time(); } };

    @Override public void onCreate() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "仪表调试", NotificationManager.IMPORTANCE_MIN));
        startForeground(31, new Notification.Builder(this, CHANNEL).setContentTitle("仪表调试").setContentText("仪表连接服务正在运行")
                .setSmallIcon(R.drawable.ic_stat).setOngoing(true).setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(clock, f);
        time();
        Hub.get(this).link.start();
        MusicFeed m = new MusicFeed(this, Hub.get(this));
        NavFeed n = new NavFeed(this, Hub.get(this));
        RangeFeed r = new RangeFeed(this, Hub.get(this));
        music = m; navi = n; range = r;
        m.start(); n.start(); r.start();
        running = true;
        Hub.note(this, "开始等仪表");
        Hub.get(this).linked = () -> Hub.note(this, "仪表连上");
        Hub.get(this).listener.run();
    }
    private void time() { Hub.get(this).setTime(new SimpleDateFormat(DateFormat.is24HourFormat(this) ? "HH:mm" : "h:mm", Locale.US).format(new Date())); }
    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }
    @Override public void onDestroy() {
        running = false;
        unregisterReceiver(clock);
        music.stop(); navi.stop(); range.stop();
        music = null; navi = null; range = null;
        Hub.get(this).leave();
        Hub.get(this).link.stop();
        Hub.get(this).listener.run();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
