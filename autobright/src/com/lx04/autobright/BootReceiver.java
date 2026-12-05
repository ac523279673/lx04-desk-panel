package com.lx04.autobright;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(final Context c, Intent i) {
        Intent s = new Intent(c, AutoBrightService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(s);
            } else {
                c.startService(s);
            }
        } catch (Throwable t) {
        }

        // 桌面已由 PhoneBox 的 HomeAlias 承担，这里不再抢占前台
    }
}
