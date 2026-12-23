package com.uziel.robot;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.ArrayList;
import java.util.Calendar;

// Saved settings: room names, each room's last settings, remote type, Shabbat-clock timers.
public class Store {
    static SharedPreferences p(Context c) { return c.getSharedPreferences("mazgan", Context.MODE_PRIVATE); }

    static final String[] DEFAULT_NAMES = {"סלון", "חדר ילדים", "חדר הורים"};

    static String name(Context c, int i) { return p(c).getString("name" + i, i < 3 ? DEFAULT_NAMES[i] : "מזגן " + (i + 1)); }
    static int count(Context c) { return p(c).getInt("count", 3); }
    static int roomType(Context c, int i) { return p(c).getInt("rtype" + i, type(c)); }
    static void setRoomType(Context c, int i, int t) { p(c).edit().putInt("rtype" + i, t).apply(); }
    static String[] names(Context c) { int n = count(c); String[] a = new String[n]; for (int i = 0; i < n; i++) a[i] = name(c, i); return a; }

    static int addRoom(Context c, String name, int type) {
        int n = count(c);
        p(c).edit().putInt("count", n + 1).putString("name" + n, name).putInt("rtype" + n, type).remove("s" + n).apply();
        return n;
    }

    static void deleteRoom(Context c, int idx) {
        int n = count(c);
        if (n <= 1) return;
        SharedPreferences.Editor e = p(c).edit();
        for (int i = idx; i < n - 1; i++) {
            e.putString("name" + i, name(c, i + 1)).putInt("rtype" + i, roomType(c, i + 1));
            String sv = p(c).getString("s" + (i + 1), null);
            if (sv == null) e.remove("s" + i); else e.putString("s" + i, sv);
        }
        e.remove("name" + (n - 1)).remove("rtype" + (n - 1)).remove("s" + (n - 1)).putInt("count", n - 1).apply();
        ArrayList<Timer> l = timers(c), keep = new ArrayList<>();
        for (Timer t : l) { if (t.room == idx) continue; if (t.room > idx) t.room--; keep.add(t); }
        saveTimers(c, keep);
    }
    static void setName(Context c, int i, String n) { p(c).edit().putString("name" + i, n).apply(); }

    static int type(Context c) { IrCodes.cycles = false; return p(c).getInt("type2", 1); }
    static void setCycles(Context c, boolean v) { p(c).edit().putBoolean("cycles", v).apply(); IrCodes.cycles = v; }
    static void setType(Context c, int t) { p(c).edit().putInt("type2", t).apply(); }

    static IrCodes.State state(Context c, int i) {
        IrCodes.State s = new IrCodes.State();
        String v = p(c).getString("s" + i, null);
        if (v != null) {
            try {
                String[] a = v.split(",");
                s.power = a[0].equals("1"); s.mode = Integer.parseInt(a[1]); s.temp = Integer.parseInt(a[2]);
                s.fan = Integer.parseInt(a[3]); s.swing = a[4].equals("1"); s.turbo = a[5].equals("1");
            } catch (Exception ignored) { }
        }
        return s;
    }

    static void saveState(Context c, int i, IrCodes.State s) {
        p(c).edit().putString("s" + i, (s.power ? "1" : "0") + "," + s.mode + "," + s.temp + "," + s.fan + ","
                + (s.swing ? "1" : "0") + "," + (s.turbo ? "1" : "0")).apply();
    }

    // ---------- Shabbat clock ----------
    public static class Timer {
        public boolean on = true;   // timer active
        public int room = 0;
        public boolean turnOn = true; // true = הדלקה, false = כיבוי
        public int hour = 12, minute = 0;
        public int days = 127;      // bitmask: bit0 = ראשון ... bit6 = שבת
    }

    static ArrayList<Timer> timers(Context c) {
        ArrayList<Timer> l = new ArrayList<>();
        String v = p(c).getString("timers", "");
        if (v.length() == 0) return l;
        for (String line : v.split(";")) {
            try {
                String[] a = line.split("\\|");
                Timer t = new Timer();
                t.on = a[0].equals("1"); t.room = Integer.parseInt(a[1]); t.turnOn = a[2].equals("1");
                t.hour = Integer.parseInt(a[3]); t.minute = Integer.parseInt(a[4]); String dv = a[5];
                if (dv.startsWith("m")) t.days = Integer.parseInt(dv.substring(1));
                else { int old = Integer.parseInt(dv); t.days = old == 1 ? (1 << 5) | (1 << 6) : old == 2 ? (1 << 6) : 127; }
                l.add(t);
            } catch (Exception ignored) { }
        }
        return l;
    }

    static void saveTimers(Context c, ArrayList<Timer> l) {
        StringBuilder sb = new StringBuilder();
        for (Timer t : l) {
            if (sb.length() > 0) sb.append(';');
            sb.append(t.on ? "1" : "0").append('|').append(t.room).append('|').append(t.turnOn ? "1" : "0")
              .append('|').append(t.hour).append('|').append(t.minute).append('|').append('m').append(t.days);
        }
        p(c).edit().putString("timers", sb.toString()).apply();
        scheduleAll(c);
    }

    static final int MAX_TIMERS = 20;

    static PendingIntent pi(Context c, int idx) {
        Intent i = new Intent(c, ShabbatReceiver.class);
        i.setAction("com.uziel.mazgan.TIMER");
        i.putExtra("idx", idx);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 500 + idx, i, flags);
    }

    static long next(Timer t) {
        Calendar now = Calendar.getInstance();
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, t.hour); k.set(Calendar.MINUTE, t.minute);
        k.set(Calendar.SECOND, 0); k.set(Calendar.MILLISECOND, 0);
        for (int d = 0; d < 9; d++) {
            if (k.after(now) && dayOk(t, k.get(Calendar.DAY_OF_WEEK))) return k.getTimeInMillis();
            k.add(Calendar.DAY_OF_MONTH, 1);
        }
        return k.getTimeInMillis();
    }

    static boolean dayOk(Timer t, int dow) {
        if ((t.days & 127) == 0) return true;
        return (t.days & (1 << (dow - 1))) != 0;
    }

    static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        ArrayList<Timer> l = timers(c);
        for (int i = 0; i < MAX_TIMERS; i++) am.cancel(pi(c, i));
        for (int i = 0; i < l.size() && i < MAX_TIMERS; i++) {
            Timer t = l.get(i);
            if (!t.on) continue;
            long at = next(t);
            PendingIntent p = pi(c, i);
            try {
                boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
                if (exact && Build.VERSION.SDK_INT >= 23) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                else if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
                else am.setExact(AlarmManager.RTC_WAKEUP, at, p);
            } catch (Throwable e) {
                am.set(AlarmManager.RTC_WAKEUP, at, p);
            }
        }
    }

    static final String[] DAY_SHORT = {"א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "ש׳"};
    static final String[] DAY_FULL = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    static String daysText(int m) {
        m &= 127;
        if (m == 127 || m == 0) return "כל יום";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((m & (1 << i)) != 0) { if (sb.length() > 0) sb.append(", "); sb.append(DAY_FULL[i]); }
        return sb.toString();
    }

    static String two(int n) { return n < 10 ? "0" + n : "" + n; }
}
