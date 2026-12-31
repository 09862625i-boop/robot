package com.uziel.robot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.view.View;
import android.widget.TextView;

/** The app's own settings, reachable only from behind the code. The user turns options on/off here. */
public class SettingsActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Color.WHITE);
        int p = Ui.dp(this, 16);
        list.setPadding(p, p, p, p);

        list.addView(Ui.title(this, "🛠️ הגדרות האפליקציה", 24));

        // 1) stealth: look normal even when open
        addSwitch(list, "להסתיר שהסינון פתוח",
            "כשתפתח לחצי שעה, המסך וההתראה ייראו כרגיל (\"הסינון פעיל\"), ואף אחד לא יראה שפתחת. רק אתה יודע.",
            Prefs.stealth(this), (v, on) -> Prefs.setStealth(this, on));

        // 2) relock when clearing all windows
        addSwitch(list, "נעילה כשסוגרים את כל החלונות",
            "כשתלחץ על הריבוע למטה ותבחר \"סגור הכול\" – הסינון יינעל מיד בחזרה, גם אם נשארו דקות לפתיחה.",
            Prefs.relockOnClear(this), (v, on) -> Prefs.setRelockOnClear(this, on));

        // 3) synagogue screen
        addSwitch(list, "נעילת הטלפון בבית כנסת",
            "כשאליעזר מזהה שאתה בבית כנסת, מסך \"ומקדשי תיראו אני ה'\" מכסה את כל הטלפון עד שתצא. יציאה נסתרת: להחזיק אצבע על בית המקדש 3 שניות. אחרי 5 דקות הנעילה חוזרת לבד.",
            Shul.enabled(this), (v, on) -> Shul.setEnabled(this, on));

        addSwitch(list, "ניתוק שיחות בבית כנסת",
            "שיחה שמגיעה כשהטלפון נעול בבית כנסת מתנתקת לבד, וביציאה תופיע הודעה מי התקשר. כבוי = השיחה לא מתנתקת, אבל לא שומעים אותה." + (NotifGuard.canQuiet(this) ? "" : " (חסר אישור: משמרת הקודש ← קוד ← 🔔)"),
            NotifGuard.shulCalls(this), (v, on) -> Prefs.sp(this).edit().putBoolean("shulCalls", on).apply());

        addSwitch(list, "חיסכון בסוללה בבית כנסת",
            "כשהטלפון במצב בית כנסת, חיסכון בסוללה נדלק לבד, ונכבה כשיוצאים." + (Saver.allowed(this) ? "" : " (חסר אישור חד-פעמי מהמחשב.)"),
            Saver.wanted(this), (v, on) -> Saver.setWanted(this, on));

        // 3b) home screen
        addSwitch(list, "מצב בית",
            "כשאתה בבית, מסך \"והשיב לב אבות על בנים\" מכסה את הטלפון – תזכורת קטנה. שיחות נכנסות ויוצאות כרגיל. יציאה: להחזיק את כפתור היציאה 3 שניות.",
            Shul.homeEnabled(this), (v, on) -> Shul.setHomeEnabled(this, on));
        final int[] bm = {5, 15, 30, 60, 120, 0};
        final String[] bt = {"אחרי 5 דקות", "אחרי 15 דקות", "אחרי חצי שעה", "אחרי שעה", "אחרי שעתיים", "רק בפעם הבאה שאגיע הביתה"};
        final android.widget.Button back = Ui.bigButton(this, "", null);
        int cur = 0; for (int i = 0; i < bm.length; i++) if (bm[i] == Shul.homeBack(this)) cur = i;
        back.setTextSize(16);
        back.setText("🏠 אחרי יציאה, מצב בית חוזר:\n" + bt[cur]);
        back.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setTitle("מתי מצב בית יחזור?")
            .setItems(bt, (d, w) -> { Shul.setHomeBack(this, bm[w]); back.setText("🏠 אחרי יציאה, מצב בית חוזר:\n" + bt[w]); }).show());
        list.addView(back);

        // 3c) links from messages
        addSwitch(list, "קישורים מהודעות נפתחים בלי קוד",
            "קישור מ-SMS, מייל או וואטסאפ פותח רק את האתר שלו, בלי שורת כתובת ובלי לעבור לאתר אחר. יוטיוב, רשתות חברתיות, חיפוש ואתרים לא ראויים נשארים חסומים.",
            Prefs.links(this), (v, on) -> Prefs.setLinks(this, on));

        // 4) new apps
        addSwitch(list, "חסימה אוטומטית של אפליקציה חדשה",
            "כל אפליקציה שמישהו יתקין מעכשיו תיחסם לבד, עד שתפתח אותה ב\"הגדרות סינון\". האפליקציות שלך (אליעזר, קלוד וכו') לא ייחסמו.",
            Prefs.blockNew(this), (v, on) -> Prefs.setBlockNew(this, on));

        // 4b) automatic app updates (the store does it by itself in the background – only it can)
        list.addView(Ui.bigButton(this, "🔄 עדכון אפליקציות אוטומטי", v -> new android.app.AlertDialog.Builder(this).setTitle("🔄 עדכון אוטומטי")
            .setMessage("מפעילים פעם אחת בלבד. אחר כך האפליקציות מתעדכנות לבד ברקע, בלי לפתוח את החנות, וכשזה נגמר תגיע הודעה ממשמרת הקודש.\n\nעכשיו תיפתח החנות ל-5 דקות:\n1. לחץ על העיגול שלך למעלה.\n2. הגדרות.\n3. העדפות רשת.\n4. עדכון אוטומטי של אפליקציות.\n5. בחר \"דרך כל רשת\" (עובד גם עם הסים; משתמש בחבילת הגלישה). מי שיש לו תמיד Wi-Fi יכול לבחור \"דרך Wi-Fi בלבד\".\n\nאפליקציה שלא תרצה שתתעדכן: בדף שלה בחנות, שלוש הנקודות למעלה, ומבטלים שם \"הפעלת עדכון אוטומטי\".")
            .setPositiveButton("פתח את החנות", (d, w) -> {
                Prefs.openStore(this);
                Intent i = getPackageManager().getLaunchIntentForPackage("com.android.vending");
                if (i != null) startActivity(i); else android.widget.Toast.makeText(this, "לא מצאתי את החנות בטלפון", android.widget.Toast.LENGTH_LONG).show();
            }).setNegativeButton("ביטול", null).show()));

        // 5) how long the code opens everything
        final android.widget.Button len = Ui.bigButton(this, "", null);
        len.setText("⏱️ זמן הפתיחה אחרי הקוד: " + Prefs.unlockMins(this) + " דקות");
        len.setOnClickListener(v -> {
            final int[] m = {5, 15, 30, 60};
            new android.app.AlertDialog.Builder(this).setTitle("לכמה זמן לפתוח?")
                .setItems(new String[]{"5 דקות", "15 דקות", "30 דקות", "60 דקות"}, (d, w) -> {
                    Prefs.setUnlockMins(this, m[w]);
                    len.setText("⏱️ זמן הפתיחה אחרי הקוד: " + m[w] + " דקות");
                }).show();
        });
        list.addView(len);

        // 6) the diary
        list.addView(Ui.bigButton(this, "📋 יומן: מה נחסם ומי ניסה קוד", v -> {
            String l = Prefs.sp(this).getString("log", "");
            new android.app.AlertDialog.Builder(this).setTitle("📋 יומן").setMessage(l.isEmpty() ? "עוד אין רישומים" : l)
                .setPositiveButton("סגור", null).setNegativeButton("מחק הכול", (d, w) -> Prefs.sp(this).edit().remove("log").apply()).show();
        }));

        ScrollView sc = new ScrollView(this);
        sc.addView(list);
        setContentView(sc);
    }

    private interface OnSet { void set(Switch v, boolean on); }

    private void addSwitch(LinearLayout root, String title, String desc, boolean on, final OnSet cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int m = Ui.dp(this, 10);
        box.setPadding(m, m, m, m);

        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextSize(19);
        sw.setTextColor(Color.BLACK);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((v, c) -> cb.set(sw, c));
        box.addView(sw);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(15);
        d.setTextColor(Color.parseColor("#555555"));
        d.setPadding(0, Ui.dp(this, 4), 0, 0);
        box.addView(d);

        root.addView(box);

        View line = new View(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
        line.setLayoutParams(lp);
        line.setBackgroundColor(Color.parseColor("#eeeeee"));
        root.addView(line);
    }
}
