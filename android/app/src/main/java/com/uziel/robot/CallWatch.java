package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;

/** Tells משמרת הקודש that a call is coming in / going on, so the "מצב בית" screen steps aside for it. */
public class CallWatch extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
        if (st == null || !ProfileGuard.sp(c).getBoolean("homeOn", false)) return;
        ProfileGuard.lockScreen(c, TelephonyManager.EXTRA_STATE_IDLE.equals(st) ? "CALL_END" : "CALL", "");
    }
}
