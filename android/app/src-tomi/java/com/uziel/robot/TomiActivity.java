package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

// "תומי" – the learning-support app. Only internet, microphone and camera.
public class TomiActivity extends Activity {
    static final String URL = "https://09862625i-boop.github.io/robot/tomi.html";
    WebView web;
    ValueCallback<Uri[]> fileCb;
    String pendingShare = null;
    boolean pageReady = false;

    // watchdog: if the page stops (white screen), load it again by itself
    volatile long lastPing = 0, loadStart = 0;
    volatile boolean inFront = true;
    final Handler dog = new Handler(Looper.getMainLooper());
    final Runnable dogRun = new Runnable() { public void run() {
        long now = System.currentTimeMillis();
        boolean stuck = inFront && ((pageReady && lastPing > 0 && now - lastPing > 45000) || (!pageReady && loadStart > 0 && now - loadStart > 45000));
        if (stuck && web != null) { lastPing = 0; pageReady = false; loadStart = now; web.reload(); }
        dog.postDelayed(this, 15000);
    }};

    public class Bridge {
        @JavascriptInterface public void alive() { lastPing = System.currentTimeMillis(); }
        @JavascriptInterface public boolean handsOn() { return false; }
        @JavascriptInterface public String perms() {
            String out = "";
            String[] ps = {Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA};
            for (String p : ps) {
                boolean ok = Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
                out += p.substring(p.lastIndexOf('.') + 1) + (ok ? "✓ " : "✗ ");
            }
            return out;
        }
    }

    String q(String x) { return "'" + (x == null ? "" : x.replace("\\", "").replace("'", "").replace("\n", " ")) + "'"; }
    void js(final String code) { runOnUiThread(new Runnable() { public void run() { if (web != null) web.evaluateJavascript(code, null); } }); }

    // a file shared to Tomi from another app → base64 → the page
    void takeShare(Intent i) {
        try {
            if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
            String type = i.getType() == null ? "application/octet-stream" : i.getType();
            if ("text/plain".equals(type) && i.getStringExtra(Intent.EXTRA_TEXT) != null && i.getParcelableExtra(Intent.EXTRA_STREAM) == null) {
                pendingShare = "window.onSharedText && window.onSharedText(" + q(i.getStringExtra(Intent.EXTRA_TEXT)) + ")";
            } else {
                Uri u = (Uri) i.getParcelableExtra(Intent.EXTRA_STREAM);
                if (u == null) return;
                String name = "קובץ";
                try { Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
                      if (c != null) { try { if (c.moveToFirst()) name = c.getString(0); } finally { c.close(); } } } catch (Exception e) {}
                java.io.InputStream in = getContentResolver().openInputStream(u);
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[65536]; int n; long tot = 0;
                while ((n = in.read(buf)) > 0) { bo.write(buf, 0, n); tot += n; if (tot > 19 * 1024 * 1024) break; }
                in.close();
                String b64 = android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
                pendingShare = "window.onSharedFile && window.onSharedFile(" + q(name) + "," + q(type) + ",'" + b64 + "')";
            }
            if (web != null && pageReady) { final String c2 = pendingShare; pendingShare = null; web.postDelayed(new Runnable() { public void run() { js(c2); } }, 1500); }
        } catch (Exception e) {}
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { requestWindowFeature(android.view.Window.FEATURE_NO_TITLE); } catch (Exception e) {}   // no black title bar – more room for the chat
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                try { recreate(); } catch (Exception e) {}
                return true;
            }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r != null && r.isForMainFrame()) v.postDelayed(new Runnable() { public void run() { if (web != null) web.reload(); } }, 4000);
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap fav) { pageReady = false; loadStart = System.currentTimeMillis(); }
            @Override
            public void onPageFinished(WebView v, String url) {
                lastPing = System.currentTimeMillis();
                pageReady = true;
                if (pendingShare != null) { final String c2 = pendingShare; pendingShare = null; v.postDelayed(new Runnable() { public void run() { js(c2); } }, 6000); }
                String k = BuildConfig.GEMINI_KEYS.replace("\\", "").replace("'", "").replace("\"", "").trim();
                if (k.length() > 0) {
                    v.evaluateJavascript("(function(){try{var a=[];try{a=JSON.parse(localStorage.getItem('gkeys')||'[]')||[];}catch(e){}" +
                        "var n='" + k + "'.split(',').map(function(x){return x.trim();}).filter(Boolean),add=0;" +
                        "n.forEach(function(x){if(a.indexOf(x)<0){a.push(x);add++;}});" +
                        "if(add){localStorage.setItem('gkeys',JSON.stringify(a));location.reload();}}catch(e){}})();", null);
                }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                fileCb = cb;
                try { startActivityForResult(p.createIntent(), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
            @Override
            public void onPermissionRequest(final PermissionRequest r) {
                runOnUiThread(new Runnable() { public void run() { r.grant(r.getResources()); } });
            }
        });
        if (Build.VERSION.SDK_INT >= 23) {
            java.util.ArrayList<String> miss = new java.util.ArrayList<>();
            String[] need = {Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA};
            for (String pm : need) if (checkSelfPermission(pm) != PackageManager.PERMISSION_GRANTED) miss.add(pm);
            if (!miss.isEmpty()) requestPermissions(miss.toArray(new String[0]), 1);
        }
        takeShare(getIntent());
        web.addJavascriptInterface(new Bridge(), "RobiPhone");
        loadStart = System.currentTimeMillis();
        web.loadUrl(URL + "?t=" + System.currentTimeMillis());
        dog.postDelayed(dogRun, 20000);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    out = new Uri[]{ data.getData() };
                }
            }
            fileCb.onReceiveValue(out);
            fileCb = null;
        }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] res) { if (web != null) web.reload(); }

    @Override
    protected void onNewIntent(Intent i) { super.onNewIntent(i); takeShare(i); }

    @Override
    protected void onPause() { super.onPause(); inFront = false; }

    @Override
    protected void onResume() {
        super.onResume(); inFront = true;
        if (lastPing > 0) lastPing = Math.max(lastPing, System.currentTimeMillis() - 30000);
    }

    @Override
    protected void onDestroy() { dog.removeCallbacks(dogRun); super.onDestroy(); }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
