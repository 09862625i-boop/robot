package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** The phone's answer about our own update: first "ask the user", and later only if it failed (on success the app is replaced). */
public class UpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            try {
                Prefs.setUpdating(c);
                android.app.Activity a = MasnenActivity.onTop();
                if (a != null) a.startActivity(ask); else c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) { Updater.fail(c, "חלון העדכון של הטלפון לא נפתח.", String.valueOf(e)); }
        } else if (st != PackageInstaller.STATUS_SUCCESS && st != -999) {
            Updater.fail(c, Updater.reason(st), st + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        }
    }
}
