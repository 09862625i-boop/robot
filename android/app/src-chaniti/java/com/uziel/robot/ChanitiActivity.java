package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

// "חניתי" – remembers where the car was parked (button / home-screen icon / automatically when the car's bluetooth disconnects)
public class ChanitiActivity extends Activity {
    static final int BG = Color.parseColor("#10202E"), CARD = Color.parseColor("#1C3648"), GREEN = Color.parseColor("#27AE60"),
        BLUE = Color.parseColor("#2E86DE"), GREY = Color.parseColor("#4A6274");
    LinearLayout box; TextView info; WebView map; LinearLayout hist;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG);
        box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(28, 28, 28, 40);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(box); setContentView(sv);

        TextView t = text("🚗 חניתי", 30, Color.WHITE); t.setTypeface(null, Typeface.BOLD); t.setGravity(Gravity.CENTER); box.addView(t);
        box.addView(btn("🚗 חניתי עכשיו – שמור מיקום", GREEN, 22, v -> parkNow()));

        info = text("", 18, Color.WHITE); info.setPadding(24, 20, 24, 20); info.setBackground(round(CARD)); box.addView(info, lp(12));

        map = new WebView(this);
        WebSettings s = map.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        map.setWebViewClient(new WebViewClient());
        box.addView(map, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (getResources().getDisplayMetrics().density * 300)));

        LinearLayout row = new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(btn("🧭 נווט ברגל", BLUE, 17, v -> nav()), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(btn("📤 שלח מיקום", BLUE, 17, v -> share()), new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(row);

        TextView h = text("🕓 חניות אחרונות", 19, Color.WHITE); h.setTypeface(null, Typeface.BOLD); box.addView(h, lp(24));
        hist = new LinearLayout(this); hist.setOrientation(LinearLayout.VERTICAL); box.addView(hist);

        TextView set = text("⚙️ הגדרות", 19, Color.WHITE); set.setTypeface(null, Typeface.BOLD); box.addView(set, lp(24));
        box.addView(btn("📍 הוסף כפתור \"חניתי\" למסך הבית", GREY, 17, v -> pinShortcut()));
        box.addView(btn("🔵 שמירה אוטומטית – בחר את הרכב בבלוטוס", GREY, 17, v -> chooseCar()));

        askLocation();
        refresh();
    }

    // ---------- the screen ----------
    void refresh() {
        JSONArray a = Spots.list(this);
        String car = Spots.sp(this).getString("carName", "");
        if (a.length() == 0) {
            info.setText("עדיין לא נשמרה חניה.\nכשאתה יוצא מהאוטו – לחץ על הכפתור הירוק.");
            map.loadData("<html><body style='background:#1C3648'></body></html>", "text/html", "utf-8");
        } else {
            JSONObject o = a.optJSONObject(0);
            info.setText("📍 חנית " + ago(o.optLong("at")) + "\n" + when(o.optLong("at")) + "\nדיוק: כ-" + o.optInt("acc") + " מטר · נשמר " + ("אוטומטי".equals(o.optString("how")) ? "אוטומטית" : "בלחיצה")
                + (car.isEmpty() ? "" : "\n🔵 שמירה אוטומטית פעילה: " + car));
            show(o);
        }
        hist.removeAllViews();
        for (int i = 0; i < a.length(); i++) {
            final JSONObject o = a.optJSONObject(i);
            Button x = btn(when(o.optLong("at")) + " · " + ago(o.optLong("at")), CARD, 16, v -> { show(o); Toast.makeText(this, "מוצג במפה למעלה", Toast.LENGTH_SHORT).show(); });
            hist.addView(x);
        }
    }

    void show(JSONObject o) {
        double la = o.optDouble("lat"), ln = o.optDouble("lng"); float d = 0.004f;
        map.setTag(o);
        map.loadUrl("https://www.openstreetmap.org/export/embed.html?bbox=" + (ln - d) + "%2C" + (la - d) + "%2C" + (ln + d) + "%2C" + (la + d) + "&layer=mapnik&marker=" + la + "%2C" + ln);
    }

    JSONObject cur() {
        Object t = map.getTag();
        if (t instanceof JSONObject) return (JSONObject) t;
        JSONArray a = Spots.list(this);
        return a.length() > 0 ? a.optJSONObject(0) : null;
    }

    // ---------- actions ----------
    void parkNow() {
        if (!hasLoc()) { askLocation(); return; }
        Toast.makeText(this, "🚗 מחפש את המיקום שלך...", Toast.LENGTH_SHORT).show();
        Spots.locate(getApplicationContext(), 20000, l -> {
            if (l == null) { Toast.makeText(this, "לא הצלחתי לקבל מיקום – בדוק שהמיקום (GPS) דולק בטלפון", Toast.LENGTH_LONG).show(); return; }
            Spots.add(this, l, "כפתור");
            map.setTag(null);
            Toast.makeText(this, "✔ החניה נשמרה", Toast.LENGTH_LONG).show();
            refresh();
        });
    }

    void nav() {
        JSONObject o = cur();
        if (o == null) { Toast.makeText(this, "עדיין אין חניה שמורה", Toast.LENGTH_LONG).show(); return; }
        String ll = o.optDouble("lat") + "," + o.optDouble("lng");
        Intent[] tries = {
            new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + ll + "&mode=w")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?ll=" + ll + "&navigate=yes")),
            new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + ll + "?q=" + ll + "(האוטו שלי)"))
        };
        for (Intent i : tries) { try { startActivity(i); return; } catch (Exception e) {} }
        Toast.makeText(this, "אין בטלפון אפליקציית ניווט – תסתכל על המפה למעלה", Toast.LENGTH_LONG).show();
    }

    void share() {
        JSONObject o = cur();
        if (o == null) { Toast.makeText(this, "עדיין אין חניה שמורה", Toast.LENGTH_LONG).show(); return; }
        String ll = o.optDouble("lat") + "," + o.optDouble("lng");
        Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, "🚗 האוטו חונה כאן:\nhttps://www.google.com/maps?q=" + ll + "\nווייז: https://waze.com/ul?ll=" + ll + "&navigate=yes");
        startActivity(Intent.createChooser(i, "לשלוח את מקום החניה ל..."));
    }

    void pinShortcut() {
        try {
            if (Build.VERSION.SDK_INT < 26) throw new Exception();
            ShortcutManager sm = getSystemService(ShortcutManager.class);
            Intent i = new Intent(this, ParkNowActivity.class); i.setAction(Intent.ACTION_VIEW);
            ShortcutInfo si = new ShortcutInfo.Builder(this, "park").setShortLabel("🚗 חניתי").setLongLabel("שמור איפה חניתי")
                .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher)).setIntent(i).build();
            if (!sm.isRequestPinShortcutSupported() || !sm.requestPinShortcut(si, null)) throw new Exception();
            Toast.makeText(this, "אשר את ההוספה בחלון שנפתח", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "המסך הראשי לא מאפשר להוסיף כפתור – פשוט פתח את האפליקציה ולחץ על הכפתור הירוק", Toast.LENGTH_LONG).show();
        }
    }

    void chooseCar() {
        if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 5); return;
        }
        try {
            BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
            Set<BluetoothDevice> set = ad == null ? null : ad.getBondedDevices();
            if (set == null || set.isEmpty()) { Toast.makeText(this, "לא מצאתי מכשירי בלוטוס. תדליק בלוטוס ותתחבר פעם אחת לאוטו, ואז נסה שוב.", Toast.LENGTH_LONG).show(); return; }
            final ArrayList<BluetoothDevice> ds = new ArrayList<>(set);
            String[] names = new String[ds.size() + 1];
            for (int i = 0; i < ds.size(); i++) names[i] = "🔵 " + ds.get(i).getName();
            names[ds.size()] = "❌ בטל שמירה אוטומטית";
            new AlertDialog.Builder(this).setTitle("איזה מהם זה האוטו?").setItems(names, (d, w) -> {
                if (w == ds.size()) { Spots.sp(this).edit().remove("car").remove("carName").apply(); Toast.makeText(this, "השמירה האוטומטית בוטלה", Toast.LENGTH_LONG).show(); refresh(); return; }
                Spots.sp(this).edit().putString("car", ds.get(w).getAddress()).putString("carName", String.valueOf(ds.get(w).getName())).apply();
                askBackground();
                refresh();
            }).setNegativeButton("סגור", null).show();
        } catch (Exception e) { Toast.makeText(this, "לא הצלחתי לקרוא את הבלוטוס: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    // ---------- permissions ----------
    boolean hasLoc() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED; }

    void askLocation() {
        if (!hasLoc()) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 3);
    }

    void askBackground() {
        if (Build.VERSION.SDK_INT < 29 || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "✔ מעכשיו החניה תישמר לבד כשהטלפון מתנתק מהאוטו", Toast.LENGTH_LONG).show(); return;
        }
        new AlertDialog.Builder(this).setTitle("עוד אישור אחד")
            .setMessage("כדי לשמור את החניה לבד, גם כשהאפליקציה סגורה, הטלפון צריך לאשר מיקום \"כל הזמן\".\n\nבחלון שייפתח בחר: \"אפשר כל הזמן\".")
            .setPositiveButton("הבנתי", (d, w) -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 4)).show();
    }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) {
        boolean ok = r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED;
        if (c == 5 && ok) chooseCar();
        if (c == 4) Toast.makeText(this, ok ? "✔ מעכשיו החניה תישמר לבד כשהטלפון מתנתק מהאוטו" : "בלי האישור הזה השמירה האוטומטית לא תעבוד – אבל הכפתור הירוק תמיד עובד", Toast.LENGTH_LONG).show();
        if (c == 3 && !ok) Toast.makeText(this, "בלי אישור מיקום אי אפשר לשמור את החניה", Toast.LENGTH_LONG).show();
    }

    // ---------- small helpers ----------
    String when(long t) { return new SimpleDateFormat("dd.MM HH:mm", Locale.US).format(new Date(t)); }
    String ago(long t) {
        long m = (System.currentTimeMillis() - t) / 60000;
        if (m < 1) return "עכשיו"; if (m < 60) return "לפני " + m + " דקות";
        long h = m / 60; if (h < 24) return "לפני " + h + " שעות"; return "לפני " + (h / 24) + " ימים";
    }
    TextView text(String s, int sz, int col) { TextView t = new TextView(this); t.setText(s); t.setTextSize(sz); t.setTextColor(col); t.setTextDirection(View.TEXT_DIRECTION_RTL); return t; }
    GradientDrawable round(int c) { GradientDrawable g = new GradientDrawable(); g.setColor(c); g.setCornerRadius(28); return g; }
    LinearLayout.LayoutParams lp(int top) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.setMargins(0, top, 0, 8); return l; }
    Button btn(String s, int col, int sz, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setTextSize(sz); b.setAllCaps(false); b.setTextColor(Color.WHITE);
        b.setBackground(round(col)); b.setPadding(20, 26, 20, 26); b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(6, 10, 6, 6); b.setLayoutParams(p);
        return b;
    }
}
