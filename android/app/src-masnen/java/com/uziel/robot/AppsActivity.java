package com.uziel.robot;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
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

/** Every app on the phone with a switch: on = blocked, off = open. */
public class AppsActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final PackageManager pm = getPackageManager();
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackgroundColor(Color.WHITE);
        int p = Ui.dp(this, 16);
        list.setPadding(p, p, p, p);

        TextView head = Ui.title(this, "הגדרות סינון", 24);
        list.addView(head);
        TextView sub = new TextView(this);
        sub.setText("מתג דלוק = האפליקציה חסומה.  מתג כבוי = פתוחה.");
        sub.setGravity(Gravity.CENTER);
        sub.setTextSize(15);
        sub.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 14));
        list.addView(sub);

        Switch wa = new Switch(this);
        wa.setText("חסימת סטטוס וערוצים בוואטסאפ");
        wa.setTextSize(18);
        wa.setChecked(Prefs.sp(this).getBoolean("wa_channels", true));
        wa.setOnCheckedChangeListener((v, on) -> Prefs.sp(this).edit().putBoolean("wa_channels", on).apply());
        wa.setPadding(0, 0, 0, Ui.dp(this, 16));
        list.addView(wa);

        Set<String> seen = new HashSet<>();
        List<ResolveInfo> apps = new ArrayList<>();
        for (ResolveInfo r : Prefs.launcherApps(this)) {
            String pkg = r.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            apps.add(r);
        }
        final Collator col = Collator.getInstance(new Locale("he"));
        Collections.sort(apps, (x, y) -> col.compare(x.loadLabel(pm).toString(), y.loadLabel(pm).toString()));

        Set<String> blocked = Prefs.blocked(this);
        for (ResolveInfo r : apps) {
            final String pkg = r.activityInfo.packageName;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
            ImageView icon = new ImageView(this);
            icon.setImageDrawable(r.loadIcon(pm));
            row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
            TextView name = new TextView(this);
            name.setText(r.loadLabel(pm));
            name.setTextSize(18);
            name.setTextColor(Color.BLACK);
            name.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            Switch sw = new Switch(this);
            sw.setChecked(blocked.contains(pkg));
            sw.setOnCheckedChangeListener((v, on) -> { Prefs.setBlocked(this, pkg, on); DeviceOwner.apply(this); });
            row.addView(sw);
            list.addView(row);
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(list);
        setContentView(sv);
    }
}
