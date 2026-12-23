package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.telecom.Call;
import android.telecom.CallScreeningService;
import org.json.JSONArray;
import org.json.JSONObject;

// 📵 call filter: contacts ring; unknown numbers are cut right away (with a notification "זה בסדר / ספאם");
// hidden numbers are cut, but a 2nd call within 3 minutes rings; 08:00–16:00 hidden numbers ring (if turned on)
public class CallGuard extends CallScreeningService {
    static final String P = "callguard", CH = "callguard";
    static SharedPreferences sp(Context c) { return c.getSharedPreferences(P, Context.MODE_PRIVATE); }

    @Override public void onScreenCall(Call.Details d) {
        SharedPreferences s = sp(this);
        boolean block = false; String num = "";
        try {
            if (s.getBoolean("on", false) && (Build.VERSION.SDK_INT < 29 || d.getCallDirection() == Call.Details.DIRECTION_INCOMING)) {
                Uri h = d.getHandle();
                num = h == null ? "" : String.valueOf(h.getSchemeSpecificPart());
                String n = norm(num);
                if (n.isEmpty()) {
                    long last = s.getLong("lastHidden", 0), now = System.currentTimeMillis();
                    s.edit().putLong("lastHidden", now).apply();
                    int hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                    boolean day = s.getBoolean("dayPrivate", true) && hr >= 8 && hr < 16;
                    block = !(day || now - last < 3 * 60 * 1000);
                } else if (!known(n) && !inList(s, "ok", n)) {
                    block = true;
                }
                if (block) log(this, n.isEmpty() ? "חסוי" : n);
            }
        } catch (Throwable t) { block = false; }
        CallResponse.Builder b = new CallResponse.Builder();
        // a blocked call goes into the phone's "missed calls" (so you can call back from there) – if we're allowed to write the call log
        boolean canLog = Build.VERSION.SDK_INT < 23 || checkSelfPermission("android.permission.WRITE_CALL_LOG") == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (block) b.setDisallowCall(true).setRejectCall(true).setSkipCallLog(canLog).setSkipNotification(true);
        respondToCall(d, b.build());
        if (block) { if (canLog) missed(this, num); note(this, norm(num)); }
    }

    static void missed(Context c, String num) {
        try {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(android.provider.CallLog.Calls.NUMBER, num == null || num.isEmpty() ? "-2" : num);   // -2 = private number
            if (num == null || num.isEmpty()) v.put(android.provider.CallLog.Calls.NUMBER_PRESENTATION, android.provider.CallLog.Calls.PRESENTATION_RESTRICTED);
            v.put(android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.MISSED_TYPE);
            v.put(android.provider.CallLog.Calls.DATE, System.currentTimeMillis());
            v.put(android.provider.CallLog.Calls.DURATION, 0);
            v.put(android.provider.CallLog.Calls.NEW, 1);
            c.getContentResolver().insert(android.provider.CallLog.Calls.CONTENT_URI, v);
        } catch (Throwable t) {}
    }
    static String norm(String n) {
        String d = n == null ? "" : n.replaceAll("[^\\d+]", "");
        if (d.startsWith("+972")) d = "0" + d.substring(4);
        return d;
    }
    boolean known(String n) {
        try (Cursor c = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)),
                new String[]{ContactsContract.PhoneLookup._ID}, null, null, null)) {
            return c != null && c.getCount() > 0;
        } catch (Throwable t) { return true; }   // no permission → don't block anything
    }
    static boolean inList(SharedPreferences s, String k, String n) {
        try { JSONArray a = new JSONArray(s.getString(k, "[]")); for (int i = 0; i < a.length(); i++) if (n.equals(a.optString(i))) return true; } catch (Exception e) {}
        return false;
    }
    static void addList(Context c, String k, String n) {
        SharedPreferences s = sp(c);
        try { if (inList(s, k, n)) return; JSONArray a = new JSONArray(s.getString(k, "[]")); a.put(n); s.edit().putString(k, a.toString()).apply(); } catch (Exception e) {}
    }
    static void log(Context c, String n) {
        SharedPreferences s = sp(c);
        try {
            JSONArray a = new JSONArray(s.getString("log", "[]"));
            a.put(new JSONObject().put("n", n).put("t", System.currentTimeMillis()));
            while (a.length() > 200) a.remove(0);
            s.edit().putString("log", a.toString()).apply();
        } catch (Exception e) {}
    }
    static void note(Context c, String n) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "סינון שיחות", NotificationManager.IMPORTANCE_DEFAULT));
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
            b.setSmallIcon(android.R.drawable.sym_call_missed).setAutoCancel(true)
             .setContentTitle("📵 ניתקתי שיחה מ" + (n.isEmpty() ? "מספר חסוי" : n))
             .setContentText(n.isEmpty() ? "אם יתקשר שוב תוך 3 דקות – זה יצלצל" : "מכיר? לחץ 'זה בסדר' והוא יצלצל בפעם הבאה");
            if (!n.isEmpty()) {
                int id = (int) (System.currentTimeMillis() % 100000);
                Intent ok = new Intent(c, ProfileReceiver.class).setAction("CALL_OK").putExtra("n", n).putExtra("id", id);
                Intent sp = new Intent(c, ProfileReceiver.class).setAction("CALL_SPAM").putExtra("n", n).putExtra("id", id);
                b.addAction(new Notification.Action.Builder(null, "📞 חזור", PendingIntent.getActivity(c, id + 2, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
                b.addAction(new Notification.Action.Builder(null, "✅ זה בסדר", PendingIntent.getBroadcast(c, id, ok, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
                b.addAction(new Notification.Action.Builder(null, "🚫 ספאם", PendingIntent.getBroadcast(c, id + 1, sp, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
                nm.notify(7000 + id % 1000, b.build());
            } else nm.notify(7999, b.build());
        } catch (Throwable t) {}
    }
}
