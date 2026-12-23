package com.uziel.robot;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.UserManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Full protection, used only when the app was installed as the phone's device owner (from the computer).
 * Then Android itself pauses the blocked apps and refuses safe mode, factory reset and uninstalling.
 */
public class DeviceOwner {
    static DevicePolicyManager dpm(Context c) { return (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE); }
    static ComponentName admin(Context c) { return new ComponentName(c, AdminReceiver.class); }

    static boolean active(Context c) {
        try { return dpm(c).isDeviceOwnerApp(c.getPackageName()); } catch (Exception e) { return false; }
    }

    /** Applies the current state: locks down the phone and pauses or releases the blocked apps. */
    static void apply(Context c) {
        if (!active(c)) return;
        DevicePolicyManager d = dpm(c);
        ComponentName a = admin(c);
        try {
            d.addUserRestriction(a, UserManager.DISALLOW_SAFE_BOOT);
            d.addUserRestriction(a, UserManager.DISALLOW_FACTORY_RESET);
            d.setUninstallBlocked(a, c.getPackageName(), true);
        } catch (Exception ignored) {}

        if (Build.VERSION.SDK_INT >= 24) {
            boolean open = Prefs.isUnlocked(c);
            Set<String> blocked = Prefs.blocked(c);
            List<String> pause = new ArrayList<>(), release = new ArrayList<>();
            for (ResolveInfo r : Prefs.launcherApps(c)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(c.getPackageName())) continue;
                if (!open && blocked.contains(pkg)) pause.add(pkg); else release.add(pkg);
            }
            try {
                if (!pause.isEmpty()) d.setPackagesSuspended(a, pause.toArray(new String[0]), true);
                if (!release.isEmpty()) d.setPackagesSuspended(a, release.toArray(new String[0]), false);
            } catch (Exception ignored) {}
        }
        scheduleRelock(c);
    }

    /** When the half hour ends, lock again even if nobody opens anything. */
    static void scheduleRelock(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = PendingIntent.getBroadcast(c, 7, new Intent(c, BootReceiver.class).setAction("com.uziel.masnen.RELOCK"),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        am.cancel(pi);
        long until = Prefs.unlockedUntil(c);
        if (until > System.currentTimeMillis()) {
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until + 1000, pi);
            else am.set(AlarmManager.RTC_WAKEUP, until + 1000, pi);
        }
    }

    /** Before removing the app: release everything and give up device ownership. */
    static void release(Context c) {
        if (!active(c)) return;
        DevicePolicyManager d = dpm(c);
        ComponentName a = admin(c);
        try {
            d.clearUserRestriction(a, UserManager.DISALLOW_SAFE_BOOT);
            d.clearUserRestriction(a, UserManager.DISALLOW_FACTORY_RESET);
            d.setUninstallBlocked(a, c.getPackageName(), false);
            List<String> all = new ArrayList<>();
            for (ResolveInfo r : Prefs.launcherApps(c)) all.add(r.activityInfo.packageName);
            d.setPackagesSuspended(a, all.toArray(new String[0]), false);
            d.clearDeviceOwnerApp(c.getPackageName());
        } catch (Exception ignored) {}
    }
}
