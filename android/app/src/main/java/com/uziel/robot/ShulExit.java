package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** "יציאה ממצב בית כנסת" was held on the משמרת הקודש screen → back to normal. */
public class ShulExit extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if ("com.uziel.SHUL_EXIT".equals(i.getAction())) ProfileGuard.exitShul(c);
        else if ("com.uziel.SHUL_ENTER".equals(i.getAction())) ProfileGuard.enterNow(c);
    }
}
