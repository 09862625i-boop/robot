package com.uziel.robot;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared pieces: the seal that opens the hidden code after a 10-second hold, and the bare number pad. */
public class Ui {
    static final int NAVY = Color.parseColor("#132a5e");
    static final int GOLD = Color.parseColor("#d4a628");
    static final long HOLD_MS = 10_000;

    interface Done { void run(); }

    static int dp(Activity a, int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    /** The seal image. Holding a finger on it for 10 seconds without lifting opens the number pad. */
    static ImageView seal(final Activity a, final Done onCode) {
        final ImageView iv = new ImageView(a);
        iv.setImageResource(R.mipmap.ic_launcher);
        iv.setAdjustViewBounds(true);
        return iv;
    }

    /** A plain number pad with no title or explanation. */
    static void pinPad(final Activity a, final Done onOk) {
        final StringBuilder code = new StringBuilder();
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 12));
        final TextView dots = new TextView(a);
        dots.setGravity(Gravity.CENTER);
        dots.setTextSize(28);
        dots.setMinHeight(dp(a, 48));
        dots.setTextColor(NAVY);
        box.addView(dots);
        GridLayout grid = new GridLayout(a);
        grid.setColumnCount(3);
        grid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        box.addView(grid, new LinearLayout.LayoutParams(-2, -2) {{ gravity = Gravity.CENTER_HORIZONTAL; }});
        final AlertDialog d = new AlertDialog.Builder(a).setView(box).create();
        String[] keys = {"1","2","3","4","5","6","7","8","9","⌫","0","✓"};
        for (final String k : keys) {
            Button b = new Button(a);
            b.setText(k);
            b.setTextSize(22);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = dp(a, 76); lp.height = dp(a, 64);
            b.setLayoutParams(lp);
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (k.equals("⌫")) { if (code.length() > 0) code.setLength(code.length() - 1); }
                    else if (k.equals("✓")) { submit(a, d, code.toString(), dots, onOk); return; }
                    else if (code.length() < Prefs.MAX_CODE) code.append(k);
                    StringBuilder s = new StringBuilder();
                    for (int i = 0; i < code.length(); i++) s.append("● ");
                    dots.setText(s.toString().trim());
                }
            });
            grid.addView(b);
        }
        d.show();
    }

    private static void submit(final Activity a, final AlertDialog d, final String code, final TextView dots, final Done onOk) {
        dots.setText("…");
        new Thread(new Runnable() { public void run() {
            final boolean ok = code.length() > 0 && Prefs.checkCode(a, code);
            a.runOnUiThread(new Runnable() { public void run() {
                d.dismiss();
                if (ok) onOk.run();
            }});
        }}).start();
    }

    static Button bigButton(Activity a, String text, View.OnClickListener l) {
        Button b = new Button(a);
        b.setText(text);
        b.setTextSize(19);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(NAVY);
        bg.setCornerRadius(dp(a, 14));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(a, 60));
        lp.topMargin = dp(a, 12);
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }

    static TextView title(Activity a, String text, int size) {
        TextView t = new TextView(a);
        t.setText(text);
        t.setTextSize(size);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(NAVY);
        t.setGravity(Gravity.CENTER);
        return t;
    }
}
