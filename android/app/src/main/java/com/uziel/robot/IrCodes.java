package com.uziel.robot;

import android.content.Context;
import android.hardware.ConsumerIrManager;
import java.util.ArrayList;

// Builds the infrared signal for the air conditioner and sends it.
// Type 1 = AUX (the protocol used by Tornado remotes with MUTE / ECO / IFEEL buttons).
// Type 2 = Gree (a fallback, in case type 1 does not work).
public class IrCodes {
    public static final int FREQ = 38000;

    // modes: 0 auto, 1 cool, 2 dry, 3 fan, 4 heat ; fan: 0 auto, 1 low, 2 medium, 3 high
    public static class State {
        public boolean power = true;
        public int mode = 1;
        public int temp = 24;
        public int fan = 0;
        public boolean swing = false;
        public boolean turbo = false;
    }

    public static boolean hasIr(Context c) {
        try {
            ConsumerIrManager ir = (ConsumerIrManager) c.getSystemService(Context.CONSUMER_IR_SERVICE);
            return ir != null && ir.hasIrEmitter();
        } catch (Throwable t) { return false; }
    }

    public static boolean cycles = false; // some phones want the signal in "carrier cycles" instead of microseconds

    static String raw(Context c, int[] p) {
        try {
            ConsumerIrManager ir = (ConsumerIrManager) c.getSystemService(Context.CONSUMER_IR_SERVICE);
            if (ir == null || !ir.hasIrEmitter()) return "לא נמצא משדר אינפרא-אדום בטלפון";
            if (cycles) {
                int[] q = new int[p.length];
                for (int i = 0; i < p.length; i++) q[i] = Math.max(1, Math.round(p[i] * 38f / 1000f));
                p = q;
            }
            ir.transmit(FREQ, p);
            return null;
        } catch (Throwable t) { return "שגיאה בשליחה: " + t.getMessage(); }
    }

    // TV power codes (MSB first) – only to check that the phone sends correctly
    public static String tv(Context c, boolean samsung) {
        long code = samsung ? 0xE0E040BFL : 0x20DF10EFL;
        ArrayList<Integer> p = new ArrayList<>();
        p.add(samsung ? 4500 : 9000); p.add(4500);
        for (int bit = 31; bit >= 0; bit--) { p.add(560); p.add(((code >> bit) & 1) == 1 ? 1690 : 560); }
        p.add(560);
        return raw(c, toArr(p));
    }

    // types: 1 טורנדו (Kelon168) , 2 טורנדו/הייסנס (Kelon168 גרסה ב) , 3 AUX , 4 Gree , 5 Midea , 6 AUX גרסה ב
    public static final int TYPES = 7;
    // order used by the automatic search (most common in Israel first)
    public static final int[] SEARCH = {1, 7, 5, 2, 3, 4, 6};
    public static final String[] TYPE_NAMES = {"", "טורנדו / תדיראן / אלקטרה (קלון)", "הייסנס / קלון גרסה ב", "AUX", "גרי (Gree)",
            "מידאה / אלקו / אלקטרה (Coolix)", "AUX גרסה ב", "תדיראן אייר-וואן (Haier)"};

    public static String send(Context c, int type, State s, int key) {
        ArrayList<int[]> frames = new ArrayList<>();
        int pause = 120;
        if (type == 1) {
            if (key == K_POWER) {
                frames.add(kelonTicks(KELON_TURBO));
                frames.add(kelonTicks(s.power ? kelonState(s) : KELON_OFF));
            } else frames.add(kelonTicks(kelonState(s)));
        } else if (type == 2) {
            pause = 350;
            if (key == K_POWER && s.power) {
                frames.add(hisTimings(KELON_TURBO));
                frames.add(hisTimings(hisAfterTurbo(s)));
            } else if (key == K_POWER) {
                frames.add(hisTimings(KELON_TURBO));
                State f = copy(s); f.mode = 3; f.fan = 0;
                frames.add(hisTimings(hisButton(f, true, 0x06, false)));
                frames.add(hisTimings(hisButton(f, true, 0x01, true)));
            } else {
                int cmd = key == K_MODE ? 0x06 : key == K_FAN ? 0x11 : 0x02;
                frames.add(hisTimings(hisButton(s, true, cmd, false)));
            }
        } else if (type == 3) frames.add(aux(s, key));
        else if (type == 4) frames.add(gree(s));
        else if (type == 5) frames.add(coolix(s));
        else if (type == 7) frames.add(haier(s));
        else frames.add(aux2(s, key));
        String err = null;
        for (int i = 0; i < frames.size(); i++) {
            if (i > 0) try { Thread.sleep(pause); } catch (InterruptedException ignored) { }
            String e = raw(c, frames.get(i));
            if (e != null) err = e;
        }
        return err;
    }

