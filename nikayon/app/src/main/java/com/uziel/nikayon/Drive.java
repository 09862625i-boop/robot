package com.uziel.nikayon;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** The Google Drive accounts. The address and the key of each one stay here, inside the app; the page only knows the account number. */
class Drive {
    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("drive", Context.MODE_PRIVATE); }
    private static JSONArray all(Context c) { try { return new JSONArray(sp(c).getString("a", "[]")); } catch (Exception e) { return new JSONArray(); } }

    static synchronized JSONArray accounts(Context c) throws Exception {
        JSONArray in = all(c), out = new JSONArray();
        for (int i = 0; i < in.length(); i++) out.put(new JSONObject().put("id", in.getJSONObject(i).getString("id")).put("email", in.getJSONObject(i).getString("email")));
        return out;
    }
    static synchronized JSONArray remove(Context c, String id) throws Exception {
        JSONArray in = all(c), out = new JSONArray();
        for (int i = 0; i < in.length(); i++) if (!in.getJSONObject(i).getString("id").equals(id)) out.put(in.getJSONObject(i));
        sp(c).edit().putString("a", out.toString()).commit();
        return accounts(c);
    }
    static JSONObject add(Context c, String code) throws Exception {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("NIK1\\|(\\S+?)\\|([0-9a-f]{64})").matcher(code);
        if (!m.find() || !good(m.group(1))) return new JSONObject().put("err", "code");
        JSONObject r = post(m.group(1), new JSONObject().put("op", "hi").put("key", m.group(2)));
        if (r.has("err")) return r;
        synchronized (Drive.class) {
            JSONArray in = all(c), out = new JSONArray();
            for (int i = 0; i < in.length(); i++) if (!in.getJSONObject(i).getString("email").equals(r.getString("email"))) out.put(in.getJSONObject(i));
            out.put(new JSONObject().put("id", "d" + System.currentTimeMillis()).put("email", r.getString("email")).put("url", m.group(1)).put("key", m.group(2)));
            sp(c).edit().putString("a", out.toString()).commit();
        }
        return new JSONObject().put("email", r.getString("email"));
    }
    static JSONObject ask(Context c, String id, String body) throws Exception {
        JSONArray in = all(c);
        for (int i = 0; i < in.length(); i++) {
            JSONObject a = in.getJSONObject(i);
            if (a.getString("id").equals(id)) return post(a.getString("url"), new JSONObject(body).put("key", a.getString("key")));
        }
        return new JSONObject().put("err", "account");
    }
    private static boolean good(String u) {
        return u.matches("https://script\\.google\\.com/(a/macros/[\\w.-]+/|macros/)s/[\\w-]+/exec") || (BuildConfig.DEBUG && u.startsWith("http://10.0.2.2:"));
    }

    /** Google answers with a redirect to the result, which is then read with a plain GET. */
    private static JSONObject post(String url, JSONObject body) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(20000); h.setReadTimeout(120000);
            h.setRequestMethod("POST"); h.setDoOutput(true);
            h.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream o = h.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            for (int n = 0; h.getResponseCode() / 100 == 3 && n < 5; n++) {
                URL next = new URL(new URL(url), h.getHeaderField("Location"));
                h.disconnect();
                if (next.getHost().startsWith("accounts.")) return new JSONObject().put("err", "login");
                h = (HttpURLConnection) next.openConnection();
                h.setInstanceFollowRedirects(false);
                h.setConnectTimeout(20000); h.setReadTimeout(120000);
            }
            if (h.getResponseCode() != 200) return new JSONObject().put("err", "http " + h.getResponseCode());
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) { byte[] t = new byte[65536]; int n; while ((n = in.read(t)) > 0) b.write(t, 0, n); }
            String s = b.toString("UTF-8").trim();
            return s.startsWith("{") ? new JSONObject(s) : new JSONObject().put("err", "page");
        } catch (java.io.IOException e) { return new JSONObject().put("err", "net"); }
        finally { h.disconnect(); }
    }
}
