package com.uziel.robot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * WhatsApp hidden on the phone: opening it just returns to the home screen, and it shows no notifications.
 * It opens only by holding the letter ו on the parochet of our own app. A minute after he left it, it is hidden again.
 * Works also in the open half hour.
 */
class HideWa {
    static final long MINUTE = 60_000L, PICK = 5 * 60_000L;

    static boolean on(Context c) { return Prefs.sp(c).getBoolean("wa_hide", false); }
    static void set(Context c, boolean on) { Prefs.sp(c).edit().putBoolean("wa_hide", on).putBoolean("waOpen", false).putLong("waLeft", 0).apply(); }

    /** hidden right now */
    static boolean closed(Context c) {
        SharedPreferences p = Prefs.sp(c);
        if (!p.getBoolean("wa_hide", false)) return false;
        if (!p.getBoolean("waOpen", false)) return true;
        long left = p.getLong("waLeft", 0), away = System.currentTimeMillis() - left;
        return left > 0 && (away < 0 || away > p.getLong("waLimit", MINUTE));
    }
    static boolean closed(Context c, String pkg) { return NotifGuard.whatsapp(pkg) && closed(c); }

    static void open(Activity a) {
        for (String pkg : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) {
            Intent i = a.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) continue;
            Prefs.sp(a).edit().putBoolean("waOpen", true).putLong("waLeft", System.currentTimeMillis()).putLong("waLimit", MINUTE).commit();
            // a fresh window that is not kept in the list of recent apps
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            try { a.startActivity(i); a.finish(); return; } catch (Exception ignored) {}
        }
    }
    static void back(Context c) { SharedPreferences p = Prefs.sp(c); if (p.getLong("waLeft", 0) != 0) p.edit().putLong("waLeft", 0).apply(); }
    /** another window came instead of it. Choosing a photo for a message gets more time. Returns how long until it hides, or -1 */
    static long left(Context c, String by) {
        SharedPreferences p = Prefs.sp(c);
        if (!p.getBoolean("waOpen", false) || closed(c)) return -1;
        boolean pick = by != null && (by.contains("documentsui") || by.contains("photopicker") || by.contains("providers.media") || by.contains("camera") || by.contains("permissioncontroller") || by.contains("gallery") || by.contains(".photos"));
        long lim = pick ? PICK : MINUTE;
        if (p.getLong("waLeft", 0) == 0 || lim != p.getLong("waLimit", MINUTE)) p.edit().putLong("waLeft", System.currentTimeMillis()).putLong("waLimit", lim).apply();
        return Math.max(0, p.getLong("waLeft", 0) + lim - System.currentTimeMillis());
    }
    static void hideNow(Context c) { Prefs.sp(c).edit().putBoolean("waOpen", false).putLong("waLeft", 0).apply(); }
}