    static State copy(State s) {
        State n = new State();
        n.power = s.power; n.mode = s.mode; n.temp = s.temp; n.fan = s.fan; n.swing = s.swing; n.turbo = s.turbo;
        return n;
    }

    // ---------- Kelon168 (Tornado / Tadiran / Hisense): 21 bytes ----------
    static final int[] KELON_TURBO = {0x83, 0x06, 0x01, 0x02, 0, 0x90, 0x8C, 0x38, 0, 0, 0, 0, 0, 0x27, 0, 0x04, 0, 0, 8, 0, 0x0C};
    static final int[] KELON_OFF;
    static {
        int[] h = {0x83, 0x06, 0x07, 0x72, 0, 0, 0x92, 0x16, 0, 0, 0, 0, 0};
        int[] f = new int[21];
        System.arraycopy(h, 0, f, 0, 13);
        f[13] = parity(h);
        int[] tail = {0, 0x01, 0, 0, 8, 0, 0x09};
        System.arraycopy(tail, 0, f, 14, 7);
        KELON_OFF = f;
    }

    static int parity(int[] head) {
        int par = 0;
        for (int bit = 0; bit < 8; bit++) {
            int ones = (133 >> bit) & 1;
            for (int i = 0; i < 13; i++) ones += (head[i] >> bit) & 1;
            par |= (ones & 1) << bit;
        }
        return par;
    }

    // our mode: 0 auto,1 cool,2 dry,3 fan,4 heat -> name index: cool, heat, dry, fan
    static String kMode(State s) { return s.mode == 4 ? "heat" : s.mode == 2 ? "dry" : s.mode == 3 ? "fan" : "cool"; }
    static int kModeLow(String m) { return m.equals("heat") ? 0 : m.equals("cool") ? 2 : m.equals("dry") ? 3 : 4; }
    static final int[] K_FAN_B2 = {0, 3, 2, 1}; // auto, low, medium, high

    static int[] kelonState(State s) {
        String m = kMode(s);
        int fan = s.fan & 3;
        int t = Math.max(16, Math.min(30, s.temp));
        int b2, b3;
        if (m.equals("cool") || m.equals("heat")) { b2 = K_FAN_B2[fan]; b3 = (t - 16) * 16 + kModeLow(m); }
        else if (m.equals("fan")) { b2 = fan == 0 ? 1 : K_FAN_B2[fan]; b3 = 112 + kModeLow(m); }
        else { b2 = 0; b3 = 112 + kModeLow(m); }
        int b7, b15;
        if (m.equals("dry")) { b7 = 40; b15 = 6; }
        else if (m.equals("fan")) { b7 = fan == 0 ? 42 : fan == 1 ? 50 : 46; b15 = 6; }
        else if (fan == 0) { b7 = m.equals("cool") ? 5 : 37; b15 = 2; }
        else { b7 = fan == 1 ? 50 : 46; b15 = 17; }
        int b20 = b15 == 2 ? 10 : b15 == 17 ? 25 : b15 == 6 ? 14 : 10;
        int[] head = {131, 6, b2, b3, 0, 0, 146, b7, 0, 0, 0, 0, 0};
        int[] f = new int[21];
        System.arraycopy(head, 0, f, 0, 13);
        f[13] = parity(head);
        f[15] = b15; f[18] = 8; f[20] = b20;
        return f;
    }

