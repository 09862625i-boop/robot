package com.uziel.robot;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 🖥️ "המחשבים שלי" – opened only from the menu behind the code: requests, the state and diary of each computer, and the connection code. */
public class RemoteActivity extends Activity {
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout list; private TextView state; private boolean busy, on, hello;
    private String last = "";
    private final Runnable tick = this::load;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); int p = Ui.dp(this, 18); root.setPadding(p, p, p, p); root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(Ui.title(this, "🖥️ המחשבים שלי", 25));
        state = text("טוען...", 16, "#666666"); state.setGravity(Gravity.CENTER); root.addView(state);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); root.addView(list);
        root.addView(Ui.bigButton(this, "➕ חיבור מחשב", v -> connect()));
        root.addView(Ui.bigButton(this, "חזרה", v -> finish()));
        ScrollView s = new ScrollView(this); s.setBackgroundColor(Color.parseColor("#f4f5f7")); s.addView(root); setContentView(s);
    }
    @Override protected void onResume() { super.onResume(); on = true; load(); }
    @Override protected void onPause() { super.onPause(); on = false; h.removeCallbacks(tick); }

    private TextView text(String s, float size, String color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(Color.parseColor(color)); t.setPadding(0, Ui.dp(this, 4), 0, 0); return t; }

    private void load() {
        h.removeCallbacks(tick); if (busy) return; busy = true;
        new Thread(() -> {
            List<JSONObject> q = null, c = null; String err = null;
            try { if (!hello) { Remote.hello(this); hello = true; } q = Remote.requests(this); c = Remote.computers(this); }
            catch (Remote.NoBox e) { err = "החיבור למחשבים עוד לא הופעל. עושים את זה פעם אחת מהמחשב, יחד עם קלוד."; }
            catch (Exception e) { err = "אין תשובה כרגע. בדוק שיש אינטרנט. מנסה שוב..."; }
            final List<JSONObject> fq = q, fc = c; final String fe = err;
            runOnUiThread(() -> { busy = false; if (isFinishing()) return; if (fe != null) state.setText(fe); else draw(fq, fc); if (on) h.postDelayed(tick, 6000); });
        }).start();
    }

    private void draw(List<JSONObject> q, List<JSONObject> cs) {
        state.setText(cs.isEmpty() ? "עוד לא חובר מחשב." : q.isEmpty() ? "אין בקשות שמחכות." : "");
        String sig = q + "|" + cs + "|" + System.currentTimeMillis() / 60000; if (sig.equals(last)) return; last = sig;
        list.removeAllViews();
        for (JSONObject r : q) list.addView(request(this, r, m -> { last = ""; load(); }), gap());
        for (JSONObject c : cs) list.addView(computer(c), gap());
    }
    private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = Ui.dp(this, 14); return l; }

    interface Done { void run(int minutes); }
    static LinearLayout card(Activity a, String color) {
        LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); int p = Ui.dp(a, 14); l.setPadding(p, p, p, p); l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setColor(Color.parseColor(color)); d.setCornerRadius(Ui.dp(a, 14)); l.setBackground(d); return l;
    }
    private static TextView line(Activity a, String s, float size, boolean bold) { TextView t = new TextView(a); t.setText(s); t.setTextSize(size); t.setTextColor(Color.parseColor("#222222")); if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); t.setPadding(0, Ui.dp(a, 3), 0, 0); return t; }
    private static Button small(Activity a, String s, String bg) {
        Button b = new Button(a); b.setText(s); b.setTextSize(17); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setStateListAnimator(null); b.setPadding(4, 4, 4, 4);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setColor(Color.parseColor(bg)); d.setCornerRadius(Ui.dp(a, 12)); b.setBackground(d); return b;
    }

    /** one request with its buttons */
    static LinearLayout request(final Activity a, final JSONObject r, final Done done) {
        final LinearLayout l = card(a, "#fff3cd");
        l.addView(line(a, "🖥️ " + r.optString("name"), 20, true));
        if (!r.optString("who").isEmpty()) l.addView(line(a, "מבקש: " + r.optString("who"), 18, false));
        if (!r.optString("host").isEmpty()) l.addView(line(a, "רצה להיכנס ל: " + r.optString("host"), 16, false));
        l.addView(line(a, Remote.ago(r.optLong("at")), 15, false));
        l.addView(line(a, "לאשר הסרת הגנה ל:", 18, true));
        final int[][] m = {{5, 10}, {30, 60}}; final String[][] t = {{"5 דקות", "10 דקות"}, {"חצי שעה", "שעה"}};
        final java.util.List<Button> all = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            LinearLayout row = new LinearLayout(a);
            for (int j = 0; j < 2; j++) { final int min = m[i][j]; Button b = small(a, t[i][j], "#1f7a43"); all.add(b); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 52), 1); int g = Ui.dp(a, 4); lp.setMargins(g, g, g, g); row.addView(b, lp); b.setOnClickListener(v -> send(a, r, min, all, done)); }
            l.addView(row);
        }
        Button no = small(a, "❌ לא לאשר", "#8e1b1b"); all.add(no); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 52)); int g = Ui.dp(a, 4); lp.setMargins(g, g, g, g); l.addView(no, lp); no.setOnClickListener(v -> send(a, r, 0, all, done));
        return l;
    }
    private static void send(final Activity a, final JSONObject r, final int min, final java.util.List<Button> all, final Done done) {
        for (Button b : all) { b.setEnabled(false); b.setAlpha(.5f); }
        new Thread(() -> {
            boolean ok = true; try { Remote.answer(a, r, min); } catch (Exception e) { ok = false; }
            final boolean f = ok;
            a.runOnUiThread(() -> {
                Toast.makeText(a, !f ? "לא נשלח. בדוק שיש אינטרנט ונסה שוב" : min > 0 ? "✅ אושר ל-" + min + " דקות" : "❌ לא אושר", Toast.LENGTH_LONG).show();
                if (f) done.run(min); else for (Button b : all) { b.setEnabled(true); b.setAlpha(1f); }
            });
        }).start();
    }

    /** right after the code: if a computer waits for an answer, it pops up here */
    static void popup(final Activity a) {
        if (!Remote.used(a)) return;
        new Thread(() -> {
            List<JSONObject> q; try { q = Remote.requests(a); } catch (Exception e) { return; }
            if (q.isEmpty()) return;
            final List<JSONObject> f = q;
            a.runOnUiThread(() -> show(a, f, 0));
        }).start();
    }
    private static void show(final Activity a, final List<JSONObject> q, final int i) {
        if (i >= q.size() || a.isFinishing() || a.isDestroyed()) return;
        final AlertDialog[] d = new AlertDialog[1];
        ScrollView s = new ScrollView(a); int p = Ui.dp(a, 14); s.setPadding(p, p, p, 0);
        s.addView(request(a, q.get(i), m -> { try { d[0].dismiss(); } catch (Exception ignored) {} show(a, q, i + 1); }));
        d[0] = new AlertDialog.Builder(a).setTitle("📨 מחשב מבקש אישור").setView(s).setNegativeButton("אחר כך", null).create();
        d[0].show();
    }

    private LinearLayout computer(final JSONObject c) {
        LinearLayout l = card(this, "#ffffff");
        long at = c.optLong("at"), until = c.optLong("until"); boolean open = until > System.currentTimeMillis(), quiet = System.currentTimeMillis() - at > 3 * 3600_000L;
        l.addView(line(this, "🖥️ " + c.optString("name"), 20, true));
        l.addView(line(this, open ? "🔓 פתוח עד " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(until)) : "🔒 מוגן", 17, false));
        l.addView(line(this, (quiet ? "⚪ לא דיווח מאז: " : "🟢 דיווח אחרון: ") + Remote.ago(at) + (quiet ? "\n(המחשב או כרום כבויים, או שההגנה לא פועלת)" : ""), 15, false));
        LinearLayout row = new LinearLayout(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1); int g = Ui.dp(this, 4); lp.setMargins(g, g, g, g);
        Button d = small(this, "📋 יומן", "#12265c"); row.addView(d, lp); d.setOnClickListener(v -> diary(c));
        if (open) { Button k = small(this, "🔒 נעל עכשיו", "#8e1b1b"); row.addView(k, lp); k.setOnClickListener(v -> { k.setEnabled(false); run(() -> Remote.lockNow(this, c), "🔒 נשלח. המחשב יינעל תוך דקה בערך"); }); }
        if (quiet) { Button k = small(this, "הסר מהרשימה", "#777777"); row.addView(k, lp); k.setOnClickListener(v -> run(() -> Remote.forget(this, c), "הוסר מהרשימה")); }
        l.addView(row); return l;
    }
    private interface Job { void go() throws Exception; }
    private void run(Job j, String ok) { new Thread(() -> { boolean f = true; try { j.go(); } catch (Exception e) { f = false; } final boolean x = f; runOnUiThread(() -> { Toast.makeText(this, x ? ok : "לא הצליח. בדוק שיש אינטרנט", Toast.LENGTH_LONG).show(); last = ""; load(); }); }).start(); }

    private void diary(JSONObject c) {
        JSONArray a = c.optJSONArray("log"); StringBuilder b = new StringBuilder(); SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        for (int i = a == null ? -1 : a.length() - 1; i >= 0; i--) { JSONObject o = a.optJSONObject(i); if (o != null) b.append(f.format(new Date(o.optLong("t")))).append(" – ").append(o.optString("x")).append("\n"); }
        new AlertDialog.Builder(this).setTitle("📋 " + c.optString("name")).setMessage(b.length() == 0 ? "עוד אין רישומים" : b.toString()).setPositiveButton("סגור", null).show();
    }
    private void connect() {
        String s = Remote.code(this);
        new AlertDialog.Builder(this).setTitle("➕ חיבור מחשב")
            .setMessage("קוד החיבור:\n\n\u200e" + s.substring(0, 4) + "  " + s.substring(4, 8) + "  " + s.substring(8) + "\n\nבמחשב: הגדרות משמרת הקודש ← הקוד ← \"אישור מהטלפון\". כותבים שם את הקוד הזה ושם למחשב.\n\nמי שיש לו את הקוד הזה יכול לאשר במקומך. אל תשאיר אותו גלוי.")
            .setPositiveButton("סגור", null).show();
    }
}
