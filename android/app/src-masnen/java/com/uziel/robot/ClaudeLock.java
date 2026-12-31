package com.uziel.robot;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 🔒 The 4-digit lock of ClaudeWindow (the same screen as Lock.java in src-claude; a code of its own, kept only here).
 * Hold the lock picture for 10 seconds, then the current code or the emergency code, to choose a new one.
 * Nothing on screen hints at that, and the filter's name must not appear in any text here.
 */
class ClaudeLock extends FrameLayout {
    private static final long AWAY_MS = 60_000;      // ask again after a minute outside the app
    private static final int MAX_TRIES = 5;
    private static final long LOCKOUT_MS = 60_000;   // a minute's wait after 5 wrong tries
    private static final long HOLD_MS = 10_000;       // hold the lock picture this long to change the code

    private final Activity act;
    private final SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView title, sub, dots, err;
    private EditText rescueBox;
    private LinearLayout pad, rescueRow;
    private Button okRescue;

    private enum S { ENTER, SET1, SET2, NEW1, NEW2, HIDDEN }
    private S state;
    private String typed = "", firstNew = "";
    private long awayAt = 0; private boolean picker = false;
    private int asked = 0;   // a late answer of an abandoned check is ignored


    ClaudeLock(Activity a) {
        super(a); act = a; sp = a.getSharedPreferences("claudeLock", Context.MODE_PRIVATE);
        setBackgroundColor(Color.rgb(246, 240, 228));
        setClickable(true); setFocusable(true);   // swallow touches so the page behind can't be used
        build();
        setVisibility(GONE);
    }

    boolean hasCode() { return !sp.getString("hash", "").isEmpty(); }
    boolean isLocked() { return getVisibility() == VISIBLE; }

    // ---------- when the app opens / comes back ----------
    void onStart() {   // called from the activity's onCreate: never show the page before the code
        if (!hasCode()) go(S.SET1); else go(S.ENTER);
    }
    void onResumed() {
        if (picker) { picker = false; return; }                 // came back from choosing a file / camera – not a real exit
        if (isLocked()) { if (state == S.ENTER) refreshLockout(); return; }
        if (hasCode() && awayAt > 0 && System.currentTimeMillis() - awayAt > AWAY_MS) go(S.ENTER);
    }
    void onPaused() {
        if (picker) return;
        if (!isLocked()) awayAt = System.currentTimeMillis();
        else if (state != S.ENTER && hasCode()) go(S.ENTER);     // never leave the hidden screen open behind him
    }
    /** the back button: from the hidden screen return to the usual one. false = nothing to close here */
    boolean back() { if (isLocked() && state != S.ENTER && hasCode()) { go(S.ENTER); return true; } return false; }
    void cancelPicker() { picker = false; }
    void enterPicker() { picker = true; }                        // call right before opening a file chooser / camera

    // ---------- the screen ----------
    private void build() {
        LinearLayout col = new LinearLayout(act); col.setOrientation(LinearLayout.VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); int p = dp(24); col.setPadding(p, dp(16), p, dp(10));
        TextView logo = new TextView(act); logo.setText("🔒"); logo.setTextSize(34); logo.setGravity(Gravity.CENTER); logo.setPadding(dp(30), dp(10), dp(30), dp(10)); holdToOpen(logo);
        title = tv("", 25, true); sub = tv("", 17, false); sub.setGravity(Gravity.CENTER);
        dots = tv("", 34, true); dots.setGravity(Gravity.CENTER); dots.setPadding(0, dp(8), 0, dp(8));
        err = tv("", 16, false); err.setTextColor(Color.rgb(170, 30, 30)); err.setGravity(Gravity.CENTER);
        col.addView(logo); col.addView(title); col.addView(sub); col.addView(dots); col.addView(err);

        // the long emergency code is typed in a box (its length changes)
        rescueRow = new LinearLayout(act); rescueRow.setOrientation(LinearLayout.VERTICAL); rescueRow.setGravity(Gravity.CENTER);
        rescueBox = new EditText(act); rescueBox.setInputType(InputType.TYPE_CLASS_NUMBER); rescueBox.setTextSize(24); rescueBox.setGravity(Gravity.CENTER);
        rescueBox.setMinEms(10);
        okRescue = bigBtn("אישור", () -> submitHidden());
        rescueRow.addView(rescueBox); rescueRow.addView(okRescue); rescueRow.setVisibility(GONE);
        col.addView(rescueRow);

        pad = new LinearLayout(act); pad.setOrientation(LinearLayout.VERTICAL); pad.setGravity(Gravity.CENTER);
        String[][] rows = {{"1", "2", "3"}, {"4", "5", "6"}, {"7", "8", "9"}, {"⌫", "0", ""}};
        for (String[] r : rows) {
            LinearLayout row = new LinearLayout(act); row.setGravity(Gravity.CENTER);
            for (String k : r) row.addView(key(k));
            pad.addView(row);
        }
        col.addView(pad);

        android.widget.ScrollView sc = new android.widget.ScrollView(act); sc.addView(col);
        addView(sc, new FrameLayout.LayoutParams(-1, -1));
    }

