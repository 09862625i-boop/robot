package com.uziel.robot;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

// a site inside Eliezer (e.g. the college personal area): its own window, stays signed in, back button returns to Eliezer
public class SiteActivity extends Activity {
    WebView web;
    ValueCallback<Uri[]> fileCb;
    ProgressBar bar;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String url = getIntent().getStringExtra("url");
        String title = getIntent().getStringExtra("title");
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this); top.setBackgroundColor(Color.parseColor("#008069")); top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(16, 12, 16, 12); top.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        Button back = new Button(this); back.setText("→ חזרה לאליעזר"); back.setTextSize(17);
        back.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v) { finish(); } });
        TextView tt = new TextView(this); tt.setText(title == null ? "" : title); tt.setTextColor(Color.WHITE); tt.setTextSize(19); tt.setPadding(24, 0, 24, 0);
        Button reload = new Button(this); reload.setText("🔄"); reload.setTextSize(17);
        reload.setOnClickListener(new android.view.View.OnClickListener() { public void onClick(android.view.View v) { web.reload(); } });
        top.addView(back); top.addView(tt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); top.addView(reload);
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); bar.setMax(100);
        web = new WebView(this);
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 8));
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true); s.setUseWideViewPort(true); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false);
        try { String ua = s.getUserAgentString(); s.setUserAgentString(ua.replace("; wv)", ")").replaceAll("Version/\\d+\\.\\d+ ", "")); } catch (Exception e) {}
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { CookieManager.getInstance().flush(); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) { return openOutside(r.getUrl().toString()); }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) { bar.setProgress(p); bar.setVisibility(p >= 100 ? android.view.View.INVISIBLE : android.view.View.VISIBLE); }
            // Zoom in the browser (if there is no Zoom app): allow mic + camera
            @Override public void onPermissionRequest(final android.webkit.PermissionRequest r) {
                runOnUiThread(new Runnable() { public void run() { try { r.grant(r.getResources()); } catch (Exception e) {} } });
            }
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try { startActivityForResult(p.createIntent(), 77); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        // files from the site (assignments, PDFs) → the phone's Downloads
        web.setDownloadListener((dUrl, ua, cd, mime, len) -> {
            try {
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(dUrl));
                String name = URLUtil.guessFileName(dUrl, cd, mime);
                r.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(dUrl));
                r.addRequestHeader("User-Agent", ua);
                r.setMimeType(mime); r.setTitle(name);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                Toast.makeText(this, "⬇️ מוריד: " + name, Toast.LENGTH_LONG).show();
            } catch (Exception e) { Toast.makeText(this, "ההורדה לא הצליחה", Toast.LENGTH_LONG).show(); }
        });
        web.loadUrl(url);
    }

    // Zoom / Teams / Meet / WhatsApp / phone links → the matching app on the phone
    boolean openOutside(String u) {
        try {
            String l = u.toLowerCase();
            boolean zoom = l.startsWith("zoomus:") || l.startsWith("zoommtg:") || (l.contains("zoom.us/") && (l.contains("/j/") || l.contains("/w/") || l.contains("/my/") || l.contains("/s/")));
            boolean other = l.startsWith("intent:") || l.startsWith("tel:") || l.startsWith("mailto:") || l.startsWith("whatsapp:") || l.contains("wa.me/") || l.contains("teams.microsoft.com/l/") || l.startsWith("msteams:") || l.contains("meet.google.com/");
            if (!zoom && !other) return false;
            Intent i;
            if (l.startsWith("intent:")) i = Intent.parseUri(u, Intent.URI_INTENT_SCHEME);
            else i = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (zoom) {
                try { getPackageManager().getPackageInfo("us.zoom.videomeetings", 0); i.setPackage("us.zoom.videomeetings"); }
                catch (Exception noApp) { Toast.makeText(this, "אין אפליקציית זום בטלפון – מנסה להיכנס דרך הדפדפן", Toast.LENGTH_LONG).show(); return false; }
            }
            startActivity(i);
            if (zoom) Toast.makeText(this, "🎥 פותח את השיעור בזום...", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Exception e) { return false; }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 77 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data)); fileCb = null; return; }
        super.onActivityResult(req, res, data);
    }

    @Override
    public void onBackPressed() { if (web.canGoBack()) web.goBack(); else finish(); }

    @Override
    protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
}
