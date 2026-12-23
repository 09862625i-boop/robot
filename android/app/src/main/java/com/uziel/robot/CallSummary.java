package com.uziel.robot;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.speech.tts.TextToSpeech;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

// 📵 every evening at 20:00: email today's blocked calls (via the דוור), and say so – unless in a synagogue / quiet time / on a call
public class CallSummary extends BroadcastReceiver {
    static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = PendingIntent.getBroadcast(c, 2000, new Intent(c, CallSummary.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Calendar k = Calendar.getInstance(); k.set(Calendar.HOUR_OF_DAY, 20); k.set(Calendar.MINUTE, 0); k.set(Calendar.SECOND, 0);
            if (k.getTimeInMillis() <= System.currentTimeMillis() + 5000) k.add(Calendar.DAY_OF_MONTH, 1);
            try { if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); else am.setExact(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); }
            catch (SecurityException e) { am.set(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); }
        } catch (Exception e) {}
    }

    @Override public void onReceive(Context c0, Intent i) {
        final Context c = c0.getApplicationContext();
        schedule(c);   // tomorrow
        SharedPreferences s = CallGuard.sp(c);
        if (!s.getBoolean("on", false)) return;
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                Calendar d = Calendar.getInstance(); d.set(Calendar.HOUR_OF_DAY, 0); d.set(Calendar.MINUTE, 0); d.set(Calendar.SECOND, 0);
                JSONArray a = new JSONArray(s.getString("log", "[]"));
                StringBuilder b = new StringBuilder(); int n = 0;
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault());
                for (int k = 0; k < a.length(); k++) { JSONObject o = a.getJSONObject(k); if (o.getLong("t") >= d.getTimeInMillis()) { n++; b.append(f.format(o.getLong("t"))).append(" – ").append(o.optString("n")).append("\n"); } }
                String today = String.valueOf(d.getTimeInMillis());
                if (today.equals(s.getString("mailedDay", ""))) { pr.finish(); return; }
                s.edit().putString("mailedDay", today).apply();
                if (n == 0) { pr.finish(); return; }   // nothing was blocked today → no mail, no talking
                String url = s.getString("mailUrl", ""), token = s.getString("mailToken", "");
                String body = n == 0 ? "היום אליעזר לא ניתק אף שיחה 👍" : "שיחות שאליעזר ניתק היום (" + n + "):\n\n" + b +
                    "\nמכיר מספר? באליעזר: תפריט ← 📵 שיחות שנחסמו ← \"זה בסדר\".";
                boolean sent = false;
                if (!url.isEmpty()) {
                    try {
                        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
                        h.setRequestMethod("POST"); h.setDoOutput(true); h.setConnectTimeout(20000); h.setReadTimeout(30000);
                        h.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                        String js = new JSONObject().put("token", token).put("subject", "📵 סיכום השיחות שנחסמו היום (" + n + ")").put("body", body).toString();
                        try (OutputStream out = h.getOutputStream()) { out.write(js.getBytes("UTF-8")); }
                        sent = h.getResponseCode() < 400;
                    } catch (Exception e) {}
                }
                // speak – not in a synagogue / quiet hours, not during a call
                boolean quiet = !ProfileGuard.sp(c).getString("why", "").isEmpty();
                int md = ((android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode();
                boolean call = md == android.media.AudioManager.MODE_IN_CALL || md == android.media.AudioManager.MODE_IN_COMMUNICATION || md == android.media.AudioManager.MODE_RINGTONE;
                if (!quiet && !call && sent) {
                    final String say = "שלום עוזיאל, אני שולח לך למייל את סיכום השיחות" + (n == 0 ? ". היום לא חסמתי אף שיחה" : ". היום חסמתי " + n + " שיחות");
                    final TextToSpeech[] t = new TextToSpeech[1];
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> t[0] = new TextToSpeech(c, st -> {
                        if (st == TextToSpeech.SUCCESS) { t[0].setLanguage(new Locale("he", "IL")); ProfileGuard.maleVoice(t[0]); t[0].speak(say, TextToSpeech.QUEUE_FLUSH, null, "sum"); }
                    }));
                    Thread.sleep(9000);
                    try { t[0].shutdown(); } catch (Exception e) {}
                }
            } catch (Exception e) {}
            pr.finish();
        }).start();
    }
}
