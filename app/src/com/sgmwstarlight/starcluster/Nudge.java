package com.sgmwstarlight.starcluster;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机前后常有的几种系统广播（装好存储、校准时间、接通电源、解锁）：开机广播没来时，靠它们把后台连接拉起来。 */
public final class Nudge extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i == null || i.getAction() == null ? "" : i.getAction();
        Hub.wake(c, "其他广播 " + a.substring(a.lastIndexOf('.') + 1), false);
    }
}
