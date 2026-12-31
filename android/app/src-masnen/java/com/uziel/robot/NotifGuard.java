package com.uziel.robot;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Two things: notifications of blocked apps disappear at once, and WhatsApp calls (in and out) are hung up by themselves.
 * Nothing that is read here is sent anywhere. Only who called during the synagogue is kept, until it is shown to him on the way out.
 */
public class NotifGuard extends NotificationListenerService {
    private static final String[] NO = {"דחייה", "דחיה", "דחה", "דחיית", "לדחות", "ניתוק", "נתק", "לנתק", "סיום", "סיים", "התעלמות", "התעלם", "decline", "reject", "hang up", "end call", "dismiss", "ignore"};
    private static final String[] YES = {"מענה", "ענה", "לענות", "קבל", "הצטרפ", "answer", "accept", "join"};

    private static NotifGuard me;
    private final Handler h = new Handler(Looper.getMainLooper());
    private volatile Set<String> blocked = new java.util.HashSet<>();
    private final Map<String, Long> hung = new HashMap<>();
    private long logged;
    private final Runnable sweep = this::sweep;
    private final SharedPreferences.OnSharedPreferenceChangeListener watch = (p, k) -> { if ("blocked".equals(k) || "until".equals(k) || "hideNotifs".equals(k) || "wa_calls".equals(k) || "parts".equals(k) || "wa_hide".equals(k) || "waOpen".equals(k)) refresh(); };

