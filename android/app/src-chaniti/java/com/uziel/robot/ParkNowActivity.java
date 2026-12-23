package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

// the "🚗 חניתי" icon on the home screen: one tap saves where you are and closes
public class ParkNowActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "קודם פתח את אפליקציית חניתי ואשר מיקום", Toast.LENGTH_LONG).show();
            finish(); return;
        }
        Toast.makeText(this, "🚗 שומר את מקום החניה...", Toast.LENGTH_SHORT).show();
        Spots.locate(getApplicationContext(), 20000, l -> {
            if (l == null) Toast.makeText(getApplicationContext(), "לא הצלחתי לקבל מיקום – בדוק שהמיקום (GPS) דולק", Toast.LENGTH_LONG).show();
            else { Spots.add(getApplicationContext(), l, "כפתור"); Toast.makeText(getApplicationContext(), "✔ החניה נשמרה", Toast.LENGTH_LONG).show(); }
            finish();
        });
    }
}
