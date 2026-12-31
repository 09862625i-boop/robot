package com.uziel.robot;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 🕍 "מצב בית כנסת": Eliezer tells us that he entered / left a synagogue; while inside, this screen covers the whole phone.
 * It steps aside for: a ringing alarm clock, a call that is already going on, and an emergency call.
 * 🏠 "מצב בית" works the same way at home, as a small reminder: calls come in and go out as usual.
 * It can always be left by holding a finger for 3 seconds on the Temple (comes back after 5 minutes) or on the home exit button, by restarting the phone, or by itself after 3 hours without a sign from Eliezer.
 */
class Shul {
    static final long LIMIT_MS = 3L * 60 * 60 * 1000, HOLD_MS = 3000, DIAL_MS = 60_000;

    static boolean enabled(Context c) { return Prefs.sp(c).getBoolean("shulLock", true); }
    static void setEnabled(Context c, boolean on) { Prefs.sp(c).edit().putBoolean("shulLock", on).apply(); Guard.shulChanged(); }
    static boolean active(Context c) { return enabled(c) && Prefs.sp(c).getLong("shulUntil", 0) > System.currentTimeMillis(); }

    static void on(Context c, String name) {
        Prefs.sp(c).edit().putLong("shulPause", 0).putLong("shulUntil", System.currentTimeMillis() + LIMIT_MS).putString("shulName", name == null ? "" : name).apply();
        Guard.shulChanged(); NotifGuard.quiet(c, active(c));
    }
    /** Eliezer is still inside: only extends a mode that is on – never starts it again after he left it by hand. */
    static void renew(Context c) {
        if (Prefs.sp(c).getLong("shulUntil", 0) > System.currentTimeMillis())
            Prefs.sp(c).edit().putLong("shulUntil", System.currentTimeMillis() + LIMIT_MS).apply();
    }
    static void off(Context c) { Prefs.sp(c).edit().putLong("shulUntil", 0).putLong("shulPause", 0).apply(); Guard.shulChanged(); Saver.sync(c); NotifGuard.quiet(c, false); NotifGuard.tellMissed(c); }

    static volatile long callUntil = 0;   // Eliezer said a call is ringing / going on
    static final long PAUSE_MS = 5 * 60_000L;
    static boolean paused(Context c, String key) { return Prefs.sp(c).getLong(key, 0) > System.currentTimeMillis(); }

    // ---------- 🏠 home ----------
    static boolean homeEnabled(Context c) { return Prefs.sp(c).getBoolean("homeLock", true); }
    static void setHomeEnabled(Context c, boolean on) { Prefs.sp(c).edit().putBoolean("homeLock", on).putLong("homePause", 0).apply(); Guard.shulChanged(); }
    static int homeBack(Context c) { return Prefs.sp(c).getInt("homeBack", 5); }   // minutes after leaving by hand; 0 = only next time he comes home
    static void setHomeBack(Context c, int m) { Prefs.sp(c).edit().putInt("homeBack", m).putLong("homePause", 0).apply(); Guard.shulChanged(); }
    static void home(Context c, boolean in, boolean fresh) {
        android.content.SharedPreferences.Editor e = Prefs.sp(c).edit().putLong("homeUntil", in ? System.currentTimeMillis() + LIMIT_MS : 0);
        if (!in || fresh) e.putLong("homePause", 0);
        e.apply(); Guard.shulChanged();
    }

    /** which screen should cover the phone now: "shul", "home" or "" */
    static String mode(Context c) {
        if (active(c)) return paused(c, "shulPause") ? "" : "shul";
        if (homeEnabled(c) && Prefs.sp(c).getLong("homeUntil", 0) > System.currentTimeMillis() && !paused(c, "homePause")) return "home";
        return "";
    }
    static boolean waiting(Context c) { return active(c) || (homeEnabled(c) && Prefs.sp(c).getLong("homeUntil", 0) > System.currentTimeMillis()); }

