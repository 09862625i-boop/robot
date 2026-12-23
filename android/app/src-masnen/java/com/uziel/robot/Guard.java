package com.uziel.robot;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Watches which app is on screen and sends blocked apps to the block screen. */
public class Guard extends AccessibilityService {
    // places from which the filter itself could be turned off or removed
    static final Set<String> SYSTEM_GUARDED = new HashSet<>(Arrays.asList(
        "com.android.settings", "com.samsung.android.settings", "com.android.packageinstaller",
        "com.google.android.packageinstaller", "com.samsung.android.packageinstaller",
        "com.google.android.permissioncontroller", "com.android.permissioncontroller"));

    private long lastCheck;
    private long lastWa;
    private String lastBlocked = "";
    private long lastBlockedAt;

    /** True when WhatsApp shows the Updates tab (status + channels). Uses the selected tab, not words in chats. */
    private boolean inUpdatesTab(AccessibilityNodeInfo root) {
        String[] tabs = {"עדכונים", "Updates"};
        for (String m : tabs) {
            List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(m);
            if (hits == null) continue;
            int exact = 0;
            for (AccessibilityNodeInfo n : hits) {
                CharSequence t = n.getText();
                if (t == null || !t.toString().trim().equals(m)) continue;
                exact++;
                if (n.isSelected()) return true;
                AccessibilityNodeInfo p = n.getParent();
                if (p != null && p.isSelected()) return true;
            }
            // the screen title "עדכונים" plus the tab "עדכונים" = the Updates tab is open
            if (exact >= 2) return true;
        }
        return false;
    }

    /** True for WhatsApp screens that show a status or a channel. */
    private static boolean statusOrChannelScreen(CharSequence cls) {
        if (cls == null) return false;
        String c = cls.toString().toLowerCase();
        return c.contains("statusplayback") || c.contains(".status.") || c.contains("newsletter");
    }

    private static Guard me;
    private Shul shul;
    /** the synagogue mode went on or off */
    static void shulChanged() { Guard g = me; if (g != null && g.shul != null) g.shul.check(); }
    @Override public boolean onUnbind(Intent i) { Noise.stop(this); if (curtain != null) curtain.hide(); try { Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(watch); } catch (Exception ignored) {} if (listening) { try { unregisterReceiver(added); } catch (Exception ignored) {} listening = false; } if (shul != null) shul.stop(); shul = null; me = null; return super.onUnbind(i); }