    // Timer stored INSIDE the air conditioner (Tornado / Kelon168). Times are minutes past midnight, -1 = not set.
    // Sends the current clock too, so the unit knows the time. cancel = clear both timers.
    public static String sendUnitTimer(Context c, State s, int onMin, int offMin, boolean cancel) {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int hh = now.get(java.util.Calendar.HOUR_OF_DAY), mm = now.get(java.util.Calendar.MINUTE);
        ArrayList<int[]> frames = new ArrayList<>();
        boolean onEn = !cancel && onMin >= 0, offEn = !cancel && offMin >= 0;
        int[] cmds = cancel ? new int[]{0x05, 0x1D} : onEn && offEn ? new int[]{0x05, 0x1D} : onEn ? new int[]{0x05} : new int[]{0x1D};
        for (int cmd : cmds) {
            int[] f = kelonState(s);
            f[6] = 0x80 | (hh & 0x1F);
            f[7] = (mm & 0x3F) | (offEn ? 0x80 : 0);
            f[8] = offEn ? (offMin / 60) % 24 : 0;
            f[9] = (offEn ? offMin % 60 : 0) | (onEn ? 0x80 : 0);
            f[10] = onEn ? (onMin / 60) % 24 : 0;
            f[11] = onEn ? onMin % 60 : 0;
            f[15] = cmd;
            int a = 0; for (int i = 2; i < 13; i++) a ^= f[i];
            f[13] = a;
            int b = 0; for (int i = 14; i < 20; i++) b ^= f[i];
            f[20] = b;
            frames.add(kelonTicks(f));
        }
        String err = null;
        for (int i = 0; i < frames.size(); i++) {
            if (i > 0) try { Thread.sleep(600); } catch (InterruptedException ignored) { }
            String e = raw(c, frames.get(i));
            if (e != null) err = e;
        }
        return err;
    }

    // Tornado timings (measured from the remote): header 8710/4416, mark 548, one 1644, zero 548, gap 7765
    static int[] kelonTicks(int[] f) {
        ArrayList<Integer> p = new ArrayList<>();
        p.add(8710); p.add(4416);
        int[][] groups = {{0, 6}, {6, 14}, {14, 21}};
        for (int g = 0; g < 3; g++) {
            for (int i = groups[g][0]; i < groups[g][1]; i++) addByte(p, f[i], 548, 1644, 548);
            p.add(548);
            if (g < 2) p.add(7765);
        }
        return toArr(p);
    }

    // Hisense variant
    static int[] hisButton(State s, boolean powered, int cmd, boolean powerToggle) {
        String m = kMode(s);
        int t = Math.max(16, Math.min(30, s.temp));
        int[] f = new int[21];
        f[0] = 0x83; f[1] = 0x06;
        f[2] = K_FAN_B2[s.fan & 3] | (powerToggle ? 0x04 : 0);
        f[3] = ((t - 16) << 4) | kModeLow(m);
        f[6] = 0x80;
        f[15] = cmd;
        f[18] = powered ? 0x38 : 0x28;
        return hisSeal(f);
    }

    static int[] hisAfterTurbo(State s) {
        String m = kMode(s);
        State x = copy(s);
        if (m.equals("dry") || m.equals("fan")) x.temp = 23;
        int fan = s.fan & 3;
        int cmd = 0x06;
        if (m.equals("heat") || m.equals("cool")) cmd = fan == 0 ? 0x02 : 0x11;
        int[] f = hisButton(x, true, cmd, false);
        f[6] = 0x8C;
        if (m.equals("dry")) { f[2] = 0; f[7] = 0x28; }
        else if (fan == 0) {
            f[7] = m.equals("heat") ? 0x25 : m.equals("cool") ? 0x05 : 0x2A;
            if (m.equals("fan")) f[2] = 1;
        } else f[7] = fan == 1 ? 0x32 : 0x2E;
        f[18] = 0x18;
        return hisSeal(f);
    }

    static int[] hisSeal(int[] f) {
        int a = 0; for (int i = 2; i < 13; i++) a ^= f[i];
        f[13] = a;
        int b = 0; for (int i = 14; i < 20; i++) b ^= f[i];
        f[20] = b;
        return f;
    }

