package com.uziel.robot;

import android.app.Notification;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONArray;
import org.json.JSONObject;

// Keeps the text of incoming WhatsApp notifications (only what the phone itself shows), so Eliezer can spot tasks.
public class WaListener extends NotificationListenerService {
    static final String P = "wa_notes";

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            String pkg = sbn.getPackageName();
            if (!"com.whatsapp".equals(pkg) && !"com.whatsapp.w4b".equals(pkg)) return;
            Bundle ex = sbn.getNotification().extras;
            String title = String.valueOf(ex.getCharSequence(Notification.EXTRA_TITLE));
            CharSequence tx = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (tx == null) tx = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (tx == null || title == null) return;
            String text = tx.toString();
            if (text.matches("^\\d+ הודעות.*") || text.matches(".*new messages.*")) return;
            SharedPreferences sp = getSharedPreferences(P, Context.MODE_PRIVATE);
            JSONArray a = new JSONArray(sp.getString("q", "[]"));
            JSONObject o = new JSONObject(); o.put("from", title); o.put("text", text); o.put("at", System.currentTimeMillis());
            a.put(o);
            while (a.length() > 200) a.remove(0);
            sp.edit().putString("q", a.toString()).apply();
        } catch (Exception e) {}
    }

    static String take(Context c) {
        SharedPreferences sp = c.getSharedPreferences(P, Context.MODE_PRIVATE);
        String q = sp.getString("q", "[]");
        sp.edit().putString("q", "[]").apply();
        return q;
    }
}