    @Override protected void onServiceConnected() {
        me = this;
        if (shul == null) shul = new Shul(this);
        shul.check();
        Noise.listen(this);
        if (curtain == null) curtain = new Curtain(this);
        Prefs.initDefaults(this); reload();
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(watch);
        new Thread(() -> ParochetView.picture(this)).start();
        if (!listening) try {
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            f.addDataScheme("package");
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(added, f, RECEIVER_NOT_EXPORTED); else registerReceiver(added, f);
            listening = true;
        } catch (Exception ignored) {}
        Prefs.initDefaults(this);
        DeviceOwner.apply(this);
        ProtectService.start(this);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (e.getEventType() == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
            boolean toast = !(e.getParcelableData() instanceof android.app.Notification);
            if (!pkg.equals(getPackageName())) Noise.add((toast ? "💬 הודעה קופצת מ" : "🔔 התראה מ") + appName(pkg));
            return;
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) Noise.front(appName(pkg));
        if (pkg.equals(getPackageName())) { if (curtain != null && String.valueOf(e.getClassName()).endsWith("BlockActivity")) curtain.lift(); return; }
        if (pkg.equals("com.android.systemui")) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && shul != null && !pkg.contains("inputmethod")) shul.seen(pkg);
        if (Prefs.isUnlocked(this)) return;

        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            String hit = tappedBlocked(e, pkg);          // a tap on the icon of a blocked app – stop it before it opens
            if (hit != null) block(hit);
            return;
        }
        if (blockedSet.contains(pkg) && !Prefs.storeOpen(this, pkg) && (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || inFront(pkg))) {
            block(pkg);
            return;
        }
        if (pkg.equals("com.whatsapp") || pkg.equals("com.whatsapp.w4b")) {
            if (!Prefs.sp(this).getBoolean("wa_channels", true)) return;
            boolean hit = e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && statusOrChannelScreen(e.getClassName());
            if (!hit) {
                long now = System.currentTimeMillis();
                if (now - lastWa < 500) return;
                lastWa = now;
                AccessibilityNodeInfo root = getRootInActiveWindow();
                hit = root != null && inUpdatesTab(root);
            }
            if (hit) {
                performGlobalAction(GLOBAL_ACTION_BACK);
                android.widget.Toast.makeText(this, "סטטוס וערוצים חסומים", android.widget.Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (SYSTEM_GUARDED.contains(pkg)) {
            if (Prefs.picking(this) && pkg.endsWith("permissioncontroller")) return;   // choosing who opens links
            if (Prefs.updating(this)) return;   // allow the system update window for our own update
            long now = System.currentTimeMillis();
            if (now - lastCheck < 400) return;
            lastCheck = now;
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return;
            if (mentionsUs(root)) block(pkg);
        }
    }

    private Curtain curtain;
    private java.util.Set<String> blockedSet = new HashSet<>();
    private final java.util.Map<String, String> labels = new java.util.HashMap<>();   // name of a blocked app → its package
    private String home = "";
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener watch = (p, k) -> { if ("blocked".equals(k)) reload(); };
    private void reload() {
        blockedSet = Prefs.blocked(this);
        labels.clear();
        for (String p : blockedSet) { String n = appName(p).trim(); if (!n.equals(p) && !n.isEmpty()) labels.put(n, p); }
        try { home = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).activityInfo.packageName; } catch (Exception ignored) {}
    }
    /** only on the phone's home screen, and only an exact name (with or without a number of notifications after it) */
    private String tappedBlocked(AccessibilityEvent e, String pkg) {
        if (!pkg.equals(home) || labels.isEmpty()) return null;
        java.util.List<CharSequence> all = new java.util.ArrayList<>();
        if (e.getContentDescription() != null) all.add(e.getContentDescription());
        if (e.getText() != null) all.addAll(e.getText());
        for (CharSequence s : all) {
            if (s == null) continue;
            String t = s.toString().trim(); int c = t.indexOf(',');
            String p = labels.get(t); if (p == null && c > 0) p = labels.get(t.substring(0, c).trim());
            if (p != null && !Prefs.storeOpen(this, p)) return p;
        }
        return null;
    }
    private boolean inFront(String pkg) {
        try { AccessibilityNodeInfo r = getRootInActiveWindow(); return r != null && pkg.contentEquals(r.getPackageName()); } catch (Exception x) { return false; }
    }

    // apps that were just updated: one message when it is all done
    private final java.util.LinkedHashSet<String> updated = new java.util.LinkedHashSet<>();
    private final android.os.Handler uh = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tellUpdated = new Runnable() { public void run() {
        if (updated.isEmpty()) return;
        String names = android.text.TextUtils.join(", ", updated); int n = updated.size(); updated.clear();
        Prefs.log(Guard.this, "🔄 עודכנו: " + names);
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            android.app.Notification.Builder b;
            if (android.os.Build.VERSION.SDK_INT >= 26) { nm.createNotificationChannel(new android.app.NotificationChannel("upd", "עדכוני אפליקציות", android.app.NotificationManager.IMPORTANCE_DEFAULT)); b = new android.app.Notification.Builder(Guard.this, "upd"); }
            else b = new android.app.Notification.Builder(Guard.this);
            nm.notify(21, b.setSmallIcon(R.mipmap.ic_launcher).setContentTitle("✅ הושלם עדכון של " + (n == 1 ? "אפליקציה אחת" : n + " אפליקציות")).setContentText(names)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(names)).setAutoCancel(true).build());
        } catch (Exception ignored) {}
    } };

    private String appName(String pkg) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Exception e) { return pkg; }
    }

    // a newly installed app (not an update, not one of the user's own apps) is blocked by itself, if he turned this on
    private final android.content.BroadcastReceiver added = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (i.getData() == null) return;
            String pkg = i.getData().getSchemeSpecificPart();
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {   // an update
                if (getPackageManager().getLaunchIntentForPackage(pkg) != null) { updated.add(appName(pkg)); uh.removeCallbacks(tellUpdated); uh.postDelayed(tellUpdated, 90_000); }
                return;
            }
            boolean block = Prefs.blockNew(c) && !Prefs.isOwnFamily(c, pkg);
            if (block) Prefs.setBlocked(c, pkg, true);
            Prefs.log(c, "📲 הותקנה: " + appName(pkg) + (block ? " (נחסמה)" : ""));
        }
    };
    private boolean listening;

    private boolean mentionsUs(AccessibilityNodeInfo root) {
        String[] marks = {"משמרת הקודש", "משמרת 24 שעות", "מסנן הבית", "com.uziel.masnen"};
        for (String m : marks) {
            List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByText(m);
            if (hits != null && !hits.isEmpty()) return true;
        }
        return false;
    }

    private void block(String pkg) {
        long now = System.currentTimeMillis();
        if (curtain != null) curtain.show();
        if (pkg.equals(lastBlocked) && now - lastBlockedAt < 250) return;
        if (!pkg.equals(lastBlocked) || now - lastBlockedAt > 60_000) Prefs.log(this, "⛔ נחסם: " + appName(pkg));
        lastBlocked = pkg; lastBlockedAt = now;
        openBlock(pkg);
        // the app may finish opening after us – look again and put the block screen back on top
        for (long d : new long[]{350, 900, 1800}) uh.postDelayed(() -> {
            try { AccessibilityNodeInfo r = getRootInActiveWindow(); if (r != null && pkg.contentEquals(r.getPackageName()) && !Prefs.isUnlocked(this)) { if (curtain != null) curtain.show(); openBlock(pkg); } } catch (Exception ignored) {}
        }, d);
    }

    private void openBlock(String pkg) {
        Intent i = new Intent(this, BlockActivity.class).putExtra("pkg", pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        startActivity(i);
    }

    @Override public void onInterrupt() {}
}
