package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;

// Works from the phone itself, even when Eliezer is closed:
//  "wake"  – follows the GPS and wakes you before your stop (vibrate + voice + notification)
//  "near"  – checks every minute when the bus reaches your stop, and tells you to go out
public class TripWatch extends Service implements LocationListener, TextToSpeech.OnInitListener {
    static final String CH_ON = "trip_on", CH_AL = "trip_alert";
    TextToSpeech tts; boolean ttsOk = false;
    String mode = ""; JSONArray targets; int k = 0; final Set<String> said = new HashSet<>();
    String code, line, name; long startedNear = 0, alertedAt = 0;
    final Handler h = new Handler(Looper.getMainLooper());
    LocationManager lm;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent in, int flags, int startId) {
        if (in != null && "STOP".equals(in.getAction())) { stopSelf(); return START_NOT_STICKY; }
        channels();
        Notification n = ongoing("🔔 מתחיל...");
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); else startForeground(77, n);
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        if (tts == null) tts = new TextToSpeech(this, this);
        stopAll();
        mode = in == null ? "" : String.valueOf(in.getStringExtra("mode"));
        try {
            if ("wake".equals(mode)) {
                targets = new JSONArray(in.getStringExtra("targets")); k = 0; said.clear();
                lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
                try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3000, 0, this, Looper.getMainLooper()); } catch (SecurityException | IllegalArgumentException e) {}
                try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000, 0, this, Looper.getMainLooper()); } catch (SecurityException | IllegalArgumentException e) {}
                update("🔔 אעיר אותך לפני: " + targets.getJSONObject(0).optString("name"));
            } else if ("near".equals(mode)) {
                code = in.getStringExtra("code"); line = in.getStringExtra("line"); name = in.getStringExtra("name");
                startedNear = System.currentTimeMillis(); alertedAt = 0;
                update("🔔 בודק מתי קו " + line + " מגיע ל" + name);
                h.post(poll);
            }
        } catch (Exception e) { stopSelf(); }
        return START_NOT_STICKY;
    }

    void stopAll() { h.removeCallbacks(poll); if (lm != null) try { lm.removeUpdates(this); } catch (Exception e) {} }

    @Override public void onDestroy() { stopAll(); if (tts != null) tts.shutdown(); super.onDestroy(); }

    @Override public void onInit(int s) { if (s == TextToSpeech.SUCCESS) { tts.setLanguage(new Locale("he", "IL")); ProfileGuard.maleVoice(tts); ttsOk = true; } }

    // ---------- wake me before my stop ----------
    static double dist(double a, double b, double c, double d) {
        double R = 6371000, t = Math.PI / 180, dl = (c - a) * t, dn = (d - b) * t;
        double x = Math.sin(dl / 2) * Math.sin(dl / 2) + Math.cos(a * t) * Math.cos(c * t) * Math.sin(dn / 2) * Math.sin(dn / 2);
        return 2 * R * Math.asin(Math.sqrt(x));
    }
    static String km(double m) { return m < 1000 ? Math.round(m) + " מ'" : String.format(Locale.US, "%.1f ק\"מ", m / 1000); }

    @Override public void onLocationChanged(Location l) {
        if (!"wake".equals(mode) || targets == null) return;
        try {
            JSONObject T = targets.getJSONObject(k);
            String nm = T.optString("name");
            double d = dist(l.getLatitude(), l.getLongitude(), T.getDouble("lat"), T.getDouble("lon"));
            update("🔔 " + nm + " – עוד " + km(d) + (targets.length() > 1 ? (k == 0 ? " (החלפה)" : " (יעד)") : ""));
            if (d < 1600 && said.add(k + ":1")) alert("עוד מעט " + nm + ". תתכונן לרדת.", false);
            if (d < 550 && said.add(k + ":2")) alert("רד בתחנה הבאה – " + nm, true);
            if (d < 120 && said.add(k + ":3")) {
                alert("זו התחנה שלך – " + nm + ". רד עכשיו!", true);
                if (k + 1 < targets.length()) { k++; final String nx = targets.getJSONObject(k).optString("line"), nn = targets.getJSONObject(k).optString("name");
                    h.postDelayed(() -> alert("עכשיו לעלות על " + nx + ". אעיר אותך לפני " + nn, false), 5000); }
                else h.postDelayed(this::stopSelf, 60000);
            }
        } catch (Exception e) {}
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    // ---------- tell me when the bus is near my stop (timetable, checked every minute) ----------
    final Runnable poll = new Runnable() { @Override public void run() {
        if (!"near".equals(mode)) return;
        if (System.currentTimeMillis() - startedNear > 3 * 3600_000L) { stopSelf(); return; }
        new Thread(() -> {
            try {
                SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US); f.setTimeZone(TimeZone.getTimeZone("UTC"));
                long now = System.currentTimeMillis();
                String u = "https://open-bus-stride-api.hasadna.org.il/gtfs_ride_stops/list?limit=50&order_by=arrival_time%20asc&gtfs_stop__code=" + URLEncoder.encode(code, "UTF-8")
                        + "&gtfs_route__route_short_name=" + URLEncoder.encode(line, "UTF-8")
                        + "&arrival_time_from=" + URLEncoder.encode(f.format(new Date(now - 60_000)), "UTF-8") + "&arrival_time_to=" + URLEncoder.encode(f.format(new Date(now + 2 * 3600_000L)), "UTF-8");
                HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(15000); c.setReadTimeout(20000);
                StringBuilder sb = new StringBuilder(); BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                for (String s; (s = br.readLine()) != null; ) sb.append(s); br.close();
                JSONArray a = new JSONArray(sb.toString()); long best = 0;
                for (int i = 0; i < a.length(); i++) { long t = parse(a.getJSONObject(i).optString("arrival_time")); if (t > now - 60_000 && (best == 0 || t < best)) best = t; }
                final long T = best;
                h.post(() -> {
                    if (T == 0) { update("🔔 קו " + line + " – אין אוטובוס בשעתיים הקרובות"); return; }
                    long m = Math.round((T - System.currentTimeMillis()) / 60000.0);
                    update("🔔 קו " + line + " ל" + name + ": " + (m <= 0 ? "מגיע עכשיו" : "בעוד " + m + " דק'") + " (לפי לוח הזמנים)");
                    if (m <= 4 && alertedAt == 0) { alertedAt = System.currentTimeMillis(); alert("קו " + line + " מגיע לתחנה בעוד " + Math.max(1, m) + " דקות. צא עכשיו!", true); h.postDelayed(TripWatch.this::stopSelf, 6 * 60_000L); }
                });
            } catch (Exception e) { h.post(() -> update("🔔 קו " + line + " – אין חיבור, מנסה שוב בעוד דקה")); }
        }).start();
        h.postDelayed(this, 60_000);
    }};
    static long parse(String s) {
        try { if (Build.VERSION.SDK_INT >= 26) return java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli(); } catch (Exception e) {}
        try { return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(s).getTime(); } catch (Exception e) { return 0; }
    }

    // ---------- notifications, vibration, voice ----------
    void channels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CH_ON, "מעקב נסיעה", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel al = new NotificationChannel(CH_AL, "התראות נסיעה (לרדת / לצאת)", NotificationManager.IMPORTANCE_HIGH);
        al.enableVibration(true); al.setVibrationPattern(new long[]{0, 600, 200, 600, 200, 600}); nm.createNotificationChannel(al);
    }
    PendingIntent stopPi() {
        Intent s = new Intent(this, TripWatch.class).setAction("STOP");
        return PendingIntent.getService(this, 5, s, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    PendingIntent openPi() {
        Intent o = new Intent(this, MainActivity.class); o.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 6, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    Notification ongoing(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH_ON) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_dialog_map).setContentTitle("אליעזר – מעקב נסיעה").setContentText(text).setOngoing(true).setContentIntent(openPi())
                .addAction(new Notification.Action.Builder(null, "בטל", stopPi()).build());
        return b.build();
    }
    void update(String text) { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(77, ongoing(text)); }
    void alert(String text, boolean strong) {
        try {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            long[] p = strong ? new long[]{0, 700, 200, 700, 200, 700} : new long[]{0, 400, 150, 400};
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(p, -1)); else v.vibrate(p, -1);
        } catch (Exception e) {}
        if (ttsOk) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "trip");
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH_AL) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle("🔔 " + text).setContentText("אליעזר").setAutoCancel(true).setContentIntent(openPi());
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_MAX).setVibrate(new long[]{0, 600, 200, 600});
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(78, b.build());
    }
}
