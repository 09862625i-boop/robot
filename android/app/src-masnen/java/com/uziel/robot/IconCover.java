package com.uziel.robot;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Hides the icon of the hidden WhatsApp in the phone's list of apps: a small patch in the colour of the background lies on it and swallows touches.
 * The colour is taken from the points around the icon; the picture of the screen used for that is thrown away at once.
 */
class IconCover {
    private final AccessibilityService sv; private final WindowManager wm; private final Handler h = new Handler(Looper.getMainLooper());
    private final List<View> patches = new ArrayList<>();
    private volatile Set<String> names = new java.util.HashSet<>();
    private String home = "";
    private int top = Color.WHITE, bottom = Color.WHITE;
    private long lastScan; private boolean picked;
    private final Runnable scan = this::scan;

    IconCover(AccessibilityService s) { sv = s; wm = (WindowManager) s.getSystemService(android.content.Context.WINDOW_SERVICE); }
    void set(String home, Set<String> names) { this.home = home; this.names = names; h.post(scan); }

    /** something moved on the screen: look now, and again when it has settled */
    void touch(boolean launcher) {
        if (names.isEmpty() && patches.isEmpty()) return;
        if (!launcher && patches.isEmpty()) return;
        long now = System.currentTimeMillis();
        h.removeCallbacks(scan);
        if (now - lastScan > 40) scan(); else h.postDelayed(scan, 40);
        h.postDelayed(scan, 120); h.postDelayed(scan, 350); h.postDelayed(scan, 800);
    }

    private static boolean named(CharSequence t, Set<String> w) {
        if (t == null) return false;
        String s = t.toString().trim(); int c = s.indexOf(',');
        return w.contains(s) || (c > 0 && w.contains(s.substring(0, c).trim()));
    }

    private void scan() {
        lastScan = System.currentTimeMillis();
        List<Rect> at = new ArrayList<>();
        try {
            AccessibilityNodeInfo root = names.isEmpty() ? null : sv.getRootInActiveWindow();
            if (root != null && home.contentEquals(String.valueOf(root.getPackageName()))) {
                Rect all = new Rect(); root.getBoundsInScreen(all);
                for (String n : names) for (AccessibilityNodeInfo x : root.findAccessibilityNodeInfosByText(n)) {
                    if (!x.isVisibleToUser() || !(named(x.getText(), names) || named(x.getContentDescription(), names))) continue;
                    Rect r = new Rect(); x.getBoundsInScreen(r);
                    // in some launchers the name and the picture are apart: take the cell that holds both
                    if (!x.isClickable() && !x.isLongClickable()) {
                        AccessibilityNodeInfo p = x.getParent(); Rect q = new Rect();
                        for (int i = 0; p != null && i < 3; i++, p = p.getParent()) if (p.isClickable() || p.isLongClickable()) {
                            p.getBoundsInScreen(q);
                            if ((q.width() < all.width() / 2 && q.height() < all.height() / 3) || q.height() < all.height() / 6) r = q;
                            break;
                        }
                    }
                    if (r.width() > 0 && r.height() > 0 && !at.contains(r)) at.add(r);
                }
            }
        } catch (Exception ignored) {}
        place(at);
    }

    private void place(List<Rect> at) {
        while (patches.size() > at.size()) { View v = patches.remove(patches.size() - 1); try { wm.removeView(v); } catch (Exception ignored) {} }
        if (at.isEmpty()) { picked = false; return; }
        for (int i = 0; i < at.size(); i++) {
            Rect r = at.get(i);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(r.width(), r.height(), r.left, r.top, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.OPAQUE);
            lp.gravity = Gravity.TOP | Gravity.LEFT; lp.windowAnimations = 0;
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            if (Build.VERSION.SDK_INT >= 30) lp.setFitInsetsTypes(0);
            try {
                if (i < patches.size()) {
                    WindowManager.LayoutParams o = (WindowManager.LayoutParams) patches.get(i).getLayoutParams();
                    if (o.x != lp.x || o.y != lp.y || o.width != lp.width || o.height != lp.height) wm.updateViewLayout(patches.get(i), lp);
                } else { View v = new View(sv); paint(v); v.setOnClickListener(x -> {}); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); wm.addView(v, lp); patches.add(v); }
            } catch (Exception ignored) {}
        }
        spot = at.get(0);
        if (!picked) { picked = true; tries = 0; h.removeCallbacks(pick); h.postDelayed(pick, 350); }
    }
    // looked at again until two looks in a row agree: the first may fall in the middle of the opening movement
    private Rect spot; private int tries;
    private final Runnable pick = () -> { if (spot != null && !patches.isEmpty()) colour(spot); };
    private void paint(View v) { v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom})); }

    /** the background just outside the corners of the icon's place */
    private void colour(final Rect r) {
        if (Build.VERSION.SDK_INT < 30 || patches.isEmpty()) return;
        try {
            sv.takeScreenshot(android.view.Display.DEFAULT_DISPLAY, sv.getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult res) {
                    HardwareBuffer b = res.getHardwareBuffer();
                    try {
                        Bitmap hw = Bitmap.wrapHardwareBuffer(b, res.getColorSpace()), p = hw.copy(Bitmap.Config.ARGB_8888, false);
                        int t0 = top, b0 = bottom;
                        top = middle(p, r.left, r.right, r.top); bottom = middle(p, r.left, r.right, r.bottom);
                        if ((t0 != top || b0 != bottom || tries == 0) && ++tries < 6) h.postDelayed(pick, 1100);
                        p.recycle(); hw.recycle();
                        for (View v : patches) paint(v);
                    } catch (Exception ignored) {} finally { b.close(); }
                }
                @Override public void onFailure(int code) { if (++tries < 6) h.postDelayed(pick, 1100); }
            });
        } catch (Exception ignored) {}
    }
    private static int middle(Bitmap p, int l, int rr, int y) {
        List<Integer> c = new ArrayList<>();
        for (int x : new int[]{l - 3, rr + 2}) for (int d : new int[]{-3, 0, 3}) {      // outside the patch, so its own old colour does not count
            int px = Math.max(0, Math.min(p.getWidth() - 1, x)), py = Math.max(0, Math.min(p.getHeight() - 1, y + d));
            c.add(p.getPixel(px, py) | 0xff000000);
        }
        java.util.Collections.sort(c, (a, b) -> Integer.compare(Color.red(a) + Color.green(a) + Color.blue(a), Color.red(b) + Color.green(b) + Color.blue(b)));
        return c.get(c.size() / 2);
    }
    void stop() { names = new java.util.HashSet<>(); h.removeCallbacksAndMessages(null); place(new ArrayList<>()); }
}
