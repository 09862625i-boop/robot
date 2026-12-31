package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Messages from Eliezer only (protected by a permission that only the user's own apps have). */
public class ShulReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        if ("com.uziel.SHUL_ON".equals(a)) Shul.on(c, i.getStringExtra("name"));
        else if ("com.uziel.SHUL_RENEW".equals(a)) Shul.renew(c);
        else if ("com.uziel.SHUL_HOME_IN".equals(a)) Shul.home(c, true, true);
        else if ("com.uziel.SHUL_HOME_STILL".equals(a)) Shul.home(c, true, false);
        else if ("com.uziel.SHUL_HOME_OUT".equals(a)) Shul.home(c, false, true);
        else if ("com.uziel.SHUL_CALL".equals(a)) { Shul.callUntil = System.currentTimeMillis() + 2 * 60 * 60_000L; Guard.shulChanged(); }
        else if ("com.uziel.SHUL_CALL_END".equals(a)) { Shul.callUntil = 0; Guard.shulChanged(); }
        else if ("com.uziel.SHUL_OFF".equals(a)) Shul.off(c);
    }
}
