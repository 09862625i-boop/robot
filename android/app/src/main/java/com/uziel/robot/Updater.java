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

// 🔄 Eliezer updates itself: downloads the new app from GitHub and opens the phone's "update" window
public class Updater {
    public interface Say { void say(String what, int pct); }
    static volatile boolean busy = false;

    static boolean canInstall(Activity a) { return Build.VERSION.SDK_INT < 26 || a.getPackageManager().canRequestPackageInstalls(); }
    static void askPermission(Activity a) {
        try { a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
    }

    static void run(final Activity a, final String url, final Say say) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            PackageInstaller.Session s = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(60000); c.setInstanceFollowRedirects(true);
                int len = c.getContentLength();
                PackageInstaller pi = a.getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                int id = pi.createSession(p);
                s = pi.openSession(id);
                try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("eliezer.apk", 0, len > 0 ? len : -1)) {
                    byte[] b = new byte[65536]; int n, got = 0, last = -1;
                    while ((n = in.read(b)) > 0) {
                        out.write(b, 0, n); got += n;
                        int pct = len > 0 ? got * 100 / len : -1;
                        if (pct / 10 != last) { last = pct / 10; say.say("down", pct); }
                    }
                    s.fsync(out);
                }
                Intent back = new Intent(a, MainActivity.class).setAction("ELI_UPDATE").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                s.commit(PendingIntent.getActivity(a, 4242, back, fl).getIntentSender());
                s.close(); s = null;
                say.say("wait", 100);
            } catch (Throwable t) {
                try { if (s != null) s.abandon(); } catch (Throwable x) {}
                say.say("err " + t.getMessage(), 0);
            } finally { busy = false; }
        }).start();
    }

    // the phone answers here: usually "ask the user" → show the system update window
    static boolean onResult(Activity a, Intent i) {
        if (i == null || !"ELI_UPDATE".equals(i.getAction())) return false;
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999);
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) try { a.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
        }
        return true;
    }
}
