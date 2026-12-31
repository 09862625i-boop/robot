package com.uziel.robot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


/** All the filter's saved state: which apps are blocked, the code, and the half-hour opening. */
public class Prefs {
    static final long UNLOCK_MS = 30L * 60 * 1000;
    static final int MAX_TRIES = 5;
    static final int MIN_RESCUE = 10, MAX_CODE = 24;
    static final long LOCKOUT_MS = 5L * 60 * 1000;
    // fingerprint of the user's code (the same code as on the computer); the code itself is not stored
    static final String DEFAULT_HASH = "f3b8b2f564f49d9c7ffa540809cac5c5bcbec5c6d0197e30f20c22a8b5d7b521";

    // known social networks, video and store apps that are blocked by default
    static final Set<String> DEFAULT_BLOCK = new HashSet<>(Arrays.asList(
        "com.google.android.youtube", "com.google.android.apps.youtube.music", "com.google.android.youtube.tv",
        "com.facebook.katana", "com.facebook.lite", "com.facebook.orca", "com.facebook.mlite",
        "com.instagram.android", "com.instagram.lite", "com.instagram.barcelona",
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go",
        "com.twitter.android", "com.twitter.android.lite", "com.snapchat.android",
        "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram",
        "com.reddit.frontpage", "com.pinterest", "com.linkedin.android", "com.discord",
        "com.tumblr", "com.vkontakte.android", "com.kwai.video", "com.likee.video", "video.like",
        "com.android.vending", "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.market",
        "com.aurora.store", "com.apkpure.aegon", "com.uptodown"));

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("masnen", Context.MODE_PRIVATE); }

    static void initDefaults(Context c) {
        SharedPreferences p = sp(c);
        if (p.getBoolean("init", false)) return;
        Set<String> block = new HashSet<>();
        PackageManager pm = c.getPackageManager();
        Set<String> installed = new HashSet<>();
        for (ResolveInfo r : launcherApps(c)) installed.add(r.activityInfo.packageName);
        for (String pkg : DEFAULT_BLOCK) if (installed.contains(pkg)) block.add(pkg);
        // every browser on the phone
        Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"));
        web.addCategory(Intent.CATEGORY_BROWSABLE);
        for (ResolveInfo r : pm.queryIntentActivities(web, PackageManager.MATCH_ALL)) {
            String pkg = r.activityInfo.packageName;
            if (!isOwnFamily(c, pkg)) block.add(pkg);
        }
        p.edit().putStringSet("blocked", block).putBoolean("init", true).apply();
    }

    /** The user's own apps (Claude, Eliezer, etc.) and this app are never blocked by default. */
    static boolean isOwnFamily(Context c, String pkg) {
        return pkg.equals(c.getPackageName()) || pkg.startsWith("com.uziel.") || pkg.equals("com.anthropic.claude");
    }

    static List<ResolveInfo> launcherApps(Context c) {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        return c.getPackageManager().queryIntentActivities(i, 0);
    }

    static Set<String> blocked(Context c) {
        Set<String> s = new HashSet<>(sp(c).getStringSet("blocked", new HashSet<String>()));
        s.removeAll(phoneApps(c)); s.removeAll(neededApps(c));
        return s;
    }

    /** The phone's own calls (in and out) – can never be blocked. */
    static Set<String> phoneApps(Context c) {
        Set<String> s = new HashSet<>(Arrays.asList("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer",
            "com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.samsung.android.incallui"));
        try { String d = ((android.telecom.TelecomManager) c.getSystemService(Context.TELECOM_SERVICE)).getDefaultDialerPackage(); if (d != null) s.add(d); } catch (Exception ignored) {}
        return s;
    }
    /** The home screen and the keyboard in use: blocking them would lock the whole phone, so they are not offered. */
    static Set<String> neededApps(Context c) {
        Set<String> s = new HashSet<>();
        s.add(c.getPackageName());
        try { s.add(c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY).activityInfo.packageName); } catch (Exception ignored) {}
        // only the keyboard in use (the Google app also counts as a "voice keyboard", and it must stay blockable)
        try { String k = android.provider.Settings.Secure.getString(c.getContentResolver(), android.provider.Settings.Secure.DEFAULT_INPUT_METHOD); if (k != null && k.contains("/")) s.add(k.substring(0, k.indexOf('/'))); } catch (Exception ignored) {}
        s.remove("com.google.android.googlequicksearchbox");
        return s;
    }

    static void setBlocked(Context c, String pkg, boolean on) {
        Set<String> s = blocked(c);
        if (on) s.add(pkg); else s.remove(pkg);
        sp(c).edit().putStringSet("blocked", s).apply();
    }

    // the app store alone, for a few minutes, to turn on automatic updates (from behind the code)
    static boolean storeOpen(Context c, String pkg) { return "com.android.vending".equals(pkg) && sp(c).getLong("storeUntil", 0) > System.currentTimeMillis(); }
    static void openStore(Context c) { sp(c).edit().putLong("storeUntil", System.currentTimeMillis() + 5 * 60_000L).apply(); }
    static boolean isUnlocked(Context c) { return sp(c).getLong("until", 0) > System.currentTimeMillis(); }
    static long unlockedUntil(Context c) { return sp(c).getLong("until", 0); }
    static void unlock(Context c) { sp(c).edit().putLong("until", System.currentTimeMillis() + unlockMins(c) * 60_000L).apply(); }
    static int unlockMins(Context c) { return sp(c).getInt("unlockMins", 30); }
    static void setUnlockMins(Context c, int m) { sp(c).edit().putInt("unlockMins", m).apply(); }
    static boolean blockNew(Context c) { return sp(c).getBoolean("blockNew", false); }
    static void setBlockNew(Context c, boolean on) { sp(c).edit().putBoolean("blockNew", on).apply(); }
    /** short diary of what happened (the last 60 lines), shown in the settings */
    static void log(Context c, String what) {
        String t = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date());
        String[] old = sp(c).getString("log", "").split("\n");
        StringBuilder b = new StringBuilder(t + " – " + what);
        for (int i = 0; i < old.length && i < 59; i++) if (!old[i].isEmpty()) b.append("\n").append(old[i]);
        sp(c).edit().putString("log", b.toString()).apply();
    }
    static void lockNow(Context c) { sp(c).edit().putLong("until", 0).apply(); }

    // --- app settings the user controls from inside the app ---
    static boolean stealth(Context c) { return sp(c).getBoolean("stealth", true); }        // hide that the filter is open – looks normal
    static void setStealth(Context c, boolean on) { sp(c).edit().putBoolean("stealth", on).apply(); }
    static boolean relockOnClear(Context c) { return sp(c).getBoolean("relockOnClear", true); }  // re-lock when all windows are cleared
    static void setRelockOnClear(Context c, boolean on) { sp(c).edit().putBoolean("relockOnClear", on).apply(); }
    // links from messages open in our own window, only the site of the link
    static boolean links(Context c) { return sp(c).getBoolean("links", true); }
    static void setLinks(Context c, boolean on) { sp(c).edit().putBoolean("links", on).apply(); }
    // the phone's small window "choose who opens links" shows our name – let it through for a minute
    static boolean picking(Context c) { return sp(c).getLong("picking", 0) > System.currentTimeMillis(); }
    static void setPicking(Context c, boolean on) { sp(c).edit().putLong("picking", on ? System.currentTimeMillis() + 60_000L : 0).apply(); }
    // sites he opened for good, from behind the code (a link to one of them is never blocked)
    static Set<String> okSites(Context c) { return new HashSet<>(sp(c).getStringSet("okSites", new HashSet<String>())); }
    static void okSite(Context c, String site, boolean on) { Set<String> s = okSites(c); if (on) s.add(site); else s.remove(site); sp(c).edit().putStringSet("okSites", s).apply(); }
    // giving the notifications permission: the phone's settings show our name – let them through for 3 minutes (only from behind the code)
    static boolean granting(Context c) { return sp(c).getLong("granting", 0) > System.currentTimeMillis(); }
    static void setGranting(Context c, boolean on) { sp(c).edit().putLong("granting", on ? System.currentTimeMillis() + 3 * 60_000L : 0).apply(); }
    // during a self-update the system installer shows our name – let it through for a few minutes
    static boolean updating(Context c) { return sp(c).getLong("updating", 0) > System.currentTimeMillis(); }
    static void setUpdating(Context c) { sp(c).edit().putLong("updating", System.currentTimeMillis() + 5L * 60 * 1000).apply(); }

    static long lockoutLeft(Context c) { return Math.max(0, sp(c).getLong("lockout", 0) - System.currentTimeMillis()); }

    /** Slow on purpose: checks the code against the stored fingerprint. Call off the main thread. */
    static boolean checkCode(Context c, String code) {
        SharedPreferences p = sp(c);
        if (lockoutLeft(c) > 0) return false;
        boolean ok = hash(code).equals(p.getString("hash2", DEFAULT_HASH));
        if (!ok && code.length() >= MIN_RESCUE && hasRescue(c) && hash(code).equals(p.getString("rescue", ""))) {
            ok = true;
            p.edit().putBoolean("mustReset", true).apply();   // rescue code: the user must now choose a new regular code
        }
        if (ok) {
            log(c, "✅ נכנסו עם הקוד");
            p.edit().putInt("fails", 0).apply();
        } else {
            log(c, "🔑 הוקש קוד שגוי");
            int f = p.getInt("fails", 0) + 1;
            if (f >= MAX_TRIES) p.edit().putInt("fails", 0).putLong("lockout", System.currentTimeMillis() + LOCKOUT_MS).apply();
            else p.edit().putInt("fails", f).apply();
        }
        return ok;
    }

    static void setCode(Context c, String code) { sp(c).edit().putString("hash2", hash(code)).putBoolean("mustReset", false).apply(); }

    // --- the long rescue code, for when the regular code is forgotten. Only its fingerprint is kept, only on this phone. ---
    static boolean hasRescue(Context c) { return !sp(c).getString("rescue", "").isEmpty(); }
    static void setRescue(Context c, String code) { sp(c).edit().putString("rescue", hash(code)).apply(); }
    static boolean checkRescue(Context c, String code) { return code != null && code.length() >= MIN_RESCUE && hasRescue(c) && hash(code).equals(sp(c).getString("rescue", "")); }
    static boolean mustReset(Context c) { return sp(c).getBoolean("mustReset", false); }
    static void clearMustReset(Context c) { sp(c).edit().putBoolean("mustReset", false).apply(); }

    /** PBKDF2-HMAC-SHA256 written by hand, so it works on every phone and quickly. */
    static String hash(String code) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(code.getBytes("UTF-8"), "HmacSHA256"));
            byte[] salt = "mishmeret-phone".getBytes("UTF-8");
            mac.update(salt);
            mac.update(new byte[]{0, 0, 0, 1});
            byte[] u = mac.doFinal();
            byte[] out = u.clone();
            for (int i = 1; i < 20000; i++) {
                u = mac.doFinal(u);
                for (int j = 0; j < out.length; j++) out[j] ^= u[j];
            }
            StringBuilder sb = new StringBuilder();
            for (byte x : out) sb.append(String.format("%02x", x & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