    // the phone app (dialer / contacts / the call screen) – open while at home
    private String front = "", shown = "";
    void seen(String pkg) { front = pkg; if (view != null || waiting(sv)) check(); }
    private boolean phoneApp(String p) {
        if (p.isEmpty()) return false;
        try { if (p.equals(((android.telecom.TelecomManager) sv.getSystemService(Context.TELECOM_SERVICE)).getDefaultDialerPackage())) return true; } catch (Exception ignored) {}
        return p.contains("dialer") || p.contains("incallui") || p.contains("contacts") || p.contains("telecom");
    }

    // ---------- the covering screen ----------
    private final AccessibilityService sv;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout view;
    private long dialUntil = 0;
    private final Runnable tick = new Runnable() { public void run() { check(); } };

    Shul(AccessibilityService s) { sv = s; wm = (WindowManager) s.getSystemService(Context.WINDOW_SERVICE); }

    void check() {
        h.removeCallbacks(tick); Saver.sync(sv); NotifGuard.quiet(sv, active(sv)); NotifGuard.tellMissed(sv);
        if (!waiting(sv)) { hide(); return; }
        String m = mode(sv);
        if (view != null && !m.equals(shown)) hide();
        if (m.isEmpty() || stepAside("home".equals(m))) hide(); else { shown = m; show(); }
        h.postDelayed(tick, 1500);
    }

    void stop() { h.removeCallbacksAndMessages(null); hide(); }

