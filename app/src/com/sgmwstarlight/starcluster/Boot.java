package com.sgmwstarlight.starcluster;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机、车机唤醒、App 更新后，把后台连接拉起来。 */
public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { Hub.wake(c, i != null && Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction()) ? "App 更新" : "开机广播", true); }
}
