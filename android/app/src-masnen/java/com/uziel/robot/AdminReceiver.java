package com.uziel.robot;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;

/** While this is on, Android refuses to uninstall the filter. */
public class AdminReceiver extends DeviceAdminReceiver {
    @Override public CharSequence onDisableRequested(Context c, Intent i) {
        return "כדי להסיר את ההגנה צריך את הקוד.";
    }
}