    private boolean stepAside(boolean home) {
        if (System.currentTimeMillis() < dialUntil) return true;
        try {
            AudioManager am = (AudioManager) sv.getSystemService(Context.AUDIO_SERVICE);
            int m = am.getMode();
            if (home) {
                if (m == AudioManager.MODE_RINGTONE || System.currentTimeMillis() < callUntil || phoneApp(front)) return true;   // a call comes in / he is in the phone app
                if (((android.app.KeyguardManager) sv.getSystemService(Context.KEYGUARD_SERVICE)).isKeyguardLocked()) return true;
            }
            if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION) return true;   // a call is going on
            if (Build.VERSION.SDK_INT >= 26)
                for (AudioPlaybackConfiguration p : am.getActivePlaybackConfigurations())
                    if (p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM) return true;      // the alarm clock rings
        } catch (Exception ignored) {}
        return false;
    }

    private void show() {
        if (view != null) return;
        FrameLayout v = build();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP | Gravity.START;
        if ("shul".equals(shown)) lp.screenBrightness = 0.15f;   // a dim screen saves battery, and doesn't disturb others
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
        try { wm.addView(v, lp); view = v; } catch (Exception e) { view = null; }
    }

    private void hide() {
        if (view == null) return;
        try { wm.removeView(view); } catch (Exception ignored) {}
        view = null;
    }

    private int dp(float v) { return Math.round(v * sv.getResources().getDisplayMetrics().density); }

    private TextView text(String s, float size, String color, boolean serif) {
        TextView t = new TextView(sv);
        t.setText(s); t.setTextSize(size); t.setTextColor(Color.parseColor(color)); t.setGravity(Gravity.CENTER);
        t.setTypeface(serif ? Typeface.SERIF : Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private TextView button(String s, String bg) {
        TextView t = text(s, 18, "#ffffff", false);
        GradientDrawable d = new GradientDrawable(); d.setColor(Color.parseColor(bg)); d.setCornerRadius(dp(14));
        t.setBackground(d); t.setPadding(dp(14), dp(12), dp(14), dp(12));
        return t;
    }

    private static LinearLayout.LayoutParams row(int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = top; return l;
    }

    FrameLayout build() {
        final FrameLayout root = new FrameLayout(sv);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#0b1d4a"), Color.parseColor("#2c1a05")}));
        root.setClickable(true);

        final LinearLayout col = new LinearLayout(sv);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(18), dp(36), dp(18), dp(36));

        final boolean home = "home".equals(shown);
        col.addView(text(home ? "מצב בית" : "מצב בית כנסת", 30, "#ffe9a8", true), row(0));
        final ImageView iv = new ImageView(sv);
        iv.setImageResource(home ? R.drawable.home : R.drawable.temple);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(-1, 0, 1f);   // the picture takes whatever room is left – fits small screens too
        il.topMargin = dp(10); il.bottomMargin = dp(10);
        col.addView(iv, il);
        col.addView(text(home ? "וְהֵשִׁיב לֵב אָבוֹת עַל בָּנִים" : "וּמִקְדָּשִׁי תִּירָאוּ אֲנִי ה'", home ? 25 : 28, "#f3d27a", true), row(0));
        String name = home ? "" : Prefs.sp(sv).getString("shulName", "");
        if (!name.isEmpty()) { TextView n = text(name, 17, "#ffffff", false); n.setMaxLines(2); col.addView(n, row(dp(6))); }

        if (!home && !NotifGuard.canQuiet(sv)) col.addView(text("⚠️ הצלצול לא מושתק: חסר אישור.\nמשמרת הקודש ← קוד ← 🔔", 16, "#ffb3b3", false), row(dp(8)));

        final TextView exit = button("יציאה ממצב בית\n(להחזיק 3 שניות)", "#9a6b17");
        if (home) {
            TextView ph = button("📞 טלפון", "#1f7a43");
            ph.setOnClickListener(v -> openPhone());
            col.addView(ph, row(dp(16)));
            col.addView(exit, row(dp(10)));
        }
        final Runnable[] step = new Runnable[1];
        // in the synagogue there is no visible button: 3 seconds on the Temple itself
        (home ? exit : iv).setOnTouchListener(new View.OnTouchListener() {
            long from;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    from = android.os.SystemClock.uptimeMillis();
                    step[0] = new Runnable() { public void run() {
                        long left = HOLD_MS - (android.os.SystemClock.uptimeMillis() - from);
                        if (left <= 0) { leave(home); return; }
                        exit.setText("להמשיך להחזיק...\n" + ((left + 999) / 1000));
                        h.postDelayed(this, 200);
                    } };
                    step[0].run();
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    if (step[0] != null) h.removeCallbacks(step[0]);
                    exit.setText("יציאה ממצב בית\n(להחזיק 3 שניות)");
                }
                return true;
            }
        });

        final TextView sos = button("🚨 חיוג חירום", "#8e1b1b");
        if (!home) col.addView(sos, row(dp(16)));
        final LinearLayout nums = new LinearLayout(sv);
        nums.setVisibility(View.GONE);
        String[][] n = {{"מד״א\n101", "101"}, {"משטרה\n100", "100"}, {"כבאות\n102", "102"}};
        for (final String[] x : n) {
            TextView b = button(x[0], "#8e1b1b"); b.setTextSize(16); b.setPadding(dp(2), dp(12), dp(2), dp(12));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f); l.setMargins(dp(3), 0, dp(3), 0);
            b.setOnClickListener(v -> dial(x[1]));
            nums.addView(b, l);
        }
        if (!home) col.addView(nums, row(dp(16)));
        sos.setOnClickListener(v -> { sos.setVisibility(View.GONE); nums.setVisibility(View.VISIBLE); });

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        return root;
    }

    private void dial(String num) {
        dialUntil = System.currentTimeMillis() + DIAL_MS;   // the screen comes back after a minute, or when the call ends
        check();
        try { sv.startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + num)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
    }

    private void openPhone() {
        front = ""; dialUntil = System.currentTimeMillis() + 6000;   // time for the phone app to open; after that – as long as it is in front
        check();
        try { sv.startActivity(new Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) {}
    }

    /** Left by hand. Synagogue: open for 5 minutes, still silent. Home: until next time (or the time chosen in the settings). */
    private void leave(boolean home) {
        long now = System.currentTimeMillis(); int back = homeBack(sv);
        if (home) Prefs.sp(sv).edit().putLong("homePause", back == 0 ? Long.MAX_VALUE : now + back * 60_000L).apply();
        else Prefs.sp(sv).edit().putLong("shulPause", now + PAUSE_MS).apply();
        check();
    }
}
