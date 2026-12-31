package com.uziel.robot;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What is blocked INSIDE an app, while the app itself stays open. Saved as "package|key":
 * "notifs" = its notifications, "calls" = calls in it, "w:NAME" = a tab or button with this name.
 */
class Parts {
    static final String GAI = "com.uziel.googleai", GOOGLE = "com.google.android.googlequicksearchbox";
    private static final Set<String> CALLERS = new HashSet<>(Arrays.asList("org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "com.facebook.orca", "com.viber.voip",
        "org.thoughtcrime.securesms", "com.skype.raider", "com.instagram.android", "com.discord", "com.google.android.apps.tachyon", "com.imo.android.imoim"));
    // the parts of our own "גוגל AI" app: key, name on the screen
    static final String[][] GAI_PARTS = {{"ai", "שיחה עם AI"}, {"news", "חדשות"}, {"all", "\"הכול\" (חיפוש רגיל)"}, {"images", "תמונות"}, {"videos", "סרטונים"}, {"links", "כניסה לאתרים ולכתבות"}};
    // ready names for Google's own app. All the names after "|" mean the same button
    static final String[] GOOGLE_NAMES = {"מצב AI|AI Mode", "הכול|הכל|All", "חדשות|News", "תמונות|Images", "סרטונים|Videos"};

    static boolean calls(String pkg) { return CALLERS.contains(pkg); }
    static boolean inside(String pkg) { return NotifGuard.whatsapp(pkg) || pkg.equals(GAI); }

    private static Set<String> all(Context c) { return new LinkedHashSet<>(Prefs.sp(c).getStringSet("parts", new HashSet<String>())); }
    static boolean on(Context c, String pkg, String key) { return all(c).contains(pkg + "|" + key); }
    static void set(Context c, String pkg, String key, boolean on) {
        Set<String> s = all(c);
        if (on) s.add(pkg + "|" + key); else s.remove(pkg + "|" + key);
        Prefs.sp(c).edit().putStringSet("parts", s).apply();
    }
    /** the names blocked in an app (each may hold several spellings with "|") */
    static List<String> names(Context c, String pkg) {
        List<String> l = new ArrayList<>(); String p = pkg + "|w:";
        for (String s : all(c)) if (s.startsWith(p)) l.add(s.substring(p.length()));
        java.util.Collections.sort(l);
        return l;
    }
    /** package → every blocked spelling, for the guard */
    static java.util.Map<String, Set<String>> words(Context c) {
        java.util.Map<String, Set<String>> m = new java.util.HashMap<>();
        for (String s : all(c)) {
            int i = s.indexOf("|w:"); if (i < 0) continue;
            Set<String> w = m.get(s.substring(0, i)); if (w == null) m.put(s.substring(0, i), w = new HashSet<>());
            for (String x : s.substring(i + 3).split("\\|")) if (!x.trim().isEmpty()) w.add(x.trim());
        }
        return m;
    }

    // "גוגל AI": until he chooses otherwise only the conversation is open, as it always was
    static ArrayList<String> gaiAllowed(Context c) { return new ArrayList<>(Prefs.sp(c).getStringSet("gaiAllowed", new HashSet<>(Arrays.asList("ai")))); }
    static void setGai(Context c, String part, boolean blocked) {
        Set<String> s = new HashSet<>(gaiAllowed(c));
        if (blocked) s.remove(part); else s.add(part);
        Prefs.sp(c).edit().putStringSet("gaiAllowed", s).apply();
    }

    /** short words for the line under the app's name */
    static String summary(Context c, String pkg) {
        List<String> l = new ArrayList<>();
        if (NotifGuard.whatsapp(pkg) && HideWa.on(c)) l.add("מוסתר");
        if (NotifGuard.whatsapp(pkg)) { if (NotifGuard.noCalls(c)) l.add("שיחות"); if (Prefs.sp(c).getBoolean("wa_channels", true)) l.add("סטטוס וערוצים"); }
        if (pkg.equals(GAI)) { List<String> a = gaiAllowed(c); for (String[] p : GAI_PARTS) if (!a.contains(p[0])) l.add(p[0].equals("all") ? "הכול" : p[0].equals("links") ? "אתרים" : p[1]); }
        if (on(c, pkg, "calls")) l.add("שיחות");
        for (String n : names(c, pkg)) l.add(n.split("\\|")[0]);
        if (on(c, pkg, "notifs")) l.add("התראות");
        return android.text.TextUtils.join(", ", l);
    }
}
