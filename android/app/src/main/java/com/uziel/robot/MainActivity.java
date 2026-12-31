package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.media.AudioManager;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import android.telephony.SmsMessage;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceError;
import android.os.Handler;
import android.app.NotificationManager;
import android.os.Looper;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.pm.ResolveInfo;
import java.util.List;
import android.app.SearchManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.telephony.SmsManager;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.webkit.ValueCallback;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    static final String URL = BuildConfig.START_URL;
    WebView web;
    ValueCallback<Uri[]> fileCb;   // for the 📎 button (choose a photo / file)
    boolean ringMuted = false;
    String pendingReminder = null;
    String pendingShare = null;   // javascript that delivers a shared file to the page

    // a file shared to Robi from another app → base64 → the page
    void takeShare(Intent i) {
        try {
            if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
            String type = i.getType() == null ? "application/octet-stream" : i.getType();
            if ("text/plain".equals(type) && i.getStringExtra(Intent.EXTRA_TEXT) != null && i.getParcelableExtra(Intent.EXTRA_STREAM) == null) {
                pendingShare = "window.onSharedText && window.onSharedText(" + q(i.getStringExtra(Intent.EXTRA_TEXT)) + ")";
            } else {
                Uri u = (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM);
                if (u == null) return;
                String name = "קובץ";
                try { Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
                      if (c != null) { try { if (c.moveToFirst()) name = c.getString(0); } finally { c.close(); } } } catch (Exception e) {}
                java.io.InputStream in = getContentResolver().openInputStream(u);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536]; int n; long tot = 0;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); tot += n; if (tot > 19 * 1024 * 1024) break; }
                in.close();
                String b64 = android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
                pendingShare = "window.onSharedFile && window.onSharedFile(" + q(name) + "," + q(type) + ",'" + b64 + "')";
            }
            if (web != null && pageReady) { final String c2 = pendingShare; pendingShare = null; web.postDelayed(new Runnable() { public void run() { js(c2); } }, 1500); }
        } catch (Exception e) {}
    }
    boolean pageReady = false;
    // ---- watchdog: if the robot page stops (white screen), load it again by itself ----
    volatile long lastPing = 0, loadStart = 0;
    volatile boolean inFront = true;
    final Handler dog = new Handler(Looper.getMainLooper());
    final Runnable dogRun = new Runnable() { public void run() {
        long now = System.currentTimeMillis();
        boolean stuck = inFront && ((pageReady && lastPing > 0 && now - lastPing > 45000) || (!pageReady && loadStart > 0 && now - loadStart > 45000));
        if (stuck && web != null) { lastPing = 0; pageReady = false; loadStart = now; web.reload(); }
        dog.postDelayed(this, 15000);
    }};
    String lastCallNum = "";

    // ---- incoming calls: tell the robot who is calling, and quiet the ring ----
    final BroadcastReceiver callRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
            if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
                String num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
                if (num == null) return;                 // Android sends this twice – the 2nd one has the number
                if (num.equals(lastCallNum)) return;
                lastCallNum = num;
                String name = contactName(num);
                boolean ear = EarService.announcesCalls(MainActivity.this);   // 🎧 the earpiece says who is calling → don't say it twice
                if (!ear) muteRing(true);
                js("window.__earSays=" + ear + ";window.onIncomingCall && window.onIncomingCall(" + q(name) + "," + q(num) + ")");
            } else if (st != null) {                     // answered or ended
                lastCallNum = "";
                muteRing(false);
                js("window.onCallEnded && window.onCallEnded(" + q(st) + ")");
            }
        }
    };
    String contactName(String num) {
        try {
            Cursor cur = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)),
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur != null) { try { if (cur.moveToFirst()) return cur.getString(0); } finally { cur.close(); } }
        } catch (Exception e) {}
        return "";
    }
    void muteRing(boolean on) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (on && !ringMuted && inFront && !ProfileGuard.sp(this).getBoolean("atHome", false) && am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL && ProfileGuard.sp(this).getString("why", "").isEmpty()) {   // only while Eliezer is on screen and says who is calling
                ProfileGuard.sp(this).edit().putBoolean("callMuted", true).putInt("callVol", am.getStreamVolume(AudioManager.STREAM_RING)).apply(); am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0); ringMuted = true; }
            else if (!on && ringMuted) { ringMuted = false; ProfileGuard.callRingBack(this); }
        } catch (Exception e) {
            js("window.techLogNative && window.techLogNative(" + q("לא הצלחתי להשתיק צלצול: " + e.getMessage()) + ")");
        }
    }
    // ---- incoming SMS: tell the robot who wrote and what ----
    final BroadcastReceiver smsRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            try {
                Bundle b = i.getExtras(); if (b == null) return;
                Object[] pdus = (Object[]) b.get("pdus"); if (pdus == null) return;
                String fmt = b.getString("format"), from = "", body = "";
                for (Object pdu : pdus) {
                    SmsMessage m = Build.VERSION.SDK_INT >= 23 ? SmsMessage.createFromPdu((byte[]) pdu, fmt) : SmsMessage.createFromPdu((byte[]) pdu);
                    from = m.getOriginatingAddress(); body += m.getMessageBody();
                }
                js("window.onSmsReceived && window.onSmsReceived(" + q(contactName(from)) + "," + q(from) + "," + q(body) + ")");
            } catch (Exception e) {}
        }
    };

    // ---- things the robot page can ask the phone to do ----
    // 🚗 driving: show Eliezer above the lock screen (no code needed) and keep the screen on
    void overLock() {
        try {
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
            else getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception e) {}
    }
    void underLock() {
        try {
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(false); setTurnScreenOn(false); }
            else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Exception e) {}
    }
    public class Bridge {
        @JavascriptInterface public String carSpot() { android.content.SharedPreferences ps = ProfileGuard.sp(MainActivity.this); return ps.getString("car", "") + "|" + ps.getLong("carAt", 0) + "|" + ps.getString("parkAsk", ""); }
        @JavascriptInterface public void carSave(String ll) { ProfileGuard.sp(MainActivity.this).edit().putString("car", ll).putLong("carAt", System.currentTimeMillis()).apply(); ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(86); }
        // opens the quick-settings panel (the tiles at the top), where Bluetooth and hotspot are side by side
        @JavascriptInterface public String quickPanel() {
            try {
                Object sb = getSystemService("statusbar");
                Class<?> c = Class.forName("android.app.StatusBarManager");
                c.getMethod("expandSettingsPanel").invoke(sb);
                return "ok";
            } catch (Throwable t) { return "err"; }
        }
        // "display over other apps" – lets Eliezer jump up by itself (also over the lock screen) when driving starts/ends
        @JavascriptInterface public boolean overlayOk() { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(MainActivity.this); }
        @JavascriptInterface public void openOverlay() { try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); } catch (Exception e) {} }
        @JavascriptInterface public String playerName() { String p = ProfileGuard.player(MainActivity.this); if (p == null) return ""; try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(p, 0)) + " (" + p + ")"; } catch (Exception e) { return p; } }
        // 📍 "allow all the time" location – without it, after the phone restarts Eliezer can't see the drive
        @JavascriptInterface public boolean bgLocOk() { return Build.VERSION.SDK_INT < 29 || checkSelfPermission("android.permission.ACCESS_BACKGROUND_LOCATION") == PackageManager.PERMISSION_GRANTED; }
        @JavascriptInterface public void askBgLoc() {
            if (Build.VERSION.SDK_INT >= 30) { try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception e) {} }
            else if (Build.VERSION.SDK_INT >= 29) requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, 44);
        }
        @JavascriptInterface public long lastFixAt() { return ProfileGuard.sp(MainActivity.this).getLong("lastFixAt", 0); }
        @JavascriptInterface public String testDrive() {
            Intent i = new Intent(MainActivity.this, ProfileGuard.class).setAction("TEST_DRIVE");
            try { if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i); return "ok"; } catch (Exception e) { return "err " + e.getMessage(); }
        }
        @JavascriptInterface public void driveEnded() { runOnUiThread(() -> underLock()); }
        // 🎵 the phone's own music player: play / pause / next, without knowing which app it is
        @JavascriptInterface public String music(String what) {
            try {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                int k = "pause".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE : "next".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                      : "prev".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS : android.view.KeyEvent.KEYCODE_MEDIA_PLAY;
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, k));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, k));
                if (!"play".equals(what)) return "ok";
                if (ProfileGuard.player(MainActivity.this) != null) { ProfileGuard.playMusic(MainActivity.this); return "ok"; }
                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    if (am.isMusicActive()) return;
                    try {   // nothing is playing → open the phone's music player, then press play again
                        Intent m = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(m);
                        new Handler(Looper.getMainLooper()).postDelayed(() -> {
                            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                            am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_MEDIA_PLAY));
                        }, 2500);
                    } catch (Exception e) { js("window.onWakeSay && onWakeSay('לא מצאתי נגן מוזיקה בטלפון')"); }
                }, 1500);
                return "ok";
            } catch (Exception e) { return "err"; }
        }
        // the permission to pop up over the lock screen (Android 14 asks for it)
        @JavascriptInterface public boolean fullScreenOk() {
            if (Build.VERSION.SDK_INT < 34) return true;
            try { return ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).canUseFullScreenIntent(); } catch (Exception e) { return true; }
        }
        @JavascriptInterface public void openFullScreen() {
            try { startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", Uri.parse("package:" + getPackageName()))); } catch (Exception e) {}
        }
        // 🔄 self update
        // version of another of his apps (Talpiot, Chaniti, Mazgan) – 0 = not installed
        @JavascriptInterface public int otherVersion(String pkg) { try { return getPackageManager().getPackageInfo(pkg, 0).versionCode; } catch (Exception e) { return 0; } }
        @JavascriptInterface public int appVersion() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception e) { return 0; } }
        @JavascriptInterface public String selfUpdate(String url) {
            if (!Updater.canInstall(MainActivity.this)) { Updater.askPermission(MainActivity.this); return "needperm"; }
            Updater.run(MainActivity.this, url, (w, pct) -> js("window.onUpdate && window.onUpdate(" + q(w) + "," + pct + ")"));
            return "ok";
        }
        // ❄️ air conditioner (Tornado): on/off with beep check and retries; result comes back to window.onAc(tries, err)
        @JavascriptInterface public boolean hasIr() { return IrCodes.hasIr(MainActivity.this); }
        @JavascriptInterface public String acPower(boolean on, int temp, int mode, int max) {
            if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return "nomic";
            boolean wasWake = wakeOn; if (wasWake) runOnUiThread(() -> wakeStop());
            AcBeep.run(MainActivity.this, on, temp, mode, max <= 0 ? 12 : max, (tries, err) -> {
                js("window.onAc && window.onAc(" + tries + "," + q(err) + ")");
                if (wasWake) runOnUiThread(() -> wakeStart());
            });
            return "ok";
        }
        @JavascriptInterface public boolean isCharging() {
            try { Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); int p = b == null ? 0 : b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0); return p != 0; } catch (Exception e) { return false; }
        }
        // 👂 listening for the word "אליעזר" (driving / sleep mode). Heard → window.onWake(text)
        @JavascriptInterface public String wakeListen(boolean on) { wakeAsked = System.currentTimeMillis(); runOnUiThread(() -> { if (on) { if (!wakeOn) wakeStart(); } else wakeStop(); }); return android.speech.SpeechRecognizer.isRecognitionAvailable(MainActivity.this) ? "ok" : "norec"; }
        @JavascriptInterface public boolean wakeIsOn() { return wakeOn; }
        // 📵 call filter
        @JavascriptInterface public void callGuardMail(String url, String token) { CallGuard.sp(MainActivity.this).edit().putString("mailUrl", url).putString("mailToken", token).apply(); CallSummary.schedule(MainActivity.this); }
        @JavascriptInterface public String callGuardSet(boolean on, boolean dayPrivate) {
            CallGuard.sp(MainActivity.this).edit().putBoolean("on", on).putBoolean("dayPrivate", dayPrivate).apply();
            CallSummary.schedule(MainActivity.this);
            return callGuardRoleOk() ? "ok" : "norole";
        }
        @JavascriptInterface public boolean callGuardRoleOk() {
            if (Build.VERSION.SDK_INT < 29) return false;
            try { android.app.role.RoleManager rm = (android.app.role.RoleManager) getSystemService(Context.ROLE_SERVICE); return rm.isRoleHeld(android.app.role.RoleManager.ROLE_CALL_SCREENING); } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String callGuardAskRole() {
            if (Build.VERSION.SDK_INT < 29) return "old";
            try { android.app.role.RoleManager rm = (android.app.role.RoleManager) getSystemService(Context.ROLE_SERVICE);
                startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING), 31); return "ok"; } catch (Exception e) { return "err " + e.getMessage(); }
        }
        @JavascriptInterface public String callGuardLog() { return CallGuard.sp(MainActivity.this).getString("log", "[]"); }
        @JavascriptInterface public String callGuardOk(String n) { CallGuard.addList(MainActivity.this, "ok", CallGuard.norm(n)); return "ok"; }
        // the hidden private browser (opened only after the secret code)
        @JavascriptInterface public String openSearch() {
            runOnUiThread(() -> { try { startActivity(new Intent(MainActivity.this, SearchActivity.class)); } catch (Exception e) {} });
            return "ok";
        }
        @JavascriptInterface public String openApp(String name) {
            try {
                Intent mi = new Intent(Intent.ACTION_MAIN); mi.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> apps = getPackageManager().queryIntentActivities(mi, 0);
                String want = norm(name); ResolveInfo best = null;
                for (ResolveInfo r : apps) {
                    String label = norm(String.valueOf(r.loadLabel(getPackageManager())));
                    if (label.length() == 0) continue;
                    if (label.contains(want) || want.contains(label)) { best = r; break; }
                }
                if (best == null) return "";
                Intent go = getPackageManager().getLaunchIntentForPackage(best.activityInfo.packageName);
                if (go == null) return "";
                go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(go);
                return String.valueOf(best.loadLabel(getPackageManager()));
            } catch (Exception e) { return ""; }
        }
        @JavascriptInterface public String appList() {
            StringBuilder sb = new StringBuilder();
            try {
                Intent mi = new Intent(Intent.ACTION_MAIN); mi.addCategory(Intent.CATEGORY_LAUNCHER);
                for (ResolveInfo r : getPackageManager().queryIntentActivities(mi, 0)) sb.append(r.loadLabel(getPackageManager())).append(", ");
            } catch (Exception e) {}
            return sb.toString();
        }
        @JavascriptInterface public boolean setReminder(long when, String text, int id) {
            try {
                Intent ri = new Intent(MainActivity.this, ReminderReceiver.class); ri.putExtra("text", text); ri.putExtra("id", id);
                PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, id, ri, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                Intent show = new Intent(MainActivity.this, MainActivity.class);
                PendingIntent sp = PendingIntent.getActivity(MainActivity.this, id, show, PendingIntent.FLAG_IMMUTABLE);
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
                return true;
            } catch (Exception e) { return false; }
        }
        @JavascriptInterface public void cancelReminder(int id) {
            try {
                Intent ri = new Intent(MainActivity.this, ReminderReceiver.class);
                PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, id, ri, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                ((AlarmManager) getSystemService(ALARM_SERVICE)).cancel(pi);
            } catch (Exception e) {}
        }
        // find a contact by (part of) the name → "name|number", or "" if none
        @JavascriptInterface public String findContact(String name) {
            try {
                if (name == null) return "";
                String digits = name.replaceAll("[^0-9+]", "");
                if (digits.length() >= 7) return contactName(digits) + "|" + digits;
                // try the whole name, then without a doubled first letter, then each word (longest first)
                java.util.ArrayList<String> tries = new java.util.ArrayList<>();
                String n = name.trim(); tries.add(n);
                if (n.length() > 2) tries.add(n.substring(1));
                String[] w = n.split("\\s+"); java.util.Arrays.sort(w, new java.util.Comparator<String>() { public int compare(String a, String b) { return b.length() - a.length(); } });
                for (String x : w) if (x.length() >= 3) tries.add(x);
                for (String t : tries) {
                    Cursor c = getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", new String[]{"%" + t + "%"}, null);
                    if (c != null) { try { if (c.moveToFirst()) return c.getString(0) + "|" + c.getString(1); } finally { c.close(); } }
                }
            } catch (Exception e) {}
            return "";
        }
        @JavascriptInterface public String call(String number) {
            try {
                Intent i = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number)));
                if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
                    i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));   // no permission → just open the dialer
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String sms(String number, String text) {
            try {
                SmsManager sm = Build.VERSION.SDK_INT >= 31 ? getSystemService(SmsManager.class) : SmsManager.getDefault();
                sm.sendMultipartTextMessage(number, null, sm.divideMessage(text), null, null); return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String media(String what) {
            try {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if ("up".equals(what)) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return "ok"; }
                if ("down".equals(what)) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return "ok"; }
                int code = "next".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT : "prev".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                         : "pause".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE : "play".equals(what) ? android.view.KeyEvent.KEYCODE_MEDIA_PLAY : 0;
                if (code == 0) return "unknown";
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code));
                am.dispatchMediaKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code));
                if (code == android.view.KeyEvent.KEYCODE_MEDIA_PLAY || code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) startMusicMode();
                return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String playArtist(String app, String artist) {
            try {
                Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                i.putExtra(SearchManager.QUERY, artist);
                i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE);
                i.putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist);
                if (app != null && app.length() > 0) {
                    Intent mi = new Intent(Intent.ACTION_MAIN); mi.addCategory(Intent.CATEGORY_LAUNCHER);
                    String want = norm(app);
                    for (ResolveInfo r : getPackageManager().queryIntentActivities(mi, 0)) {
                        String label = norm(String.valueOf(r.loadLabel(getPackageManager())));
                        if (label.length() > 0 && (label.contains(want) || want.contains(label))) { i.setPackage(r.activityInfo.packageName); break; }
                    }
                }
                if (getPackageManager().queryIntentActivities(i, 0).isEmpty()) return "not-supported";
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); startMusicMode(); return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String songList() {
            StringBuilder sb = new StringBuilder();
            try (android.database.Cursor c = getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST},
                    MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE)) {
                if (c == null) return "no-permission";
                int n = 0;
                while (c.moveToNext() && n < 600) {
                    String t = c.getString(0), a = c.getString(1);
                    if (a == null || a.startsWith("<")) a = "";
                    sb.append(t).append(" ~ ").append(a).append("\n"); n++;
                }
            } catch (SecurityException e) { return "no-permission"; } catch (Exception e) { return "error: " + e.getMessage(); }
            return sb.toString();
        }
        @JavascriptInterface public String addContact(String name, String phone) {
            try {
                Intent i = new Intent(android.provider.ContactsContract.Intents.Insert.ACTION);
                i.setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE);
                i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, name);
                i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, phone);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String waNotes() { return WaListener.take(MainActivity.this); }
        @JavascriptInterface public boolean notifAccessOn() {
            String f = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            return f != null && f.contains(getPackageName());
        }
        @JavascriptInterface public String openNotifAccess() {
            try { Intent i = new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return "ok"; }
            catch (Exception e) { return "blocked: " + e.getMessage(); }
        }
        @JavascriptInterface public boolean setNotice(long when, String text, int id) {
            try {
                Intent ri = new Intent(MainActivity.this, ReminderReceiver.class); ri.putExtra("text", text); ri.putExtra("id", id); ri.putExtra("soft", true);
                PendingIntent pi = PendingIntent.getBroadcast(MainActivity.this, id, ri, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                Intent show = new Intent(MainActivity.this, MainActivity.class);
                PendingIntent sp = PendingIntent.getActivity(MainActivity.this, id, show, PendingIntent.FLAG_IMMUTABLE);
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
                return true;
            } catch (Exception e) { return false; }
        }
        // 🔔 trip alarms that keep working when Eliezer is closed (see TripWatch)
        @JavascriptInterface public String startTripWatch(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                Intent i = new Intent(MainActivity.this, TripWatch.class);
                i.putExtra("mode", o.optString("mode")); i.putExtra("targets", o.optString("targets"));
                i.putExtra("code", o.optString("code")); i.putExtra("line", o.optString("line")); i.putExtra("name", o.optString("name"));
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                return "ok";
            } catch (Exception e) { return "err " + e.getMessage(); }
        }
        // 🔕 smart profile: settings come from the page as JSON; status goes back as JSON
        @JavascriptInterface public String profileSet(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json);
                android.content.SharedPreferences.Editor e = ProfileGuard.sp(MainActivity.this).edit();
                e.putBoolean("night", o.optBoolean("night")).putString("from", o.optString("from", "21:00")).putString("to", o.optString("to", "07:00"))
                 .putBoolean("shulOn", o.optBoolean("shul")).putBoolean("drive", false);   // driving mode removed completely
                if (o.has("shuls")) e.putString("shuls", o.optJSONArray("shuls").toString());
                e.apply();
                if (!o.optBoolean("shul") && ProfileGuard.sp(MainActivity.this).getString("shul", "").length() > 0) ProfileGuard.exitShul(MainActivity.this);   // turned off while inside → don't stay silent
                ProfileGuard.schedule(MainActivity.this);
                Intent i = new Intent(MainActivity.this, ProfileGuard.class);
                if (ProfileGuard.watching(MainActivity.this)) { if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i); }
                else stopService(i);
                return "ok";
            } catch (Exception e) { return "err " + e.getMessage(); }
        }
        @JavascriptInterface public String profileStatus() {
            try {
                android.content.SharedPreferences s = ProfileGuard.sp(MainActivity.this);
                return new org.json.JSONObject().put("dnd", ProfileGuard.dndOk(MainActivity.this)).put("why", s.getString("why", ""))
                    .put("shul", s.getString("shul", "")).put("shuls", new org.json.JSONArray(s.getString("shuls", "[]")))
                    .put("home", s.getString("home", "")).put("homeOn", s.getBoolean("homeOn", false)).put("atHome", s.getBoolean("atHome", false)).toString();
            } catch (Exception e) { return "{}"; }
        }
        // 🏠 "I'm at home – remember this place"; returns "ok|how many wrong synagogues were forgotten"
        @JavascriptInterface public String homeSave(double lat, double lon) { try { return "ok|" + ProfileGuard.saveHome(MainActivity.this, lat, lon); } catch (Exception e) { return "err " + e.getMessage(); } }
        @JavascriptInterface public String homeSet(boolean on) { ProfileGuard.homeOn(MainActivity.this, on); return "ok"; }
        @JavascriptInterface public String openDndAccess() {
            try { Intent i = new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return "ok"; } catch (Exception e) { return "err"; }
        }
        // "I'm in a synagogue now – remember this place" (also when the map doesn't know it)
        @JavascriptInterface public String profileAddShul(double lat, double lon, String name) {
            try {
                android.content.SharedPreferences s = ProfileGuard.sp(MainActivity.this);
                org.json.JSONObject o = new org.json.JSONObject().put("lat", lat).put("lon", lon).put("name", name == null || name.isEmpty() ? "בית כנסת" : name);
                org.json.JSONArray a = new org.json.JSONArray(s.getString("shuls", "[]")); a.put(o);
                s.edit().putString("shuls", a.toString()).putBoolean("shulOn", true).apply();
                ProfileGuard.enterShul(MainActivity.this, o);
                Intent i = new Intent(MainActivity.this, ProfileGuard.class); if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                return ProfileGuard.dndOk(MainActivity.this) ? "ok" : "nodnd";
            } catch (Exception e) { return "err " + e.getMessage(); }
        }
        @JavascriptInterface public String profileNormal() { ProfileGuard.sp(MainActivity.this).edit().putString("shul", "").putLong("shulSnooze", System.currentTimeMillis() + 60 * 60_000L).apply(); ProfileGuard.lockScreen(MainActivity.this, "OFF", ""); ProfileGuard.silent(MainActivity.this, false, ""); return "ok"; }
        @JavascriptInterface public String stopTripWatch() {
            try { stopService(new Intent(MainActivity.this, TripWatch.class)); return "ok"; } catch (Exception e) { return "err"; }
        }
        @JavascriptInterface public String openUrl(String url) {
            try { Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); return "ok"; }
            catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String shareText(String text, String pkg) {
            try {
                Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, text);
                if (pkg != null && pkg.length() > 0) i.setPackage(pkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(i); return "ok"; } catch (Exception e1) {
                    i.setPackage(null); Intent c = Intent.createChooser(i, "שיתוף"); c.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(c); return "ok-chooser"; }
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String navigate(String place) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + Uri.encode(place) + "&navigate=yes"));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { i.setPackage("com.waze"); startActivity(i); return "ok"; } catch (Exception e1) {
                    Intent g = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)));
                    g.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(g); return "ok-maps"; } catch (Exception e2) { return "no-app"; } }
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String whatsapp(String number, String text) {
            try {
                String n = number.replaceAll("[^0-9]", ""); if (n.startsWith("0")) n = "972" + n.substring(1);
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + n + "?text=" + Uri.encode(text)));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { i.setPackage("com.whatsapp"); startActivity(i); } catch (Exception e1) {
                    try { i.setPackage("com.whatsapp.w4b"); startActivity(i); } catch (Exception e2) { i.setPackage(null); startActivity(i); } }
                return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        // ask a music app to play something by itself (works only if that app supports it)
        @JavascriptInterface public String playInApp(String app, String query) {
            try {
                String pkg = "";
                if (app != null && app.length() > 0) {
                    Intent mi = new Intent(Intent.ACTION_MAIN); mi.addCategory(Intent.CATEGORY_LAUNCHER);
                    String want = norm(app);
                    for (ResolveInfo r : getPackageManager().queryIntentActivities(mi, 0)) {
                        String label = norm(String.valueOf(r.loadLabel(getPackageManager())));
                        if (label.length() > 0 && (label.contains(want) || want.contains(label))) { pkg = r.activityInfo.packageName; break; }
                    }
                    if (pkg.length() == 0) return "no-app";
                }
                Intent i = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                i.putExtra(SearchManager.QUERY, query);
                i.putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
                if (pkg.length() > 0) i.setPackage(pkg);
                if (getPackageManager().queryIntentActivities(i, 0).isEmpty()) return "not-supported";
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); startMusicMode(); return "ok";
            } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        // 🎵 songs in full quality: while music plays, leave "call mode" (car Bluetooth shows "call 000000" and the sound is muffled)
        @JavascriptInterface public void musicMode(boolean on) { if (on) startMusicMode(); else stopMusicMode(true); }
        // save a text / file to Downloads and open the share sheet (WhatsApp, mail, Drive...)
        @JavascriptInterface public String saveText(String name, String text) {
            try { return saveBytes(name, "text/plain", text.getBytes("UTF-8")); } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public String saveB64(String name, String mime, String b64) {
            try { return saveBytes(name, mime, android.util.Base64.decode(b64, android.util.Base64.DEFAULT)); } catch (Exception e) { return "error: " + e.getMessage(); }
        }
        // a number on the app icon + a quiet notification "N things in the agenda" (tap = opens the agenda)
        @JavascriptInterface public void setBadge(int n, String text) {
            try {
                android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (n <= 0) { nm.cancel(778900); return; }
                if (Build.VERSION.SDK_INT >= 26) { android.app.NotificationChannel ch = new android.app.NotificationChannel("eli_badge", "סדר יום – מספר על האייקון", android.app.NotificationManager.IMPORTANCE_LOW);
                    ch.setShowBadge(true); nm.createNotificationChannel(ch); }
                Intent op = new Intent(MainActivity.this, MainActivity.class); op.setAction("eli.agenda"); op.putExtra("reminder", "☀️ סדר יום");
                op.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                PendingIntent pi = PendingIntent.getActivity(MainActivity.this, 778900, op, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(MainActivity.this, "eli_badge") : new android.app.Notification.Builder(MainActivity.this);
                b.setSmallIcon(android.R.drawable.ic_menu_agenda).setContentTitle("☀️ סדר יום").setContentText(text).setNumber(n).setContentIntent(pi).setOnlyAlertOnce(true).setAutoCancel(true);
                if (Build.VERSION.SDK_INT >= 26) b.setBadgeIconType(android.app.Notification.BADGE_ICON_SMALL);
                nm.notify(778900, b.build());
            } catch (Exception e) {}
        }
        // open a site (e.g. the college personal area) in its own window inside Eliezer
        @JavascriptInterface public String openSite(String url, String title) {
            try { Intent i = new Intent(MainActivity.this, SiteActivity.class); i.putExtra("url", url); i.putExtra("title", title); startActivity(i); return "ok"; }
            catch (Exception e) { return "error: " + e.getMessage(); }
        }
        @JavascriptInterface public void alive() { lastPing = System.currentTimeMillis(); }
        @JavascriptInterface public boolean handsOn() { return RobiAccess.on(); }
        @JavascriptInterface public String handsInfo() { return RobiAccess.lastInfo; }
        // bluetooth / hotspot / wifi / airplane / flashlight
        @JavascriptInterface public String setting(String what, boolean on) {
            if ("flashlight".equals(what)) {
                try {
                    android.hardware.camera2.CameraManager cm = (android.hardware.camera2.CameraManager) getSystemService(CAMERA_SERVICE);
                    for (String id : cm.getCameraIdList()) {
                        Boolean fl = cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                        if (fl != null && fl) { cm.setTorchMode(id, on); return "done"; }
                    }
                    return "no-flash";
                } catch (Exception e) { return "error: " + e.getMessage(); }
            }
            if (!RobiAccess.on()) return "no-hands";
            String[] words =
                "bluetooth".equals(what) ? new String[]{"בלוטות", "bluetooth"} :
                "hotspot".equals(what) ? new String[]{"נקודה חמה", "נקודת גישה", "hotspot", "נקודה ניידת"} :
                "wifi".equals(what) ? new String[]{"wi-fi", "wifi", "וויפיי", "ויי-פיי", "רשת אינטרנט", "internet"} :
                "airplane".equals(what) ? new String[]{"מצב טיסה", "airplane", "flight"} : new String[]{what};
            final String[] fw = words; final boolean fon = on;
            RobiAccess.fallback = "hotspot".equals(what) ? new Runnable() { public void run() {
                try {
                    Intent i = new Intent(); i.setClassName("com.android.settings", "com.android.settings.TetherSettings");
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i);
                } catch (Exception e) {
                    try { Intent i = new Intent("android.settings.WIRELESS_SETTINGS"); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); } catch (Exception e2) {}
                }
                RobiAccess.switchOnScreen(fw, fon); comeBack(9000);
            }} : null;
            RobiAccess.tile(words, on);
            return "trying";
        }
        @JavascriptInterface public void openHandsSettings() {
            try { Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); } catch (Exception e) {}
        }
        // WhatsApp: open the chat with the message, and (if Robi has "hands") press send, then come back
        @JavascriptInterface public String whatsappSend(String number, String text) {
            String r = whatsapp(number, text);
            if (!"ok".equals(r) || !RobiAccess.on()) return r.equals("ok") ? "opened" : r;
            RobiAccess.whatsappSend(new Runnable() { public void run() { comeBack(4000); } });
            return "sent";
        }
        @JavascriptInterface public String bluetoothOn() {
            openBluetooth();
            if (!RobiAccess.on()) return "opened";
            RobiAccess.bluetoothOn(); comeBack(9000);
            return "on";
        }
        @JavascriptInterface public String searchInApp(String app, String query) {
            String got = openApp(app);
            if (got.length() == 0) return "no-app";
            if (!RobiAccess.on()) return "opened";
            RobiAccess.searchAndPlay(query);
            return "searching";
        }
        @JavascriptInterface public String openHotspot() {
            try { startActivity(new Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "ok"; }
            catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return "ok"; } catch (Exception x) { return "err"; } }
        }
        @JavascriptInterface public String askBluetooth() {
            try { startActivity(new Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)); return "ok"; } catch (Exception e) { openBluetooth(); return "opened"; }
        }
        @JavascriptInterface public void openBluetooth() {
            try { Intent i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); } catch (Exception e) {}
        }
        // ---- 🎧 the Bluetooth earpiece ----
        @JavascriptInterface public String earStatus() {
            try {
                Context c = MainActivity.this; android.content.SharedPreferences s = EarService.sp(c);
                org.json.JSONArray l = new org.json.JSONArray(); android.bluetooth.BluetoothAdapter a = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
                if (a != null && EarService.perm(c)) for (android.bluetooth.BluetoothDevice d : a.getBondedDevices())
                    l.put(new org.json.JSONObject().put("a", d.getAddress()).put("n", String.valueOf(d.getName()))
                        .put("s", d.getBluetoothClass() != null && d.getBluetoothClass().getMajorDeviceClass() == android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO));
                return new org.json.JSONObject().put("perm", EarService.perm(c)).put("bt", a != null && a.isEnabled()).put("list", l).put("addr", s.getString("addr", ""))
                    .put("hello", s.getBoolean("hello", true)).put("call", s.getBoolean("call", true)).put("gone", s.getBoolean("gone", true))
                    .put("up", EarService.isUp(c)).put("bat", EarService.battery(c)).put("info", s.getString("info", "")).toString();
            } catch (Exception e) { return "{}"; }
        }
        @JavascriptInterface public String earSet(String json) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(json); Context c = MainActivity.this;
                boolean other = !o.optString("addr").equals(EarService.sp(c).getString("addr", ""));
                EarService.sp(c).edit().putString("addr", o.optString("addr")).putString("name", o.optString("name")).putBoolean("hello", o.optBoolean("hello")).putBoolean("call", o.optBoolean("call")).putBoolean("gone", o.optBoolean("gone")).apply();
                if (other) stopService(new Intent(c, EarService.class));
                new Handler(Looper.getMainLooper()).postDelayed(() -> EarService.check(c), 800);
                return "ok";
            } catch (Exception e) { return "err " + e.getMessage(); }
        }
        @JavascriptInterface public void earTest(String what) { EarService.go(MainActivity.this, "TEST_" + what); }
        @JavascriptInterface public void earAskPerm() { if (Build.VERSION.SDK_INT >= 31) runOnUiThread(() -> requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 1)); }
        @JavascriptInterface public String perms() {
            String[] all = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CONTACTS, Manifest.permission.RECEIVE_SMS, "android.permission.POST_NOTIFICATIONS", Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS};
            StringBuilder sb = new StringBuilder();
            for (String pm : all) sb.append(pm.substring(pm.lastIndexOf('.') + 1)).append(Build.VERSION.SDK_INT < 23 || checkSelfPermission(pm) == PackageManager.PERMISSION_GRANTED ? "✓ " : "✗ ");
            return sb.toString();
        }
    }
    void comeBack(long ms) {
        RobiAccess.h.postDelayed(new Runnable() { public void run() {
            try { Intent i = new Intent(MainActivity.this, MainActivity.class); i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i); } catch (Exception e) {}
        }}, ms);
    }
    static String norm(String x) { return x == null ? "" : x.toLowerCase().replaceAll("[^a-z0-9\u0590-\u05ff]", ""); }

    String q(String x) { return "'" + (x == null ? "" : x.replace("\\", "").replace("'", "").replace("\n", " ")) + "'"; }
    static boolean isAgendaIcon(Intent i) {
        try { return i != null && i.getComponent() != null && i.getComponent().getClassName().endsWith("AgendaIcon"); } catch (Exception e) { return false; }
    }
    // ---------- music mode ----------
    boolean musicOn = false; int quietTicks = 0, prevMode = AudioManager.MODE_NORMAL; boolean prevSco = false;
    final Handler mh = new Handler(Looper.getMainLooper());
    final Runnable musicGuard = new Runnable() { public void run() {
        if (!musicOn) return;
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try { if (am.getMode() != AudioManager.MODE_NORMAL || am.isBluetoothScoOn()) leaveCallMode(am); } catch (Exception e) {}
        quietTicks = am.isMusicActive() ? 0 : quietTicks + 1;
        if (quietTicks >= 5) { stopMusicMode(true); return; }       // ~10 seconds without music – the song is over
        mh.postDelayed(this, 2000);
    } };
    void leaveCallMode(AudioManager am) {
        try { if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice(); } catch (Exception e) {}
        try { am.stopBluetoothSco(); am.setBluetoothScoOn(false); } catch (Exception e) {}
        try { am.setMode(AudioManager.MODE_NORMAL); } catch (Exception e) {}
    }
    void startMusicMode() {
        runOnUiThread(new Runnable() { public void run() {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (!musicOn) { prevMode = am.getMode(); prevSco = am.isBluetoothScoOn(); }
            musicOn = true; quietTicks = -3;                    // a few seconds' grace until the song really starts
            leaveCallMode(am);
            mh.removeCallbacks(musicGuard); mh.postDelayed(musicGuard, 2000);
            js("window.onMusicMode && window.onMusicMode(true)");
        } });
    }
    void stopMusicMode(final boolean restore) {
        runOnUiThread(new Runnable() { public void run() {
            if (!musicOn) return; musicOn = false; mh.removeCallbacks(musicGuard);
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (restore && prevMode == AudioManager.MODE_IN_COMMUNICATION) {
                try { am.setMode(AudioManager.MODE_IN_COMMUNICATION); if (prevSco) { am.startBluetoothSco(); am.setBluetoothScoOn(true); } } catch (Exception e) {}
            }
            js("window.onMusicMode && window.onMusicMode(false)");
        } });
    }
    // ---------- save a file to Downloads + share ----------
    String saveBytes(String name, String mime, byte[] data) throws Exception {
        Uri uri;
        if (Build.VERSION.SDK_INT >= 29) {
            android.content.ContentValues v = new android.content.ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/אליעזר");
            uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return "error: no uri";
            java.io.OutputStream o = getContentResolver().openOutputStream(uri); o.write(data); o.close();
        } else {
            java.io.File d = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "אליעזר"); d.mkdirs();
            java.io.File f = new java.io.File(d, name); java.io.FileOutputStream o = new java.io.FileOutputStream(f); o.write(data); o.close();
            return "saved";
        }
        final Uri u = uri; final String mt = mime;
        runOnUiThread(new Runnable() { public void run() {
            try { Intent sh = new Intent(Intent.ACTION_SEND); sh.setType(mt); sh.putExtra(Intent.EXTRA_STREAM, u); sh.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent ch = Intent.createChooser(sh, "לשלוח את הקובץ ל..."); ch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION); startActivity(ch); } catch (Exception e) {}
        } });
        return "ok";
    }
    void js(final String code) { runOnUiThread(new Runnable() { public void run() { if (web != null) web.evaluateJavascript(code, null); } }); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);   // always take the newest robot version
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                // the page's engine crashed (white screen) – start Robi again
                try { recreate(); } catch (Exception e) {}
                return true;
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r != null && r.isForMainFrame()) v.postDelayed(new Runnable() { public void run() { if (web != null) web.reload(); } }, 4000);
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap fav) { pageReady = false; loadStart = System.currentTimeMillis(); }
            @Override
            public void onPageFinished(WebView v, String url) {
                lastPing = System.currentTimeMillis();
                pageReady = true;
                if (pendingShare != null) { final String c2 = pendingShare; pendingShare = null; v.postDelayed(new Runnable() { public void run() { js(c2); } }, 6000); }
                if (pendingReminder != null) { final String r = pendingReminder; pendingReminder = null;
                    v.postDelayed(new Runnable() { public void run() { js(r.startsWith("☀️") ? "window.__wantAgenda=1; window.openAgendaSure && window.openAgendaSure(0)" : "window.onReminder && window.onReminder(" + q(r) + ")"); } }, r.startsWith("☀️") ? 2500 : 8000); }
                // built-in keys (from the GitHub secret GEMINI_KEYS)
                String k = BuildConfig.GEMINI_KEYS.replace("\\", "").replace("'", "").replace("\"", "").trim().replaceAll("[\\s;|]+", ",");   // keys may be separated by commas, spaces or new lines
                if (k.length() > 0) {
                    // add every built-in key the robot doesn't have yet (keeps keys the person added)
                    v.evaluateJavascript("(function(){try{var a=[];try{a=JSON.parse(localStorage.getItem('gkeys')||'[]')||[];}catch(e){}" +
                        "var n='" + k + "'.split(',').map(function(x){return x.trim();}).filter(Boolean),add=0;" +
                        "n.forEach(function(x){if(a.indexOf(x)<0){a.push(x);add++;}});" +
                        "if(add){localStorage.setItem('gkeys',JSON.stringify(a));location.reload();}}catch(e){}})();", null);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                fileCb = cb;
                try { startActivityForResult(p.createIntent(), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
            @Override
            public void onPermissionRequest(final PermissionRequest r) {
                runOnUiThread(new Runnable() { public void run() { r.grant(r.getResources()); } });
            }
            // the page asks where the phone is (weather by the real location)
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback cb) {
                boolean ok = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                cb.invoke(origin, ok, ok);
            }
        });
        web.getSettings().setGeolocationEnabled(true);
        String[] need = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS,
            Manifest.permission.RECEIVE_SMS, "android.permission.POST_NOTIFICATIONS",
            Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, "android.permission.WRITE_CALL_LOG",
            Build.VERSION.SDK_INT >= 31 ? "android.permission.BLUETOOTH_CONNECT" : Manifest.permission.ACCESS_COARSE_LOCATION,
            Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE};
        if (Build.VERSION.SDK_INT >= 23) {
            java.util.ArrayList<String> miss = new java.util.ArrayList<>();
            for (String pm : need) if (checkSelfPermission(pm) != PackageManager.PERMISSION_GRANTED) miss.add(pm);
            if (!miss.isEmpty()) requestPermissions(miss.toArray(new String[0]), 1);
        }
        ProfileGuard.healCallMute(this);
        try { registerReceiver(callRx, new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)); } catch (Exception e) {}
        try { registerReceiver(smsRx, new IntentFilter("android.provider.Telephony.SMS_RECEIVED")); } catch (Exception e) {}
        ReminderReceiver.makeChannel(this);
        takeShare(getIntent());
        String rem = getIntent() != null ? getIntent().getStringExtra("reminder") : null;
        if (isAgendaIcon(getIntent())) rem = "☀️ סדר יום";
        if (rem != null) pendingReminder = rem;
        if (getIntent() != null && getIntent().getStringExtra("park") != null) { overLock(); js2Later("window.parkAsk && parkAsk(" + q(getIntent().getStringExtra("park")) + ")"); }
        if (getIntent() != null && getIntent().getStringExtra("place") != null) js2Later("window.placeHere && placeHere(" + q(getIntent().getStringExtra("place")) + ")");   // "save this place", from the settings of משמרת הקודש
        if (getIntent() != null && "1".equals(getIntent().getStringExtra("drive"))) { overLock(); js2Later("window.driveMode && driveMode()"); }
        web.addJavascriptInterface(new Bridge(), "RobiPhone");
        loadStart = System.currentTimeMillis();
        web.loadUrl(URL + "?t=" + System.currentTimeMillis());
        dog.postDelayed(dogRun, 20000);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {           // several files chosen at once
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    out = new Uri[]{ data.getData() };
                }
            }
            fileCb.onReceiveValue(out);
            fileCb = null;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] res) {
        web.reload();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (Updater.onResult(this, i)) { int st = i.getIntExtra(android.content.pm.PackageInstaller.EXTRA_STATUS, -999); if (st != android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION && st != 0) js("window.onUpdate && window.onUpdate('fail', " + st + ")"); return; }
        takeShare(i);
        String rem = i.getStringExtra("reminder");
        if (isAgendaIcon(i)) rem = "☀️ סדר יום";
        if (rem != null && rem.startsWith("☀️")) js("window.__wantAgenda=1; window.openAgendaSure && window.openAgendaSure(0)");
        else if (rem != null) js("window.onReminder && window.onReminder(" + q(rem) + ")");
        if (i.getStringExtra("park") != null) { overLock(); js("window.parkAsk && parkAsk(" + q(i.getStringExtra("park")) + ")"); }
        if (i.getStringExtra("place") != null) js("window.placeHere && placeHere(" + q(i.getStringExtra("place")) + ")");
        if ("1".equals(i.getStringExtra("drive"))) { overLock(); js("window.driveMode && driveMode()"); }
    }
    // run a bit of JS after the page had time to load (cold start from a notification)
    void js2Later(final String code) { new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> js(code), 6000); }

    @Override
    protected void onPause() { super.onPause(); inFront = false; }

    @Override
    protected void onResume() {
        try {   // 🔁 make sure the smart profile is watching (after an update or restart it may have stopped)
            android.content.SharedPreferences ps = ProfileGuard.sp(this);
            if (ProfileGuard.watching(this)) {
                Intent pg = new Intent(this, ProfileGuard.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(pg); else startService(pg);
            }
        } catch (Exception e) {}
        EarService.check(this);
        super.onResume(); inFront = true;
        if (lastPing > 0) lastPing = Math.max(lastPing, System.currentTimeMillis() - 30000);   // give the page a moment to wake up

    }

    @Override
    protected void onDestroy() {
        wakeStop();
        dog.removeCallbacks(dogRun);
        try { unregisterReceiver(callRx); } catch (Exception e) {}
        try { unregisterReceiver(smsRx); } catch (Exception e) {}
        muteRing(false);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    // ---------- 👂 wake word "אליעזר" with Android's speech recognizer (restarts itself) ----------
    boolean wakeOn = false; volatile long wakeAsked = 0;
    android.speech.SpeechRecognizer rec;
    final Handler wakeH = new Handler(Looper.getMainLooper());
    void wakeStart() {
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) return;
        wakeOn = true;
        if (rec == null) {
            rec = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            rec.setRecognitionListener(new android.speech.RecognitionListener() {
                public void onResults(Bundle b) { heard(b); again(300); }
                public void onPartialResults(Bundle b) {}
                public void onError(int e) { again(e == android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 1500 : 400); }
                public void onReadyForSpeech(Bundle b) {} public void onBeginningOfSpeech() {} public void onRmsChanged(float r) {}
                public void onBufferReceived(byte[] b) {} public void onEndOfSpeech() {} public void onEvent(int t, Bundle b) {}
            });
        }
        listen();
    }
    void listen() {
        if (!wakeOn || rec == null) return;
        if (System.currentTimeMillis() - wakeAsked > 180_000) { wakeStop(); return; }   // the page was reloaded or sleeps and forgot us – stop (each start makes a beep)
        try {
            Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "he-IL");
            i.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            i.putExtra("android.speech.extra.DICTATION_MODE", true);
            rec.startListening(i);
        } catch (Exception e) { again(2000); }
    }
    void again(long ms) { wakeH.removeCallbacksAndMessages(null); if (wakeOn) wakeH.postDelayed(() -> { try { rec.cancel(); } catch (Exception e) {} listen(); }, ms); }
    void heard(Bundle b) {
        java.util.ArrayList<String> r = b == null ? null : b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
        if (r == null) return;
        for (String t : r) {
            String x = t == null ? "" : t;
            int k = -1; for (String w : new String[]{"אליעזר", "אלי עזר", "אליעזרי"}) { k = x.indexOf(w); if (k >= 0) { x = x.substring(k + w.length()).trim(); break; } }
            if (k >= 0) { js("window.onWake && window.onWake(" + q(x) + ")"); return; }
        }
    }
    void wakeStop() { wakeOn = false; wakeH.removeCallbacksAndMessages(null); try { if (rec != null) { rec.cancel(); rec.destroy(); } } catch (Exception e) {} rec = null; }
}
