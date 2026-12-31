package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After the phone restarts, the half-hour opening ends and the notification comes back. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) { Prefs.lockNow(c); Shul.off(c); Shul.home(c, false, true); }
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) { Updater.tellDone(c); NotifGuard.wake(c); }
        DeviceOwner.apply(c);
        ProtectService.start(c);
    }
}
