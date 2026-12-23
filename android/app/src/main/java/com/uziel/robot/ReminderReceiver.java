package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;

// When a reminder's time comes: ring + show a notification, and open the robot so it says it out loud.
public class ReminderReceiver extends BroadcastReceiver {
    static final String CH = "robi_reminders";

    static void makeChannel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH, "תזכורות של רובי", NotificationManager.IMPORTANCE_HIGH);
            ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
            ch.enableVibration(true);
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String text = i.getStringExtra("text");
        int id = i.getIntExtra("id", 1);
        makeChannel(c);
        if (i.getBooleanExtra("soft", false)) {   // a quiet "you have an update" notice – no alarm, no full screen
            // in airplane mode (e.g. Shabbat / sleeping) – no morning notices
            try { if (id >= 777001 && id <= 777010 && android.provider.Settings.Global.getInt(c.getContentResolver(), android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) != 0) return; } catch (Exception e) {}
            if (Build.VERSION.SDK_INT >= 26) ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(
                new NotificationChannel("eli_notes", "עדכונים מאליעזר", NotificationManager.IMPORTANCE_DEFAULT));
            Intent op = new Intent(c, MainActivity.class); op.setAction("eli.notice." + id); op.putExtra("reminder", text);
            op.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent p2 = PendingIntent.getActivity(c, id + 500000, op, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "eli_notes") : new Notification.Builder(c);
            nb.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("אליעזר").setContentText(text).setContentIntent(p2).setAutoCancel(true).setNumber(1);
            try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, nb.build()); } catch (Exception e) {}
            return;
        }
        Intent open = new Intent(c, MainActivity.class);
        open.putExtra("reminder", text);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
         .setContentTitle("⏰ תזכורת מרובי")
         .setContentText(text)
         .setStyle(new Notification.BigTextStyle().bigText(text))
         .setContentIntent(pi)
         .setFullScreenIntent(pi, true)
         .setAutoCancel(true);
        if (Build.VERSION.SDK_INT < 26) b.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)).setPriority(Notification.PRIORITY_MAX);
        try { ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, b.build()); } catch (Exception e) {}
        try { c.startActivity(open); } catch (Exception e) {}   // works if the robot is already in front
    }
}
