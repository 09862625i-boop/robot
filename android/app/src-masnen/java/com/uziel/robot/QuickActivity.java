package com.uziel.robot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** The open settings (no code needed): synagogue and home. Nothing here weakens the filter. */
public class QuickActivity extends Activity {
    static final String ELIEZER = "com.uziel.eliezer";

    @Override protected void onResume() { super.onResume(); show(); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) show(); }   // back from the covering screen: "full exit" appears

    private void show() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        l.setPadding(p, p, p, p);
        l.addView(Ui.title(this, "הגדרות", 26));

        head(l, "✡️ בית כנסת");
        if (Shul.active(this)) {   // he is in the 5-minute break
            l.addView(Ui.bigButton(this, "🔔 יציאה מלאה ממצב בית כנסת", v -> { Shul.off(this); tell("com.uziel.SHUL_EXIT"); say("הטלפון חזר לרגיל"); show(); }));
            l.addView(Ui.bigButton(this, "✡️ חזרה למצב בית כנסת עכשיו", v -> enter()));
        } else l.addView(Ui.bigButton(this, "✡️ כניסה למצב בית כנסת", v -> enter()));
        l.addView(Ui.bigButton(this, "📍 שמור את המקום כבית כנסת", v -> place("shul")));
        note(l, "הכניסה עובדת בכל מקום, גם בלי לשמור. שמירת המקום – כדי שבפעם הבאה זה יקרה לבד.");

        note(l, "🔋 חיסכון בסוללה בבית כנסת: " + (!Saver.wanted(this) ? "כבוי בהגדרות האפליקציה." : Saver.allowed(this) ? "✅ פועל לבד." : "המסך מתעמעם לבד. לחיסכון המלא חסר אישור חד-פעמי מהמחשב."));

        head(l, "🏠 בית");
        l.addView(Ui.bigButton(this, "🏠 כניסה למצב בית", v -> { if (!Shul.homeEnabled(this)) { say("מצב בית כבוי בהגדרות האפליקציה"); return; } Shul.home(this, true, true); }));
        l.addView(Ui.bigButton(this, "📍 שמור את המקום כבית שלי", v -> place("home")));

        head(l, "🔗 קישורים מהודעות");
        if (LinkActivity.isOpener(this)) note(l, Prefs.links(this) ? "✅ פועל. קישור מהודעה נפתח בלי קוד, וגם הקישורים שבתוכו." : "כבוי בהגדרות האפליקציה.");
        else {
            l.addView(Ui.bigButton(this, "🔗 הפעל פתיחת קישורים מהודעות", v -> LinkActivity.askOpener(this)));
            note(l, "ייפתח חלון של הטלפון. בחר \"משמרת הקודש\" ואשר. פעם אחת בלבד.");
        }

        head(l, "💬 קלוד שלי");
        l.addView(Ui.bigButton(this, "💬 פתיחת קלוד שלי", v -> startActivity(new Intent(this, ClaudeWindow.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))));
        l.addView(Ui.bigButton(this, "📌 הוספת האייקון למסך הבית", v -> ClaudeWindow.pinOrSay(this)));

        head(l, "🔎 צלילים");
        l.addView(Ui.bigButton(this, "🔎 מי עושה את הצליל?", v -> new android.app.AlertDialog.Builder(this).setTitle("🔎 מי עושה את הצליל?")
            .setMessage(Noise.report()).setPositiveButton("סגור", null).show()));
        note(l, "כשהטלפון מצפצף ולא ברור למה – כאן רואים איזו אפליקציה שלחה התראה ואיזה צליל נשמע.");

        l.addView(Ui.bigButton(this, "חזרה", v -> finish()));
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(Color.parseColor("#f4f5f7"));
        s.addView(l);
        setContentView(s);
    }

    @Override protected void onActivityResult(int q, int r, Intent d) { super.onActivityResult(q, r, d); if (q == LinkActivity.ROLE) LinkActivity.roleResult(this); }

    private void enter() {
        if (!Shul.enabled(this)) { say("הנעילה בבית כנסת כבויה בהגדרות האפליקציה"); return; }
        tell("com.uziel.SHUL_ENTER");      // Eliezer silences the phone and watches when he leaves
        Shul.on(this, "");                 // and the screen covers the phone right away
    }
    private void tell(String action) { sendBroadcast(new Intent(action).setClassName(ELIEZER, "com.uziel.robot.ShulExit").addFlags(Intent.FLAG_RECEIVER_FOREGROUND)); }
    private void place(String what) {
        try {
            startActivity(new Intent().setClassName(ELIEZER, "com.uziel.robot.MainActivity").putExtra("place", what).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            say("אליעזר נפתח ושומר את המקום. חכה כמה שניות");
        } catch (Exception e) { say("צריך שאליעזר יהיה מותקן"); }
    }
    private void say(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    private void head(LinearLayout l, String s) { TextView t = Ui.title(this, s, 21); t.setGravity(Gravity.START); t.setPadding(0, Ui.dp(this, 20), 0, 0); l.addView(t); }
    private void note(LinearLayout l, String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(15); t.setTextColor(Color.parseColor("#555555")); t.setPadding(0, Ui.dp(this, 6), 0, 0); l.addView(t); }
}