    static int[] hisTimings(int[] f) {
        ArrayList<Integer> p = new ArrayList<>();
        p.add(9000); p.add(4600);
        for (int i = 0; i < 21; i++) {
            if (i == 6 || i == 14) { p.add(560); p.add(8000); }
            addByte(p, f[i], 560, 1680, 600);
        }
        p.add(560);
        return toArr(p);
    }

    public static String sendOld(Context c, int type, State s, int key) {
        try {
            ConsumerIrManager ir = (ConsumerIrManager) c.getSystemService(Context.CONSUMER_IR_SERVICE);
            if (ir == null || !ir.hasIrEmitter()) return "לא נמצא משדר אינפרא-אדום בטלפון";
            int[] p = type == 2 ? gree(s) : type == 3 ? coolix(s) : type == 4 ? aux2(s, key) : aux(s, key);
            ir.transmit(FREQ, p);
            return null;
        } catch (Throwable t) {
            return "שגיאה בשליחה: " + t.getMessage();
        }
    }

    // ---------- AUX: 13 bytes, LSB first ----------
    static int[] aux(State s, int key) {
        int[] b = new int[13];
        int temp = Math.max(16, Math.min(32, s.temp));
        int[] modeMap = {0, 1, 2, 6, 4};
        int[] fanMap = {5, 3, 2, 1};
        b[0] = 0xC3;
        b[1] = ((temp - 8) << 3) | (s.swing ? 0 : 7);
        b[2] = 7 << 5;
        b[4] = fanMap[s.fan & 3] << 5;
        b[5] = s.turbo ? 0x40 : 0;
        b[6] = modeMap[Math.max(0, Math.min(4, s.mode))] << 5;
        b[9] = s.power ? 0x20 : 0;
        b[11] = key & 0xFF;
        int sum = 0;
        for (int i = 0; i < 12; i++) sum += b[i];
        b[12] = sum & 0xFF;
        ArrayList<Integer> p = new ArrayList<>();
        p.add(9000); p.add(4500);
        for (int i = 0; i < 13; i++) addByte(p, b[i], 600, 1650, 550);
        p.add(600);
        return toArr(p);
    }

    // AUX variant: other timings, frame sent twice
    static int[] aux2(State s, int key) {
        int[] one = aux(s, key);
        ArrayList<Integer> p = new ArrayList<>();
        for (int r = 0; r < 2; r++) {
            for (int i = 0; i < one.length; i++) {
                int v = one[i];
                if (i == 0) v = 8900; else if (i == 1) v = 4450;
                else if (v == 600) v = 560; else if (v == 1650) v = 1690; else if (v == 550) v = 560;
                p.add(v);
            }
            if (r == 0) p.add(40000);
        }
        return toArr(p);
    }

    // ---------- Coolix (Midea / Tornado-Midea): 3 bytes, each followed by its inverse, sent twice ----------
    static int[] coolix(State s) {
        int b1, b2;
        if (!s.power) { b1 = 0x7B; b2 = 0xE0; }
        else {
            int[] tcode = {0, 1, 3, 2, 6, 7, 5, 4, 12, 13, 9, 8, 10, 11};
            int t = Math.max(17, Math.min(30, s.temp));
            int[] fanMap = {5, 4, 2, 1};
            int[] modeMap = {2, 0, 1, 1, 3}; // auto, cool, dry, fan(dry slot), heat
            int fan = fanMap[s.fan & 3];
            if (s.mode == 0 || s.mode == 2) fan = 0; // auto/dry: fixed fan
            b1 = (fan << 5) | 0x1F;
            b2 = (s.mode == 3 ? 0xE0 : (tcode[t - 17] << 4)) | (modeMap[Math.max(0, Math.min(4, s.mode))] << 2);
            if (s.mode == 3) b2 = 0xE4;
        }
        int[] b = {0xB2, b1, b2};
        ArrayList<Integer> p = new ArrayList<>();
        for (int r = 0; r < 2; r++) {
            p.add(4480); p.add(4480);
            for (int i = 0; i < 3; i++) { addMsb(p, b[i]); addMsb(p, (~b[i]) & 0xFF); }
            p.add(560); p.add(5040);
        }
        p.remove(p.size() - 1);
        return toArr(p);
    }

