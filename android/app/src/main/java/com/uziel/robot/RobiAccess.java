package com.uziel.robot;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;

// "Hands" for Robi: lets it press buttons in other apps, only when the person asked.
public class RobiAccess extends AccessibilityService {
    static RobiAccess me;
    static final Handler h = new Handler(Looper.getMainLooper());

    @Override protected void onServiceConnected() { me = this; }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {}
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { me = null; super.onDestroy(); }
    static boolean on() { return me != null; }

    static void collect(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }
    static boolean mine(AccessibilityNodeInfo n) { return n.getPackageName() != null && n.getPackageName().toString().startsWith("com.uziel.robot"); }
    static List<AccessibilityNodeInfo> all() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        if (me == null) return out;
        try {
            // look in every window on screen (the quick-settings panel is its own window), but never in Robi itself
            List<android.view.accessibility.AccessibilityWindowInfo> ws = me.getWindows();
            if (ws != null && !ws.isEmpty()) { for (android.view.accessibility.AccessibilityWindowInfo w : ws) { AccessibilityNodeInfo r = w.getRoot(); if (r != null && !mine(r)) collect(r, out); } }
            else { AccessibilityNodeInfo r = me.getRootInActiveWindow(); if (r != null && !mine(r)) collect(r, out); }
        } catch (Exception e) {}
        return out;
    }
    static String txt(AccessibilityNodeInfo n) {
        String a = n.getText() == null ? "" : n.getText().toString();
        String b = n.getContentDescription() == null ? "" : n.getContentDescription().toString();
        return (a + " " + b).trim().toLowerCase();
    }
    static boolean press(AccessibilityNodeInfo n) {
        while (n != null) {
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            n = n.getParent();
        }
        return false;
    }
    // press the first thing whose id ends with one of ids, or whose text/description equals/contains one of words
    static boolean pressAny(String[] ids, String[] words) {
        List<AccessibilityNodeInfo> ns = all();
        if (ids != null) for (String id : ids) for (AccessibilityNodeInfo n : ns) {
            String v = n.getViewIdResourceName();
            if (v != null && v.endsWith(id) && press(n)) return true;
        }
        if (words != null) for (String w : words) for (AccessibilityNodeInfo n : ns)
            if (txt(n).equals(w.toLowerCase()) && press(n)) return true;
        if (words != null) for (String w : words) for (AccessibilityNodeInfo n : ns)
            if (txt(n).contains(w.toLowerCase()) && press(n)) return true;
        return false;
    }

    // after WhatsApp opened with a ready message: press "send"
    static void whatsappSend(final Runnable done) {
        final int[] tries = {0};
        lastInfo = "מחכה לוואטסאפ...";
        h.postDelayed(new Runnable() { public void run() {
            boolean ok = pressAny(new String[]{"id/send", "id/send_btn", "id/conversation_send"}, new String[]{"שליחה", "שלח", "send"});
            if (ok) { lastInfo = "לחצתי על שלח"; if (done != null) done.run(); return; }
            if (++tries[0] > 14) {
                StringBuilder sb = new StringBuilder("לא מצאתי כפתור שלח. על המסך: ");
                int k = 0; for (AccessibilityNodeInfo n : all()) { String t = txt(n); String id = n.getViewIdResourceName();
                    if ((t.length() > 0 || id != null) && k++ < 15) sb.append(t).append(id != null ? "[" + id.replaceAll(".*/", "") + "]" : "").append(" | "); }
                lastInfo = sb.toString(); if (done != null) done.run(); return;
            }
            h.postDelayed(this, 700);
        }}, 2200);
    }

    static String lastInfo = "";
    // in the Bluetooth settings screen: switch it on (if it's off)
    static void bluetoothOn() {
        final int[] tries = {0};
        lastInfo = "מחפש מתג בלוטות'...";
        h.postDelayed(new Runnable() { public void run() {
            List<AccessibilityNodeInfo> ns = all();
            AccessibilityNodeInfo pick = null;
            // 1) a switch next to the word Bluetooth  2) the first switch on the screen
            for (AccessibilityNodeInfo n : ns) {
                if (!n.isCheckable()) continue;
                AccessibilityNodeInfo p = n.getParent(); String around = txt(n) + " " + (p != null ? allText(p) : "");
                if (around.contains("bluetooth") || around.contains("בלוטות")) { pick = n; break; }
            }
            if (pick == null) for (AccessibilityNodeInfo n : ns) if (n.isCheckable()) { pick = n; break; }
            if (pick != null) {
                if (pick.isChecked()) lastInfo = "הבלוטות' כבר דלוק";
                else { boolean ok = press(pick); if (!ok) ok = pressAny(null, new String[]{"השתמש ב-bluetooth", "use bluetooth", "bluetooth", "בלוטות'"}); lastInfo = ok ? "לחצתי על המתג" : "מצאתי מתג אבל הלחיצה לא עבדה"; }
                return;
            }
            if (++tries[0] < 10) { h.postDelayed(this, 700); return; }
            StringBuilder sb = new StringBuilder("לא מצאתי מתג. על המסך: ");
            int k = 0; for (AccessibilityNodeInfo n : ns) { String t = txt(n); if (t.length() > 0 && k++ < 12) sb.append(t).append(" | "); }
            lastInfo = sb.toString();
        }}, 2000);
    }
    static void switchOnScreen(final String[] words, final boolean wantOn) {
        final int[] tries = {0};
        h.postDelayed(new Runnable() { public void run() {
            List<AccessibilityNodeInfo> ns = all(); AccessibilityNodeInfo pick = null;
            for (AccessibilityNodeInfo n : ns) {
                if (!n.isCheckable()) continue;
                AccessibilityNodeInfo p = n.getParent(); String around = txt(n) + " " + (p != null ? allText(p) : "");
                for (String w : words) if (around.contains(w)) { pick = n; break; }
                if (pick != null) break;
            }
            if (pick == null) for (AccessibilityNodeInfo n : ns) if (n.isCheckable()) { pick = n; break; }
            if (pick == null) { if (++tries[0] < 10) { h.postDelayed(this, 700); return; } lastInfo = "לא מצאתי מתג גם בהגדרות"; return; }
            if (pick.isChecked() == wantOn) lastInfo = wantOn ? "כבר היה דלוק" : "כבר היה כבוי";
            else lastInfo = press(pick) ? (wantOn ? "הדלקתי" : "כיביתי") : "מצאתי מתג אבל הלחיצה לא עבדה";
        }}, 2000);
    }
    static String allText(AccessibilityNodeInfo n) {
        List<AccessibilityNodeInfo> l = new ArrayList<>(); collect(n, l);
        StringBuilder sb = new StringBuilder(); for (AccessibilityNodeInfo x : l) sb.append(txt(x)).append(' ');
        return sb.toString();
    }

    // quick settings (the menu that slides down from the top) – works also on many locked phones
    static Runnable fallback = null;
    static void tile(final String[] words, final boolean wantOn) {
        lastInfo = "פותח תפריט מהיר...";
        if (me == null) { lastInfo = "אין ידיים"; return; }
        me.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
        final int[] tries = {0};
        h.postDelayed(new Runnable() { public void run() {
            AccessibilityNodeInfo pick = null;
            for (AccessibilityNodeInfo n : all()) {
                String t = txt(n);
                for (String w : words) if (t.contains(w)) { pick = n; break; }
                if (pick != null) break;
            }
            if (pick == null) {
                ++tries[0];
                if (tries[0] == 3 && me != null) me.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);   // open the panel all the way
                if (tries[0] < 8) { h.postDelayed(this, 700); return; }
                if (fallback != null) { closePanel(); h.postDelayed(fallback, 900); lastInfo = "לא בתפריט המהיר – פותח הגדרות..."; return; }
                StringBuilder sb = new StringBuilder("לא מצאתי בתפריט המהיר. על המסך: ");
                int k = 0; for (AccessibilityNodeInfo n : all()) { String t = txt(n); if (t.length() > 0 && k++ < 15) sb.append(t).append(" | "); }
                lastInfo = sb.toString(); closePanel(); return;
            }
            String state = (pick.getStateDescription() != null ? pick.getStateDescription().toString() : "") + " " + txt(pick);
            boolean isOn = pick.isChecked() || state.contains("מופעל") || state.contains(" on") || state.endsWith("on");
            if (state.contains("כבוי") || state.contains("off")) isOn = false;
            if (isOn == wantOn) lastInfo = wantOn ? "כבר היה דלוק" : "כבר היה כבוי";
            else { boolean ok = press(pick); lastInfo = ok ? (wantOn ? "הדלקתי" : "כיביתי") : "מצאתי אבל הלחיצה לא עבדה"; }
            lastInfo += " (" + state.trim() + ")";
            h.postDelayed(new Runnable() { public void run() {
                for (AccessibilityNodeInfo n : all()) { String t = txt(n); if (t.contains("לבטל את הנעילה") || t.contains("unlock") || t.contains("הזן קוד") || t.contains("pin")) { lastInfo += " – הטלפון ביקש לפתוח נעילה"; break; } }
                closePanel();
            }}, 1500);
        }}, 1300);
    }
    static void closePanel() { if (me != null) { me.performGlobalAction(GLOBAL_ACTION_BACK); h.postDelayed(new Runnable() { public void run() { if (me != null) me.performGlobalAction(GLOBAL_ACTION_BACK); } }, 400); } }

    // inside a music app: open search, type the song, press the first result
    static void searchAndPlay(final String query) {
        final int[] step = {0}, tries = {0};
        h.postDelayed(new Runnable() { public void run() {
            boolean moved = false;
            if (step[0] == 0) {           // find a search box or a search button
                AccessibilityNodeInfo edit = editable();
                if (edit != null) { step[0] = 1; moved = true; }
                else if (pressAny(new String[]{"id/search", "id/action_search", "id/search_button"}, new String[]{"חיפוש", "חפש", "search"})) { step[0] = 1; moved = true; }
            } else if (step[0] == 1) {    // type the song
                AccessibilityNodeInfo edit = editable();
                if (edit != null) {
                    Bundle b = new Bundle(); b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query);
                    edit.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                    if (Build.VERSION.SDK_INT >= 30) edit.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                    step[0] = 2; moved = true;
                }
            } else if (step[0] == 2) {    // press the first result that matches a word of the song
                String[] words = query.toLowerCase().split("\\s+");
                for (AccessibilityNodeInfo n : all()) {
                    if (n.isEditable()) continue;
                    String t = txt(n);
                    for (String w : words) if (w.length() >= 2 && t.contains(w)) { if (press(n)) { step[0] = 3; moved = true; } break; }
                    if (step[0] == 3) break;
                }
            }
            if (step[0] < 3 && ++tries[0] < 20) h.postDelayed(this, moved ? 1500 : 800);
        }}, 2500);
    }
    static AccessibilityNodeInfo editable() {
        for (AccessibilityNodeInfo n : all()) if (n.isEditable()) return n;
        return null;
    }
}
