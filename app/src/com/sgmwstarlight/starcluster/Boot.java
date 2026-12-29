package com.sgmwstarlight.starcluster;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机、车机唤醒、App 更新后，把后台连接拉起来。 */
public final class Boot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) { if (Hub.auto(c)) Hub.start(c); }
}
