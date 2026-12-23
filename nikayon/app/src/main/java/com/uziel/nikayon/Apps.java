package com.uziel.nikayon;

import android.app.AppOpsManager;
import android.app.admin.DevicePolicyManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.os.UserManager;
import android.os.storage.StorageManager;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

class Apps {
    static final Set<String> KEEP = new HashSet<>(Arrays.asList("com.uziel.nikayon", "com.uziel.masnen", "com.uziel.eliezer", "com.whatsapp", "com.whatsapp.w4b", "com.shapsplus.kmarket"));

    static boolean canStats(Context c) {
        int m = c.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
        return m == AppOpsManager.MODE_ALLOWED;
    }
    static boolean locked(Context c, String pkg) {
        if (KEEP.contains(pkg)) return true;
        try {
            if ((c.getPackageManager().getApplicationInfo(pkg, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0) return true;
            List<ComponentName> l = c.getSystemService(DevicePolicyManager.class).getActiveAdmins();
            if (l != null) for (ComponentName a : l) if (a.getPackageName().equals(pkg)) return true;
        } catch (Exception e) { return true; }
        return false;
    }
    static boolean uninstallBlocked(Context c) {
        UserManager u = c.getSystemService(UserManager.class);
        return u.hasUserRestriction(UserManager.DISALLOW_UNINSTALL_APPS) || u.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL);
    }

    static JSONObject list(Context c) throws Exception {
        PackageManager pm = c.getPackageManager();
        boolean stats = canStats(c);
        StorageStatsManager ss = c.getSystemService(StorageStatsManager.class);
        long now = System.currentTimeMillis();
        Map<String, UsageStats> use = stats ? c.getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(now - 730L * 86400000, now) : null;
        JSONArray out = new JSONArray();
        int sys = 0;
        for (PackageInfo p : pm.getInstalledPackages(0)) {
            ApplicationInfo a = p.applicationInfo;
            if ((a.flags & ApplicationInfo.FLAG_SYSTEM) != 0) { sys++; continue; }
            long size = new File(a.sourceDir).length();
            if (a.splitSourceDirs != null) for (String s : a.splitSourceDirs) size += new File(s).length();
            if (stats) try { StorageStats t = ss.queryStatsForPackage(StorageManager.UUID_DEFAULT, p.packageName, Process.myUserHandle()); size = t.getAppBytes() + t.getDataBytes(); } catch (Exception ignored) {}
            UsageStats u = use == null ? null : use.get(p.packageName);
            out.put(new JSONObject().put("i", p.packageName).put("n", pm.getApplicationLabel(a).toString()).put("s", size).put("t", p.firstInstallTime)
                .put("u", u == null ? 0 : u.getLastTimeVisible()).put("x", locked(c, p.packageName)));
        }
        return new JSONObject().put("apps", out).put("sys", sys).put("stats", stats).put("blocked", uninstallBlocked(c));
    }
    static boolean installed(Context c, String pkg) { try { c.getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; } }
}
