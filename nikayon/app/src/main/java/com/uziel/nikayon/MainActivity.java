package com.uziel.nikayon;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.provider.Settings;
import android.util.Size;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    static final String HOST = "nikayon.local";
    static final String BASE = "https://raw.githubusercontent.com/09862625i-boop/robot/main/updates/";
    private WebView web;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService back = Executors.newSingleThreadExecutor();   // the long duplicate check, so it never holds up the rest
    private final ExecutorService cloud = Executors.newFixedThreadPool(2);
    private final ArrayDeque<String> toRemove = new ArrayDeque<>();
    private int removed, kept;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.setBackgroundColor(0xFFF1F5F4);
        web.addJavascriptInterface(new Bridge(), "Phone");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOST.equals(r.getUrl().getHost()); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serve(r.getUrl()); }
        });
        web.loadUrl("https://" + HOST + "/index.html");
    }
    @Override protected void onResume() { super.onResume(); js("window.onBack2App && onBack2App()"); }
    @Override protected void onDestroy() { work.shutdown(); back.shutdownNow(); cloud.shutdownNow(); web.destroy(); super.onDestroy(); }
    @Override public void onBackPressed() { web.evaluateJavascript("window.goBack ? goBack() : false", v -> { if (!"true".equals(v)) finish(); }); }

    private void js(String s) { runOnUiThread(() -> { if (!isDestroyed()) web.evaluateJavascript(s, null); }); }
    private void back(String cb, Object data) { js("window.reply(" + JSONObject.quote(cb) + "," + data + ")"); }
    private interface Job { Object run() throws Exception; }
    private void job(String cb, Job j) { job(work, cb, j); }
    private void job(ExecutorService on, String cb, Job j) {
        try { on.execute(() -> { Object r; try { r = j.run(); } catch (Throwable t) { r = "{\"err\":" + JSONObject.quote(String.valueOf(t)) + "}"; } back(cb, r); }); } catch (Exception ignored) {}
    }

    // ---------- the page, the pictures and the icons are served from inside the app ----------
    private WebResourceResponse none() { return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0])); }
    private WebResourceResponse serve(Uri u) {
        try {
            if (!HOST.equals(u.getHost())) return none();
            String p = String.valueOf(u.getPath());
            if (p.equals("/index.html")) return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
            Bitmap bm = null;
            if (p.equals("/thumb")) {
                String bin = u.getQueryParameter("b");
                File f = bin != null ? Store.binBody(this, bin) : Store.fileOf(Long.parseLong(u.getQueryParameter("i")));
                if (f == null) return none();
                String k = Store.kind(bin != null ? Store.binName(this, bin) : f.getName());
                int px = "1".equals(u.getQueryParameter("big")) ? 1080 : 200;
                if (k.equals("vid")) bm = ThumbnailUtils.createVideoThumbnail(f, new Size(px, px), null);
                else if (k.equals("img")) bm = picture(f, px);
            } else if (p.equals("/icon")) {
                Drawable d = getPackageManager().getApplicationIcon(u.getQueryParameter("i"));
                bm = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 112, 112); d.draw(new Canvas(bm));
            }
            if (bm == null) return none();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            boolean icon = p.equals("/icon");
            bm.compress(icon ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 80, o);
            return new WebResourceResponse(icon ? "image/png" : "image/jpeg", null, new ByteArrayInputStream(o.toByteArray()));
        } catch (Throwable t) { return none(); }
    }
    private static Bitmap picture(File f, int px) throws Exception {
        return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f), (d, info, s) -> {
            int m = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
            if (m > px) d.setTargetSampleSize(Math.max(1, m / px));
            d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    class Bridge {
        @JavascriptInterface public boolean allowed() { return Environment.isExternalStorageManager(); }
        @JavascriptInterface public void askFiles() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); } catch (Exception x) { Toast.makeText(MainActivity.this, "הטלפון לא פתח את חלון ההרשאה", Toast.LENGTH_LONG).show(); } }
            });
        }
        @JavascriptInterface public boolean statsOn() { return Apps.canStats(MainActivity.this); }
        @JavascriptInterface public void askStats() {
            runOnUiThread(() -> {
                try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
                catch (Exception e) { try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); } catch (Exception x) { Toast.makeText(MainActivity.this, "הטלפון לא פתח את חלון ההרשאה", Toast.LENGTH_LONG).show(); } }
            });
        }
        @JavascriptInterface public String space() {
            try { StatFs s = new StatFs(Environment.getExternalStorageDirectory().getPath()); return new JSONObject().put("free", s.getAvailableBytes()).put("total", s.getTotalBytes()).toString(); } catch (Exception e) { return "{\"free\":0,\"total\":0}"; }
        }
        @JavascriptInterface public void scan(String cb) { job(cb, () -> { Store.purgeOld(MainActivity.this); return Store.scan(MainActivity.this); }); }
        @JavascriptInterface public void dups(String cb) { job(back, cb, Store::dups); }
        @JavascriptInterface public void shots(String cb) {
            android.graphics.Point z = new android.graphics.Point(); getWindowManager().getDefaultDisplay().getRealSize(z);
            job(back, cb, () -> Store.shots(z.x, z.y));
        }
        @JavascriptInterface public void sim(String cb) { job(back, cb, () -> Store.similar(getCacheDir(), (n, t) -> js("window.simP && simP(" + n + "," + t + ")"))); }
        // ---------- Google Drive ----------
        @JavascriptInterface public String accounts() { try { return Drive.accounts(MainActivity.this).toString(); } catch (Exception e) { return "[]"; } }
        @JavascriptInterface public String dropAccount(String id) { try { return Drive.remove(MainActivity.this, id).toString(); } catch (Exception e) { return accounts(); } }
        @JavascriptInterface public void addAccount(String code, String cb) { job(cloud, cb, () -> Drive.add(MainActivity.this, code)); }
        @JavascriptInterface public void drive(String id, String body, String cb) { job(cloud, cb, () -> Drive.ask(MainActivity.this, id, body)); }
        @JavascriptInterface public void clip(String cb) {
            runOnUiThread(() -> {
                String t = "";
                try { t = String.valueOf(getSystemService(android.content.ClipboardManager.class).getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this)); } catch (Exception ignored) {}
                back(cb, JSONObject.quote(t));
            });
        }
        @JavascriptInterface public void openDrive(String id) {
            if (!id.matches("[\\w-]+")) return;
            runOnUiThread(() -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/open?id=" + id))); } catch (Exception e) { Toast.makeText(MainActivity.this, "לא הצלחתי לפתוח את הקובץ", Toast.LENGTH_LONG).show(); } });
        }
        @JavascriptInterface public void whatsapp() {
            runOnUiThread(() -> {
                Intent i = getPackageManager().getLaunchIntentForPackage("com.whatsapp");
                if (i == null) i = getPackageManager().getLaunchIntentForPackage("com.whatsapp.w4b");
                if (i != null) startActivity(i); else Toast.makeText(MainActivity.this, "וואטסאפ לא מותקנת בטלפון", Toast.LENGTH_LONG).show();
            });
        }
        @JavascriptInterface public void toBin(String ids, String cb) { job(cb, () -> Store.toBin(MainActivity.this, new JSONArray(ids))); }
        @JavascriptInterface public void bin(String cb) { job(cb, () -> Store.bin(MainActivity.this)); }
        @JavascriptInterface public void restore(String ids, String cb) { job(cb, () -> Store.restore(MainActivity.this, new JSONArray(ids))); }
        @JavascriptInterface public void purge(String ids, String cb) { job(cb, () -> Store.purge(MainActivity.this, new JSONArray(ids))); }
        @JavascriptInterface public void apps(String cb) { job(cb, () -> Apps.list(MainActivity.this)); }
        @JavascriptInterface public void open(String id) {
            runOnUiThread(() -> {
                try {
                    File f = Store.fileOf(Long.parseLong(id));
                    Uri u = new Uri.Builder().scheme("content").authority("com.uziel.nikayon.files").appendPath(id).appendPath(f.getName()).build();
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, Store.mime(f.getName())).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (Exception e) { Toast.makeText(MainActivity.this, "אין בטלפון אפליקציה שפותחת את הקובץ הזה", Toast.LENGTH_LONG).show(); }
            });
        }
        /** the phone asks the user about each app; one window after the other */
        @JavascriptInterface public void uninstall(String pkgs) {
            runOnUiThread(() -> {
                try {
                    toRemove.clear(); removed = kept = 0;
                    JSONArray a = new JSONArray(pkgs);
                    for (int i = 0; i < a.length(); i++) if (!Apps.locked(MainActivity.this, a.getString(i))) toRemove.add(a.getString(i));
                } catch (Exception ignored) {}
                nextRemove();
            });
        }
        @JavascriptInterface public void checkUpdate(String cb) {
            new Thread(() -> {
                int v = 0;
                try (InputStream in = net(BASE + "nikayon.txt?t=" + System.currentTimeMillis())) {
                    byte[] b = new byte[16]; int n = in.read(b); v = Integer.parseInt(new String(b, 0, n, StandardCharsets.UTF_8).trim());
                } catch (Exception ignored) {}
                back(cb, v > BuildConfig.VERSION_CODE);
            }).start();
        }
        @JavascriptInterface public String update() {
            if (!getPackageManager().canRequestPackageInstalls()) {
                runOnUiThread(() -> startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))));
                return "perm";
            }
            new Thread(MainActivity.this::install).start();
            return "ok";
        }
        private InputStream net(String url) throws Exception {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            return c.getInputStream();
        }
    }

    private void nextRemove() {
        String p = toRemove.peek();
        if (p == null) { js("window.appsDone && appsDone(" + removed + "," + kept + ")"); return; }
        try { startActivityForResult(new Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:" + p)).putExtra(Intent.EXTRA_RETURN_RESULT, true), 7); }
        catch (Exception e) { toRemove.poll(); kept++; nextRemove(); }
    }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d);
        if (q != 7) return;
        String p = toRemove.poll();
        if (p != null) { if (Apps.installed(this, p)) kept++; else removed++; }
        nextRemove();
    }

    // ---------- update of this app ----------
    private void install() {
        PackageInstaller.Session s = null;
        try {
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            s = pi.openSession(pi.createSession(new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)));
            HttpURLConnection c = (HttpURLConnection) new URL(BASE + "nikayon.apk?t=" + System.currentTimeMillis()).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            try (InputStream in = c.getInputStream(); OutputStream out = s.openWrite("nikayon.apk", 0, -1)) {
                byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n);
                s.fsync(out);
            }
            Intent i = new Intent(this, MainActivity.class).setAction("NIK_UPDATE").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            s.commit(PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
            s.close();
        } catch (Throwable t) {
            try { if (s != null) s.abandon(); } catch (Throwable ignored) {}
            js("window.toast && toast('העדכון לא הצליח. בדוק את החיבור לאינטרנט ונסה שוב')");
        }
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if ("NIK_UPDATE".equals(i.getAction()) && i.getIntExtra(PackageInstaller.EXTRA_STATUS, -99) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (ask != null) try { startActivity(ask); } catch (Exception ignored) {}
        }
    }
}
