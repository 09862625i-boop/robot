package com.uziel.robot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHeadset;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.telephony.TelephonyManager;
import java.io.File;
import java.util.Locale;

/**
 * 🎧 the Bluetooth earpiece. Runs only while the chosen earpiece is connected, and for 3 minutes after it disconnected:
 *  - says "אוזנייה דלוקה" in the ear once its sound is ready
 *  - says who is calling (contact name, or the number), up to 3 times while it rings; the phone vibrates
 *  - disconnected: the PHONE beeps 10 seconds in each of 3 minutes (nothing can be sent to a disconnected earpiece)
 */
public class EarService extends Service {
    static final String CH = "ear_on", CH_OFF = "ear_off";
    static final int ID = 91, ID_END = 92, FG_TYPE = 16;   // ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
    static volatile boolean connected = false;

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("ear", MODE_PRIVATE); }
    static boolean on(Context c) { return sp(c).getString("addr", "").length() > 0; }
    static boolean announcesCalls(Context c) { return connected && on(c) && sp(c).getBoolean("call", true); }
    static void info(Context c, String t) { sp(c).edit().putString("info", new java.text.SimpleDateFormat("d/M HH:mm", Locale.US).format(new java.util.Date()) + " " + t).apply(); }
    static boolean perm(Context c) { return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED; }
    static void go(Context c, String act) {
        Intent i = new Intent(c, EarService.class).setAction(act);
        try { if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); } catch (Throwable t) { info(c, "start " + act + ": " + t); }
    }
    /** after a restart / an update / opening Eliezer: if the earpiece is connected right now – go on watching it */
    static void check(Context c) { if (on(c) && !connected && isUp(c)) go(c, "CHECK"); }
    static BluetoothDevice dev(Context c) {
        try { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter(); return a == null || !a.isEnabled() || !perm(c) ? null : a.getRemoteDevice(sp(c).getString("addr", "")); } catch (Exception e) { return null; }
    }
    static boolean isUp(Context c) {
        BluetoothDevice d = dev(c); if (d == null) return false;
        try { return Boolean.TRUE.equals(BluetoothDevice.class.getMethod("isConnected").invoke(d)); } catch (Throwable t) { return false; }
    }
    static int battery(Context c) {
        BluetoothDevice d = dev(c); if (d == null) return -1;
        try { return (Integer) BluetoothDevice.class.getMethod("getBatteryLevel").invoke(d); } catch (Throwable t) { return -1; }
    }

    final Handler h = new Handler(Looper.getMainLooper());
    AudioManager am; TextToSpeech tts; int ttsState = 0;   // 0 = loading, 1 = ready, -1 = no Hebrew voice
    MediaPlayer mp; ToneGenerator tone; Vibrator vib; BluetoothHeadset hs; PowerManager.WakeLock wl;
    BroadcastReceiver rx; AudioFocusRequest focus;
    int oldVol = -1, sayNo = 0, calls = 0, downNo = 0; long lastHello = 0; boolean busyCall = false, ringing = false; String num = "";
    Runnable afterSay;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        wl = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "eliezer:ear"); wl.setReferenceCounted(false);
        final Handler h0 = new Handler(Looper.getMainLooper());   // not h: its waiting jobs are cleared on every connect / disconnect
        tts = new TextToSpeech(this, st -> h0.post(() -> {
            if (tts == null) return;
            if (st != TextToSpeech.SUCCESS || tts.setLanguage(new Locale("he", "IL")) < 0) { ttsState = -1; info(this, "אין בטלפון קול שמקריא עברית"); return; }
            ProfileGuard.maleVoice(tts);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { h.post(() -> play(id)); }
                @Override public void onError(String id) { h.post(() -> { info(EarService.this, "ההקראה נכשלה"); done(id); }); }
            });
            ttsState = 1;
        }));
        try { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null && perm(this)) a.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int p, BluetoothProfile x) { hs = (BluetoothHeadset) x; }
                @Override public void onServiceDisconnected(int p) { hs = null; }
            }, BluetoothProfile.HEADSET);
        } catch (Throwable t) {}
        rx = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
            if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(i.getAction())) { if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_OFF && connected) down(); }
            else phone(i.getStringExtra(TelephonyManager.EXTRA_STATE), i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER), i.hasExtra(TelephonyManager.EXTRA_INCOMING_NUMBER));
        } };
        IntentFilter f = new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED); f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        try { if (Build.VERSION.SDK_INT >= 33) registerReceiver(rx, f, Context.RECEIVER_EXPORTED); else registerReceiver(rx, f); } catch (Exception e) { info(this, "rx: " + e); }
    }

    @Override public int onStartCommand(Intent in, int fl, int id) {
        String a = in == null || in.getAction() == null ? "CHECK" : in.getAction();
        if (!fg(connected || "UP".equals(a) || a.startsWith("TEST") ? "🎧 האוזנייה מחוברת" : "🎧 אוזנייה", "", false)) { stopSelf(); return START_NOT_STICKY; }
        switch (a) {
            case "UP": up(true); break;
            case "DOWN": down(); break;
            case "STOP": quit(); break;
            case "TEST_UP": hello(0, true); break;
            case "TEST_CALL": buzz(new long[]{0, 600, 400, 600, 400, 600}, -1); say("שיחה נכנסת מאת ישראל ישראלי. זאת רק בדיקה", true, this::testEnd); break;
            case "TEST_DOWN": alarm("האוזנייה מנותקת. זאת רק בדיקה", true); h.postDelayed(this::testEnd, 11000); break;
            default: if (on(this) && isUp(this)) up(false); else if (!connected) { stopSelf(); return START_NOT_STICKY; }
        }
        return connected ? START_STICKY : START_NOT_STICKY;
    }
    void testEnd() { if (!connected && downNo == 0) quit(); }

    // ---------- connected ----------
    void up(boolean speak) {
        endDown(); connected = true;
        fg("🎧 האוזנייה מחוברת", "אליעזר יקריא בה מי מתקשר", false);
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(ID_END); } catch (Exception e) {}
        if (speak && sp(this).getBoolean("hello", true) && System.currentTimeMillis() - lastHello > 8000) { lastHello = System.currentTimeMillis(); wl.acquire(30000); h.postDelayed(() -> hello(0, false), 1500); }
    }
    // the Bluetooth link comes up a few seconds before the sound does – wait for the sound
    void hello(int n, boolean test) {
        if (!test && !connected || ringing || busyCall) return;
        if (out() == null && n < 12) { h.postDelayed(() -> hello(n + 1, test), 1000); return; }
        int b = battery(this);
        say("אוזנייה דלוקה" + (b > 0 && b <= 100 ? ". סוללה " + b + " אחוז" : ""), true, test ? this::testEnd : null);
    }

    // ---------- incoming call ----------
    void phone(String st, String n, boolean hasNum) {
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
            if (n != null && n.length() > 0) num = n;
            if (ringing || busyCall || !announcesCalls(this) || quiet()) return;
            ringing = true; calls = 0; stopSound();
            buzz(new long[]{0, 700, 500}, 0);
            h.postDelayed(this::sayCaller, 900);   // Android sends this twice; the number comes with the 2nd one
        } else {
            busyCall = TelephonyManager.EXTRA_STATE_OFFHOOK.equals(st); num = "";
            if (ringing) { ringing = false; stopSound(); try { vib.cancel(); } catch (Exception e) {} }
        }
    }
    void sayCaller() {
        if (!ringing || calls++ >= 3) return;
        String n = CallGuard.norm(num), who = n.isEmpty() ? "" : name(n);
        String t = n.isEmpty() ? "שיחה נכנסת ממספר חסוי" : who.length() > 0 ? "שיחה נכנסת מאת " + who : "שיחה נכנסת מהמספר " + digits(n);
        say(t, true, () -> h.postDelayed(this::sayCaller, 2500));
    }
    static String digits(String n) {   // "0 5 2, 1 2 3, 4 5 6 7"
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n.length(); i++) { b.append(n.charAt(i) == '+' ? "פלוס" : String.valueOf(n.charAt(i))); if (i < n.length() - 1) b.append(i == 2 || i == 5 ? ", " : " "); }
        return b.toString();
    }
    String name(String n) {
        try (Cursor c = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)), new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Throwable t) {}
        return "";
    }
    // synagogue / quiet hours / "do not disturb" → not a word
    boolean quiet() {
        try { if (!ProfileGuard.sp(this).getString("why", "").isEmpty()) return true;
            return ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL; } catch (Exception e) { return false; }
    }
    boolean airplane() { return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0; }

    // ---------- disconnected: 10 seconds in each of 3 minutes, on the phone ----------
    void down() {
        if (downNo > 0) return;
        boolean was = connected; connected = false; ringing = false; h.removeCallbacksAndMessages(null); oldVol = -1; stopSound(); try { vib.cancel(); } catch (Exception e) {}
        if (!on(this) || !sp(this).getBoolean("gone", true) || airplane()) { quit(); return; }   // airplane mode = Shabbat / sleeping: never beep
        downNo = 1; wl.acquire(4 * 60_000L);
        fg("🎧 האוזנייה התנתקה", "אתריע 3 דקות. כיבית אותה בכוונה? לחץ עצור", true);
        long t0 = 5000;   // a short drop that comes back by itself is not worth an alarm
        for (int k = 0; k < 3; k++) h.postDelayed(() -> alarm("האוזנייה מנותקת", false), t0 + k * 60_000L);
        h.postDelayed(this::end, t0 + 180_000L);
    }
    void end() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH_OFF) : new Notification.Builder(this);
            nm.notify(ID_END, b.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setAutoCancel(true).setContentTitle("🎧 האוזנייה מנותקת כבר 3 דקות").setContentText("אם היא עדיין דלוקה – כדאי לכבות אותה").build());
        } catch (Exception e) {}
        if (soundOk()) { say("האוזנייה מנותקת כבר שלוש דקות. אם היא דלוקה, כדאי לכבות אותה", false, this::quit); h.postDelayed(this::quit, 25000); } else quit();
    }
    void endDown() { if (downNo > 0) { downNo = 0; h.removeCallbacksAndMessages(null); stopSound(); try { vib.cancel(); } catch (Exception e) {} if (wl.isHeld()) wl.release(); } }
    boolean soundOk() { return !airplane() && !quiet() && am.getRingerMode() == AudioManager.RINGER_MODE_NORMAL && am.getMode() == AudioManager.MODE_NORMAL; }
    void alarm(String t, boolean test) {
        if (airplane()) { if (!test) quit(); return; }
        if (quiet() || am.getMode() != AudioManager.MODE_NORMAL) return;
        buzz(new long[]{0, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500, 500}, -1);   // 10 seconds
        if (am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return;   // the phone is on silent → only vibrate
        final long stop = android.os.SystemClock.uptimeMillis() + 10000;
        say(t, false, () -> beep(stop));
    }
    void beep(long stop) {
        if (android.os.SystemClock.uptimeMillis() > stop - 400 || ringing || connected && downNo > 0) { volBack(); return; }
        try { volUp(); if (tone == null) tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90); tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400); } catch (Exception e) {}
        h.postDelayed(() -> beep(stop), 1000);
    }

    // ---------- speaking ----------
    void say(String t, boolean ear, Runnable then) { say(t, ear, then, 0); }
    boolean toEar;
    void say(String t, boolean ear, Runnable then, int tries) {
        if (ttsState == 0 && tries < 25) { h.postDelayed(() -> say(t, ear, then, tries + 1), 300); return; }
        stopSound(); afterSay = then; toEar = ear;
        String id = "ear" + (++sayNo);
        if (ttsState != 1 || tts.synthesizeToFile(t, new Bundle(), file(id), id) != TextToSpeech.SUCCESS) { if (ttsState == 1) info(this, "ההקראה נכשלה"); done(id); }
    }
    File file(String id) { return new File(getCacheDir(), "ear" + (id.hashCode() & 1) + ".wav"); }
    boolean old(String id) { return !id.equals("ear" + sayNo); }
    void done(String id) { if (old(id)) return; volBack(); Runnable r = afterSay; afterSay = null; if (r != null) r.run(); }

    boolean scoOpen() { try { BluetoothDevice d = dev(this); return hs != null && d != null && hs.isAudioConnected(d); } catch (Throwable t) { return false; } }
    /** where the earpiece is, as a sound output. While it rings some earpieces open the "call" channel, and then only that one is heard. */
    AudioDeviceInfo out() {
        AudioDeviceInfo best = null; int score = 0; boolean sco = scoOpen();
        String addr = sp(this).getString("addr", ""), nm = sp(this).getString("name", "");
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType(), s = t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ? (sco ? 40 : 1) : t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ? 20 : t == 26 ? 15 : 0;   // 26 = TYPE_BLE_HEADSET
            if (s == 0) continue;
            if (nm.contentEquals(d.getProductName()) || Build.VERSION.SDK_INT >= 28 && addr.equalsIgnoreCase(d.getAddress())) s += 5;
            if (s > score) { score = s; best = d; }
        }
        return score < 15 ? null : best;   // only a closed "call" channel → not ready
    }
    void play(String id) {
        if (old(id)) return;
        AudioDeviceInfo o = toEar ? out() : null;
        if (toEar && o == null) { info(this, "האוזנייה לא מוכנה לקול"); done(id); return; }   // never say a caller's name out loud from the phone instead
        try {
            boolean sco = o != null && o.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO;
            // "navigation" and not "media": Android mutes media while the phone rings
            AudioAttributes at = new AudioAttributes.Builder().setUsage(sco ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            volUp();
            if (!ringing && Build.VERSION.SDK_INT >= 26) { focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(at).build(); am.requestAudioFocus(focus); }
            MediaPlayer m = mp = new MediaPlayer();
            m.setAudioAttributes(at); m.setDataSource(file(id).getPath());
            if (o != null && Build.VERSION.SDK_INT >= 28) m.setPreferredDevice(o);
            m.setOnCompletionListener(x -> { release(m); done(id); });
            m.setOnErrorListener((x, w, e) -> { info(this, "נגן: " + w + "/" + e); release(m); done(id); return true; });
            m.prepare(); m.start();
            final String what = (ringing ? "שיחה" : "הודעה") + (sco ? " · ערוץ שיחה" : o != null ? " · ערוץ מוזיקה" : " · רמקול");
            h.postDelayed(() -> { try { if (mp == m) { AudioDeviceInfo r = Build.VERSION.SDK_INT >= 28 ? m.getRoutedDevice() : null; info(this, what + " · יצא ל-" + (r == null ? "?" : r.getProductName() + "/" + r.getType())); } } catch (Exception e) {} }, 500);
        } catch (Exception e) { info(this, "נגן: " + e); if (mp != null) release(mp); done(id); }
    }
    void release(MediaPlayer m) { try { m.release(); } catch (Exception e) {} if (mp == m) mp = null; if (focus != null && Build.VERSION.SDK_INT >= 26) { am.abandonAudioFocusRequest(focus); focus = null; } }
    void stopSound() { sayNo++; afterSay = null; if (mp != null) release(mp); try { if (tts != null) tts.stop(); } catch (Exception e) {} if (tone != null) { tone.release(); tone = null; } volBack(); }
    void volUp() { try { int S = AudioManager.STREAM_MUSIC, v = am.getStreamVolume(S), w = am.getStreamMaxVolume(S) * 7 / 10; if (v < w) { if (oldVol < 0) oldVol = v; am.setStreamVolume(S, w, 0); } } catch (Exception e) {} }
    void volBack() { if (oldVol >= 0) { try { am.setStreamVolume(AudioManager.STREAM_MUSIC, oldVol, 0); } catch (Exception e) {} oldVol = -1; } }
    void buzz(long[] p, int rep) {
        try { AudioAttributes at = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build();
            if (Build.VERSION.SDK_INT >= 26) vib.vibrate(VibrationEffect.createWaveform(p, rep), at); else vib.vibrate(p, rep, at); } catch (Exception e) {}
    }

    // ---------- the fixed line at the top ----------
    boolean fg(String t, String x, boolean stop) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                nm.createNotificationChannel(new NotificationChannel(CH, "אוזנייה", NotificationManager.IMPORTANCE_LOW));
                NotificationChannel c2 = new NotificationChannel(CH_OFF, "אוזנייה – התנתקה", NotificationManager.IMPORTANCE_HIGH); c2.setSound(null, null); c2.enableVibration(false); nm.createNotificationChannel(c2);
            }
            int im = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, stop ? CH_OFF : CH) : new Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).setOngoing(true).setContentTitle(t).setContentText(x)
             .setContentIntent(PendingIntent.getActivity(this, 910, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), im));
            if (stop) b.addAction(new Notification.Action.Builder(null, "✋ עצור", PendingIntent.getService(this, 911, new Intent(this, EarService.class).setAction("STOP"), im)).build());
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, b.build(), FG_TYPE); else startForeground(ID, b.build());
            return true;
        } catch (Throwable e) { info(this, "fg: " + e); return false; }
    }
    void quit() { h.removeCallbacksAndMessages(null); stopSound(); try { vib.cancel(); } catch (Exception e) {} downNo = 0; if (connected && isUp(this)) return; connected = false; stopSelf(); }

    @Override public void onDestroy() {
        connected = false; h.removeCallbacksAndMessages(null); stopSound();
        try { unregisterReceiver(rx); } catch (Exception e) {}
        try { if (hs != null) BluetoothAdapter.getDefaultAdapter().closeProfileProxy(BluetoothProfile.HEADSET, hs); } catch (Exception e) {}
        if (tts != null) { tts.shutdown(); tts = null; }
        if (wl.isHeld()) wl.release();
        super.onDestroy();
    }
}
