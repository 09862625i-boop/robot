package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

// after the phone restarts or Eliezer updates: start the smart profile again (or ask to open Eliezer once)
public class ProfileBoot extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        CallSummary.schedule(c);
        EarService.check(c);
        SharedPreferences s = ProfileGuard.sp(c);
        if (!ProfileGuard.watching(c)) return;
        if (s.getBoolean("atHome", false)) s.edit().putBoolean("atHome", false).apply();   // found again by location
        try {
            Intent pg = new Intent(c, ProfileGuard.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(pg); else c.startService(pg);
        } catch (Throwable t) {
            try {
                NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("prof_boot", "פרופיל חכם", NotificationManager.IMPORTANCE_DEFAULT));
                Intent o = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "prof_boot") : new Notification.Builder(c);
                b.setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true)
                 .setContentTitle("🔕 הפרופיל החכם כבוי").setContentText("לחץ כאן כדי להפעיל אותו שוב (זיהוי בית ובית כנסת)")
                 .setContentIntent(PendingIntent.getActivity(c, 77, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
                nm.notify(87, b.build());
            } catch (Throwable x) {}
        }
    }
}
