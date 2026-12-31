package com.uziel.robot;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The screen that appears instead of a blocked app. */
public class BlockActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(new ParochetView(this, new Ui.Done() { public void run() { afterCode(); } }));
    }

    private void afterCode() {
        if (Prefs.mustReset(this)) { startActivity(new Intent(this, MasnenActivity.class).putExtra("menu", true)); finish(); return; }   // rescue code → choose a new code
        // the right code opens everything at once, and goes straight to what he wanted to open
        Prefs.unlock(this); DeviceOwner.apply(this); ProtectService.start(this);
        String pkg = getIntent().getStringExtra("pkg");
        Intent go = pkg == null ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        android.widget.Toast.makeText(this, "✓ הכול פתוח ל-" + Prefs.unlockMins(this) + " דקות", android.widget.Toast.LENGTH_LONG).show();
        String link = getIntent().getStringExtra("link");
        if (link != null && !getIntent().getBooleanExtra("asked", false)) {
            // a blocked site: only now, or for good
            final String site = Links.site(android.net.Uri.parse(link).getHost());
            getIntent().putExtra("asked", true);
            new android.app.AlertDialog.Builder(this).setTitle("לפתוח את " + site + "?").setCancelable(false)
                .setMessage("\"תמיד\" – קישור לאתר הזה ייפתח מעכשיו בלי קוד. אפשר לבטל בהגדרות סינון.")
                .setPositiveButton("רק עכשיו", (d, w) -> afterCode())
                .setNegativeButton("תמיד", (d, w) -> { Prefs.okSite(this, site, true); afterCode(); }).show();
            return;
        }
        if (link != null) { startActivity(new Intent(this, LinkActivity.class).setData(android.net.Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return; }
        if (go != null) { try { startActivity(go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); return; } catch (Exception ignored) {} }
        goHome();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); }

    @Override public void onBackPressed() { goHome(); }

    private void goHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }
}
