package com.sgmwstarlight.starcluster;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** 每 15 分钟看一眼连接服务在不在。安排存在系统里，不靠开机广播。
 *  重启后不一定还在：安卓 9 开机时如果钟还没校准，会把它弄丢，所以只能当补充。 */
public final class Watch extends JobService {
    private static final int ID = 1;
    static void plan(Context c) {
        try {
            JobScheduler s = c.getSystemService(JobScheduler.class);
            if (!Hub.auto(c)) s.cancel(ID);
            else if (s.getPendingJob(ID) == null) s.schedule(new JobInfo.Builder(ID, new ComponentName(c, Watch.class)).setPeriodic(15 * 60000L).setPersisted(true).build());
        } catch (RuntimeException ignored) {}                  // 有的车机把这个功能去掉了
    }
    @Override public boolean onStartJob(JobParameters p) { Hub.wake(this, "定时检查", false); return false; }
    @Override public boolean onStopJob(JobParameters p) { return false; }
}
