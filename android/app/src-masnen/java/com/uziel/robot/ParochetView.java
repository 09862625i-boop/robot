package com.uziel.robot;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

/**
 * The parochet picture. Hidden code: hold a finger on the crown for 10 seconds (nothing changes on screen),
 * then within 15 seconds tap the choshen stones by their letters: א=1 ... ט=9, י=0 (כ and ל do nothing).
 * About 2.5 seconds after the last tap the code is checked; if right, onOk runs. Nothing is ever shown.
 */
public class ParochetView extends View {
    // positions in the 1080x2400 design
    static final float DW = 1080, DH = 2400;
    static final float GX0 = 190, GY0 = 1000, GW = 200, GH = 200, GAP_X = 250, GAP_Y = 250;
    static final RectF CROWN = new RectF(300, 100, 780, 460);
    // letters per row, right to left, as digits; -1 = decoration (כ, ל)
    static final int[][] DIGITS = {{1, 2, 3}, {4, 5, 6}, {7, 8, 9}, {-1, 0, -1}};

    private final Activity act;
    private final Ui.Done onOk;
    private final Bitmap bmp;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Handler h = new Handler(Looper.getMainLooper());
    private final StringBuilder code = new StringBuilder();
    private boolean armed;
    private float scale, offX, offY;
    boolean debug;
    /** if set, a visible "הגדרות" button is drawn under the verse and opens the open (no code) settings */
    Runnable onSettings;
    private boolean onBtn;
    /** if set: holding the letter ו for 4 seconds runs it. Nothing on the screen tells about it */
    Runnable onSecret;
    private final Runnable secret = () -> { buzz(new long[]{0, 60}); if (onSecret != null) onSecret.run(); };
    private static final int VAV = 5;
    static final RectF BTN = new RectF(345, 2222, 735, 2326), BTN_HIT = new RectF(250, 2200, 830, 2390);
    private int popIdx = -1;
    private long popStart;
    private String dbg = "נגע במסך";
    private final Paint dbgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Runnable arm = new Runnable() { public void run() {
        armed = true; code.setLength(0);
        note("✓ מוכן לקוד – גע באבנים");
        buzz(new long[]{0, 40, 90, 40});
        h.removeCallbacks(disarm); h.postDelayed(disarm, 15_000);
    }};
    private final Runnable disarm = new Runnable() { public void run() { armed = false; code.setLength(0); } };
    private final Runnable check = new Runnable() { public void run() {
        final String c = code.toString();
        armed = false; code.setLength(0); h.removeCallbacks(disarm);
        if (c.isEmpty()) return;
        note("בודק קוד...");
        new Thread(new Runnable() { public void run() {
            final boolean ok = Prefs.checkCode(act, c);
            if (!ok) act.runOnUiThread(new Runnable() { public void run() {
                long left = Prefs.lockoutLeft(act);
                note(left > 0 ? "נעול עוד " + (left / 1000) + " שניות" : "קוד לא נכון (" + c.length() + " ספרות)");
            }});
            if (ok) act.runOnUiThread(new Runnable() { public void run() { onOk.run(); } });
        }}).start();
    }};

    private static Bitmap shared;   // decoded once, so the block screen appears immediately
    static synchronized Bitmap picture(android.content.Context a) {
        if (shared == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            shared = BitmapFactory.decodeResource(a.getResources(), R.drawable.parochet, o);
        }
        return shared;
    }

