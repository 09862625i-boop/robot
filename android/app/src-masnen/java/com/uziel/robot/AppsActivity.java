package com.uziel.robot;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Filter settings: every app on the phone. The switch blocks the whole app; the arrow opens what can be blocked inside it.
 * Calls of the phone always stay open.
 */
public class AppsActivity extends Activity {
    private static class App { String pkg, name; Drawable icon; boolean phone; View row; TextView state; }
    private final List<App> apps = new ArrayList<>();
    private LinearLayout rows;
    private EditText find;
    private Button lock, grant;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Color.WHITE);
        int p = Ui.dp(this, 16);
        list.setPadding(p, p, p, p);
        list.addView(Ui.title(this, "הגדרות סינון", 24));
        TextView sub = new TextView(this);
        sub.setText("המתג חוסם את כל האפליקציה.\nהחץ ▼ פותח מה לחסום בתוכה.\nשיחות טלפון רגילות תמיד פתוחות.");
        sub.setGravity(Gravity.CENTER);
        sub.setTextSize(16);
        sub.setTextColor(Color.DKGRAY);
        sub.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
        list.addView(sub);

        // while everything is open for half an hour nothing is blocked – offer to lock, so a new block works at once
        lock = Ui.bigButton(this, "🔒 לנעול עכשיו, כדי שהחסימה תתחיל", v -> {
            Prefs.lockNow(this); DeviceOwner.apply(this); ProtectService.start(this); v.setVisibility(View.GONE);
        });
        lock.setTextSize(16);
        list.addView(lock);
        grant = Ui.bigButton(this, "🔔 חסר אישור אחד – לחץ להפעלה", v -> askNotifs(this));
        grant.setTextSize(16);
        list.addView(grant);

        find = new EditText(this);
        find.setHint("🔍 חיפוש אפליקציה");
        find.setSingleLine(true);
        find.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { filter(); }
        });
        list.addView(find);

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        TextView wait = new TextView(this);
        wait.setText("טוען את האפליקציות...");
        wait.setGravity(Gravity.CENTER);
        wait.setTextSize(17);
        wait.setPadding(0, Ui.dp(this, 24), 0, 0);
        rows.addView(wait);
        list.addView(rows);
        Switch hn = new Switch(this);
        hn.setText("הסתרת התראות של כל אפליקציה חסומה");
        hn.setTextSize(16);
        hn.setChecked(NotifGuard.hide(this));
        hn.setOnCheckedChangeListener((v, on) -> Prefs.sp(this).edit().putBoolean("hideNotifs", on).apply());
        hn.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 24));
        list.addView(hn);
        java.util.TreeSet<String> sites = new java.util.TreeSet<>(Prefs.okSites(this));
        if (!sites.isEmpty()) list.addView(Ui.title(this, "אתרים שפתחת לתמיד", 18));
        for (final String site : sites) {
            Switch o = new Switch(this);
            o.setText(site + "  (פתוח)");
            o.setTextSize(16);
            o.setChecked(true);
            o.setOnCheckedChangeListener((v, on) -> { Prefs.okSite(this, site, on); o.setText(site + (on ? "  (פתוח)" : "  (חסום)")); });
            o.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            list.addView(o);
        }
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(list);
        setContentView(sv);
        new Thread(() -> { final List<App> l = load(); runOnUiThread(() -> { if (!isFinishing()) fill(l); }); }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Prefs.granting(this)) {
            Prefs.setGranting(this, false);
            if (NotifGuard.allowed(this)) android.widget.Toast.makeText(this, "✓ החסימה פועלת", android.widget.Toast.LENGTH_LONG).show();
        }
        NotifGuard.wake(this);
        grant.setVisibility(NotifGuard.allowed(this) ? View.GONE : View.VISIBLE);
        lock.setVisibility(Prefs.isUnlocked(this) ? View.VISIBLE : View.GONE);
    }

    private List<App> load() {
        PackageManager pm = getPackageManager();
        Set<String> seen = new HashSet<>(Prefs.neededApps(this)), phone = Prefs.phoneApps(this);
        List<App> l = new ArrayList<>();
        for (ResolveInfo r : Prefs.launcherApps(this)) try {
            if (!seen.add(r.activityInfo.packageName)) continue;
            App a = new App();
            a.pkg = r.activityInfo.packageName;
            a.name = r.loadLabel(pm).toString();
            a.icon = r.loadIcon(pm);
            a.phone = phone.contains(a.pkg);
            l.add(a);
        } catch (Exception ignored) {}
        final Collator col = Collator.getInstance(new Locale("he"));
        Collections.sort(l, (x, y) -> rank(x) != rank(y) ? rank(x) - rank(y) : col.compare(x.name, y.name));
        return l;
    }

    /** the phone first, then the apps that have the most to choose inside */
    private static int rank(App a) { return a.phone ? 0 : Parts.inside(a.pkg) ? 1 : 2; }

    private void fill(List<App> l) {
        rows.removeAllViews();
        apps.clear();
        apps.addAll(l);
        Set<String> blocked = Prefs.blocked(this);
        for (final App a : l) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(a.icon);
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46)));
            LinearLayout words = new LinearLayout(this);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
            TextView name = new TextView(this);
            name.setText(a.name);
            name.setTextSize(18);
            name.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            name.setTextColor(Color.BLACK);
            words.addView(name);
            final TextView state = new TextView(this);
            state.setTextSize(14);
            words.addView(state);
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
            if (a.phone) {
                state.setText("תמיד פתוח");
                state.setTextColor(Color.GRAY);
                a.row = row;
                rows.addView(row);
                continue;
            }
            a.state = state;
            final Switch sw = new Switch(this);
            sw.setChecked(blocked.contains(a.pkg));
            sw.setContentDescription(a.name);
            row.addView(sw);
            final TextView arrow = new TextView(this);
            arrow.setText("▼");
            arrow.setTextSize(22);
            arrow.setTextColor(Ui.NAVY);
            arrow.setGravity(Gravity.CENTER);
            arrow.setContentDescription("מה לחסום בתוך " + a.name);
            row.addView(arrow, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
            final LinearLayout in = new LinearLayout(this);
            in.setOrientation(LinearLayout.VERTICAL);
            in.setBackgroundColor(Color.parseColor("#eef1f8"));
            in.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 14));
            in.setVisibility(View.GONE);
            View.OnClickListener open = v -> {
                boolean show = in.getVisibility() != View.VISIBLE;
                if (show) inside(in, a);
                in.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setText(show ? "▲" : "▼");
            };
            arrow.setOnClickListener(open);
            row.setOnClickListener(open);
            sw.setOnCheckedChangeListener((v, x) -> { Prefs.setBlocked(this, a.pkg, x); DeviceOwner.apply(this); paint(a); if (in.getVisibility() == View.VISIBLE) inside(in, a); });
            paint(a);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(row);
            box.addView(in);
            a.row = box;
            rows.addView(box);
        }
        filter();
    }

    private void paint(App a) {
        boolean blocked = Prefs.blocked(this).contains(a.pkg);
        String in = Parts.summary(this, a.pkg);
        a.state.setText(blocked ? "⛔ חסומה" : in.isEmpty() ? "פתוחה" : "פתוחה. חסום בפנים: " + in);
        a.state.setTextColor(Color.parseColor(blocked ? "#b3261e" : in.isEmpty() ? "#188038" : "#9a5b00"));
    }

    // ---------- what is inside one app ----------
    private interface Set1 { void set(boolean blocked); }
    private void option(LinearLayout in, final App a, String text, boolean on, final Set1 s) {
        Switch w = new Switch(this);
        w.setText(text);
        w.setTextSize(17);
        w.setTextColor(Color.BLACK);
        w.setChecked(on);
        w.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
        w.setOnCheckedChangeListener((v, x) -> { s.set(x); paint(a); });
        in.addView(w, new LinearLayout.LayoutParams(-1, -2));
    }
    private void line(LinearLayout in, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14);
        t.setTextColor(Color.parseColor("#555555"));
        in.addView(t);
    }

    private void inside(final LinearLayout in, final App a) {
        in.removeAllViews();
        final String pkg = a.pkg;
        line(in, Prefs.blocked(this).contains(pkg) ? "כל האפליקציה חסומה עכשיו. מה שבוחרים כאן יפעל כשתפתח אותה." : "מתג דלוק = חסום");
        if (NotifGuard.whatsapp(pkg)) {
            option(in, a, "הסתרה מהטלפון", HideWa.on(this), x -> HideWa.set(this, x));
            line(in, "כדי לפתוח: משמרת הקודש, ולהחזיק אצבע 4 שניות על האות ו. דקה אחרי שיוצאים הוא מוסתר שוב.");
            option(in, a, "שיחות (נכנסות ויוצאות)", NotifGuard.noCalls(this), x -> Prefs.sp(this).edit().putBoolean("wa_calls", x).apply());
            option(in, a, "סטטוס וערוצים", Prefs.sp(this).getBoolean("wa_channels", true), x -> Prefs.sp(this).edit().putBoolean("wa_channels", x).apply());
        }
        if (pkg.equals(Parts.GAI)) {
            List<String> ok = Parts.gaiAllowed(this);
            for (final String[] p : Parts.GAI_PARTS) option(in, a, p[1], !ok.contains(p[0]), x -> Parts.setGai(this, p[0], x));
            line(in, "אתר או כתבה נפתחים בחלון המסונן של משמרת הקודש. בחיפוש פועל תמיד הסינון הנקי של גוגל.");
        }
        if (Parts.calls(pkg)) option(in, a, "שיחות (נכנסות ויוצאות)", Parts.on(this, pkg, "calls"), x -> Parts.set(this, pkg, "calls", x));
        List<String> names = new ArrayList<>(Parts.names(this, pkg));
        if (pkg.equals(Parts.GOOGLE)) for (String g : Parts.GOOGLE_NAMES) if (!names.contains(g)) names.add(g);
        for (final String n : names) option(in, a, "כפתור \"" + n.split("\\|")[0] + "\"", Parts.on(this, pkg, "w:" + n), x -> Parts.set(this, pkg, "w:" + n, x));
        option(in, a, "התראות למעלה במסך", Parts.on(this, pkg, "notifs"), x -> Parts.set(this, pkg, "notifs", x));
        if (pkg.equals(Parts.GAI)) return;
        Button add = Ui.bigButton(this, "➕ לחסום כפתור או לשונית לפי השם", v -> {
            final EditText e = new EditText(this);
            e.setHint("למשל: חדשות");
            e.setSingleLine(true);
            new android.app.AlertDialog.Builder(this).setTitle("מה לחסום בתוך " + a.name + "?")
                .setMessage("כתוב בדיוק את המילה שכתובה על הכפתור או הלשונית באפליקציה.").setView(e)
                .setPositiveButton("לחסום", (d, w) -> { String t = e.getText().toString().trim().replace("|", ""); if (t.isEmpty()) return; Parts.set(this, pkg, "w:" + t, true); inside(in, a); paint(a); })
                .setNegativeButton("ביטול", null).show();
        });
        add.setTextSize(15);
        in.addView(add);
    }

    private void filter() {
        String q = find.getText().toString().trim().toLowerCase();
        for (App a : apps) a.row.setVisibility(q.isEmpty() || a.name.toLowerCase().contains(q) ? View.VISIBLE : View.GONE);
    }

    /** The one permission. Reached only from behind the code. */
    static void askNotifs(final Activity a) {
        new android.app.AlertDialog.Builder(a).setTitle("🔔 אישור אחד")
            .setMessage("עכשיו ייפתח מסך של הטלפון.\n\n1. הדלק את המתג של \"משמרת הקודש\".\n2. לחץ \"אישור\".\n3. חזור לכאן.\n\nאם המתג אפור ולא נלחץ: חזור, ולחץ \"המתג אפור\".")
            .setPositiveButton("פתח", (d, w) -> {
                Prefs.setGranting(a, true);
                try {
                    if (android.os.Build.VERSION.SDK_INT < 30) throw new Exception();
                    a.startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NotifGuard.name(a).flattenToString()));
                } catch (Exception e) { try { a.startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Exception x) { android.widget.Toast.makeText(a, "הטלפון לא פתח את המסך", android.widget.Toast.LENGTH_LONG).show(); } }
            })
            .setNeutralButton("המתג אפור", (d, w) -> new android.app.AlertDialog.Builder(a)
                .setMessage("ייפתח מסך \"פרטי האפליקציה\".\n\nלחץ על שלוש הנקודות ⋮ למעלה ובחר \"אישור הגדרות מוגבלות\". אחר כך חזור לכאן ונסה שוב.")
                .setPositiveButton("פתח", (x, y) -> { Prefs.setGranting(a, true); a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + a.getPackageName()))); }).show())
            .setNegativeButton("ביטול", null).show();
    }
}
