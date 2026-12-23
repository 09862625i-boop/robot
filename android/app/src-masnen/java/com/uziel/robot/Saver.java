package com.uziel.robot;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.PowerManager;
import android.provider.Settings;

/**
 * 🔋 battery saver by itself while in the synagogue mode, and back when it ends – only if we were the ones who turned it on.
 * Android lets an app do this only with a permission that is given once from a computer:
 *   adb shell pm grant com.uziel.masnen android.permission.WRITE_SECURE_SETTINGS
 */
class Saver {
    static boolean allowed(Context c) { return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED; }
    static boolean wanted(Context c) { return Prefs.sp(c).getBoolean("shulSaver", true); }
    static void setWanted(Context c, boolean on) { Prefs.sp(c).edit().putBoolean("shulSaver", on).apply(); sync(c); }

    static void sync(Context c) {
        try {
            boolean want = Shul.active(c) && wanted(c), mine = Prefs.sp(c).getBoolean("saverMine", false);
            if (want == mine || !allowed(c)) return;
            android.content.ContentResolver r = c.getContentResolver();
            if (want) {
                if (((PowerManager) c.getSystemService(Context.POWER_SERVICE)).isPowerSaveMode()) return;   // he turned it on himself – leave it to him
                // keep the location working, or Eliezer won't notice that he left the synagogue
                if (Settings.Global.getString(r, "battery_saver_constants") == null) Settings.Global.putString(r, "battery_saver_constants", "location_mode=0");
                Prefs.sp(c).edit().putBoolean("saverMine", true).apply();
                Settings.Global.putInt(r, "low_power", 1);
            } else {
                Prefs.sp(c).edit().putBoolean("saverMine", false).apply();
                Settings.Global.putInt(r, "low_power", 0);
                if ("location_mode=0".equals(Settings.Global.getString(r, "battery_saver_constants"))) Settings.Global.putString(r, "battery_saver_constants", null);
            }
        } catch (Exception ignored) {}
    }
}
