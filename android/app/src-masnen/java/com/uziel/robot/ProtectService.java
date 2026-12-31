package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Keeps the "המכשיר הזה מוגן" notification at the top of the phone. */
public class ProtectService extends Service {
    static final String CH = "masnen";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() { public void run() { refresh(); h.postDelayed(this, 60_000); } };

    static void start(Context c) {
        Intent i = new Intent(c, ProtectService.class);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) {}
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "משמרת הקודש", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
        Notification n = build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
        h.removeCallbacks(tick);
        h.postDelayed(tick, 60_000);
        return START_STICKY;
    }

    private void refresh() {
        try { getSystemService(NotificationManager.class).notify(1, build()); } catch (Exception ignored) {}
    }

    private Notification build() {
        boolean open = Prefs.isUnlocked(this);
        String text = (open && !Prefs.stealth(this)) ? "פתוח עכשיו" : "משמרת הקודש";
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MasnenActivity.class),
            PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        return b.setSmallIcon(R.mipmap.ic_launcher)
            .setLargeIcon(BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher))
            .setContentTitle("המכשיר הזה מוגן")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pi)
            .build();
    }

    // when the user clears all windows (recents → "close all") – re-lock the filter
    @Override public void onTaskRemoved(Intent rootIntent) {
        try { if (Prefs.relockOnClear(this)) Prefs.lockNow(this); } catch (Exception ignored) {}
        start(this);   // keep the protection notification alive
        super.onTaskRemoved(rootIntent);
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
