package com.uziel.robot;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

// the quiet-hours alarms, and the "כן / לא" answers to "אתה בבית כנסת?"
public class ProfileReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        SharedPreferences s = ProfileGuard.sp(c);
        try {
            if ("NIGHT_ON".equals(a)) ProfileGuard.silent(c, true, "night");
            else if ("NIGHT_OFF".equals(a)) ProfileGuard.silent(c, false, "night");
            else if ("SHUL_YES".equals(a) || "SHUL_NO".equals(a)) {
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(82);
                JSONObject o = new JSONObject(s.getString("asking", "{}"));
                String key = "SHUL_YES".equals(a) ? "shuls" : "notShul";
                JSONArray arr = new JSONArray(s.getString(key, "[]")); arr.put(o); s.edit().putString(key, arr.toString()).apply();
                if ("SHUL_YES".equals(a)) ProfileGuard.enterShul(c, o);
            }
            else if ("CALL_OK".equals(a) || "CALL_SPAM".equals(a)) {
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(7000 + i.getIntExtra("id", 0) % 1000);
                CallGuard.addList(c, "CALL_OK".equals(a) ? "ok" : "spam", i.getStringExtra("n"));
            }
            if ("android.bluetooth.device.action.ACL_DISCONNECTED".equals(a)) ProfileGuard.carBtGone = System.currentTimeMillis();   // car's Bluetooth dropped = engine off
            if ("PARK_YES".equals(a)) {
                SharedPreferences ps = ProfileGuard.sp(c);
                ps.edit().putString("car", ps.getString("parkAsk", "")).putLong("carAt", System.currentTimeMillis()).apply();
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(86);
            }
            if (a.startsWith("NIGHT")) ProfileGuard.schedule(c);   // set tomorrow's alarm
        } catch (Exception e) {}
    }
}
