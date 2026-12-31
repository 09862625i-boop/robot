package com.uziel.robot;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

// 🔄 משמרת הקודש מעדכנת את עצמה: מורידה את הגרסה החדשה מגיטהאב ופותחת את חלון העדכון של הטלפון
public class Updater {
    static final String VER_URL = "https://09862625i-boop.github.io/robot/updates/masnen.txt";
    static final String APK_URL = "https://09862625i-boop.github.io/robot/updates/masnen.apk";
    static volatile boolean busy = false;

    static boolean canInstall(Activity a) { return Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls(); }
    static void askPermission(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
    }

    // returns the newest version number online, or 0 if none / error
    static int latest() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(VER_URL).openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(true);
            if (c.getResponseCode() != 200) return 0;
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream()));
            String line = r.readLine(); r.close();
            return line == null ? 0 : Integer.parseInt(line.trim());
        } catch (Throwable t) { return 0; }
    }

    interface Say { void say(String s); }

    /** Downloads and hands the file to the phone. Every step and every failure is said on the screen. */
    static void run(final Activity a, final int version, final Say say) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            PackageInstaller.Session s = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(APK_URL + "?v=" + version).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(true);
                if (c.getResponseCode() != 200) throw new java.io.IOException("http " + c.getResponseCode());
                int len = c.getContentLength();
                PackageInstaller pi = a.getPackageManager().getPackageInstaller();
                for (PackageInstaller.SessionInfo old : pi.getMySessions()) try { pi.abandonSession(old.getSessionId()); } catch (Exception ignored) {}   // leftovers of earlier tries
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(a.getPackageName());
                int id = pi.createSession(p);
                s = pi.openSession(id);
                try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("masnen.apk", 0, len > 0 ? len : -1)) {
                    byte[] b = new byte[65536]; int n, got = 0, shown = -1;
                    while ((n = in.read(b)) > 0) {
                        out.write(b, 0, n); got += n;
                        int pc = len > 0 ? (int) (got * 100L / len) : 0;
                        if (pc != shown) { shown = pc; say.say("⬇️ מוריד את העדכון... " + pc + "%"); }
                    }
                    if (len > 0 && got != len) throw new java.io.IOException("cut " + got + "/" + len);
                    s.fsync(out);
                }
                say.say("ההורדה הסתיימה.\n\nעכשיו לחץ \"עדכן\" בחלון של הטלפון.\n\nהאפליקציה תיסגר לרגע – זה תקין.");
                Intent back = new Intent(a, UpdateReceiver.class).setAction("MASNEN_UPDATE");
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getBroadcast(a, 4344, back, fl).getIntentSender());
                s.close(); s = null;
            } catch (Throwable t) {
                try { if (s != null) s.abandon(); } catch (Throwable x) {}
                boolean net = t instanceof java.io.IOException;
                fail(a, net ? "ההורדה נקטעה. בדוק שיש אינטרנט ונסה שוב." : "הטלפון לא נתן להתחיל את ההתקנה.", String.valueOf(t));
            } finally { busy = false; }
        }).start();
    }

    static int current(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode; } catch (Exception e) { return 0; } }

    /** kept until it is shown – now if the screen is open, otherwise when the app is opened */
    static void fail(Context c, String why, String tech) {
        Prefs.sp(c).edit().putString("updErr", why + "\n\n(לצילום: " + current(c) + " / " + tech + ")").apply();
        MasnenActivity.updateNews();
    }
    static String reason(int st) {
        switch (st) {
            case PackageInstaller.STATUS_FAILURE_ABORTED: return "העדכון בוטל, או שלא נלחץ \"עדכן\". אפשר לנסות שוב.";
            case PackageInstaller.STATUS_FAILURE_BLOCKED: return "הטלפון, או סינון אחר שמותקן בו, חסם את ההתקנה.";
            case PackageInstaller.STATUS_FAILURE_STORAGE: return "אין מספיק מקום פנוי בטלפון.";
            case PackageInstaller.STATUS_FAILURE_CONFLICT: return "הגרסה החדשה מתנגשת עם זו שמותקנת.";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: return "הגרסה לא מתאימה לטלפון.";
            case PackageInstaller.STATUS_FAILURE_INVALID: return "הקובץ שהגיע פגום. נסה שוב.";
            default: return "ההתקנה נכשלה.";
        }
    }

    /** after an update: true once per version */
    static boolean justUpdated(Context c) {
        int cur = current(c), last = Prefs.sp(c).getInt("seenVer", 0);
        if (cur == 0 || cur == last) return false;
        boolean fresh = false;
        try { android.content.pm.PackageInfo i = c.getPackageManager().getPackageInfo(c.getPackageName(), 0); fresh = i.firstInstallTime == i.lastUpdateTime; } catch (Exception ignored) {}
        Prefs.sp(c).edit().putInt("seenVer", cur).remove("updErr").apply();
        return !fresh;
    }
    /** the app was just replaced by the phone: say so at the top, because the app itself was closed */
    static void tellDone(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) { nm.createNotificationChannel(new NotificationChannel("self", "עדכון משמרת הקודש", NotificationManager.IMPORTANCE_HIGH)); b = new Notification.Builder(c, "self"); }
            else b = new Notification.Builder(c);
            nm.notify(22, b.setSmallIcon(R.mipmap.ic_launcher).setContentTitle("✅ העדכון הצליח").setContentText("משמרת הקודש, גרסה " + current(c))
                .setContentIntent(PendingIntent.getActivity(c, 22, new Intent(c, MasnenActivity.class), PendingIntent.FLAG_IMMUTABLE)).setAutoCancel(true).build());
        } catch (Exception ignored) {}
    }
}
