package com.uziel.robot;

import android.content.Context;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 🖥️ the computers: their diary (which sites were entered, what was blocked) is read here. From here they can also be locked, and the diary deleted.
 * Everything passes encrypted through a small mailbox (see box/Code.gs). The key comes from the 12-digit connection code.
 * No background work and no notifications: it asks only when he is inside the app, after the code. Never call from the main thread.
 */
class Remote {
    static final String CONF = "https://09862625i-boop.github.io/robot/updates/box.json";
    static class NoBox extends Exception {}

    static String code(Context c) {
        String s = Prefs.sp(c).getString("pcCode", "");
        if (s.isEmpty()) {
            SecureRandom r = new SecureRandom(); StringBuilder b = new StringBuilder();
            for (int i = 0; i < 12; i++) b.append(r.nextInt(10));
            s = b.toString(); Prefs.sp(c).edit().putString("pcCode", s).apply();
        }
        return s;
    }

    private static byte[] key; private static String topic, from = "";
    private static synchronized void derive(Context c) throws Exception {
        String s = code(c); if (s.equals(from)) return;
        byte[] d = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(s.toCharArray(), "mishmeret-remote-v1".getBytes("UTF-8"), 300000, 384)).getEncoded();
        key = java.util.Arrays.copyOf(d, 32); StringBuilder t = new StringBuilder(); for (int i = 32; i < 48; i++) t.append(String.format("%02x", d[i] & 0xff));
        topic = t.toString(); from = s;
    }
    private static String lockUp(String box, JSONObject o) throws Exception {
        byte[] iv = new byte[12]; new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv)); c.updateAAD(box.getBytes("UTF-8"));
        byte[] e = c.doFinal(o.toString().getBytes("UTF-8")), all = new byte[12 + e.length]; System.arraycopy(iv, 0, all, 0, 12); System.arraycopy(e, 0, all, 12, e.length);
        return Base64.encodeToString(all, Base64.NO_WRAP);
    }
    private static JSONObject openUp(String box, String m) throws Exception {
        byte[] a = Base64.decode(m, Base64.DEFAULT);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, a, 0, 12)); c.updateAAD(box.getBytes("UTF-8"));
        return new JSONObject(new String(c.doFinal(a, 12, a.length - 12), "UTF-8"));
    }

    private static String read(HttpURLConnection c) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); try (InputStream i = c.getInputStream()) { byte[] x = new byte[8192]; int n; while ((n = i.read(x)) > 0) b.write(x, 0, n); }
        return b.toString("UTF-8");
    }
    private static HttpURLConnection conn(String u) throws Exception { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(12000); c.setReadTimeout(20000); return c; }
    private static String url(Context c) throws Exception {
        String u = Prefs.sp(c).getString("boxUrl", "");
        if (!u.isEmpty() && System.currentTimeMillis() - Prefs.sp(c).getLong("boxAt", 0) < 86400_000L) return u;
        try { String n = new JSONObject(read(conn(CONF + "?t=" + System.currentTimeMillis()))).optString("url"); if (n.startsWith("https://script.google.com/")) { u = n; Prefs.sp(c).edit().putString("boxUrl", u).putLong("boxAt", System.currentTimeMillis()).apply(); } }
        catch (Exception e) { if (u.isEmpty()) throw e; }
        if (u.isEmpty()) throw new NoBox();
        return u;
    }
    private static JSONObject call(Context c, JSONObject o) throws Exception {
        derive(c); o.put("t", topic);
        HttpURLConnection h = conn(url(c)); h.setInstanceFollowRedirects(false); h.setRequestMethod("POST"); h.setDoOutput(true); h.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
        h.getOutputStream().write(o.toString().getBytes("UTF-8"));
        String l = h.getResponseCode() / 100 == 3 ? h.getHeaderField("Location") : null;      // Google answers from another address
        JSONObject r = new JSONObject(read(l == null ? h : conn(l)));
        if (!r.optBoolean("ok")) throw new Exception(r.optString("err"));
        return r;
    }
    private static void put(Context c, String box, String id, JSONObject d) throws Exception { derive(c); call(c, new JSONObject().put("op", "put").put("b", box).put("id", id).put("m", lockUp(box, d))); }
    private static List<JSONObject> all(Context c, String box) throws Exception {
        derive(c); return open(call(c, new JSONObject().put("op", "get").put("b", box)), box);
    }
    private static List<JSONObject> open(JSONObject r, String box) throws Exception {
        JSONObject m = r.getJSONObject("m"); List<JSONObject> l = new ArrayList<>();
        for (Iterator<String> i = m.keys(); i.hasNext(); ) try { l.add(openUp(box, m.getString(i.next()))); } catch (Exception ignored) {}   // not from one of his computers
        return l;
    }

    /** says hello, so a computer can check that the connection code was typed right */
    static void hello(Context c) throws Exception { put(c, "r", "phone", new JSONObject().put("phone", 1)); }
    static List<JSONObject> computers(Context c) throws Exception {
        List<JSONObject> l = new ArrayList<>(), all = all(c, "r"); java.util.Map<String, Long> clr = new java.util.HashMap<>();
        for (JSONObject o : all) if (o.has("clr")) clr.put(o.optString("clr"), o.optLong("at"));
        for (JSONObject o : all) if (o.has("pc")) { Long t = clr.get(o.optString("pc")); if (t != null) o.put("cleared", (long) t); l.add(o); }
        java.util.Collections.sort(l, (a, b) -> a.optString("name").compareTo(b.optString("name")));
        return l;
    }
    static void lockNow(Context c, JSONObject pc) throws Exception { String o = pc.getString("open"); put(c, "a", "lock" + o, new JSONObject().put("lock", o).put("pc", pc.getString("pc"))); }
    private static void del(Context c, String id) throws Exception { call(c, new JSONObject().put("op", "del").put("b", "r").put("id", id)); }
    private static final int PARTS = 5;
    /** the sites that were entered from a computer, newest first: {time, site, private window} */
    static List<Object[]> visits(Context c, String pc) throws Exception {
        org.json.JSONArray ids = new org.json.JSONArray(); for (int i = 0; i < PARTS; i++) ids.put(pc + "v" + i); ids.put("clr" + pc);
        long clr = 0; List<Object[]> l = new ArrayList<>(); List<JSONObject> got = open(call(c, new JSONObject().put("op", "get").put("b", "r").put("ids", ids)), "r");
        for (JSONObject o : got) if (pc.equals(o.optString("clr"))) clr = o.optLong("at");
        for (JSONObject o : got) {
            org.json.JSONArray v = pc.equals(o.optString("vp")) ? o.optJSONArray("v") : null;
            for (int i = 0; v != null && i < v.length(); i++) { org.json.JSONArray x = v.optJSONArray(i); if (x != null && x.optLong(0) * 60000 + 59999 > clr) l.add(new Object[]{x.optLong(0) * 60000, x.optString(1), x.optInt(2) == 1}); }
        }
        java.util.Collections.sort(l, (a, b) -> Long.compare((Long) b[0], (Long) a[0]));
        return l;
    }
    /** deletes the diary here at once, and tells the computer to delete its own copy (it does so when it next reports) */
    static void clear(Context c, String pc) throws Exception {
        put(c, "r", "clr" + pc, new JSONObject().put("clr", pc).put("at", System.currentTimeMillis()));
        for (int i = 0; i < PARTS; i++) del(c, pc + "v" + i);
    }
    static void forget(Context c, JSONObject o) throws Exception { String pc = o.getString("pc"); clear(c, pc); del(c, "clr" + pc); del(c, pc); }

    static String ago(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60000);
        return m < 1 ? "עכשיו" : m == 1 ? "לפני דקה" : m < 60 ? "לפני " + m + " דקות" : m < 120 ? "לפני שעה" : m < 48 * 60 ? "לפני " + m / 60 + " שעות" : "לפני " + m / 1440 + " ימים";
    }
}
