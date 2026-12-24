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

/** 🖥️ "המחשבים שלי" – opened only from the menu behind the code: the state of each computer, which sites were entered from it, and the connection code. */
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
            List<JSONObject> c = null; String err = null;
            try { if (!hello) { Remote.hello(this); hello = true; } c = Remote.computers(this); }
            catch (Remote.NoBox e) { err = "החיבור למחשבים עוד לא הופעל. עושים את זה פעם אחת מהמחשב, יחד עם קלוד."; }
            catch (Exception e) { err = "אין תשובה כרגע. בדוק שיש אינטרנט. מנסה שוב..."; }
            final List<JSONObject> fc = c; final String fe = err;
            runOnUiThread(() -> { busy = false; if (isFinishing()) return; if (fe != null) state.setText(fe); else draw(fc); if (on) h.postDelayed(tick, 15000); });
        }).start();
    }

    private void draw(List<JSONObject> cs) {
        state.setText(cs.isEmpty() ? "עוד לא חובר מחשב." : "");
        String sig = cs + "|" + System.currentTimeMillis() / 60000; if (sig.equals(last)) return; last = sig;
        list.removeAllViews();
        for (JSONObject c : cs) list.addView(computer(c), gap());
    }
    private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.topMargin = Ui.dp(this, 14); return l; }

    static LinearLayout card(Activity a, String color) {
        LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); int p = Ui.dp(a, 14); l.setPadding(p, p, p, p); l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setColor(Color.parseColor(color)); d.setCornerRadius(Ui.dp(a, 14)); l.setBackground(d); return l;
    }
    private static TextView line(Activity a, String s, float size, boolean bold) { TextView t = new TextView(a); t.setText(s); t.setTextSize(size); t.setTextColor(Color.parseColor("#222222")); if (bold) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); t.setPadding(0, Ui.dp(a, 3), 0, 0); return t; }
    private static Button small(Activity a, String s, String bg) {
        Button b = new Button(a); b.setText(s); b.setTextSize(17); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setStateListAnimator(null); b.setPadding(4, 4, 4, 4);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(); d.setColor(Color.parseColor(bg)); d.setCornerRadius(Ui.dp(a, 12)); b.setBackground(d); return b;
    }

    private LinearLayout computer(final JSONObject c) {
        LinearLayout l = card(this, "#ffffff");
        long at = c.optLong("at"), until = c.optLong("until"); boolean open = until > System.currentTimeMillis(), quiet = System.currentTimeMillis() - at > 3 * 3600_000L;
        l.addView(line(this, "🖥️ " + c.optString("name"), 20, true));
        l.addView(line(this, open ? "🔓 פתוח עד " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(until)) : "🔒 מוגן", 17, false));
        l.addView(line(this, (quiet ? "⚪ לא דיווח מאז: " : "🟢 דיווח אחרון: ") + Remote.ago(at) + (quiet ? "\n(המחשב או כרום כבויים, או שההגנה לא פועלת)" : ""), 15, false));
        LinearLayout row = new LinearLayout(this); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 50), 1); int g = Ui.dp(this, 4); lp.setMargins(g, g, g, g);
        Button w = small(this, "🌐 לאן נכנסו", "#1f7a43"); row.addView(w, lp); w.setOnClickListener(v -> visits(c));
        Button d = small(this, "📋 אירועים", "#12265c"); row.addView(d, lp); d.setOnClickListener(v -> diary(c));
        l.addView(row); row = new LinearLayout(this);
        Button e = small(this, "🗑️ מחק יומן", "#777777"); row.addView(e, lp); e.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("🗑️ מחיקת היומן")
            .setMessage("למחוק את כל היומן של \"" + c.optString("name") + "\"? אי אפשר לשחזר אותו.").setPositiveButton("מחק", (x, y) -> run(() -> Remote.clear(this, c.getString("pc")), "🗑️ היומן נמחק")).setNegativeButton("ביטול", null).show());
        if (open) { Button k = small(this, "🔒 נעל עכשיו", "#8e1b1b"); row.addView(k, lp); k.setOnClickListener(v -> { k.setEnabled(false); run(() -> Remote.lockNow(this, c), "🔒 נשלח. המחשב יינעל תוך דקה בערך"); }); }
        if (quiet) { Button k = small(this, "הסר מהרשימה", "#777777"); row.addView(k, lp); k.setOnClickListener(v -> run(() -> Remote.forget(this, c), "הוסר מהרשימה")); }
        l.addView(row); return l;
    }
    private interface Job { void go() throws Exception; }
    private void run(Job j, String ok) { new Thread(() -> { boolean f = true; try { j.go(); } catch (Exception e) { f = false; } final boolean x = f; runOnUiThread(() -> { Toast.makeText(this, x ? ok : "לא הצליח. בדוק שיש אינטרנט", Toast.LENGTH_LONG).show(); last = ""; load(); }); }).start(); }

    private void visits(final JSONObject c) {
        final AlertDialog wait = new AlertDialog.Builder(this).setMessage("טוען את היומן...").show();
        new Thread(() -> {
            List<Object[]> l = null; try { l = Remote.visits(this, c.optString("pc")); } catch (Exception ignored) {}
            final List<Object[]> v = l;
            runOnUiThread(() -> {
                if (isFinishing()) return; try { wait.dismiss(); } catch (Exception ignored) {}
                if (v == null) { Toast.makeText(this, "אין תשובה. בדוק שיש אינטרנט", Toast.LENGTH_LONG).show(); return; }
                StringBuilder b = new StringBuilder(); SimpleDateFormat day = new SimpleDateFormat("EEEE dd/MM", new Locale("he")), hr = new SimpleDateFormat("HH:mm", Locale.US); String was = "";
                for (Object[] x : v) {
                    Date t = new Date((Long) x[0]); String dd = day.format(t);
                    if (!dd.equals(was)) { b.append(was.isEmpty() ? "" : "\n").append("📅 ").append(dd).append("\n"); was = dd; }
                    b.append(hr.format(t)).append("  \u2066").append(x[1]).append("\u2069").append((Boolean) x[2] ? "  🕶️ בסתר" : "").append("\n");
                }
                new AlertDialog.Builder(this).setTitle("🌐 " + c.optString("name")).setMessage(b.length() == 0 ? "עוד אין כניסות ביומן." : b.toString()).setPositiveButton("סגור", null).show();
            });
        }).start();
    }
    private void diary(JSONObject c) {
        JSONArray a = c.optJSONArray("log"); StringBuilder b = new StringBuilder(); SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        for (int i = a == null ? -1 : a.length() - 1; i >= 0; i--) { JSONObject o = a.optJSONObject(i); if (o != null && o.optLong("t") > c.optLong("cleared")) b.append(f.format(new Date(o.optLong("t")))).append(" – ").append(o.optString("x")).append("\n"); }
        new AlertDialog.Builder(this).setTitle("📋 " + c.optString("name")).setMessage(b.length() == 0 ? "אין אירועים." : b.toString()).setPositiveButton("סגור", null).show();
    }
    private void connect() {
        String s = Remote.code(this);
        new AlertDialog.Builder(this).setTitle("➕ חיבור מחשב")
            .setMessage("קוד החיבור:\n\n\u200e" + s.substring(0, 4) + "  " + s.substring(4, 8) + "  " + s.substring(8) + "\n\nבמחשב: הגדרות משמרת הקודש ← הקוד ← \"חיבור לטלפון\". כותבים שם את הקוד הזה ושם למחשב.\n\nמי שיש לו את הקוד הזה יכול לראות את היומן. אל תשאיר אותו גלוי.")
            .setPositiveButton("סגור", null).show();
    }
}
