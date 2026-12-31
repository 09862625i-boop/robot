package com.uziel.robot;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;

/** The parochet drawn over everything at once, so a blocked app is never seen while the phone goes to the block screen. */
class Curtain {
    private final AccessibilityService sv; private final WindowManager wm; private final Handler h = new Handler(Looper.getMainLooper());
    private View view; private long since;
    private final Runnable drop = new Runnable() { public void run() { hide(); } };
    Curtain(AccessibilityService s) { sv = s; wm = (WindowManager) s.getSystemService(android.content.Context.WINDOW_SERVICE); }

    void show() {
        h.removeCallbacks(drop); h.postDelayed(drop, 2500);   // never stays, whatever happens
        if (view != null) return;
        try {
            ParochetView v = new ParochetView(sv, null);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE);
            lp.windowAnimations = 0;
            wm.addView(v, lp); view = v; since = System.currentTimeMillis();
        } catch (Exception e) { view = null; }
    }
    /** the real block screen is up → lift the curtain (after it had a moment to draw) */
    void lift() { if (view != null) { h.removeCallbacks(drop); h.postDelayed(drop, 350); } }
    void hide() { h.removeCallbacks(drop); if (view != null) { try { wm.removeView(view); } catch (Exception ignored) {} view = null; } }
}
