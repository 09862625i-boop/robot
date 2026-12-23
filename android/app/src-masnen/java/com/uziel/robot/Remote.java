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
 * 🖥️ the computers: requests to open their protection come here, and the approval goes back.
 * Everything passes encrypted through a small mailbox (see box/Code.gs). The key comes from the 12-digit connection code.
 * No background work and no notifications: it asks only when he is inside the app, after the code. Never call from the main thread.
 */
class Remote {
    static final String CONF = "http://10.0.2.2:8080/box.json";
    static final long REQ_MS = 30 * 60_000L;
    static class NoBox extends Exception {}

    static boolean used(Context c) { return !Prefs.sp(c).getString("pcCode", "").isEmpty(); }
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
        try { String n = new JSONObject(read(conn(CONF + "?t=" + System.currentTimeMillis()))).optString("url"); if (n.startsWith("http")) { u = n; Prefs.sp(c).edit().putString("boxUrl", u).putLong("boxAt", System.currentTimeMillis()).apply(); } }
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
        JSONObject m = call(c, new JSONObject().put("op", "get").put("b", box)).getJSONObject("m"); List<JSONObject> l = new ArrayList<>();
        for (Iterator<String> i = m.keys(); i.hasNext(); ) try { l.add(openUp(box, m.getString(i.next()))); } catch (Exception ignored) {}   // not from one of his computers
        return l;
    }

    /** says hello, so a computer can check that the connection code was typed right */
    static void hello(Context c) throws Exception { put(c, "r", "phone", new JSONObject().put("phone", 1)); }
    /** the requests that still wait, oldest first */
    static List<JSONObject> requests(Context c) throws Exception {
        List<JSONObject> l = new ArrayList<>(); long now = System.currentTimeMillis();
        for (JSONObject o : all(c, "q")) if (o.has("pc") && Math.abs(now - o.optLong("at")) < REQ_MS) l.add(o);
        java.util.Collections.sort(l, (a, b) -> Long.compare(a.optLong("at"), b.optLong("at")));
        // the same computer asked again → only its last request counts
        for (int i = l.size() - 1; i >= 0; i--) for (int j = i + 1; j < l.size(); j++) if (l.get(i).optString("pc").equals(l.get(j).optString("pc"))) { l.remove(i); break; }
        return l;
    }
    static List<JSONObject> computers(Context c) throws Exception {
        List<JSONObject> l = new ArrayList<>(); for (JSONObject o : all(c, "r")) if (o.has("pc")) l.add(o);
        java.util.Collections.sort(l, (a, b) -> a.optString("name").compareTo(b.optString("name")));
        return l;
    }
    /** minutes = 0 → not approved */
    static void answer(Context c, JSONObject q, int minutes) throws Exception {
        String id = q.getString("id");
        put(c, "a", id, new JSONObject().put("id", id).put("pc", q.getString("pc")).put("ok", minutes > 0).put("min", minutes));
        Prefs.log(c, (minutes > 0 ? "🖥️ אושר ל-" + minutes + " דק': " : "🖥️ לא אושר: ") + q.optString("name"));
        try { call(c, new JSONObject().put("op", "del").put("b", "q").put("id", id)); } catch (Exception ignored) {}
    }
    static void lockNow(Context c, JSONObject pc) throws Exception { String o = pc.getString("open"); put(c, "a", "lock" + o, new JSONObject().put("lock", o).put("pc", pc.getString("pc"))); }
    static void forget(Context c, JSONObject pc) throws Exception { call(c, new JSONObject().put("op", "del").put("b", "r").put("id", pc.getString("pc"))); }

    static String ago(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60000);
        return m < 1 ? "עכשיו" : m == 1 ? "לפני דקה" : m < 60 ? "לפני " + m + " דקות" : m < 120 ? "לפני שעה" : m < 48 * 60 ? "לפני " + m / 60 + " שעות" : "לפני " + m / 1440 + " ימים";
    }
}
