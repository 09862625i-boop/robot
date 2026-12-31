package com.uziel.robot;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;

// where the car was parked – the last 10 spots, kept only on this phone
public class Spots {
    interface Done { void done(Location l); }

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("chaniti", Context.MODE_PRIVATE); }

    static JSONArray list(Context c) {
        try { return new JSONArray(sp(c).getString("spots", "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    static void add(Context c, Location l, String how) {
        try {
            JSONArray a = list(c), b = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("lat", l.getLatitude()); o.put("lng", l.getLongitude());
            o.put("acc", (int) l.getAccuracy()); o.put("at", System.currentTimeMillis()); o.put("how", how);
            b.put(o);
            for (int i = 0; i < a.length() && b.length() < 10; i++) b.put(a.get(i));
            sp(c).edit().putString("spots", b.toString()).apply();
        } catch (Exception e) {}
    }

    // the best place we know right now: a fresh fix if we can get one within the time limit, otherwise the newest known one
    @SuppressLint("MissingPermission")
    static void locate(Context c, long waitMs, Done d) {
        final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        final Location[] best = {null};
        try {
            for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                try { Location l = lm.getLastKnownLocation(p); if (better(l, best[0])) best[0] = l; } catch (Exception e) {}
            }
        } catch (Exception e) {}
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] finished = {false};
        final LocationListener ls = new LocationListener() {
            @Override public void onLocationChanged(Location l) {
                if (better(l, best[0])) best[0] = l;
                if (l.getAccuracy() <= 30) finish();
            }
            void finish() {
                if (finished[0]) return; finished[0] = true;
                try { lm.removeUpdates(this); } catch (Exception e) {}
                d.done(best[0]);
            }
            @Override public void onStatusChanged(String p, int s, Bundle b) {}
            @Override public void onProviderEnabled(String p) {}
            @Override public void onProviderDisabled(String p) {}
        };
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0, ls, Looper.getMainLooper()); } catch (Exception e) {}
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0, 0, ls, Looper.getMainLooper()); } catch (Exception e) {}
        h.postDelayed(() -> {
            if (finished[0]) return; finished[0] = true;
            try { lm.removeUpdates(ls); } catch (Exception e) {}
            d.done(best[0]);
        }, waitMs);
    }

    static boolean better(Location n, Location o) {
        if (n == null) return false;
        if (o == null) return true;
        long age = n.getTime() - o.getTime();
        if (age > 2 * 60 * 1000) return true;          // clearly newer
        if (age < -2 * 60 * 1000) return false;        // clearly older
        return n.getAccuracy() <= o.getAccuracy();
    }
}
