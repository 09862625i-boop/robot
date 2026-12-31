package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Main screen: setup steps the first time, then only the seal. The menu opens only after the code. */
public class MasnenActivity extends Activity {
    private boolean menu;
    private boolean testing;
    private boolean welcomePending;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.initDefaults(this);
        menu = getIntent().getBooleanExtra("menu", false);
        if (menu) welcomePending = true;
        checkUpdate(false);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    // look online for a newer version; quiet = no message when already up to date
    private void checkUpdate(final boolean loud) {
        new Thread(() -> {
            int now = 0;
            try { now = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (Exception e) {}
            final int cur = now, online = Updater.latest();
            runOnUiThread(() -> {
                if (online > cur) {
                    new AlertDialog.Builder(this)
                        .setTitle("🔄 עדכון חדש זמין")
                        .setMessage("יש גרסה חדשה של משמרת הקודש. להתקין עכשיו? יופיע חלון קצר של הטלפון – לחץ בו \"עדכן\".")
                        .setPositiveButton("התקן עכשיו", (d, w) -> install(online))
                        .setNegativeButton("אחר כך", null).show();
                } else if (loud) {
                    Toast.makeText(this, "✓ משמרת הקודש מעודכנת (גרסה " + cur + ")", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    // ---------- our own update: every step is said on the screen ----------
    private static MasnenActivity top;
    static Activity onTop() { return top; }
    static void updateNews() { MasnenActivity a = top; if (a != null) a.runOnUiThread(a::showNews); }
    private AlertDialog progress;
    private int waiting;   // the version to install as soon as he comes back with the permission

    private void install(final int version) {
        Prefs.setUpdating(this);
        if (!Updater.canInstall(this)) {
            new AlertDialog.Builder(this).setTitle("צריך אישור אחד").setMessage("ייפתח מסך של הטלפון.\n\n1. הדלק את המתג.\n2. חזור אחורה.\n\nהעדכון ימשיך לבד.")
                .setPositiveButton("פתח", (d, w) -> { waiting = version; Prefs.setUpdating(this); Updater.askPermission(this); }).setNegativeButton("ביטול", null).show();
            return;
        }
        closeProgress();
        progress = new AlertDialog.Builder(this).setTitle("🔄 עדכון לגרסה " + version).setMessage("⬇️ מוריד את העדכון...").setNegativeButton("סגור", null).create();
        progress.setCanceledOnTouchOutside(false);
        progress.show();
        final AlertDialog p = progress;
        Updater.run(this, version, t -> runOnUiThread(() -> { if (p.isShowing()) p.setMessage(t); }));
    }
    private void closeProgress() { try { if (progress != null) progress.dismiss(); } catch (Exception ignored) {} progress = null; }

    /** "the update succeeded" or why it did not */
    private void showNews() {
        if (isFinishing()) return;
        if (Updater.justUpdated(this)) {
            ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(22);
            new AlertDialog.Builder(this).setTitle("✅ העדכון הצליח").setMessage("מותקנת עכשיו גרסה " + Updater.current(this) + "."
                + (setupDone() && !NotifGuard.allowed(this) ? "\n\nנשאר אישור אחד לחסימת שיחות וואטסאפ והתראות: היכנס עם הקוד ולחץ על \"🔔 להפעיל חסימת שיחות והתראות\"." : ""))
                .setPositiveButton("הבנתי", null).show();
            return;
        }
        String e = Prefs.sp(this).getString("updErr", "");
        if (e.isEmpty()) return;
        Prefs.sp(this).edit().remove("updErr").apply();
        closeProgress();
        new AlertDialog.Builder(this).setTitle("❌ העדכון לא הצליח").setMessage(e).setPositiveButton("נסה שוב", (d, w) -> checkUpdate(true)).setNegativeButton("סגור", null).show();
    }
    @Override protected void onPause() { super.onPause(); if (top == this) top = null; }
    @Override protected void onDestroy() { closeProgress(); super.onDestroy(); }

    @Override protected void onResume() {
        super.onResume();
        top = this;
        showNews();
        if (waiting > 0) { int v = waiting; waiting = 0; if (Updater.canInstall(this)) install(v); }
        if (Prefs.granting(this)) Prefs.setGranting(this, false);
        NotifGuard.wake(this);
        if (accessibilityOn()) ProtectService.start(this);
        show();
        offerLinks();
    }

    /** once, after the update: links from messages (the phone must be told that we open them) */
    private void offerLinks() {
        if (!setupDone() || LinkActivity.isOpener(this) || Prefs.sp(this).getBoolean("linksAsked", false)) return;
        Prefs.sp(this).edit().putBoolean("linksAsked", true).apply();
        new AlertDialog.Builder(this).setTitle("🔗 קישורים מהודעות")
            .setMessage("קישור שמגיע ב-SMS, במייל או בוואטסאפ יכול להיפתח בלי קוד – רק האתר של הקישור.\n\nלחץ \"הפעל\". בחלון שייפתח בחר \"משמרת הקודש\" ואשר. פעם אחת בלבד.")
            .setPositiveButton("הפעל", (d, w) -> LinkActivity.askOpener(this)).setNegativeButton("לא עכשיו", null).show();
    }
    @Override protected void onActivityResult(int q, int r, Intent d) { super.onActivityResult(q, r, d); if (q == LinkActivity.ROLE) LinkActivity.roleResult(this); }

    private void show() {
        if (welcomePending) { welcomePending = false; welcome(); return; }
        if (testing) {
            ParochetView tv;
            setContentView(tv = new ParochetView(this, new Ui.Done() { public void run() {
                testing = false;
                Toast.makeText(MasnenActivity.this, "✓ הקוד עובד", Toast.LENGTH_LONG).show();
                welcome();
            } }));
            tv.debug = true;
            return;
        }
        if (setupDone() && !menu) {
            ParochetView pv = new ParochetView(this, new Ui.Done() { public void run() { menu = true; welcome(); } });
            if (HideWa.on(this)) pv.onSecret = () -> HideWa.open(this);
            pv.onSettings = () -> startActivity(new Intent(this, QuickActivity.class));
            setContentView(pv);
            return;
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(Color.parseColor("#f4f5f7"));
        int p = Ui.dp(this, 24);
        root.setPadding(p, p, p, p);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);

        TextView bsd = new TextView(this);
        bsd.setText("בס״ד");
        bsd.setTextColor(Color.GRAY);
        bsd.setGravity(Gravity.START);
        root.addView(bsd, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams sealLp = new LinearLayout.LayoutParams(Ui.dp(this, 220), Ui.dp(this, 220));
        sealLp.topMargin = Ui.dp(this, 16);
        root.addView(Ui.seal(this, null), new LinearLayout.LayoutParams(Ui.dp(this, 140), Ui.dp(this, 140)) {{ topMargin = Ui.dp(MasnenActivity.this, 16); }});

        TextView t = Ui.title(this, "משמרת הקודש", 28);
        t.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        root.addView(t);

        if (!setupDone()) addSetup(root);
        else if (menu) addMenu(root);
        setContentView(sv);
        if (menu && setupDone() && Prefs.mustReset(this)) {
            Prefs.clearMustReset(this);
            askNewCode("בחר קוד חדש", "נכנסת עם קוד החירום. בחר עכשיו קוד רגיל חדש.", 4, false);
        }
    }

    /** Shown right after a correct code, so it is clear that the code worked. */
    private void welcome() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(Color.parseColor("#4a0614"));
        int p = Ui.dp(this, 28);
        box.setPadding(p, p, p, p);
        android.widget.ImageView crown = new android.widget.ImageView(this);
        crown.setImageResource(R.mipmap.ic_launcher);
        box.addView(crown, new LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 120)));
        TextView v = new TextView(this);
        v.setText("בָּרוּךְ אַתָּה בְּבֹאֶךָ\nוּבָרוּךְ אַתָּה בְּצֵאתֶךָ");
        v.setTextSize(30);
        v.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
        v.setTextColor(Color.parseColor("#f3d27a"));
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, Ui.dp(this, 28), 0, Ui.dp(this, 36));
        box.addView(v);
        android.widget.Button go = Ui.bigButton(this, "המשך", x -> show());
        box.addView(go);
        setContentView(box);
    }

    /** Puts the parochet on the home screen and the lock screen. */
    private void setWallpaper() {
        new Thread(() -> {
            boolean ok = true;
            try {
                android.app.WallpaperManager wm = android.app.WallpaperManager.getInstance(this);
                if (android.os.Build.VERSION.SDK_INT >= 24) {
                    wm.setResource(R.drawable.parochet, android.app.WallpaperManager.FLAG_SYSTEM | android.app.WallpaperManager.FLAG_LOCK);
                } else {
                    wm.setResource(R.drawable.parochet);
                }
            } catch (Exception e) { ok = false; }
            final boolean done = ok;
            runOnUiThread(() -> Toast.makeText(this, done ? "הרקע הוגדר ✓" : "לא הצלחתי להגדיר רקע בטלפון הזה", Toast.LENGTH_LONG).show());
        }).start();
    }

    // ---------- first-time setup ----------
    private boolean accessibilityOn() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }
    private boolean adminOn() {
        return ((DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE)).isAdminActive(admin());
    }
    private boolean notifOn() {
        return Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }
    private boolean setupDone() { return accessibilityOn() && (adminOn() || DeviceOwner.active(this)) && notifOn(); }
    private ComponentName admin() { return new ComponentName(this, AdminReceiver.class); }

    private void addSetup(LinearLayout root) {
        TextView info = new TextView(this);
        info.setText("כדי להפעיל את הסינון, יש לבצע את השלבים לפי הסדר:");
        info.setTextSize(17);
        info.setTextColor(Color.DKGRAY);
        info.setGravity(Gravity.CENTER);
        root.addView(info);

        root.addView(Ui.bigButton(this, (notifOn() ? "✅ " : "1. ") + "הצגת הודעה למעלה", new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
        }));
        root.addView(Ui.bigButton(this, "🔑 בדיקת קוד (לפני הנעילה)", v -> { testing = true; show(); }));
        root.addView(Ui.bigButton(this, (adminOn() ? "✅ " : "2. ") + "הגנה מפני מחיקה", new View.OnClickListener() {
            public void onClick(View v) {
                Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
                i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin());
                i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "כך אי אפשר יהיה למחוק את משמרת הקודש בלי הקוד.");
                startActivity(i);
            }
        }));
        root.addView(Ui.bigButton(this, (accessibilityOn() ? "✅ " : "3. ") + "הפעלת השמירה (נגישות)", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(MasnenActivity.this)
                    .setMessage("עכשיו ייפתח מסך \"נגישות\".\n\nמצא ברשימה את \"משמרת הקודש\", היכנס אליו והפעל את המתג.\n\nאם המתג אפור ולא נלחץ: חזור לכאן ולחץ על \"פתרון למתג אפור\".")
                    .setPositiveButton("פתח", (d, w) -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                    .show();
            }
        }));
        root.addView(Ui.bigButton(this, "פתרון למתג אפור", new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(MasnenActivity.this)
                    .setMessage("ייפתח מסך \"פרטי האפליקציה\".\n\nלחץ על שלוש הנקודות ⋮ למעלה ובחר \"אישור הגדרות מוגבלות\" (או \"Allow restricted settings\").\n\nאחר כך חזור לשלב 3.")
                    .setPositiveButton("פתח", (d, w) -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()))))
                    .show();
            }
        }));
    }

    // ---------- the menu behind the code ----------
    private void addMenu(LinearLayout root) {
        TextView mode = new TextView(this);
        mode.setText(DeviceOwner.active(this) ? "🛡️ הגנה מלאה פעילה" : "הגנה רגילה");
        mode.setGravity(Gravity.CENTER);
        mode.setTextSize(15);
        mode.setTextColor(Color.GRAY);
        root.addView(mode);
        boolean stealth = Prefs.stealth(this);
        if (Prefs.isUnlocked(this)) {
            TextView st = new TextView(this);
            if (stealth) { st.setText("🛡️ הסינון פעיל"); st.setTextColor(Color.GRAY); }
            else {
                String until = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date(Prefs.unlockedUntil(this)));
                st.setText("פתוח עכשיו עד " + until); st.setTextColor(Color.parseColor("#188038"));
            }
            st.setTextSize(17);
            st.setGravity(Gravity.CENTER);
            root.addView(st);
            root.addView(Ui.bigButton(this, "🔒 לנעול עכשיו", v -> { Prefs.lockNow(this); DeviceOwner.apply(this); ProtectService.start(this); show(); }));
        } else {
            root.addView(Ui.bigButton(this, "🔓 פתח הכול ל-" + Prefs.unlockMins(this) + " דקות", v -> {
                Prefs.unlock(this); DeviceOwner.apply(this); ProtectService.start(this);
                if (!stealth) Toast.makeText(this, "פתוח ל-" + Prefs.unlockMins(this) + " דקות", Toast.LENGTH_LONG).show();
                show();
            }));
        }
        if (!NotifGuard.allowed(this)) root.addView(Ui.bigButton(this, "🔔 להפעיל חסימת שיחות והתראות", v -> AppsActivity.askNotifs(this)));
        root.addView(Ui.bigButton(this, "🖥️ המחשבים שלי", v -> startActivity(new Intent(this, RemoteActivity.class))));
        root.addView(Ui.bigButton(this, "🖼️ הגדרת רקע הטלפון", v -> setWallpaper()));
        root.addView(Ui.bigButton(this, "⚙️ הגדרות סינון", v -> startActivity(new Intent(this, AppsActivity.class))));
        root.addView(Ui.bigButton(this, "🛠️ הגדרות האפליקציה", v -> startActivity(new Intent(this, SettingsActivity.class))));
        root.addView(Ui.bigButton(this, "🔄 בדיקת עדכון", v -> { Toast.makeText(this, "בודק...", Toast.LENGTH_SHORT).show(); checkUpdate(true); }));
        root.addView(Ui.bigButton(this, "🔑 שינוי קוד", v -> changeCode()));
        root.addView(Ui.bigButton(this, Prefs.hasRescue(this) ? "🆘 שינוי קוד חירום" : "🆘 הגדרת קוד חירום", v -> changeRescue()));
        root.addView(Ui.bigButton(this, "🗑️ הסרת משמרת הקודש מהטלפון", v -> removeAll()));
        root.addView(Ui.bigButton(this, "סגור", v -> { menu = false; show(); }));
        TextView ver = new TextView(this);
        ver.setText("גרסה " + Updater.current(this));
        ver.setGravity(Gravity.CENTER);
        ver.setTextColor(Color.GRAY);
        ver.setPadding(0, Ui.dp(this, 14), 0, 0);
        root.addView(ver);
    }

    private void changeCode() { askNewCode("שינוי קוד", null, 4, false); }

    private void changeRescue() {
        askNewCode("קוד חירום", "קוד ארוך למקרה ששכחת את הקוד הרגיל. מקישים אותו על האבנים כמו קוד רגיל, ואז בוחרים קוד חדש.\n\nבין 10 ל-24 ספרות. רשום אותו על דף במקום בטוח.", Prefs.MIN_RESCUE, true);
    }

    /** Asks twice for a new code. The window stays open until the code is valid. */
    private void askNewCode(String title, String msg, final int min, final boolean rescue) {
        final EditText a = codeField(rescue ? "קוד חירום" : "קוד חדש");
        final EditText b = codeField("שוב את אותו הקוד");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), 0);
        box.addView(a); box.addView(b);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setView(box)
            .setPositiveButton("שמור", null)
            .setNegativeButton("ביטול", (x, w) -> Prefs.clearMustReset(this)).create();
        d.setCanceledOnTouchOutside(false);
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            final String x = a.getText().toString(), y = b.getText().toString();
            if (x.length() < min || x.length() > Prefs.MAX_CODE) { Toast.makeText(this, "הקוד צריך להיות בין " + min + " ל-" + Prefs.MAX_CODE + " ספרות", Toast.LENGTH_LONG).show(); return; }
            if (!x.equals(y)) { Toast.makeText(this, "הקודים לא זהים", Toast.LENGTH_LONG).show(); return; }
            v.setEnabled(false);
            new Thread(() -> {
                if (rescue) Prefs.setRescue(this, x); else Prefs.setCode(this, x);
                runOnUiThread(() -> {
                    Toast.makeText(this, rescue ? "קוד החירום נשמר ✓" : "הקוד נשמר ✓", Toast.LENGTH_LONG).show();
                    if (!isFinishing()) { d.dismiss(); show(); }
                });
            }).start();
        });
    }

    private EditText codeField(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return e;
    }

    private void removeAll() {
        new AlertDialog.Builder(this)
            .setMessage("להסיר את משמרת הקודש מהטלפון? ההגנה תוסר לגמרי.")
            .setPositiveButton("כן, להסיר", (d, w) -> {
                Prefs.unlock(this);
                DeviceOwner.release(this);
                ((DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE)).removeActiveAdmin(admin());
                startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + getPackageName())));
            })
            .setNegativeButton("ביטול", null).show();
    }
}
