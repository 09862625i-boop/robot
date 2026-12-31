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
    @Override public boolean onUnbind(Intent i) { Noise.stop(this); if (curtain != null) curtain.hide(); if (cover != null) cover.stop(); try { Prefs.sp(this).unregisterOnSharedPreferenceChangeListener(watch); } catch (Exception ignored) {} if (listening) { try { unregisterReceiver(added); } catch (Exception ignored) {} try { unregisterReceiver(screen); } catch (Exception ignored) {} listening = false; } if (shul != null) shul.stop(); shul = null; me = null; return super.onUnbind(i); }

    @Override protected void onServiceConnected() {
        me = this;
        if (shul == null) shul = new Shul(this);
        shul.check();
        Noise.listen(this);
        if (curtain == null) curtain = new Curtain(this);
        if (cover == null) cover = new IconCover(this);
        Prefs.initDefaults(this); reload();
        Prefs.sp(this).registerOnSharedPreferenceChangeListener(watch);
        new Thread(() -> ParochetView.picture(this)).start();
        if (!listening) try {
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED);
            f.addDataScheme("package");
            android.content.IntentFilter sf = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF); sf.addAction(Intent.ACTION_USER_PRESENT); sf.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiver(screen, sf);
            if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(added, f, RECEIVER_NOT_EXPORTED); else registerReceiver(added, f);
            listening = true;
        } catch (Exception ignored) {}
        Prefs.initDefaults(this);
        DeviceOwner.apply(this);
        ProtectService.start(this);
        NotifGuard.wake(this);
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
        if (pkg.equals(getPackageName()) && HideWa.on(this)) hiddenWa(e, pkg);
        if (pkg.equals(getPackageName())) { if (curtain != null && String.valueOf(e.getClassName()).endsWith("BlockActivity")) curtain.lift(); return; }
        if (cover != null && (pkg.equals(home) || e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) cover.touch(pkg.equals(home));
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) return;     // only for the cover of the hidden icon
        if (pkg.equals("com.android.systemui")) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && shul != null && !pkg.contains("inputmethod")) shul.seen(pkg);
        // WhatsApp's call screen – always, also in the open half hour
        if (NotifGuard.whatsapp(pkg) && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && (NotifGuard.noCalls(this) || HideWa.closed(this))
            && String.valueOf(e.getClassName()).toLowerCase().contains("voip")) { endCall(pkg); return; }
        if (HideWa.on(this) && hiddenWa(e, pkg)) return;
        if (Prefs.isUnlocked(this)) return;
        if (Prefs.granting(this) && SYSTEM_GUARDED.contains(pkg)) return;

        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            String hit = tappedBlocked(e, pkg);          // a tap on the icon of a blocked app – stop it before it opens
            if (hit != null && HideWa.closed(this, hit)) goAway(hit);
            else if (hit != null && !(HideWa.on(this) && NotifGuard.whatsapp(hit))) block(hit);
            else if (words.containsKey(pkg)) partTapped(e, pkg);
            return;
        }
        if (blockedSet.contains(pkg) && !(HideWa.on(this) && NotifGuard.whatsapp(pkg)) && !Prefs.storeOpen(this, pkg) && (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || inFront(pkg))) {
            block(pkg);
            return;
        }
        if (words.containsKey(pkg)) partOpen(e, pkg);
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
            // a page may still be loading when the event arrives – look again a moment later
            if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) for (long d : new long[]{400, 1200}) uh.postDelayed(() -> guardSettings(pkg), d);
            long now = System.currentTimeMillis();
            if (now - lastCheck < 400) return;
            lastCheck = now;
            guardSettings(pkg);
        }
    }

    private void guardSettings(String pkg) {
        if (Prefs.isUnlocked(this) || Prefs.granting(this) || Prefs.updating(this) || (Prefs.picking(this) && pkg.endsWith("permissioncontroller"))) return;
        try { AccessibilityNodeInfo root = getRootInActiveWindow(); if (root != null && pkg.contentEquals(root.getPackageName()) && mentionsUs(root)) block(pkg); } catch (Exception ignored) {}
    }

    // ---- a part inside an app: a tab or button with a name he chose ----
    private volatile java.util.Map<String, Set<String>> words = new java.util.HashMap<>();
    private long lastPart, partAt; private int partTimes;
    private static boolean named(CharSequence t, Set<String> w) {
        if (t == null) return false;
        String s = t.toString().trim(); int c = s.indexOf(',');      // "חדשות, כרטיסייה 2 מתוך 5"
        return w.contains(s) || (c > 0 && w.contains(s.substring(0, c).trim()));
    }
    private void partTapped(AccessibilityEvent e, String pkg) {
        Set<String> w = words.get(pkg); boolean hit = named(e.getContentDescription(), w);
        if (e.getText() != null) for (CharSequence t : e.getText()) hit |= named(t, w);
        try { AccessibilityNodeInfo n = e.getSource(); if (n != null) hit |= named(n.getText(), w) || named(n.getContentDescription(), w); } catch (Exception ignored) {}
        if (hit) leavePart(pkg);
    }
    /** the chosen tab is the one that is open now */
    private boolean partShown(String pkg) {
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow(); Set<String> w = words.get(pkg);
            if (root == null || w == null || !pkg.contentEquals(root.getPackageName())) return false;
            for (String x : w) for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(x)) {
                if (!named(n.getText(), w) && !named(n.getContentDescription(), w)) continue;
                AccessibilityNodeInfo p = n.getParent();
                if (n.isSelected() || (p != null && p.isSelected() && p.getChildCount() <= 3)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
    private void partOpen(AccessibilityEvent e, String pkg) {
        long now = System.currentTimeMillis();
        if (now - lastPart < 400) return;
        lastPart = now;
        if (partShown(pkg)) leavePart(pkg);
    }
    private void leavePart(final String pkg) {
        long now = System.currentTimeMillis();
        if (now - partAt < 600) return;
        partTimes = now - partAt < 6000 ? partTimes + 1 : 1; partAt = now;
        if (partTimes > 2) { partTimes = 0; block(pkg); return; }      // "back" did not help – the parochet
        performGlobalAction(GLOBAL_ACTION_BACK);
        android.widget.Toast.makeText(this, "🛡️ החלק הזה חסום – משמרת הקודש", android.widget.Toast.LENGTH_SHORT).show();
        uh.postDelayed(() -> { if (!Prefs.isUnlocked(this) && partShown(pkg)) leavePart(pkg); }, 900);
    }

    // ---- WhatsApp hidden on this phone (HideWa) ----
    private Set<String> withHidden(Set<String> b) {
        if (!HideWa.on(this)) return b;
        Set<String> s = new HashSet<>(b); s.add("com.whatsapp"); s.add("com.whatsapp.w4b"); return s;
    }
    /** as if it is not on the phone: back to the home screen, without a word */
    private void goAway(final String pkg) {
        performGlobalAction(GLOBAL_ACTION_HOME);
        for (long d : new long[]{200, 500, 1000, 1800}) uh.postDelayed(() -> { if (HideWa.closed(this) && inFront(pkg)) performGlobalAction(GLOBAL_ACTION_HOME); }, d);
    }
    private final Runnable hideAgain = () -> { if (HideWa.on(this) && HideWa.closed(this)) { HideWa.hideNow(this); waAway(); } };
    private void waAway() { for (String p : new String[]{"com.whatsapp", "com.whatsapp.w4b"}) if (inFront(p)) goAway(p); }
    private void waLeft(String by) {
        long in = HideWa.left(this, by);
        uh.removeCallbacks(hideAgain);
        if (in >= 0) uh.postDelayed(hideAgain, in + 300);
    }
    /** true = handled */
    private boolean hiddenWa(AccessibilityEvent e, final String pkg) {
        boolean window = e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        if (NotifGuard.whatsapp(pkg)) {
            if (HideWa.closed(this)) { if (window || inFront(pkg)) goAway(pkg); return true; }
            if (window || inFront(pkg)) { uh.removeCallbacks(hideAgain); HideWa.back(this); }
        } else if (window && !pkg.contains("inputmethod")) uh.postDelayed(() -> { if (!inFront("com.whatsapp") && !inFront("com.whatsapp.w4b")) waLeft(pkg); }, 400);
        return false;
    }
    private final android.content.BroadcastReceiver screen = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (!HideWa.on(Guard.this)) return;
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) waLeft(null);
            else uh.postDelayed(() -> { if (HideWa.closed(Guard.this)) waAway(); else if (inFront("com.whatsapp") || inFront("com.whatsapp.w4b")) { uh.removeCallbacks(hideAgain); HideWa.back(Guard.this); } }, 300);
        }
    };

    private Curtain curtain;
    private IconCover cover;
    private long lastCall;
    private void endCall(final String pkg) {
        long now = System.currentTimeMillis();
        if (now - lastCall < 1500) return;
        lastCall = now;
        if (!HideWa.closed(this)) android.widget.Toast.makeText(this, "שיחות וואטסאפ חסומות", android.widget.Toast.LENGTH_SHORT).show();
        for (long d : new long[]{0, 500, 1200, 2200}) uh.postDelayed(() -> {
            NotifGuard.callScreen();
            if (!inFront(pkg)) return;
            try {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                for (String w : NotifGuard.hangWords()) for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(w)) {
                    CharSequence t = n.getContentDescription() != null ? n.getContentDescription() : n.getText();
                    if (t == null || t.length() > 25 || !NotifGuard.has(t.toString().trim().toLowerCase(), NotifGuard.hangWords())) continue;
                    for (AccessibilityNodeInfo x = n; x != null; x = x.getParent()) if (x.isClickable()) { x.performAction(AccessibilityNodeInfo.ACTION_CLICK); return; }
                }
            } catch (Exception ignored) {}
        }, d);
    }
    private java.util.Set<String> blockedSet = new HashSet<>();
    private volatile java.util.Map<String, String> labels = new java.util.HashMap<>();   // name of a blocked app → its package
    private String home = "";
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener watch = (p, k) -> { if ("blocked".equals(k) || "wa_hide".equals(k)) reload(); else if ("parts".equals(k)) words = Parts.words(this); };
    private void reload() {
        blockedSet = Prefs.blocked(this);
        words = Parts.words(this);
        final Set<String> now = blockedSet;
        new Thread(() -> { java.util.Map<String, String> m = names(this, withHidden(now)); if (now == blockedSet) labels = m; }).start();
        try { home = getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).activityInfo.packageName; } catch (Exception ignored) {}
        final String at = home;
        if (cover != null) new Thread(() -> {
            Set<String> n = new HashSet<>();
            if (HideWa.on(this)) for (android.content.pm.ResolveInfo r : Prefs.launcherApps(this)) if (NotifGuard.whatsapp(r.activityInfo.packageName)) n.add(r.loadLabel(getPackageManager()).toString().trim());
            uh.post(() -> { if (cover != null) cover.set(at, n); });
        }).start();
    }
    /** the names under the icons of blocked apps. A name that an open app also has is left out, so an open app is never stopped by mistake. */
    static java.util.Map<String, String> names(android.content.Context c, Set<String> blocked) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        Set<String> open = new HashSet<>();
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (android.content.pm.ResolveInfo r : Prefs.launcherApps(c)) try {
            String p = r.activityInfo.packageName;
            for (CharSequence s : new CharSequence[]{r.loadLabel(pm), pm.getApplicationLabel(r.activityInfo.applicationInfo)}) {
                String n = s == null ? "" : s.toString().trim();
                if (n.isEmpty()) continue;
                if (blocked.contains(p)) m.put(n, p); else open.add(n);
            }
        } catch (Exception ignored) {}
        m.keySet().removeAll(open);
        return m;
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