    private Button key(String k) {
        Button b = new Button(act); b.setText(k); b.setTextSize(24); b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(68), dp(58)); lp.setMargins(dp(5), dp(5), dp(5), dp(5)); b.setLayoutParams(lp);
        if (k.isEmpty()) { b.setVisibility(INVISIBLE); return b; }
        b.setTextColor(Color.rgb(60, 40, 10));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(Color.WHITE); g.setCornerRadius(dp(16)); g.setStroke(dp(1), Color.rgb(210, 200, 180)); b.setBackground(g);
        b.setOnClickListener(v -> tap(k));
        return b;
    }
    private TextView tv(String t, float size, boolean bold) { TextView x = new TextView(act); x.setText(t); x.setTextSize(size); x.setTextColor(Color.rgb(40, 30, 10)); if (bold) x.setTypeface(Typeface.DEFAULT_BOLD); x.setPadding(0, dp(4), 0, dp(4)); return x; }
    private Button bigBtn(String t, Runnable r) { Button b = new Button(act); b.setText(t); b.setTextSize(19); b.setAllCaps(false); b.setTextColor(Color.WHITE); android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setColor(Color.rgb(201, 100, 66)); g.setCornerRadius(dp(14)); b.setBackground(g); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.setMargins(0, dp(12), 0, 0); b.setLayoutParams(lp); b.setPadding(dp(40), dp(10), dp(40), dp(10)); b.setOnClickListener(v -> r.run()); return b; }
    /** 10 seconds of holding (a small finger movement is fine); a short tap does nothing at all */
    private void holdToOpen(View v) {
        final Runnable open = () -> { if (state == S.ENTER && isLocked()) go(S.HIDDEN); };
        v.setOnTouchListener((x, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x.getParent().requestDisallowInterceptTouchEvent(true);
                    x.removeCallbacks(open); x.postDelayed(open, HOLD_MS); break;
                case android.view.MotionEvent.ACTION_UP: case android.view.MotionEvent.ACTION_CANCEL:
                    x.removeCallbacks(open); break;
                default: break;
            }
            return true;
        });
    }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // ---------- moving between states ----------
    private void go(S s) {
        state = s; typed = ""; err.setText(""); asked++; okRescue.setEnabled(true);
        boolean rescue = s == S.HIDDEN;
        if (!rescue) hideKeyboard();
        pad.setVisibility(rescue ? GONE : VISIBLE); rescueRow.setVisibility(rescue ? VISIBLE : GONE);
        if (rescue) rescueBox.setText("");
        switch (s) {
            case ENTER: title.setText("🔑 הזן קוד"); sub.setText("הקוד בן 4 הספרות של אפליקציית קלוד"); break;
            case SET1:  title.setText("קביעת קוד"); sub.setText("בחר קוד בן 4 ספרות שיגן על קלוד"); break;
            case SET2:  title.setText("אישור הקוד"); sub.setText("הקלד שוב את אותו קוד"); break;
            case NEW1:  title.setText("קוד חדש"); sub.setText("בחר קוד חדש בן 4 ספרות"); break;
            case NEW2:  title.setText("אישור הקוד החדש"); sub.setText("הקלד שוב את הקוד החדש"); break;
            case HIDDEN:title.setText("קוד"); sub.setText(""); break;
        }
        drawDots(); setVisibility(VISIBLE);
        if (s == S.ENTER) refreshLockout();
    }
    private void drawDots() {
        if (state == S.HIDDEN) { dots.setText(""); return; }
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 4; i++) b.append(i < typed.length() ? "●" : "○").append(" ");
        dots.setText(b.toString().trim());
    }

    private void tap(String k) {
        if (state == S.ENTER && lockoutLeft() > 0) return;
        if (k.equals("⌫")) { if (typed.length() > 0) typed = typed.substring(0, typed.length() - 1); drawDots(); err.setText(""); return; }
        if (typed.length() >= 4) return;
        typed += k; drawDots();
        if (typed.length() == 4) h.postDelayed(this::entered, 90);
    }

    private void entered() {
        switch (state) {
            case SET1: case NEW1: firstNew = typed; go(state == S.SET1 ? S.SET2 : S.NEW2); break;
            case SET2: case NEW2:
                if (!typed.equals(firstNew)) { firstNew = ""; go(state == S.SET2 ? S.SET1 : S.NEW1); err.setText("הקודים לא זהים, נסה שוב"); }
                else { saveCode(typed); done(state == S.SET2 ? "הקוד נקבע ✓" : "הקוד הוחלף ✓"); }
                break;
            case ENTER:
                if (hash(typed).equals(sp.getString("hash", ""))) { sp.edit().putInt("fails", 0).apply(); unlock(); }
                else wrong();
                break;
            default: break;
        }
    }
    private void wrong() {
        int f = sp.getInt("fails", 0) + 1;
        if (f >= MAX_TRIES) { sp.edit().putInt("fails", 0).putLong("until", System.currentTimeMillis() + LOCKOUT_MS).apply(); }
        else sp.edit().putInt("fails", f).apply();
        typed = ""; drawDots(); refreshLockout();
        if (lockoutLeft() <= 0) err.setText("קוד שגוי (" + (MAX_TRIES - f) + " ניסיונות נותרו)");
    }
    private long lockoutLeft() { return sp.getLong("until", 0) - System.currentTimeMillis(); }
    private void refreshLockout() {
        h.removeCallbacksAndMessages(null);
        long left = lockoutLeft();
        if (state != S.ENTER) return;
        if (left <= 0) { err.setText(""); return; }
        err.setText("יותר מדי ניסיונות. המתן " + ((left / 1000) + 1) + " שניות");
        h.postDelayed(this::refreshLockout, 1000);
    }

    // ---------- the hidden screen: the current code, or the long emergency code ----------
    private void submitHidden() {
        final String code = rescueBox.getText().toString().trim();
        if (code.isEmpty()) return;
        if (lockoutLeft() > 0) { err.setText("יותר מדי ניסיונות. המתן " + ((lockoutLeft() / 1000) + 1) + " שניות"); return; }
        if (code.length() <= 4) { if (hash(code).equals(sp.getString("hash", ""))) allowNew(); else wrongHidden(); return; }
        okRescue.setEnabled(false); err.setText("");
        final int me = ++asked;
        new Thread(() -> {
            boolean ok = Prefs.checkRescue(act, code);
            final boolean fok = ok;
            h.post(() -> {
                if (me != asked || state != S.HIDDEN) return;
                okRescue.setEnabled(true);
                if (fok) allowNew(); else wrongHidden();
            });
        }).start();
    }
    private void allowNew() { sp.edit().putInt("fails", 0).apply(); firstNew = ""; go(S.NEW1); }
    private void wrongHidden() {   // counted together with the usual screen, so this is no way around the 5 tries
        int f = sp.getInt("fails", 0) + 1;
        if (f >= MAX_TRIES) sp.edit().putInt("fails", 0).putLong("until", System.currentTimeMillis() + LOCKOUT_MS).apply();
        else sp.edit().putInt("fails", f).apply();
        rescueBox.setText(""); err.setText("קוד שגוי");
    }
    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null && getWindowToken() != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    // ---------- finishing ----------
    Runnable opened;      // told every time the lock opens
    private void unlock() { hideKeyboard(); setVisibility(GONE); awayAt = 0; if (opened != null) h.post(opened); }
    private void done(String msg) {
        android.widget.Toast.makeText(act, msg, android.widget.Toast.LENGTH_LONG).show();
        sp.edit().putInt("fails", 0).putLong("until", 0).apply();
        unlock();
    }
    private void saveCode(String code) { sp.edit().putString("hash", hash(code)).apply(); }

    /** a fingerprint of the code; only it is kept, never the code itself */
    static String hash(String code) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(("claude-lock:" + code).getBytes("UTF-8"), "HmacSHA256"));
            byte[] u = mac.doFinal("claude-lock-salt".getBytes("UTF-8")), out = u.clone();
            for (int i = 1; i < 30000; i++) { u = mac.doFinal(u); for (int j = 0; j < out.length; j++) out[j] ^= u[j]; }
            StringBuilder sb = new StringBuilder(); for (byte x : out) sb.append(String.format("%02x", x & 0xff));
            return sb.toString();
        } catch (Exception e) { return "x" + code.hashCode(); }
    }
}
