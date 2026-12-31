package com.uziel.robot;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Calendar;
import org.json.JSONArray;
import org.json.JSONObject;

// 🔕 "פרופיל חכם": quiet hours (only the alarm clock rings), silent in a synagogue (asks first), back to normal when you leave,
// and a "you're driving" notice when the phone moves fast. Runs from the phone itself.
public class ProfileGuard extends Service implements LocationListener {
    static final String P = "profile", CH_ON = "prof_on", CH_ASK = "prof_ask";
    LocationManager lm; final Handler h = new Handler(Looper.getMainLooper());
    double stillLat = 0, stillLon = 0; long stillSince = 0, lastAsk = 0, slowSince = 0; int fast = 0; boolean driving = false;
    TextToSpeech tts; boolean ttsOk = false;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences(P, Context.MODE_PRIVATE); }
    static boolean dndOk(Context c) { NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE); return Build.VERSION.SDK_INT >= 23 && nm.isNotificationPolicyAccessGranted(); }
    // silent = only alarms ring
    static void silent(Context c, boolean on, String why) {
        if (!dndOk(c)) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        SharedPreferences s = sp(c);
        if (on) { s.edit().putString("why", why).apply(); hush(c, true); nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS); showMode(c); }   // hush first: turning the ringer off changes "do not disturb" to a weaker kind
        else {
            // don't end the night quiet hours when leaving the synagogue, and vice versa
            if ("shul".equals(why) && inQuiet(c)) { s.edit().putString("why", "night").apply(); return; }
            if ("night".equals(why) && s.getString("shul", "").length() > 0) { s.edit().putString("why", "shul").apply(); return; }
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL); s.edit().putString("why", "").apply();
            hush(c, false);
        }
        showMode(c);
    }
    // double lock: besides "do not disturb", also turn the ring + notification volume to 0 (mail/SMS sounds) and give it back afterwards
    static final int[] ST = {android.media.AudioManager.STREAM_NOTIFICATION, android.media.AudioManager.STREAM_RING, android.media.AudioManager.STREAM_SYSTEM};
    // remember the volumes – must run BEFORE "do not disturb" goes on (once it's on, the phone reports 0; that was the bug that left the ring off)
    static void remember(Context c) {
        try {
            SharedPreferences s = sp(c); if (s.getBoolean("hushed", false)) return;
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE);
            SharedPreferences.Editor e = s.edit().putBoolean("hushed", true);
            for (int x : ST) { int v = am.getStreamVolume(x); if (v > 0) e.putInt("good_v" + x, v); }   // a 0 is never remembered
            e.apply();
        } catch (Exception e) {}
    }
    static void hush(Context c, boolean on) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE);
            SharedPreferences s = sp(c);
            if (on) {
                remember(c);
                for (int x : ST) try { am.setStreamVolume(x, 0, 0); } catch (Exception e) {}
                try { am.setRingerMode(android.media.AudioManager.RINGER_MODE_SILENT); } catch (Exception e) {}
            } else if (s.getBoolean("hushed", false)) {
                s.edit().putBoolean("hushed", false).apply();
                ringBack(c);
                // the phone ends "do not disturb" a moment later and may put 0 back – so give the ring back again
                Handler hh = new Handler(Looper.getMainLooper()); final Context ac = c.getApplicationContext();
                for (long d : new long[]{800, 3000}) hh.postDelayed(() -> { SharedPreferences z = sp(ac); if (z.getString("why", "").isEmpty() && !z.getBoolean("hushed", false)) ringBack(ac); }, d);
            }
        } catch (Exception e) {}
    }
    // the ring is on again, with the last volume that wasn't 0 (never comes back silent)
    static void ringBack(Context c) {
        android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE); SharedPreferences s = sp(c);
        try { am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL); } catch (Exception e) {}
        for (int x : ST) try { am.setStreamVolume(x, Math.max(1, s.getInt("good_v" + x, am.getStreamMaxVolume(x) * 2 / 3)), 0); } catch (Exception e) {}
    }
    // after a call: unmute AND make sure the phone really rings again (on some phones "unmute" alone leaves it silent)
    static void callRingBack(Context c) {
        try {
            SharedPreferences s = sp(c); android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE); int R = android.media.AudioManager.STREAM_RING;
            s.edit().putBoolean("callMuted", false).apply();
            if (!s.getString("why", "").isEmpty()) return;
            am.adjustStreamVolume(R, android.media.AudioManager.ADJUST_UNMUTE, 0);
            if (am.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL) am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL);
            if (am.getStreamVolume(R) == 0) am.setStreamVolume(R, Math.max(1, s.getInt("callVol", am.getStreamMaxVolume(R) * 2 / 3)), 0);
        } catch (Exception e) {}
    }
    // Eliezer was closed in the middle of an incoming call it had quieted → give the ring back
    static void healCallMute(Context c) {
        try {
            SharedPreferences s = sp(c); if (!s.getBoolean("callMuted", false)) return;
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE);
            if (am.getMode() == android.media.AudioManager.MODE_RINGTONE) return;
            callRingBack(c);
        } catch (Exception e) {}
    }
    static boolean watching(Context c) { SharedPreferences s = sp(c); return s.getBoolean("shulOn", false) || s.getBoolean("drive", false) || s.getBoolean("homeOn", false); }
    static void restart(Context c) {
        Intent i = new Intent(c, ProfileGuard.class);
        try { if (!watching(c)) c.stopService(i); else if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); } catch (Exception e) {}
    }
    // 🏠 home: in after a minute and a half inside (so driving past doesn't count), out when he is really away
    long homeSince = 0;
    void homeCheck(double la, double lo, float acc) {
        SharedPreferences s = sp(this);
        if (!s.getBoolean("homeOn", false)) return;
        try {
            JSONObject o = new JSONObject(s.getString("home", "{}"));
            double d = dist(la, lo, o.getDouble("lat"), o.getDouble("lon"));
            if (s.getBoolean("atHome", false)) {
                if (d > 120 && d - acc > 80) { homeSince = 0; s.edit().putBoolean("atHome", false).apply(); lockScreen(this, "HOME_OUT", ""); }
                return;
            }
            if (d > 60 || acc > 60) { if (d - acc > 60) homeSince = 0; return; }
            if (homeSince == 0) { homeSince = System.currentTimeMillis(); h.postDelayed(this::homeConfirm, 90_000); }
            else homeConfirm();
        } catch (Exception e) {}
    }
    void homeConfirm() {
        if (homeSince == 0 || System.currentTimeMillis() - homeSince < 88_000 || !sp(this).getBoolean("homeOn", false) || sp(this).getBoolean("atHome", false)) return;
        enterHome(this);
    }
    static void enterHome(Context c) { sp(c).edit().putBoolean("atHome", true).apply(); lockScreen(c, "HOME_IN", ""); }
    // "I'm at home – remember": also forgets a "synagogue" that was saved on the very same spot (e.g. when testing)
    static void enterNow(Context c) {   // the "enter synagogue mode now" button: works also in a place that isn't saved
        SharedPreferences s = sp(c); if (s.getString("shul", "").length() > 0) { lockScreen(c, "ON", ""); return; }
        JSONObject o = new JSONObject();
        try {
            o.put("name", "");
            LocationManager m = (LocationManager) c.getSystemService(LOCATION_SERVICE); Location b = null;
            for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) try { Location l = m.getLastKnownLocation(p); if (l != null && System.currentTimeMillis() - l.getTime() < 5 * 60_000L && (b == null || l.getAccuracy() < b.getAccuracy())) b = l; } catch (Exception e) {}
            if (b != null && b.getAccuracy() <= 60) o.put("lat", b.getLatitude()).put("lon", b.getLongitude());   // otherwise the next location fills it in
        } catch (Exception e) {}
        s.edit().putBoolean("shulOn", true).apply();
        enterShul(c, o); restart(c);
    }
    static int saveHome(Context c, double la, double lo) throws Exception {
        SharedPreferences s = sp(c); int gone = 0;
        JSONArray a = new JSONArray(s.getString("shuls", "[]")), keep = new JSONArray();
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); if (o.has("lat") && dist(la, lo, o.getDouble("lat"), o.getDouble("lon")) < 30) gone++; else keep.put(o); }
        s.edit().putString("shuls", keep.toString()).putString("home", new JSONObject().put("lat", la).put("lon", lo).toString()).putBoolean("homeOn", true).apply();
        String cur = s.getString("shul", "");
        if (cur.length() > 0) { JSONObject o = new JSONObject(cur); if (!o.has("lat") || dist(la, lo, o.getDouble("lat"), o.getDouble("lon")) < 30) exitShul(c); }
        enterHome(c); restart(c);
        return gone;
    }
    static void homeOn(Context c, boolean on) {
        sp(c).edit().putBoolean("homeOn", on).putBoolean("atHome", false).apply();
        if (!on) lockScreen(c, "HOME_OUT", "");
        restart(c);
    }
    // 🕍 tell משמרת הקודש to cover the phone / to open it
    static void lockScreen(Context c, String what, String name) {
        try { c.sendBroadcast(new Intent("com.uziel.SHUL_" + what).setClassName("com.uziel.masnen", "com.uziel.robot.ShulReceiver").putExtra("name", name)); } catch (Exception e) {}
    }
    // "exit synagogue mode" by hand: back to normal, and don't go in again for an hour
    static void exitShul(Context c) {
        sp(c).edit().putString("shul", "").putLong("shulSnooze", System.currentTimeMillis() + 60 * 60_000L).apply();
        lockScreen(c, "OFF", ""); silent(c, false, "shul");
    }
    // keep it quiet: if something turned "do not disturb" off while we're in a synagogue / quiet hours – turn it back on
    static void keepQuiet(Context c) {
        try {
            if (!dndOk(c) || sp(c).getString("why", "").isEmpty()) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(AUDIO_SERVICE);
            if (nm.getCurrentInterruptionFilter() == NotificationManager.INTERRUPTION_FILTER_ALARMS && am.getStreamVolume(android.media.AudioManager.STREAM_RING) == 0) return;   // already quiet
            hush(c, true);
            if (nm.getCurrentInterruptionFilter() != NotificationManager.INTERRUPTION_FILTER_ALARMS) nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS);
        } catch (Exception e) {}
    }
    // a fixed line at the top: "🕍 מצב בית כנסת מופעל" / "🌙 שעות שקט מופעלות"
    static void showMode(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
            String why = sp(c).getString("why", "");
            if (why.isEmpty()) { nm.cancel(84); return; }
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("prof_mode", "פרופיל חכם – מצב נוכחי", NotificationManager.IMPORTANCE_LOW));
            Intent o = new Intent(c, MainActivity.class); o.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent op = PendingIntent.getActivity(c, 14, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, "prof_mode") : new Notification.Builder(c);
            boolean shul = "shul".equals(why);
            b.setSmallIcon(android.R.drawable.ic_lock_silent_mode).setOngoing(true).setContentIntent(op)
             .setContentTitle(shul ? "🕍 מצב בית כנסת מופעל" : "🌙 שעות שקט מופעלות")
             .setContentText(shul ? "הטלפון בשקט. יחזור לרגיל לבד כשתצא" : "רק השעון המעורר מצלצל");
            nm.notify(84, b.build());
        } catch (Exception e) {}
    }
    static int mins(String hm) { try { String[] a = hm.split(":"); return Integer.parseInt(a[0]) * 60 + Integer.parseInt(a[1]); } catch (Exception e) { return -1; } }
    static boolean inQuiet(Context c) {
        SharedPreferences s = sp(c); if (!s.getBoolean("night", false)) return false;
        int a = mins(s.getString("from", "21:00")), b = mins(s.getString("to", "07:00"));
        Calendar k = Calendar.getInstance(); int n = k.get(Calendar.HOUR_OF_DAY) * 60 + k.get(Calendar.MINUTE);
        return a <= b ? (n >= a && n < b) : (n >= a || n < b);
    }
    // the two daily alarms (start / end of quiet hours)
    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(ALARM_SERVICE); SharedPreferences s = sp(c);
        for (int i = 0; i < 2; i++) {
            Intent in = new Intent(c, ProfileReceiver.class).setAction(i == 0 ? "NIGHT_ON" : "NIGHT_OFF");
            PendingIntent pi = PendingIntent.getBroadcast(c, 900 + i, in, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
            if (!s.getBoolean("night", false)) continue;
            int m = mins(s.getString(i == 0 ? "from" : "to", i == 0 ? "21:00" : "07:00"));
            Calendar k = Calendar.getInstance(); k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0); k.set(Calendar.HOUR_OF_DAY, m / 60); k.set(Calendar.MINUTE, m % 60);
            if (k.getTimeInMillis() <= System.currentTimeMillis()) k.add(Calendar.DAY_OF_YEAR, 1);
            try { if (Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); else am.setExact(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); }
            catch (SecurityException e) { am.set(AlarmManager.RTC_WAKEUP, k.getTimeInMillis(), pi); }
        }
        if (s.getBoolean("night", false)) { if (inQuiet(c)) silent(c, true, "night"); }
        else if ("night".equals(s.getString("why", ""))) silent(c, false, "night");
    }

    // prefer a man's Hebrew voice, if the phone has one
    static void maleVoice(TextToSpeech t) {
        try {   // only a voice that is really installed on the phone (a voice that needs internet or isn't downloaded = silence)
            android.speech.tts.Voice best = null;
            for (android.speech.tts.Voice v : t.getVoices()) {
                String l = v.getLocale().getLanguage(), n = v.getName().toLowerCase(Locale.ROOT);
                if (!("he".equals(l) || "iw".equals(l)) || v.isNetworkConnectionRequired()) continue;
                if (v.getFeatures() != null && v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                if (n.contains("male") && !n.contains("female") || v.getFeatures() != null && v.getFeatures().contains("gender=male")) { best = v; break; }
            }
            if (best != null) t.setVoice(best); else t.setPitch(0.85f);
        } catch (Exception e) {}
    }
    // speaks for sure: waits for the voice engine if it isn't ready yet, and raises the volume if it's on 0
    void sayLoud(String txt, int tries) {
        if (!ttsOk) { if (tries < 10) h.postDelayed(() -> sayLoud(txt, tries + 1), 700); return; }
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            int mx = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC);
            if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) < mx / 3) am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, mx * 2 / 3, 0);
        } catch (Exception e) {}
        Bundle p = new Bundle(); p.putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC);
        if (tts.speak(txt, TextToSpeech.QUEUE_FLUSH, p, "say") != TextToSpeech.SUCCESS) { try { tts.setPitch(1f); tts.setLanguage(new Locale("he", "IL")); tts.speak(txt, TextToSpeech.QUEUE_FLUSH, p, "say"); } catch (Exception e) {} }
    }
    // 🎵 his player is Pulsar: open it and press "play" inside it. Other players as a fallback.
    static final String[] PLAYERS = {"com.rhmsoft.pulsar", "com.rhmsoft.pulsar.pro"};
    // finds his player: any app that answers "play music" requests, Pulsar first
    static String player(Context c) {
        try {
            java.util.List<android.content.pm.ResolveInfo> l = c.getPackageManager().queryIntentActivities(new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0);
            String any = null;
            for (android.content.pm.ResolveInfo r : l) {
                String p = r.activityInfo.packageName;
                if (p.toLowerCase(Locale.ROOT).contains("pulsar")) return p;
                if (any == null && !p.contains("google") && !p.equals(c.getPackageName())) any = p;
            }
            for (String p : PLAYERS) try { c.getPackageManager().getPackageInfo(p, 0); return p; } catch (Exception e) {}
            return any;
        } catch (Exception e) { return null; }
    }
    static void playMusic(Context c) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am.isMusicActive()) return;
            String pk = player(c);
            android.os.Handler hh = new android.os.Handler(android.os.Looper.getMainLooper());
            if (pk != null) {
                // 1) open the player as usual (NOT a "search" request – that made a one-song list, so "next" on the wheel repeated the same song)
                Intent li = c.getPackageManager().getLaunchIntentForPackage(pk);
                if (li != null) try { c.startActivity(li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) {}
                hh.postDelayed(() -> { if (!am.isMusicActive()) { button(c, pk); key(am, android.view.KeyEvent.KEYCODE_MEDIA_PLAY); } }, 1500);
                // 2) and if it still doesn't play – press "play" (also straight to the player)
                for (long d : new long[]{2500, 5000, 8000}) hh.postDelayed(() -> { if (!am.isMusicActive()) { button(c, pk); key(am, android.view.KeyEvent.KEYCODE_MEDIA_PLAY); } }, d);
                return;
            }
            key(am, android.view.KeyEvent.KEYCODE_MEDIA_PLAY);
        } catch (Exception e) {}
    }
    // "play" sent straight to the player app (like the button on headphones)
    static void button(Context c, String pk) {
        for (int act : new int[]{android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP}) {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pk)
                .putExtra(Intent.EXTRA_KEY_EVENT, new android.view.KeyEvent(act, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
            try { c.sendBroadcast(i); } catch (Exception e) {}
        }
    }
    static void key(android.media.AudioManager am, int k) {
        am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, k));
        am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, k));
    }
    long fastSince = 0;
    boolean listening = false;
    // 📍 quietly re-ask for location every 15 minutes (no notification – standing still at home also means "no new location")
    final Runnable watchdog = new Runnable() { @Override public void run() {
        try {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(88);
            if (sp(ProfileGuard.this).getString("shul", "").length() > 0) lockScreen(ProfileGuard.this, "RENEW", "");
            if (sp(ProfileGuard.this).getBoolean("atHome", false)) lockScreen(ProfileGuard.this, "HOME_STILL", "");
            if (lm != null && watching(ProfileGuard.this)) {
                try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10000, 10, ProfileGuard.this, Looper.getMainLooper()); } catch (Exception e) {}
                try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 20000, 20, ProfileGuard.this, Looper.getMainLooper()); } catch (Exception e) {}
            }
        } catch (Exception e) {}
        h.postDelayed(this, 15 * 60_000L);
    } };
    android.content.BroadcastReceiver btRx = null;
    double[] stopLL = null; static volatile long carBtGone = 0; static volatile boolean carBtOn = false; long lastFastT = 0;
    double[] lastFix = null; long lastFixT = 0;
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent in, int f, int id) {
        SharedPreferences s = sp(this);
        if (in != null && "TEST_DRIVE".equals(in.getAction())) {   // 🧪 try driving mode without driving: starts in 10 seconds (time to lock the phone)
            channels();
            Notification n0 = note(CH_ON, "🧪 בדיקת מצב נהיגה", "בעוד 10 שניות – אפשר לנעול את הטלפון", null, false);
            try { if (Build.VERSION.SDK_INT >= 29) startForeground(81, n0, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); else startForeground(81, n0); } catch (Exception e) {}
            if (tts == null) tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) { tts.setLanguage(new Locale("he", "IL")); maleVoice(tts); ttsOk = true; } });
            if (lm == null) lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            h.postDelayed(() -> { driving = true; startDrive(); }, 10000);
            h.postDelayed(() -> { driving = false; fast = 0; Location ll = null; try { ll = lm == null ? null : lm.getLastKnownLocation(LocationManager.GPS_PROVIDER); } catch (SecurityException e) {} endDrive(ll == null ? 32.18 : ll.getLatitude(), ll == null ? 34.87 : ll.getLongitude()); }, 45000);
            if (!watching(this)) { h.postDelayed(this::stopSelf, 70000); return START_NOT_STICKY; }
            if (listening) return START_STICKY;   // already watching – keep going
            // otherwise fall through and start the normal watching too (this was the bug: the test left the service without GPS)
        }
        if (!watching(this)) { stopSelf(); return START_NOT_STICKY; }
        channels();
        Notification n = note(CH_ON, "🔕 פרופיל חכם פעיל", "בית כנסת ובית – אליעזר שם לב לבד", null, false);
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(81, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION); else startForeground(81, n); }
        catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        if (tts == null) tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) { tts.setLanguage(new Locale("he", "IL")); maleVoice(tts); ttsOk = true; } });
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (btRx == null) try {
            btRx = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
                if ("android.bluetooth.device.action.ACL_CONNECTED".equals(i.getAction())) { if (driving) carBtOn = true; }
                else carBtGone = System.currentTimeMillis(); } };
            android.content.IntentFilter f2 = new android.content.IntentFilter("android.bluetooth.device.action.ACL_DISCONNECTED");
            f2.addAction("android.bluetooth.device.action.ACL_CONNECTED");
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(btRx, f2, Context.RECEIVER_EXPORTED); else registerReceiver(btRx, f2);
        } catch (Exception e) {}
        listening = true;
        h.removeCallbacks(watchdog); h.postDelayed(watchdog, 12 * 60_000L);
        try { lm.removeUpdates(this); } catch (Exception e) {}
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10000, 10, this, Looper.getMainLooper()); } catch (SecurityException | IllegalArgumentException e) {}
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 20000, 20, this, Looper.getMainLooper()); } catch (SecurityException | IllegalArgumentException e) {}
        return START_STICKY;
    }
    @Override public void onDestroy() { try { if (btRx != null) unregisterReceiver(btRx); } catch (Exception e) {} try { lm.removeUpdates(this); } catch (Exception e) {} if (tts != null) tts.shutdown(); super.onDestroy(); }

    // really left: outside the place even after counting the location's own inaccuracy (indoors it "jumps")
    static boolean away(Location l, JSONObject o) throws Exception {
        double d = dist(l.getLatitude(), l.getLongitude(), o.getDouble("lat"), o.getDouble("lon"));
        return d > 80 && d - (l.hasAccuracy() ? l.getAccuracy() : 0) > 50;
    }
    static double dist(double a, double b, double c, double d) { return TripWatch.dist(a, b, c, d); }

    @Override public void onLocationChanged(Location l) {
        SharedPreferences s = sp(this);
        double la = l.getLatitude(), lo = l.getLongitude();
        s.edit().putLong("lastFixAt", System.currentTimeMillis()).apply();   // for the status line in Eliezer
        keepQuiet(this);
        // 1) left the synagogue → back to normal
        String cur = s.getString("shul", "");
        if (cur.length() > 0) {
            try { JSONObject o = new JSONObject(cur); if (!o.has("lat")) { if (l.hasAccuracy() && l.getAccuracy() <= 60) s.edit().putString("shul", o.put("lat", la).put("lon", lo).toString()).apply(); } else if (away(l, o)) { s.edit().putString("shul", "").apply(); lockScreen(this, "OFF", ""); silent(this, false, "shul"); pop("🔔 הטלפון חזר לרגיל", "יצאת מ" + o.optString("name", "בית הכנסת")); } } catch (Exception e) {}
        }
        homeCheck(la, lo, l.hasAccuracy() ? l.getAccuracy() : 0);
        // 2) driving: speed from GPS, or worked out from the distance between two readings.
        //    Readings without a reliable speed are ignored (they used to reset the count – that was the bug)
        if (s.getBoolean("drive", false)) {
            long now = System.currentTimeMillis();
            float v = -1;
            // only accurate GPS readings count (cell-tower positions "jump" and looked like driving while walking)
            boolean gps = LocationManager.GPS_PROVIDER.equals(l.getProvider());
            boolean good = gps && l.hasAccuracy() && l.getAccuracy() <= 25;
            if (good && l.hasSpeed()) v = l.getSpeed();
            else if (good && lastFix != null && now - lastFixT > 8000 && now - lastFixT < 120000) v = (float) (dist(la, lo, lastFix[0], lastFix[1]) / ((now - lastFixT) / 1000.0));
            if (good) { lastFix = new double[]{la, lo}; lastFixT = now; }
            if (v >= 0) {
                if (v > 5.0f) { if (fast == 0) fastSince = now; fast++; slowSince = 0; }   // over 18 km/h – no one walks that fast
                else if (v < 1.5f) { if (slowSince == 0) slowSince = now; if (!driving) fast = 0; }
                if (!driving && v < 3.5f) fast = 0;   // walking or running pace – start counting again
                else if (driving && v > 2.2f) { slowSince = 0; stopLL = null; }   // moving again (even slowly in traffic) = still driving
            }
            if (fast >= 3 && now - fastSince >= 20000 && !driving) { driving = true; startDrive(); }   // 3 fast readings over at least 20 seconds
            // end of drive – not traffic: no real driving (over 15 km/h) for 8 minutes,
            // or the CAR's Bluetooth (that was connected during this drive) dropped and we're standing still
            if (v > 4.2f) lastFastT = now;
            if (driving) {
                if (stopLL == null || v > 4.2f) stopLL = new double[]{la, lo};
                boolean noDrive = lastFastT > 0 && now - lastFastT > 8 * 60_000L;
                boolean btOff = carBtOn && carBtGone > lastFastT && slowSince > 0 && now - slowSince > 45_000L;
                if (noDrive || btOff) { driving = false; fast = 0; carBtOn = false; endDrive(stopLL[0], stopLL[1]); stopLL = null; }
            }
        }
        // 3) standing still ~3 minutes → am I in a synagogue?
        if (!s.getBoolean("shulOn", false) || cur.length() > 0) return;
        if (System.currentTimeMillis() < s.getLong("shulSnooze", 0)) return;   // user said "not in synagogue" – don't re-ask for a while
        if (dist(la, lo, stillLat, stillLon) > 40) { stillLat = la; stillLon = lo; stillSince = System.currentTimeMillis(); return; }
        if (System.currentTimeMillis() - stillSince < 3 * 60_000L) return;
        try {
            JSONArray known = new JSONArray(s.getString("shuls", "[]"));
            for (int i = 0; i < known.length(); i++) { JSONObject o = known.getJSONObject(i);
                if (dist(la, lo, o.getDouble("lat"), o.getDouble("lon")) < 30) { enterShul(o); return; } }
        } catch (Exception e) {}
        if (System.currentTimeMillis() - lastAsk < 20 * 60_000L) return;
        lastAsk = System.currentTimeMillis();
        final double fla = la, flo = lo;
        new Thread(() -> {
            try {
                String q = "[out:json][timeout:15];(node(around:40," + fla + "," + flo + ")[\"amenity\"=\"place_of_worship\"][\"religion\"=\"jewish\"];way(around:40," + fla + "," + flo + ")[\"amenity\"=\"place_of_worship\"][\"religion\"=\"jewish\"];);out center 3;";
                String body = null;
                for (String sv : new String[]{"https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"}) {
                    try { HttpURLConnection c = (HttpURLConnection) new URL(sv + "?data=" + URLEncoder.encode(q, "UTF-8")).openConnection(); c.setConnectTimeout(12000); c.setReadTimeout(18000);
                        if (c.getResponseCode() != 200) continue; StringBuilder sb = new StringBuilder(); BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
                        for (String x; (x = br.readLine()) != null; ) sb.append(x); br.close(); body = sb.toString(); break; } catch (Exception e) {}
                }
                if (body == null) return;
                JSONArray el = new JSONObject(body).optJSONArray("elements");
                if (el == null || el.length() == 0) return;
                JSONObject e0 = el.getJSONObject(0), tg = e0.optJSONObject("tags");
                String name = tg != null ? tg.optString("name", "בית כנסת") : "בית כנסת";
                JSONArray no = new JSONArray(sp(this).getString("notShul", "[]"));
                for (int i = 0; i < no.length(); i++) if (dist(fla, flo, no.getJSONObject(i).getDouble("lat"), no.getJSONObject(i).getDouble("lon")) < 40) return;
                JSONObject o = new JSONObject().put("lat", fla).put("lon", flo).put("name", name);
                h.post(() -> ask(o));
            } catch (Exception e) {}
        }).start();
    }
    // driving: say it, and open Eliezer in driving mode by itself (if Android lets an app open from the background; otherwise a notice)
    void startDrive() {
        try {   // phone was silent → back to normal, so calls are heard while driving
            String why = sp(this).getString("why", "");
            if (dndOk(this)) { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL); }
            if (!why.isEmpty()) { sp(this).edit().putString("why", "").putString("shul", "").apply(); hush(this, false); showMode(this); }
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am.getRingerMode() != android.media.AudioManager.RINGER_MODE_NORMAL) am.setRingerMode(android.media.AudioManager.RINGER_MODE_NORMAL);
        } catch (Exception e) {}
        lastFastT = System.currentTimeMillis();
        try { android.media.AudioManager am0 = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
              for (android.media.AudioDeviceInfo d : am0.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) if (d.getType() == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) carBtOn = true; } catch (Exception e) {}
        boolean bt = true, ap = false;
        try { android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter(); bt = a == null || a.isEnabled(); } catch (Exception e) {}
        try { android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
              java.lang.reflect.Method m = w.getClass().getDeclaredMethod("isWifiApEnabled"); m.setAccessible(true); ap = (Boolean) m.invoke(w); } catch (Throwable e) { ap = false; }
        if (!bt && RobiAccess.on()) { try { Intent i = new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); RobiAccess.bluetoothOn(); bt = true; } catch (Exception e) {} }
        if (false && (!bt || !ap)) {   // he turns Bluetooth/hotspot on himself
            Notification.Builder b = builder(CH_ASK).setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setAutoCancel(true)
                .setContentTitle("🚗 לנסיעה: " + (!bt ? "בלוטוס כבוי" : "") + (!bt && !ap ? " · " : "") + (!ap ? "נקודה חמה כבויה" : "")).setContentText("לחיצה אחת – ומדליקים");
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            if (!bt) b.addAction(new Notification.Action.Builder(null, "📶 הדלק בלוטוס", PendingIntent.getActivity(this, 920,
                new Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl)).build());
            if (!ap) b.addAction(new Notification.Action.Builder(null, "📡 נקודה חמה", PendingIntent.getActivity(this, 921,
                new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fl)).build());
            if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(85, b.build());
        }
        String extra = (!bt ? " הבלוטוס כבוי." : "") + (!ap ? " הנקודה החמה כבויה." : "") + (!bt || !ap ? " כדי להדליק, לחץ על הכפתור בהתראה למעלה." : "");
        boolean inCall = false;
        try { int md = ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getMode(); inCall = md == android.media.AudioManager.MODE_IN_CALL || md == android.media.AudioManager.MODE_RINGTONE; } catch (Exception e) {}
        if (!ttsOk && tts == null) tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) { tts.setLanguage(new Locale("he", "IL")); ttsOk = true; } });
        final String greet = "שלום עוזיאל, אנחנו במצב נהיגה. אני פותח לך את הנגן.";
        if (!inCall) sayLoud(greet, 0);
        if (!inCall) h.postDelayed(() -> playMusic(this), 6000);   // 🎵 start the phone's music player after the greeting   // during a call – only on the screen
        try { Intent o = new Intent(this, MainActivity.class); o.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP); o.putExtra("drive", "1"); startActivity(o); } catch (Exception e) {}
        pop("🚗 מצב נהיגה", "אליעזר עבר למצב נהיגה. לחץ כאן אם המסך לא נפתח");
    }
    // 🅿️ the drive ended: "did you park?" – yes saves where the car is, no opens Waze to find parking nearby
    void endDrive(double la, double lo) {
        sp(this).edit().putString("parkAsk", la + "," + lo).apply();
        boolean inCall = false;
        try { int md = ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getMode(); inCall = md == android.media.AudioManager.MODE_IN_CALL; } catch (Exception e) {}
        if (!inCall) sayLoud("שלום עוזיאל, יצאתי ממצב נהיגה. האם אתה צריך למצוא חניה?", 0);
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent yes = PendingIntent.getBroadcast(this, 930, new Intent(this, ProfileReceiver.class).setAction("PARK_YES"), fl);
        Intent wz = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://waze.com/ul?q=" + android.net.Uri.encode("חניה") + "&ll=" + la + "," + lo + "&navigate=no")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent no = PendingIntent.getActivity(this, 931, wz, fl);
        Intent o = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("park", "ask");
        PendingIntent op = PendingIntent.getActivity(this, 932, o, fl);
        Notification.Builder b = builder(CH_ASK).setSmallIcon(android.R.drawable.ic_menu_mylocation).setAutoCancel(true).setContentIntent(op)
            .setContentTitle("🅿️ יצאתי ממצב נהיגה. האם אתה צריך למצוא חניה?").setContentText("כן – אמצא חניה קרובה ואנווט אותך. לא – אשמור איפה הרכב")
            .addAction(new Notification.Action.Builder(null, "🅿️ כן – מצא חניה", PendingIntent.getActivity(this, 933, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("park", "find"), fl)).build())
            .addAction(new Notification.Action.Builder(null, "✅ לא, כבר חניתי", yes).build());
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(86, b.build());
        try { startActivity(o); } catch (Exception e) {}   // shows over the lock screen with big buttons (needs "display over other apps")
    }
    void ask(JSONObject o) {
        sp(this).edit().putString("asking", o.toString()).apply();
        Intent y = new Intent(this, ProfileReceiver.class).setAction("SHUL_YES"), n = new Intent(this, ProfileReceiver.class).setAction("SHUL_NO");
        PendingIntent py = PendingIntent.getBroadcast(this, 910, y, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE),
                      pn = PendingIntent.getBroadcast(this, 911, n, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = builder(CH_ASK).setSmallIcon(android.R.drawable.ic_lock_silent_mode).setContentTitle("🕍 אתה ב" + o.optString("name") + "?")
            .setContentText("להעביר את הטלפון לשקט? (יחזור לבד כשתצא)").setAutoCancel(true)
            .addAction(new Notification.Action.Builder(null, "כן, להשתיק", py).build()).addAction(new Notification.Action.Builder(null, "לא", pn).build());
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(82, b.build());
    }
    void enterShul(JSONObject o) { enterShul(this, o); }
    static void enterShul(Context c, JSONObject o) {
        sp(c).edit().putString("shul", o.toString()).apply(); silent(c, true, "shul"); lockScreen(c, "ON", o.optString("name", ""));
    }
    @Override public void onStatusChanged(String p, int s, Bundle b) {}
    @Override public void onProviderEnabled(String p) {}
    @Override public void onProviderDisabled(String p) {}

    void channels() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CH_ON, "פרופיל חכם – פעיל", NotificationManager.IMPORTANCE_MIN));
        nm.createNotificationChannel(new NotificationChannel(CH_ASK, "פרופיל חכם – שאלות", NotificationManager.IMPORTANCE_HIGH));
    }
    Notification.Builder builder(String ch) { return Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this); }
    Notification note(String ch, String t, String x, PendingIntent pi, boolean auto) {
        Intent o = new Intent(this, MainActivity.class); o.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent op = PendingIntent.getActivity(this, 12, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return builder(ch).setSmallIcon(android.R.drawable.ic_lock_silent_mode).setContentTitle(t).setContentText(x).setOngoing(!auto).setAutoCancel(auto).setContentIntent(pi != null ? pi : op).build();
    }
    void pop(String t, String x) {
        Intent o = new Intent(this, MainActivity.class); o.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (t.startsWith("🚗")) o.putExtra("drive", "1");
        PendingIntent op = PendingIntent.getActivity(this, 13, o, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification nt;
        if (t.startsWith("🚗")) {   // pops Eliezer up over the lock screen, like an incoming call
            nt = builder(CH_ASK).setSmallIcon(android.R.drawable.ic_lock_silent_mode).setContentTitle(t).setContentText(x).setAutoCancel(true)
                .setContentIntent(op).setFullScreenIntent(op, true).setCategory(Notification.CATEGORY_CALL).build();
        } else nt = note(CH_ASK, t, x, op, true);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(83, nt);
    }
}