    public ParochetView(android.content.Context a, Ui.Done onOk) {
        super(a);
        this.act = a instanceof Activity ? (Activity) a : null; this.onOk = onOk;
        bmp = picture(a);
        setBackgroundColor(Color.parseColor("#22020a"));
    }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / DW, getHeight() / DH);
        offX = (getWidth() - DW * scale) / 2f;
        offY = (getHeight() - DH * scale) / 2f;
        RectF dst = new RectF(offX, offY, offX + DW * scale, offY + DH * scale);
        c.drawBitmap(bmp, null, dst, paint);
        drawPop(c);
        if (onSettings != null) {
            RectF r = new RectF(offX + BTN.left * scale, offY + BTN.top * scale, offX + BTN.right * scale, offY + BTN.bottom * scale);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.parseColor("#d4a628")); c.drawRoundRect(r, 50 * scale, 50 * scale, p);
            p.setColor(Color.parseColor("#3a0610")); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(58 * scale);
            p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            c.drawText("הגדרות", r.centerX(), r.centerY() + 20 * scale, p);
        }
        if (debug) {
            dbgPaint.setColor(Color.YELLOW);
            dbgPaint.setTextSize(getWidth() / 22f);
            dbgPaint.setTextAlign(Paint.Align.CENTER);
            c.drawRect(0, getHeight() - getWidth() / 9f, getWidth(), getHeight(), new Paint() {{ setColor(0xCC000000); }});
            c.drawText(dbg, getWidth() / 2f, getHeight() - getWidth() / 30f, dbgPaint);
        }
    }

    /** The stone that was touched grows for a moment, like a small decoration. */
    private void drawPop(Canvas c) {
        if (popIdx < 0) return;
        float t = (System.currentTimeMillis() - popStart) / 260f;
        if (t >= 1f) { popIdx = -1; return; }
        int r = popIdx / 3, col = 2 - (popIdx % 3);
        float gx = GX0 + col * GAP_X - 10, gy = GY0 + r * GAP_Y - 10, w = GW + 20, hgt = GH + 20;
        float k = bmp.getWidth() / DW;
        android.graphics.Rect src = new android.graphics.Rect((int) (gx * k), (int) (gy * k), (int) ((gx + w) * k), (int) ((gy + hgt) * k));
        float grow = 1f + 0.28f * (float) Math.sin(Math.PI * t);
        float cx = offX + (gx + w / 2f) * scale, cy = offY + (gy + hgt / 2f) * scale;
        float hw = w * scale * grow / 2f, hh = hgt * scale * grow / 2f;
        c.drawBitmap(bmp, src, new RectF(cx - hw, cy - hh, cx + hw, cy + hh), paint);
        postInvalidateOnAnimation();
    }

    private int stoneAt(float x, float y) {
        for (int r = 0; r < 4; r++) for (int c = 0; c < 3; c++) {
            int col = 2 - c;
            float gx = GX0 + col * GAP_X, gy = GY0 + r * GAP_Y;
            if (x >= gx - 24 && x <= gx + GW + 24 && y >= gy - 24 && y <= gy + GH + 24) return r * 3 + c;
        }
        return -1;
    }

    private void note(String s) { if (debug) { dbg = s; invalidate(); } }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (act == null) return true;   // only a curtain
        if (scale <= 0) { scale = Math.min(getWidth() / DW, getHeight() / DH); offX = (getWidth() - DW * scale) / 2f; offY = (getHeight() - DH * scale) / 2f; }
        float x = (e.getX() - offX) / scale, y = (e.getY() - offY) / scale;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN)
            note("נגיעה " + (int) x + "," + (int) y + (CROWN.contains(x, y) ? " כתר✓" : "") + (armed ? " מוכן" : "") + " ספרות:" + code.length());
        if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) note("בוטל ע״י המערכת");
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                onBtn = onSettings != null && BTN_HIT.contains(x, y);
                if (armed && code.length() > 0 && CROWN.contains(x, y)) return true; // confirm tap, handled on UP
                if (CROWN.contains(x, y)) { h.removeCallbacks(arm); h.postDelayed(arm, Ui.HOLD_MS); }
                h.removeCallbacks(secret);
                if (onSecret != null && !armed && stoneAt(x, y) == VAV) h.postDelayed(secret, 4000);
                return true;
            case MotionEvent.ACTION_UP:
                h.removeCallbacks(arm); h.removeCallbacks(secret);
                if (onBtn && BTN_HIT.contains(x, y)) { onBtn = false; onSettings.run(); return true; }
                int si = stoneAt(x, y);
                if (si >= 0) { popIdx = si; popStart = System.currentTimeMillis(); invalidate(); }
                if (armed && code.length() > 0 && CROWN.contains(x, y)) {
                    // touching the crown again after the stones = check the code right away
                    h.removeCallbacks(check); check.run();
                    return true;
                }
                if (armed) {
                    int d = digitAt(x, y);
                    if (d >= 0 && code.length() < Prefs.MAX_CODE) {
                        code.append(d);
                        note("ספרות שנקלטו: " + code.length());
                        buzz(new long[]{0, 25});
                        h.removeCallbacks(check); h.postDelayed(check, code.length() > 6 ? 8000 : 2500);
                        h.removeCallbacks(disarm); h.postDelayed(disarm, 15_000);   // a long code needs more time
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(arm); h.removeCallbacks(secret);
                return true;
        }
        return true;
    }

    /** A small vibration the user feels in the hand; nothing changes on the screen. */
    private void buzz(long[] pattern) {
        try {
            android.os.Vibrator v = (android.os.Vibrator) act.getSystemService(android.content.Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (android.os.Build.VERSION.SDK_INT >= 26) v.vibrate(android.os.VibrationEffect.createWaveform(pattern, -1));
            else v.vibrate(pattern, -1);
        } catch (Exception ignored) {}
    }

    private int digitAt(float x, float y) {
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 3; c++) {
                int col = 2 - c; // right to left
                float gx = GX0 + col * GAP_X, gy = GY0 + r * GAP_Y;
                // a little extra room around each stone so it is easy to hit
                if (x >= gx - 24 && x <= gx + GW + 24 && y >= gy - 24 && y <= gy + GH + 24) return DIGITS[r][c];
            }
        }
        return -1;
    }
}