    // ---------- Haier AC176 (Tadiran Air One): 22 bytes MSB first ----------
    static int[] haier(State s) {
        int[] modeB = {0x00, 0x20, 0x40, 0xC0, 0x80}; // auto, cool, dry, fan, heat
        int[] fanC = {5, 3, 2, 1};
        int mode = Math.max(0, Math.min(4, s.mode));
        int t = mode == 0 ? 26 : (mode == 2 || mode == 3) ? 24 : Math.max(16, Math.min(30, s.temp));
        int fan = mode == 2 ? 5 : fanC[s.fan & 3];
        int[] b = new int[22];
        b[0] = 0x59;
        b[1] = ((t - 16) << 4) | (mode == 0 ? 0xA : 0x6);
        b[2] = 0x0C;
        b[4] = (s.power ? 0x40 : 0) | 11;
        b[5] = fan << 5;
        b[6] = s.turbo ? 0x40 : 0;
        b[7] = modeB[mode];
        b[9] = mode == 0 ? 0x80 : 0;
        b[12] = s.turbo ? 8 : 1;
        b[14] = 0xB7;
        b[16] = fan == 5 ? 0 : (fan * 64) & 0xFF;
        int a = 0; for (int i = 0; i < 13; i++) a += b[i];
        b[13] = a & 0xFF;
        int c2 = 0; for (int i = 14; i < 21; i++) c2 += b[i];
        b[21] = c2 & 0xFF;
        ArrayList<Integer> p = new ArrayList<>();
        p.add(2925); p.add(2985); p.add(2955); p.add(4325);
        for (int i = 0; i < 22; i++)
            for (int bit = 7; bit >= 0; bit--) { p.add(530); p.add(((b[i] >> bit) & 1) == 1 ? 1615 : 580); }
        p.add(530);
        return toArr(p);
    }

    static void addMsb(ArrayList<Integer> p, int v) {
        for (int bit = 7; bit >= 0; bit--) { p.add(560); p.add(((v >> bit) & 1) == 1 ? 1680 : 560); }
    }

    // AUX button codes (byte 11)
    public static final int K_UP = 0x00, K_DOWN = 0x01, K_SWING = 0x02, K_FAN = 0x04, K_POWER = 0x05, K_MODE = 0x06, K_TURBO = 0x08;

    // ---------- Gree: 8 bytes in two halves ----------
    static int[] gree(State s) {
        int[] b = new int[8];
        int temp = Math.max(16, Math.min(30, s.temp));
        int[] fanMap = {0, 1, 2, 3};
        b[0] = (Math.max(0, Math.min(4, s.mode))) | (s.power ? 0x08 : 0) | (fanMap[s.fan & 3] << 4) | (s.swing ? 0x40 : 0);
        b[1] = (temp - 16) & 0x0F;
        b[2] = 0x20 | (s.turbo ? 0x10 : 0);
        b[3] = 0x50;
        b[4] = s.swing ? 0x01 : 0x00;
        b[5] = 0x20;
        b[6] = 0;
        int sum = (b[0] & 0xF) + (b[1] & 0xF) + (b[2] & 0xF) + (b[3] & 0xF)
                + ((b[5] & 0xF0) >> 4) + ((b[6] & 0xF0) >> 4) + ((b[7] & 0xF0) >> 4) + 0x0A;
        b[7] = ((sum & 0x0F) << 4) | (b[7] & 0x0F);
        ArrayList<Integer> p = new ArrayList<>();
        p.add(9000); p.add(4500);
        for (int i = 0; i < 4; i++) addByte(p, b[i], 620, 1600, 540);
        // 3-bit footer 0b010 (LSB first: 0,1,0)
        p.add(620); p.add(540);
        p.add(620); p.add(1600);
        p.add(620); p.add(540);
        p.add(620); p.add(19980);
        for (int i = 4; i < 8; i++) addByte(p, b[i], 620, 1600, 540);
        p.add(620);
        return toArr(p);
    }

    static void addByte(ArrayList<Integer> p, int v, int mark, int one, int zero) {
        for (int bit = 0; bit < 8; bit++) {
            p.add(mark);
            p.add(((v >> bit) & 1) == 1 ? one : zero);
        }
    }

    static int[] toArr(ArrayList<Integer> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }
}
