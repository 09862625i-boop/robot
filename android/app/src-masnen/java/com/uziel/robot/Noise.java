package com.uziel.robot;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 🔎 who makes the noise: remembers (only in memory) which app sent a notification and which kind of sound was played. */
class Noise {
    private static final ArrayDeque<String[]> LOG = new ArrayDeque<>();   // time, what
    private static String front = "";
    private static AudioManager.AudioPlaybackCallback cb;
    private static int before = 0;

    static synchronized void add(String what) {
        LOG.addFirst(new String[]{new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()), what});
        while (LOG.size() > 120) LOG.removeLast();
    }
    static void front(String app) { front = app; }

    static void listen(Context c) {
        if (Build.VERSION.SDK_INT < 26 || cb != null) return;
        cb = new AudioManager.AudioPlaybackCallback() {
            @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> l) {
                if (l.size() > before) {
                    int u = l.get(l.size() - 1).getAudioAttributes().getUsage();
                    String k = u == AudioAttributes.USAGE_NOTIFICATION || u >= 7 && u <= 10 ? "צליל של התראה" : u == AudioAttributes.USAGE_ALARM ? "שעון מעורר" : u == AudioAttributes.USAGE_NOTIFICATION_RINGTONE ? "צלצול"
                        : u == AudioAttributes.USAGE_ASSISTANCE_SONIFICATION ? "צליל של המערכת (לחיצה, נעילה, האזנה)" : u == AudioAttributes.USAGE_MEDIA || u == AudioAttributes.USAGE_UNKNOWN ? "צליל מאפליקציה" : "צליל מסוג " + u;
                    add("🔊 " + k + (front.isEmpty() ? "" : " · על המסך: " + front));
                }
                before = l.size();
            }
        };
        try { ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).registerAudioPlaybackCallback(cb, null); } catch (Exception e) { cb = null; }
    }
    static void stop(Context c) {
        if (Build.VERSION.SDK_INT >= 26 && cb != null) try { ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).unregisterAudioPlaybackCallback(cb); } catch (Exception ignored) {}
        cb = null;
    }
    static synchronized String report() {
        if (LOG.isEmpty()) return "עוד לא נקלט כלום.\n\nהשאר את הטלפון דולק דקה או שתיים, חכה שהצליל יישמע כמה פעמים, ופתח שוב.";
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String[] x : LOG) n.put(x[1], (n.containsKey(x[1]) ? n.get(x[1]) : 0) + 1);
        StringBuilder b = new StringBuilder("כמה פעמים כל אחד:\n");
        for (Map.Entry<String, Integer> e : n.entrySet()) b.append(e.getValue()).append(" × ").append(e.getKey()).append("\n");
        b.append("\nהאחרונים:\n"); int i = 0;
        for (String[] x : LOG) { if (i++ == 25) break; b.append(x[0]).append(" – ").append(x[1]).append("\n"); }
        return b.toString();
    }
}
