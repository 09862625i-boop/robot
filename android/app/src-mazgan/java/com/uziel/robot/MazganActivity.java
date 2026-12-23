package com.uziel.robot;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;

// "מזגן" – infrared remote for 3 air conditioners + Shabbat clock. Everything in Hebrew, big buttons.
public class MazganActivity extends Activity {
    static final String[] MODES = {"אוטומטי", "קירור ❄", "ייבוש 💧", "מאוורר 🌀", "חימום ☀"};
    static final String[] FANS = {"אוטומטי", "חלש", "בינוני", "חזק"};
    static final String[] DAYS = {"כל יום", "שישי ושבת", "רק שבת"};

    static final int BG = Color.parseColor("#0F2233");
    static final int CARD = Color.parseColor("#1B3A52");
    static final int BLUE = Color.parseColor("#2E86DE");
    static final int GREEN = Color.parseColor("#27AE60");
    static final int RED = Color.parseColor("#E74C3C");
    static final int ORANGE = Color.parseColor("#E67E22");
    static final int GRAY = Color.parseColor("#5D6D7E");

    int room = 0;
    IrCodes.State st;
    TextView bigTemp, info;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        Store.scheduleAll(this);
        if (Store.p(this).getBoolean("checked", false) && IrCodes.hasIr(this)) showRemote();
        else showCheck();
    }

    // ================= helpers =================
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(8), dp(6), dp(8), dp(6));
        return t;
    }

    Button btn(String s, int color, int sp, View.OnClickListener on) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(sp);
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(18));
        b.setBackground(g);
        b.setOnClickListener(on);
        b.setMinHeight(dp(72));
        return b;
    }

    LinearLayout.LayoutParams lp(float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        p.setMargins(dp(6), dp(6), dp(6), dp(6));
        return p;
    }

    LinearLayout.LayoutParams full() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(dp(6), dp(6), dp(6), dp(6));
        return p;
    }

    void setPage(View content) {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        sv.addView(content);
        setContentView(sv);
    }

    void buzz() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE));
            else v.vibrate(40);
        } catch (Throwable ignored) { }
    }

    // ================= screen 1: infrared check =================
    void showCheck() {
        LinearLayout l = col();
        l.setPadding(dp(16), dp(24), dp(16), dp(24));
        l.addView(text("בדיקת אינפרא-אדום", 30, Color.WHITE, true), full());
        boolean has = IrCodes.hasIr(this);
        if (has) {
            l.addView(text("✅ יש! בטלפון שלך יש משדר אינפרא-אדום.", 24, Color.parseColor("#7DFF9B"), true), full());
            StringBuilder sb = new StringBuilder();
            try {
                ConsumerIrManager ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);
                ConsumerIrManager.CarrierFrequencyRange[] r = ir.getCarrierFrequencies();
                if (r != null && r.length > 0) {
                    sb.append("תדרים נתמכים: ");
                    for (ConsumerIrManager.CarrierFrequencyRange f : r)
                        sb.append(f.getMinFrequency() / 1000).append("–").append(f.getMaxFrequency() / 1000).append(" קילוהרץ  ");
                }
            } catch (Throwable ignored) { }
            if (sb.length() > 0) l.addView(text(sb.toString(), 16, Color.LTGRAY, false), full());
            l.addView(text("איך משתמשים: מכוונים את החלון השחור הקטן שבקצה העליון של הטלפון אל המזגן, ממרחק של עד כמה מטרים.", 19, Color.WHITE, false), full());
            l.addView(btn("המשך לשלט ←", GREEN, 26, v -> {
                Store.p(this).edit().putBoolean("checked", true).apply();
                showRemote();
            }), full());
        } else {
            l.addView(text("❌ לא נמצא משדר אינפרא-אדום בטלפון.", 24, Color.parseColor("#FF8A80"), true), full());
            l.addView(text("ייתכן שלטלפון אין משדר, או שהחלון השחור בקצה הוא משהו אחר (למשל חיישן). בלי משדר האפליקציה לא תוכל להפעיל את המזגן.", 19, Color.WHITE, false), full());
            l.addView(btn("לבדוק שוב", BLUE, 24, v -> showCheck()), full());
            l.addView(btn("להיכנס לשלט בכל זאת", GRAY, 20, v -> showRemote()), full());
        }
        setPage(l);
    }

    // ================= screen 2: the remote =================
    void showRemote() {
        st = Store.state(this, room);
        LinearLayout l = col();
        l.setPadding(dp(10), dp(12), dp(10), dp(20));

        // room selector
        int n = Store.count(this);
        if (room >= n) room = 0;
        LinearLayout rooms = row();
        for (int i = 0; i < n; i++) {
            if (i > 0 && i % 3 == 0) { l.addView(rooms, full()); rooms = row(); }
            final int idx = i;
            Button rb = btn(Store.name(this, i), i == room ? BLUE : CARD, 18, v -> { room = idx; showRemote(); });
            rb.setOnLongClickListener(v -> { roomMenu(idx); return true; });
            rooms.addView(rb, lp(1));
        }
        l.addView(rooms, full());
        l.addView(btn("➕ הוספת מזגן חדש (חיפוש אוטומטי)", Color.parseColor("#117A65"), 18, v -> addSearch()), full());

        // display
        LinearLayout disp = col();
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(24));
        disp.setBackground(g);
        disp.setPadding(dp(8), dp(10), dp(8), dp(10));
        disp.addView(text(Store.name(this, room), 22, Color.parseColor("#AED6F1"), true));
        bigTemp = text("", 72, Color.WHITE, true);
        disp.addView(bigTemp);
        info = text("", 20, Color.WHITE, false);
        disp.addView(info);
        l.addView(disp, full());
        refresh();

        // on / off
        LinearLayout r1 = row();
        r1.addView(btn("הדלקה", GREEN, 28, v -> { st.power = true; send(IrCodes.K_POWER); }), lp(1));
        r1.addView(btn("כיבוי", RED, 28, v -> { st.power = false; send(IrCodes.K_POWER); }), lp(1));
        l.addView(r1, full());

        // temperature
        LinearLayout r2 = row();
        r2.addView(btn("＋  חם יותר", ORANGE, 26, v -> {
            if (st.temp < 30) st.temp++;
            st.power = true; send(IrCodes.K_UP);
        }), lp(1));
        r2.addView(btn("－  קר יותר", BLUE, 26, v -> {
            if (st.temp > 16) st.temp--;
            st.power = true; send(IrCodes.K_DOWN);
        }), lp(1));
        l.addView(r2, full());

        // mode + fan
        LinearLayout r3 = row();
        r3.addView(btn("מצב", GRAY, 24, v -> pick("בחר מצב", MODES, i -> { st.mode = i; st.power = true; send(IrCodes.K_MODE); })), lp(1));
        r3.addView(btn("מאוורר", GRAY, 24, v -> pick("בחר עוצמת מאוורר", FANS, i -> { st.fan = i; st.power = true; send(IrCodes.K_FAN); })), lp(1));
        l.addView(r3, full());

        // quick: cool 24 / heat 26
        LinearLayout r4 = row();
        r4.addView(btn("❄ קירור 24°", Color.parseColor("#1F618D"), 22, v -> {
            st.power = true; st.mode = 1; st.temp = 24; send(IrCodes.K_MODE);
        }), lp(1));
        r4.addView(btn("☀ חימום 26°", Color.parseColor("#A04000"), 22, v -> {
            st.power = true; st.mode = 4; st.temp = 26; send(IrCodes.K_MODE);
        }), lp(1));
        l.addView(r4, full());

        // swing + turbo
        LinearLayout r5 = row();
        r5.addView(btn("נדנוד כנפיים", GRAY, 20, v -> { st.swing = !st.swing; st.power = true; send(IrCodes.K_SWING); }), lp(1));
        r5.addView(btn("טורבו", GRAY, 20, v -> { st.turbo = !st.turbo; st.power = true; send(IrCodes.K_TURBO); }), lp(1));
        l.addView(r5, full());

        // timer inside the unit
        l.addView(btn("⏰ טיימר בזיכרון המזגן", Color.parseColor("#B9770E"), 24, v -> showUnitTimer()), full());

        // Shabbat clock
        l.addView(btn("🕯 שעון שבת", Color.parseColor("#7D3C98"), 26, v -> showShabbat()), full());

        // settings
        LinearLayout r6 = row();
        r6.addView(btn("סוג שלט: " + Store.roomType(this, room), CARD, 16, v -> chooseType()), lp(1));
        r6.addView(btn("בדיקת אינפרא-אדום", CARD, 16, v -> showCheck()), lp(1));
        l.addView(r6, full());
        l.addView(btn("🔎 בדיקה אוטומטית של כל הסוגים", Color.parseColor("#117A65"), 20, v -> autoTest()), full());
        l.addView(text("טיפ: לחיצה ארוכה על שם חדר – לשנות את השם.", 15, Color.LTGRAY, false), full());

        setPage(l);
    }

    void refresh() {
        if (bigTemp == null) return;
        bigTemp.setText(st.temp + "°");
        String s = (st.power ? "דולק" : "כבוי") + "  •  " + MODES[st.mode] + "\nמאוורר: " + FANS[st.fan]
                + (st.swing ? "  •  נדנוד" : "") + (st.turbo ? "  •  טורבו" : "");
        info.setText(s);
        bigTemp.setAlpha(st.power ? 1f : 0.4f);
    }

    void send(int key) {
        buzz();
        String err = IrCodes.send(this, Store.roomType(this, room), st, key);
        Store.saveState(this, room, st);
        refresh();
        Toast.makeText(this, err != null ? err : "נשלח ✔", err != null ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    interface Picked { void on(int i); }

    void pick(String title, String[] items, Picked p) {
        new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, i) -> p.on(i)).show();
    }

    void renameRoom(int idx) {
        EditText e = new EditText(this);
        e.setText(Store.name(this, idx));
        e.setTextSize(22);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("שם חדש לחדר").setView(e)
                .setPositiveButton("שמור", (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.length() > 0) Store.setName(this, idx, n);
                    showRemote();
                })
                .setNegativeButton("ביטול", null).show();
    }

    void chooseType() {
        String[] items = new String[IrCodes.TYPES];
        for (int i = 1; i <= IrCodes.TYPES; i++) items[i - 1] = "סוג " + i + " – " + IrCodes.TYPE_NAMES[i];
        new AlertDialog.Builder(this).setTitle("סוג שלט ל" + Store.name(this, room))
                .setItems(items, (d, i) -> { Store.setRoomType(this, room, i + 1); showRemote(); }).show();
    }

    void roomMenu(int idx) {
        String[] items = {"שינוי שם", "שינוי סוג שלט", "מחיקת המזגן מהרשימה"};
        new AlertDialog.Builder(this).setTitle(Store.name(this, idx)).setItems(items, (d, i) -> {
            if (i == 0) renameRoom(idx);
            else if (i == 1) { room = idx; chooseType(); }
            else new AlertDialog.Builder(this).setTitle("למחוק את \"" + Store.name(this, idx) + "\"?")
                    .setPositiveButton("כן, למחוק", (d2, w) -> { Store.deleteRoom(this, idx); room = 0; showRemote(); })
                    .setNegativeButton("לא", null).show();
        }).show();
    }

    // ===== automatic search: tries every type until the user says it turned on, then saves it with a name =====
    boolean searching = false;

    void addSearch() {
        final TextView big = text("", 30, Color.WHITE, true);
        LinearLayout box = col();
        box.setPadding(dp(10), dp(10), dp(10), dp(10));
        box.addView(text("כוון את הטלפון למזגן הכבוי. כשהמזגן נדלק או מצפצף – לחץ מיד על הכפתור הירוק.", 18, Color.BLACK, false));
        box.addView(big);
        final int[] cur = {0};
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("חיפוש אוטומטי").setView(box)
                .setPositiveButton("✅ נדלק! עצור", (dd, w) -> {
                    searching = false;
                    int type = IrCodes.SEARCH[Math.max(0, cur[0] - 1) % IrCodes.SEARCH.length];
                    askNameAndSave(type);
                })
                .setNegativeButton("ביטול", (dd, w) -> searching = false).create();
        d.show();
        big.setTextColor(Color.BLACK);
        searching = true;
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final IrCodes.State s = new IrCodes.State();
        s.power = true; s.mode = 1; s.temp = 24; s.fan = 0;
        Runnable step = new Runnable() {
            int round = 1;
            public void run() {
                if (!searching || !d.isShowing()) { searching = false; return; }
                if (cur[0] >= IrCodes.SEARCH.length) { cur[0] = 0; round++; }
                int type = IrCodes.SEARCH[cur[0]];
                cur[0]++;
                big.setText("מנסה " + cur[0] + " מתוך " + IrCodes.SEARCH.length + (round > 1 ? " (סבב " + round + ")" : "") + "\n" + IrCodes.TYPE_NAMES[type]);
                buzz();
                IrCodes.send(MazganActivity.this, type, s, IrCodes.K_POWER);
                if (round <= 2) h.postDelayed(this, 5000);
                else big.setText("לא נמצא סוג מתאים 😕\nנסה מקרוב יותר, או כתוב לClaude את שם המזגן.");
            }
        };
        h.postDelayed(step, 800);
    }

    void askNameAndSave(int type) {
        EditText e = new EditText(this);
        e.setTextSize(22);
        e.setHint("למשל: מזגן במשרד");
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle("נמצא! (" + IrCodes.TYPE_NAMES[type] + ")\nאיך לקרוא למזגן?").setView(e)
                .setPositiveButton("שמור", (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.length() == 0) n = "מזגן " + (Store.count(this) + 1);
                    room = Store.addRoom(this, n, type);
                    IrCodes.State s = Store.state(this, room);
                    s.power = true; s.mode = 1; s.temp = 24;
                    Store.saveState(this, room, s);
                    Toast.makeText(this, "נשמר ✔", Toast.LENGTH_SHORT).show();
                    showRemote();
                })
                .setNegativeButton("ביטול", null).show();
    }

    // ================= screen 3: Shabbat clock =================
    void showShabbat() {
        LinearLayout l = col();
        l.setPadding(dp(10), dp(12), dp(10), dp(20));
        l.addView(text("🕯 שעון שבת", 30, Color.WHITE, true), full());
        l.addView(text("הטלפון ישלח את הפקודה בעצמו בשעה שקבעת.\nחשוב: להשאיר את הטלפון מחובר למטען, כשהחלון השחור מכוון אל המזגן.", 17, Color.parseColor("#F9E79F"), false), full());

        if (Build.VERSION.SDK_INT >= 31) {
            AlarmManager am = (AlarmManager) getSystemService(Context.ALARM_SERVICE);
            if (am != null && !am.canScheduleExactAlarms()) {
                l.addView(text("⚠ כדי שהשעון יפעל בדיוק בזמן, צריך לאשר \"התראות ותזכורות\".", 17, Color.parseColor("#FF8A80"), true), full());
                l.addView(btn("לאשר עכשיו", ORANGE, 20, v -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName())));
                    } catch (Throwable t) {
                        Toast.makeText(this, "לא הצלחתי לפתוח את ההגדרה", Toast.LENGTH_LONG).show();
                    }
                }), full());
            }
        }

        final ArrayList<Store.Timer> list = Store.timers(this);
        if (list.isEmpty()) l.addView(text("עדיין אין תזמונים. לחץ על \"הוסף תזמון\".", 19, Color.LTGRAY, false), full());
        for (int i = 0; i < list.size(); i++) {
            final int idx = i;
            final Store.Timer t = list.get(i);
            LinearLayout card = col();
            GradientDrawable g = new GradientDrawable();
            g.setColor(t.on ? CARD : Color.parseColor("#2C2C2C"));
            g.setCornerRadius(dp(18));
            card.setBackground(g);
            card.setPadding(dp(6), dp(8), dp(6), dp(8));
            String title = (t.turnOn ? "🟢 הדלקה" : "🔴 כיבוי") + "  " + Store.two(t.hour) + ":" + Store.two(t.minute);
            card.addView(text(title, 28, Color.WHITE, true));
            card.addView(text(Store.name(this, t.room) + "  •  " + Store.daysText(t.days) + (t.on ? "" : "  •  מושבת"), 18, Color.parseColor("#AED6F1"), false));
            LinearLayout r = row();
            r.addView(btn("שינוי", BLUE, 18, v -> editTimer(list, idx)), lp(1));
            r.addView(btn(t.on ? "השבתה" : "הפעלה", GRAY, 18, v -> {
                t.on = !t.on; Store.saveTimers(this, list); showShabbat();
            }), lp(1));
            r.addView(btn("מחיקה", RED, 18, v -> new AlertDialog.Builder(this).setTitle("למחוק את התזמון?")
                    .setPositiveButton("כן, למחוק", (d, w) -> { list.remove(idx); Store.saveTimers(this, list); showShabbat(); })
                    .setNegativeButton("לא", null).show()), lp(1));
            card.addView(r);
            l.addView(card, full());
        }

        if (list.size() < Store.MAX_TIMERS)
            l.addView(btn("➕ הוסף תזמון", GREEN, 24, v -> editTimer(list, -1)), full());
        l.addView(btn("→ חזרה לשלט", GRAY, 22, v -> showRemote()), full());
        setPage(l);
    }

    // ===== one clear screen for a timer: what → which AC → which days → time (digits, big +/- buttons) =====
    Store.Timer edit;
    int editIdx;
    ArrayList<Store.Timer> editList;

    void editTimer(ArrayList<Store.Timer> list, int idx) {
        editList = list; editIdx = idx;
        if (idx >= 0) {
            Store.Timer o = list.get(idx);
            edit = new Store.Timer();
            edit.on = o.on; edit.room = o.room; edit.turnOn = o.turnOn; edit.hour = o.hour; edit.minute = o.minute; edit.days = o.days;
        } else {
            edit = new Store.Timer();
            edit.room = room;
            java.util.Calendar c = java.util.Calendar.getInstance();
            edit.hour = c.get(java.util.Calendar.HOUR_OF_DAY);
            edit.minute = (c.get(java.util.Calendar.MINUTE) / 5) * 5;
        }
        showTimerEditor();
    }

    void showTimerEditor() {
        final Store.Timer t = edit;
        LinearLayout l = col();
        l.setPadding(dp(10), dp(12), dp(10), dp(20));
        l.addView(text(editIdx < 0 ? "תזמון חדש" : "שינוי תזמון", 28, Color.WHITE, true), full());

        // 1. what
        l.addView(text("1. מה לעשות?", 20, Color.parseColor("#F9E79F"), true), full());
        LinearLayout r1 = row();
        r1.addView(btn("🟢 הדלקה", t.turnOn ? GREEN : CARD, 24, v -> { t.turnOn = true; showTimerEditor(); }), lp(1));
        r1.addView(btn("🔴 כיבוי", !t.turnOn ? RED : CARD, 24, v -> { t.turnOn = false; showTimerEditor(); }), lp(1));
        l.addView(r1, full());

        // 2. which AC
        l.addView(text("2. איזה מזגן?", 20, Color.parseColor("#F9E79F"), true), full());
        int n = Store.count(this);
        LinearLayout rr = row();
        for (int i = 0; i < n; i++) {
            if (i > 0 && i % 3 == 0) { l.addView(rr, full()); rr = row(); }
            final int idx = i;
            rr.addView(btn(Store.name(this, i), t.room == i ? BLUE : CARD, 18, v -> { t.room = idx; showTimerEditor(); }), lp(1));
        }
        l.addView(rr, full());

        // 3. days
        l.addView(text("3. באילו ימים? (אפשר לבחור כמה)", 20, Color.parseColor("#F9E79F"), true), full());
        boolean every = (t.days & 127) == 127;
        l.addView(btn(every ? "✔ כל יום" : "כל יום", every ? BLUE : CARD, 22, v -> { t.days = 127; showTimerEditor(); }), full());
        LinearLayout d1 = row(), d2 = row();
        for (int i = 0; i < 7; i++) {
            final int bit = 1 << i;
            boolean onDay = !every && (t.days & bit) != 0;
            Button db = btn((onDay ? "✔ " : "") + Store.DAY_FULL[i], onDay ? BLUE : CARD, 18, v -> {
                if ((t.days & 127) == 127) t.days = 0;
                t.days ^= bit;
                if ((t.days & 127) == 0) t.days = 127;
                showTimerEditor();
            });
            (i < 4 ? d1 : d2).addView(db, lp(1));
        }
        l.addView(d1, full());
        l.addView(d2, full());

        // 4. time
        l.addView(text("4. באיזו שעה?", 20, Color.parseColor("#F9E79F"), true), full());
        l.addView(timeBox(t.hour, t.minute, (h, m) -> { t.hour = h; t.minute = m; }), full());

        // summary + save
        String sum = (t.turnOn ? "הדלקה" : "כיבוי") + " של " + Store.name(this, t.room) + "\n" + Store.daysText(t.days) + " בשעה " + Store.two(t.hour) + ":" + Store.two(t.minute);
        l.addView(text(sum, 20, Color.WHITE, true), full());
        l.addView(btn("💾 שמירה", GREEN, 26, v -> {
            t.on = true;
            if (editIdx < 0) editList.add(t); else editList.set(editIdx, t);
            Store.saveTimers(this, editList);
            Toast.makeText(this, "נשמר ✔", Toast.LENGTH_SHORT).show();
            showShabbat();
        }), full());
        l.addView(btn("ביטול", GRAY, 20, v -> showShabbat()), full());
        setPage(l);
    }

    interface TimeChanged { void on(int h, int m); }

    // digital clock: big numbers with ▲▼ buttons, 24-hour, no clock hands
    LinearLayout timeBox(int h0, int m0, TimeChanged cb) {
        final int[] hm = {h0, m0};
        LinearLayout box = col();
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(20));
        box.setBackground(g);
        box.setPadding(dp(6), dp(6), dp(6), dp(6));
        final TextView disp = text(Store.two(hm[0]) + ":" + Store.two(hm[1]), 56, Color.WHITE, true);
        disp.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        Runnable upd = () -> { disp.setText(Store.two(hm[0]) + ":" + Store.two(hm[1])); cb.on(hm[0], hm[1]); };
        LinearLayout up = row(), down = row();
        up.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        down.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        up.addView(btn("▲ שעה", BLUE, 18, v -> { hm[0] = (hm[0] + 1) % 24; upd.run(); }), lp(1));
        up.addView(btn("▲ 10 דק׳", BLUE, 18, v -> { hm[1] += 10; if (hm[1] >= 60) hm[1] -= 60; upd.run(); }), lp(1));
        up.addView(btn("▲ דקה", BLUE, 18, v -> { hm[1] = (hm[1] + 1) % 60; upd.run(); }), lp(1));
        down.addView(btn("▼ שעה", GRAY, 18, v -> { hm[0] = (hm[0] + 23) % 24; upd.run(); }), lp(1));
        down.addView(btn("▼ 10 דק׳", GRAY, 18, v -> { hm[1] -= 10; if (hm[1] < 0) hm[1] += 60; upd.run(); }), lp(1));
        down.addView(btn("▼ דקה", GRAY, 18, v -> { hm[1] = (hm[1] + 59) % 60; upd.run(); }), lp(1));
        box.addView(up);
        box.addView(disp);
        box.addView(down);
        return box;
    }

    // sends "turn on, cool 24" in every type, 4 seconds apart, showing which type is being sent
    void autoTest() {
        final TextView big = text("", 40, Color.WHITE, true);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("כוון אל המזגן ושים לב מתי הוא מצפצף")
                .setView(big).setNegativeButton("עצור", null).create();
        d.show();
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final IrCodes.State s = new IrCodes.State();
        s.power = true; s.mode = 1; s.temp = 24; s.fan = 0;
        final boolean keep = false;
        for (int t = 1; t <= IrCodes.TYPES; t++) {
            final int type = t;
            h.postDelayed(() -> {
                if (!d.isShowing()) return;
                big.setText("שולח סוג " + type);
                buzz();
                IrCodes.cycles = false;
                String err = IrCodes.send(this, type, s, IrCodes.K_POWER);
                IrCodes.cycles = keep;
                if (err != null) big.setText(err);
            }, (t - 1) * 5000L + 500);
        }
        h.postDelayed(() -> {
            if (d.isShowing()) big.setText("סיימתי.\nבאיזה סוג המזגן צפצף?\nבחר אותו ב\"סוג שלט\".");
        }, IrCodes.TYPES * 5000L + 500);
    }

    // ================= timer stored in the air conditioner itself =================
    int uOn = -1, uOff = -1;

    void showUnitTimer() {
        LinearLayout l = col();
        l.setPadding(dp(10), dp(12), dp(10), dp(20));
        l.addView(text("⏰ טיימר בזיכרון המזגן", 28, Color.WHITE, true), full());
        l.addView(text("קובעים שעת הדלקה ו/או שעת כיבוי, לוחצים \"שלח למזגן\" כשהטלפון מכוון אליו – ומאז המזגן זוכר לבד. אפשר לקחת את הטלפון.\nהטיימר פועל פעם אחת (לא חוזר כל יום). מתאים לסוג שלט 1 (טורנדו).", 17, Color.parseColor("#F9E79F"), false), full());
        l.addView(text("מזגן: " + Store.name(this, room) + "  (ההדלקה תהיה עם ההגדרות שלו: " + st.temp + "°, " + MODES[st.mode] + ")", 18, Color.parseColor("#AED6F1"), false), full());

        LinearLayout r1 = row();
        r1.addView(btn(uOn < 0 ? "שעת הדלקה: אין (לחץ לבחירה)" : "שעת הדלקה:", GREEN, 20, v -> { if (uOn < 0) { uOn = nowPlus(5); showUnitTimer(); } }), lp(3));
        r1.addView(btn("✖", GRAY, 20, v -> { uOn = -1; showUnitTimer(); }), lp(1));
        l.addView(r1, full());
        if (uOn >= 0) l.addView(timeBox(uOn / 60, uOn % 60, (h, m) -> uOn = h * 60 + m), full());

        LinearLayout r2 = row();
        r2.addView(btn(uOff < 0 ? "שעת כיבוי: אין (לחץ לבחירה)" : "שעת כיבוי:", RED, 20, v -> { if (uOff < 0) { uOff = nowPlus(10); showUnitTimer(); } }), lp(3));
        r2.addView(btn("✖", GRAY, 20, v -> { uOff = -1; showUnitTimer(); }), lp(1));
        l.addView(r2, full());
        if (uOff >= 0) l.addView(timeBox(uOff / 60, uOff % 60, (h, m) -> uOff = h * 60 + m), full());

        l.addView(btn("📡 שלח למזגן", BLUE, 26, v -> {
            if (uOn < 0 && uOff < 0) { Toast.makeText(this, "קודם בחר שעת הדלקה או כיבוי", Toast.LENGTH_LONG).show(); return; }
            buzz();
            String e = IrCodes.sendUnitTimer(this, st, uOn, uOff, false);
            Toast.makeText(this, e != null ? e : "נשלח ✔ – המזגן אמור לצפצף. בדוק שמופיע אצלו סימן שעון/טיימר.", Toast.LENGTH_LONG).show();
        }), full());
        l.addView(btn("ביטול הטיימר במזגן", GRAY, 20, v -> {
            buzz();
            String e = IrCodes.sendUnitTimer(this, st, -1, -1, true);
            Toast.makeText(this, e != null ? e : "נשלח ביטול ✔", Toast.LENGTH_LONG).show();
        }), full());
        l.addView(btn("→ חזרה לשלט", GRAY, 22, v -> showRemote()), full());
        setPage(l);
    }

    int nowPlus(int min) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return (c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE) + min) % 1440;
    }
}