    // ---- settings ----
    static boolean hide(Context c) { return Prefs.sp(c).getBoolean("hideNotifs", true); }
    static boolean noCalls(Context c) { return Prefs.sp(c).getBoolean("wa_calls", true); }
    static ComponentName name(Context c) { return new ComponentName(c, NotifGuard.class); }
    /** the phone's permission to see notifications – without it neither of the two works */
    static boolean allowed(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (s != null) for (String x : s.split(":")) if (name(c).equals(ComponentName.unflattenFromString(x))) return true;
        return false;
    }
    // ---- 🕍 synagogue: silence of our own, also when Eliezer has no permission to silence ----
    /** can we silence the phone? (whoever may see the notifications may also turn on "do not disturb") */
    static boolean canQuiet(Context c) {
        try { return ((android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).isNotificationPolicyAccessGranted(); } catch (Exception e) { return false; }
    }
    /** called again and again while he is inside: only the alarm clock may sound. Gives back only what it turned on itself. */
    static void quiet(Context c, boolean on) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            SharedPreferences p = Prefs.sp(c);
            boolean mine = p.getBoolean("quietMine", false);
            if (on && canQuiet(c)) {
                int f = nm.getCurrentInterruptionFilter();
                if (f != android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS && f != android.app.NotificationManager.INTERRUPTION_FILTER_NONE) {
                    if (!mine) p.edit().putBoolean("quietMine", true).putInt("quietWas", f).commit();
                    nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS);
                }
            } else if (!on && mine) {
                p.edit().putBoolean("quietMine", false).apply();
                if (canQuiet(c) && nm.getCurrentInterruptionFilter() == android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS) {
                    int was = p.getInt("quietWas", 1);
                    nm.setInterruptionFilter(was == android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY ? was : android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
                }
            }
        } catch (Exception ignored) {}
        // second lock: no sound and no vibration of calls and messages. It ends by itself if we stop working
        NotifGuard g = me;
        if (g != null) try {
            int want = on ? HINT_HOST_DISABLE_EFFECTS : 0;
            if ((g.getCurrentListenerHints() & HINT_HOST_DISABLE_EFFECTS) != want) { g.requestListenerHints(want); if (on) g.h.post(g.sweep); }
        } catch (Exception ignored) {}
    }
    // ---- who called meanwhile: the phone itself writes a declined call as "declined" and says nothing about it ----
    /** the caller, as the phone app wrote him (a name or a number) */
    static String caller(Notification n) {
        Bundle x = n.extras; if (x == null) return "";
        if (Build.VERSION.SDK_INT >= 28) try { android.app.Person p = x.getParcelable("android.callPerson"); if (p != null && p.getName() != null && p.getName().length() > 0) return p.getName().toString().trim(); } catch (Exception ignored) {}
        for (String k : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT}) {
            CharSequence v = x.getCharSequence(k); if (v == null) continue;
            String s = v.toString().trim(), l = s.toLowerCase();
            if (s.isEmpty() || l.contains("incoming") || l.contains("call from") || s.contains("נכנסת") || s.contains("שיחה מ")) continue;
            return s;
        }
        return "";
    }
    private static boolean named(String s) { for (char x : s.toCharArray()) if (Character.isLetter(x)) return true; return false; }
    static void keepCall(Context c, Notification n) {
        String who = caller(n).replace('\n', ' ').replace('\t', ' '); long now = System.currentTimeMillis();
        SharedPreferences p = Prefs.sp(c); String s = p.getString("shulMissed", "");
        String[] a = s.isEmpty() ? new String[0] : s.split("\n");
        if (a.length > 0) {      // the same ringing is reported several times
            String[] l = a[a.length - 1].split("\t", 2);
            String was = l.length > 1 ? l[1] : "";
            if (now - Long.parseLong(l[0]) < 6000 && (was.equals(who) || !named(was) || !named(who))) {
                // first only the number is known, and a moment later the name from the contacts
                boolean better = was.isEmpty() ? !who.isEmpty() : !named(was) && named(who);
                if (better) s = s.substring(0, Math.max(0, s.lastIndexOf('\n')));
                else if (was.equals(who) || who.isEmpty() || named(was)) return;
            }
        }
        if (a.length >= 30) s = s.substring(s.indexOf('\n') + 1);
        p.edit().putString("shulMissed", (s.isEmpty() ? "" : s + "\n") + now + "\t" + who).apply();
    }
    /** outside the synagogue screen: one message with everybody who called */
    static void tellMissed(Context c) {
        try {
            SharedPreferences p = Prefs.sp(c); String s = p.getString("shulMissed", "");
            if (s.isEmpty() || "shul".equals(Shul.mode(c))) return;
            p.edit().putString("shulMissed", "").apply();
            Notification.InboxStyle st = new Notification.InboxStyle(); String first = ""; int k = 0;
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US);
            for (String x : s.split("\n")) {
                String[] l = x.split("\t", 2); String who = l.length > 1 && !l[1].isEmpty() ? l[1] : "מספר לא ידוע";
                String line = f.format(new java.util.Date(Long.parseLong(l[0]))) + "  \u2068" + who + "\u2069"; st.addLine(line); if (k++ == 0) first = line;
            }
            android.app.NotificationManager nm = (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) { nm.createNotificationChannel(new android.app.NotificationChannel("missed", "מי התקשר בזמן בית כנסת", android.app.NotificationManager.IMPORTANCE_DEFAULT)); b = new Notification.Builder(c, "missed"); }
            else b = new Notification.Builder(c);
            android.content.Intent log = new android.content.Intent(android.content.Intent.ACTION_VIEW).setType("vnd.android.cursor.dir/calls").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            nm.notify((int) (System.currentTimeMillis() / 1000 % 1000000) + 1000, b.setSmallIcon(android.R.drawable.stat_notify_missed_call)
                .setContentTitle(k == 1 ? "📞 שיחה שלא נענתה" : "📞 " + k + " שיחות שלא נענו").setContentText(k == 1 ? first : first + " ועוד " + (k - 1)).setStyle(st)
                .setContentIntent(PendingIntent.getActivity(c, 41, log, PendingIntent.FLAG_IMMUTABLE)).setGroup("missed").setAutoCancel(true).build());
        } catch (Exception ignored) {}
    }
    static boolean shulCalls(Context c) { return Prefs.sp(c).getBoolean("shulCalls", true); }

    static void wake(Context c) { if (me == null && allowed(c)) try { requestRebind(name(c)); } catch (Exception ignored) {} }

    @Override public void onListenerConnected() {
        me = this;
        quiet(this, Shul.active(this));
        Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(watch);
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(watch);
        refresh();
    }
    @Override public void onListenerDisconnected() { me = null; h.removeCallbacksAndMessages(null); try { Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(watch); } catch (Exception ignored) {} }

    private void refresh() {
        blocked = Prefs.blocked(this);
        h.removeCallbacks(sweep);
        h.post(sweep);
        long left = Prefs.unlockedUntil(this) - System.currentTimeMillis();
        if (left > 0) h.postDelayed(sweep, left + 500);   // the half hour ended – clear what arrived meanwhile
    }
    private void sweep() {
        try { StatusBarNotification[] all = getActiveNotifications(); if (all != null) for (StatusBarNotification n : all) look(n); } catch (Exception ignored) {}
    }

    @Override public void onNotificationPosted(StatusBarNotification n) { if (n != null) look(n); }

    static boolean whatsapp(String pkg) { return "com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg); }

    private void look(StatusBarNotification n) {
        String pkg = n.getPackageName();
        if ("shul".equals(Shul.mode(this)) && shulCalls(this)) {      // in the synagogue a call that rings is declined; one that is already going on is left alone
            PendingIntent no = incoming(n.getNotification());
            if (no != null) { if (Prefs.phoneApps(this).contains(pkg)) keepCall(this, n.getNotification()); hang(n, no, 0, true); return; }
        }
        boolean closed = blocked.contains(pkg) && !Prefs.isUnlocked(this);
        // WhatsApp calls stay blocked also during the open half hour; they are allowed only with the switch in the settings
        boolean hidden = HideWa.closed(this, pkg);
        if (hidden || (whatsapp(pkg) && noCalls(this)) || Parts.on(this, pkg, "calls") || closed) {
            PendingIntent end = hangUp(n.getNotification());
            if (end != null) { hang(n, end, 0, false); return; }
        }
        if (hidden || (closed && hide(this)) || (!Prefs.isUnlocked(this) && !Prefs.phoneApps(this).contains(pkg) && Parts.on(this, pkg, "notifs"))) remove(n);
    }

    private void remove(StatusBarNotification n) {
        try {
            if (n.isClearable()) cancelNotification(n.getKey());
            else if (Build.VERSION.SDK_INT >= 26) snoozeNotification(n.getKey(), 60 * 60_000L);   // a fixed one cannot be deleted, only put away
        } catch (Exception ignored) {}
    }

    private void hang(final StatusBarNotification n, PendingIntent end, final int tries, final boolean ringing) {
        long now = System.currentTimeMillis();
        Long last = hung.get(n.getKey());
        if (tries == 0 && last != null && now - last < 700) return;
        hung.put(n.getKey(), now);
        send(end);
        if (now - logged > 20_000) { logged = now; Prefs.log(this, "📵 נותקה שיחת " + (whatsapp(n.getPackageName()) ? "וואטסאפ" : Prefs.phoneApps(this).contains(n.getPackageName()) ? "טלפון בבית כנסת" : "אינטרנט")); }
        // still there after a moment? once more
        if (tries < 4) h.postDelayed(() -> {
            try { for (StatusBarNotification x : getActiveNotifications()) if (x.getKey().equals(n.getKey())) { PendingIntent e = ringing ? incoming(x.getNotification()) : hangUp(x.getNotification()); if (e != null) hang(x, e, tries + 1, ringing); } } catch (Exception ignored) {}
        }, 900);
    }

    private void send(PendingIntent p) {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                android.app.ActivityOptions o = android.app.ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                p.send(this, 0, null, null, null, null, o.toBundle());
            } else p.send();
        } catch (Exception ignored) {}
    }

    /** called when WhatsApp's call screen comes up */
    static void callScreen() { NotifGuard g = me; if (g != null) g.h.post(g.sweep); }

    /** The "decline" / "hang up" button of a call, or null when this is not a live call (a message, a missed call). Never the "answer" button. */
    static PendingIntent hangUp(Notification n) {
        if (n == null) return null;
        Bundle x = n.extras;
        if (x != null) for (String k : new String[]{"android.declineIntent", "android.hangUpIntent"}) {
            Object o = x.getParcelable(k);
            if (o instanceof PendingIntent) return (PendingIntent) o;
        }
        if (n.actions == null) return null;
        PendingIntent no = null, other = null; boolean yes = false;
        for (Notification.Action a : n.actions) {
            if (a == null || a.actionIntent == null) continue;
            String t = a.title == null ? "" : a.title.toString().trim().toLowerCase();
            if (has(t, NO)) { if (no == null) no = a.actionIntent; }
            else if (has(t, YES)) yes = true;
            else other = a.actionIntent;
        }
        boolean call = Notification.CATEGORY_CALL.equals(n.category);
        if (no != null && (call || yes)) return no;
        return call && yes && n.actions.length == 2 ? other : null;
    }
    /** the "decline" button only of a call that is ringing now (it also has an "answer" button) */
    static PendingIntent incoming(Notification n) {
        if (n == null) return null;
        if (n.extras != null && n.extras.getParcelable("android.declineIntent") instanceof PendingIntent && n.extras.getParcelable("android.answerIntent") != null) return n.extras.getParcelable("android.declineIntent");
        boolean yes = false;
        if (n.actions != null) for (Notification.Action a : n.actions) if (a != null && a.title != null && has(a.title.toString().trim().toLowerCase(), YES)) yes = true;
        return yes ? hangUp(n) : null;
    }
    static boolean has(String t, String[] words) { for (String w : words) if (t.startsWith(w)) return true; return false; }
    static String[] hangWords() { return NO; }
}
