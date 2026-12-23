package com.uziel.robot;

import android.app.Activity;
import android.app.PendingIntent;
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

    static void run(final Activity a, final Runnable onPrompt) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            PackageInstaller.Session s = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(APK_URL).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(true);
                int len = c.getContentLength();
                PackageInstaller pi = a.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int id = pi.createSession(p);
                s = pi.openSession(id);
                try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("masnen.apk", 0, len > 0 ? len : -1)) {
                    byte[] b = new byte[65536]; int n;
                    while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    s.fsync(out);
                }
                Intent back = new Intent(a, MasnenActivity.class).setAction("MASNEN_UPDATE").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getActivity(a, 4343, back, fl).getIntentSender());
                s.close(); s = null;
            } catch (Throwable t) {
                try { if (s != null) s.abandon(); } catch (Throwable x) {}
            } finally { busy = false; }
        }).start();
    }

    // the phone answers here: usually "ask the user" → show the system update window
    static boolean onResult(Activity a, Intent i) {
        if (i == null || !"MASNEN_UPDATE".equals(i.getAction())) return false;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) try { a.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
        }
        return true;
    }
}
