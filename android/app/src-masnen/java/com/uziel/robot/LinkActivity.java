package com.uziel.robot;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 🔗 A link from a message (SMS, mail, WhatsApp...) opens here, without the code: only the site of that link.
 * There is no address line. Links inside go on to any other site, each checked first; a site that asks for a new window gets one.
 * What may never open is decided in Links; a blocked site can still be opened with the code, once or for good (Prefs.okSites).
 */
public class LinkActivity extends Activity {
    static final int PICK = 71, ROLE = 72;
    private static final Map<String, Integer> known = new ConcurrentHashMap<>();   // host → 1 fine, 2 bad
    private final Handler h = new Handler(Looper.getMainLooper());
    private WebView web; private FrameLayout frame; private final java.util.ArrayDeque<WebView> under = new java.util.ArrayDeque<>();   // windows below the one on the screen
    private String last = "";                             // what was asked for last, for ↻
    private TextView name, msg; private ProgressBar bar;
    private String locked, first = "";                    // the site this window is locked to
    private boolean committed, failed; private int nav;
    private ValueCallback<Uri[]> files; private long wantOpen = -1;
    private BroadcastReceiver done;

    // ---------- being the phone's opener of links ----------
    static boolean isOpener(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 29) return ((RoleManager) c.getSystemService(ROLE_SERVICE)).isRoleHeld(RoleManager.ROLE_BROWSER);
            ResolveInfo r = c.getPackageManager().resolveActivity(view("http://example.com"), PackageManager.MATCH_DEFAULT_ONLY);
            return r != null && c.getPackageName().equals(r.activityInfo.packageName);
        } catch (Exception e) { return false; }
    }
    static void askOpener(Activity a) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = (RoleManager) a.getSystemService(ROLE_SERVICE);
                if (rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) { Prefs.setPicking(a, true); a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), ROLE); return; }
            }
            a.startActivity(view("http://example.com"));   // older phones: the phone asks "open with", choose us and "always"
        } catch (Exception e) { Toast.makeText(a, "הטלפון לא נתן לפתוח את חלון הבחירה", Toast.LENGTH_LONG).show(); }
    }
    static void roleResult(Activity a) {
        Prefs.setPicking(a, false);
        Toast.makeText(a, isOpener(a) ? "✅ מעכשיו קישורים מהודעות ייפתחו" : "לא נבחרה משמרת הקודש. אפשר לנסות שוב מכפתור \"הגדרות\"", Toast.LENGTH_LONG).show();
    }
    private static Intent view(String u) { return new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addCategory(Intent.CATEGORY_BROWSABLE); }

    // ---------- the window ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(Color.WHITE); root.setFitsSystemWindows(true);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL); top.setBackgroundColor(Color.parseColor("#4a0614")); top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int p = Ui.dp(this, 10);
        TextView x = new TextView(this); x.setText("✕ סגור"); x.setTextSize(18); x.setTextColor(Color.parseColor("#f3d27a")); x.setPadding(p, p, p, p); x.setOnClickListener(v -> close());
        name = new TextView(this); name.setTextSize(15); name.setTextColor(Color.WHITE); name.setSingleLine(true); name.setGravity(Gravity.CENTER); name.setTextDirection(View.TEXT_DIRECTION_LTR); name.setEllipsize(android.text.TextUtils.TruncateAt.START);
        TextView r = new TextView(this); r.setText("↻"); r.setTextSize(22); r.setTextColor(Color.parseColor("#f3d27a")); r.setPadding(p * 2, p / 2, p, p / 2); r.setContentDescription("טען שוב");
        r.setOnClickListener(v -> { if (web.getUrl() != null && web.getVisibility() == View.VISIBLE) web.reload(); else if (under.isEmpty() && !last.isEmpty()) open(last); else open(first); });
        top.addView(x); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1)); top.addView(r);
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); root.addView(bar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 4)));
        FrameLayout f = frame = new FrameLayout(this); root.addView(f, new LinearLayout.LayoutParams(-1, 0, 1));
        msg = new TextView(this); msg.setTextSize(20); msg.setTextColor(Color.DKGRAY); msg.setGravity(Gravity.CENTER); msg.setPadding(p * 2, p * 2, p * 2, p * 2);
        web = new WebView(this); f.addView(web, new FrameLayout.LayoutParams(-1, -1)); f.addView(msg, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        setup(web);
        done = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -2); if (id == wantOpen) { wantOpen = -1; openFile(id); } } };
        IntentFilter df = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(done, df, RECEIVER_EXPORTED); else registerReceiver(done, df);
        fromIntent(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); fromIntent(i); }
    private void fromIntent(Intent i) { String u = i == null ? null : i.getDataString(); if (u == null) { finish(); return; } open(u); }

    private void open(String u) {
        first = u; u = unwrap(u); last = u;
        while (!under.isEmpty()) popWindow();
        nav++; h.removeCallbacksAndMessages(null); locked = null; committed = false;
        if (web.getUrl() != null) web.stopLoading(); web.setVisibility(View.INVISIBLE); status("בודק את הקישור...");   // no blank page in between: it could swallow the link itself
        Uri a = Uri.parse(u); String host = Links.clean(a.getHost());
        name.setText(host);
        if (ClaudeWindow.mine(host)) { ClaudeWindow.open(this, u); finish(); return; }     // the Claude site has a window of its own, with a lock
        if (Prefs.isUnlocked(this) && realBrowser(u)) { finish(); return; }     // after the code everything is open – use the regular browser
        if (!Prefs.isUnlocked(this) && !Prefs.links(this)) { blocked(host, u); return; }
        if (toApp(a)) { finish(); return; }
        go(u);
    }
    /** Gmail and others wrap links: google.com/url?q=the-real-link */
    private static String unwrap(String u) {
        for (int i = 0; i < 3; i++) try {
            final Uri a = Uri.parse(u);
            String t = Links.inner(a.getHost(), a.getPath(), a::getQueryParameter);
            if (t == null) break;
            u = t;
        } catch (Exception e) { break; }
        return u;
    }

    /** check the site, then load it */
    private void go(final String u) {
        final Uri a = Uri.parse(u); final String host = Links.clean(a.getHost()); final int my = nav;
        last = u;
        if (free()) { load(u); return; }
        if (bad(a, u)) { refuse(host, u); return; }
        if (fine(host)) { if (!committed) status("טוען את האתר..."); load(u); return; }
        if (committed) bar.setVisibility(View.VISIBLE);
        new Thread(() -> { final int v = ask(host); runOnUiThread(() -> {
            if (my != nav || isFinishing()) return;
            if (v == 1) { if (!committed) status("טוען את האתר..."); load(u); } else if (v == 2) { refuse(host, u); }
            else if (committed) { bar.setVisibility(View.INVISIBLE); say("אין קליטה טובה כרגע. לחץ שוב על הקישור"); } else status("לא הצלחתי לבדוק את הקישור.\n\nבדוק שיש אינטרנט, ולחץ על ↻ למעלה.");
        }); }).start();
    }
    private boolean free() { return Prefs.isUnlocked(this); }
    private boolean fine(String host) { Integer k = known.get(host); return Links.gov(host) || Links.in(Prefs.okSites(this), host) || k != null && k == 1; }
    private boolean bad(Uri a, String u) { String host = Links.clean(a.getHost()); return !Links.in(Prefs.okSites(this), host) && Links.bad(host, a.getPath(), Uri.decode(u)); }
    /** goes on from the page on the screen, so the next site also gets the usual "where he came from" */
    private void load(String u) {
        String from = web.getUrl(); java.util.Map<String, String> m = new java.util.HashMap<>();
        if (committed && from != null && from.startsWith("https://") && u.startsWith("https://")) { Uri f = Uri.parse(from); m.put("Referer", "https://" + f.getHost() + "/"); }
        web.loadUrl(u, m);
    }

    /** Cloudflare's family service: answers 0.0.0.0 for adult and dangerous sites. 1 fine, 2 bad, 0 couldn't ask */
    private static int ask(String host) {
        Integer k = known.get(host); if (k != null) return k;
        final long t0 = System.currentTimeMillis();
        for (int i = 0; i < 4 && (i < 2 || System.currentTimeMillis() - t0 < 12_000); i++) try {       // two services that do the same check, each one twice
            HttpURLConnection c = (HttpURLConnection) new URL((i % 2 == 0 ? "https://family.cloudflare-dns.com/dns-query" : "https://family.adguard-dns.com/resolve") + "?type=A&name=" + java.net.URLEncoder.encode(java.net.IDN.toASCII(host), "UTF-8")).openConnection();
            c.setRequestProperty("accept", "application/dns-json"); c.setConnectTimeout(4000); c.setReadTimeout(5000);
            if (c.getResponseCode() != 200) continue;
            StringBuilder b = new StringBuilder(); try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()))) { String l; while ((l = r.readLine()) != null) b.append(l); }
            org.json.JSONObject o = new org.json.JSONObject(b.toString());
            boolean bad = o.optString("Comment").contains("Filtered") || o.optString("Comment").contains("Censored");
            org.json.JSONArray n = o.optJSONArray("Answer");
            for (int j = 0; n != null && j < n.length(); j++) { String d = n.getJSONObject(j).optString("data"); if (d.equals("0.0.0.0") || d.startsWith("94.140.14.") || d.startsWith("94.140.15.")) bad = true; }   // the second service answers with its own "blocked" page address
            known.put(host, bad ? 2 : 1);
            return bad ? 2 : 1;
        } catch (Exception e) {}
        return 0;
    }

    /** a page wants to open. true = we stop it (and maybe open it ourselves after a check) */
    private boolean leftToApp;
    private boolean route(String u) {
        leftToApp = false;
        Uri a = Uri.parse(u); String s = String.valueOf(a.getScheme()).toLowerCase(java.util.Locale.ROOT);
        if (s.equals("about") || s.equals("blob") || s.equals("data") || s.equals("javascript")) return false;
        if (!s.equals("http") && !s.equals("https")) { leftToApp = true; outside(u, s); return true; }
        if (ClaudeWindow.mine(Links.clean(a.getHost()))) { leftToApp = true; ClaudeWindow.open(this, u); return true; }
        if (free()) return false;
        String un = unwrap(u); if (!un.equals(u)) { u = un; a = Uri.parse(u); }
        String host = Links.clean(a.getHost());
        if (ClaudeWindow.mine(host)) { leftToApp = true; ClaudeWindow.open(this, u); return true; }
        if (toApp(a)) { leftToApp = true; return true; }                                  // זום / Teams / Meet / וואטסאפ / וויז → האפליקציה המתאימה
        // קישור בתוך אתר מוביל לאתר אחר: מותר לעבור אליו (והחלון ננעל עליו), עדיין עם בדיקת אתר לא ראוי
        if (!Links.allowed(locked, host)) { locked = null; go(u); return true; }
        if (bad(a, u)) { refuse(host, u); return true; }
        if (fine(host) && un.equals(u) && u.equals(a.toString())) return false;
        go(u); return true;
    }

    private void lock(String host) {
        if (locked != null || free() || Links.in(Links.SHORT, host) || host.isEmpty()) return;
        locked = Links.site(host);
    }

    // ---------- a site that opens a new window ----------
    private void popWindow() {
        if (under.isEmpty()) return;
        WebView gone = web; web = under.pop(); web.setVisibility(View.VISIBLE); web.onResume();
        frame.removeView(gone); gone.stopLoading(); h.post(gone::destroy);
        committed = true; locked = null; status(null); bar.setVisibility(View.INVISIBLE);
        String u = web.getUrl(); if (u != null) { last = u; name.setText("🔒 " + Links.clean(Uri.parse(u).getHost())); }
    }

    private void setup(final WebView web) {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setBuiltInZoomControls(true); s.setDisplayZoomControls(false); s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setSupportMultipleWindows(true); s.setJavaScriptCanOpenWindowsAutomatically(true); s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));   // some sites refuse a page inside an app
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setOnTouchListener((v, e) -> { if (v == this.web && e.getAction() == MotionEvent.ACTION_DOWN && committed && web.getUrl() != null) lock(Links.clean(Uri.parse(web.getUrl()).getHost())); return false; });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
                if (!q.isForMainFrame()) { String c = String.valueOf(q.getUrl().getScheme()); return !c.startsWith("http") && !c.equals("about") && !c.equals("blob") && !c.equals("data"); }
                boolean mine = route(q.getUrl().toString());
                // a new window whose link went to an app: nothing will come in it, so back to the page
                if (mine && leftToApp && v == LinkActivity.this.web && !committed && !under.isEmpty()) popWindow();
                return mine;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
                if (q.isForMainFrame() || Prefs.isUnlocked(LinkActivity.this) || !Links.in(Links.BAD, q.getUrl().getHost()) || Links.in(Prefs.okSites(LinkActivity.this), q.getUrl().getHost())) return null;
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap i) {
                if (v != LinkActivity.this.web) return;
                if (u == null || u.startsWith("about:")) return;
                h.removeCallbacks(lockSoon); last = u;
                // pages that arrive without asking first (a form that was sent, a script) are checked here
                Uri a = Uri.parse(u); final String host = Links.clean(a.getHost()); final int my = nav;
                if (!free()) {
                    if (!Links.allowed(locked, host)) locked = null;   // האתר עבר לאתר אחר: ננעל עליו מחדש, ועדיין נבדק למטה
                    if (bad(a, u)) { v.stopLoading(); if (under.isEmpty()) blocked(host, u); else refuse(host, u); return; }
                    if (!fine(host)) new Thread(() -> { final int k = ask(host); if (k != 1) runOnUiThread(() -> {
                        if (my != nav || isFinishing() || v != LinkActivity.this.web) return;
                        v.stopLoading();
                        if (k == 2) { if (under.isEmpty()) blocked(host, u); else { popWindow(); inside(host, u); } }
                        else { failed = true; committed = false; status("אין קליטה טובה כרגע, ולא הצלחתי לבדוק את האתר.\n\nלחץ על ↻ למעלה."); }   // not "blocked": only the check did not get through
                    }); }).start();
                }
                failed = false; name.setText("🔒 " + host); bar.setVisibility(View.VISIBLE);
            }
            @Override public void onPageCommitVisible(WebView v, String u) { if (v == LinkActivity.this.web && u != null && !failed && (!u.startsWith("about:") || !under.isEmpty())) { committed = true; status(null); } }
            @Override public void onPageFinished(WebView v, String u) { if (v != LinkActivity.this.web) return; bar.setVisibility(View.INVISIBLE); if (u == null || u.startsWith("about:")) return; h.removeCallbacks(lockSoon); h.postDelayed(lockSoon, 2500); }
            @Override public void onReceivedSslError(WebView v, android.webkit.SslErrorHandler sh, android.net.http.SslError e) {
                sh.cancel();   // never skip this check
                String bad = Links.clean(Uri.parse(String.valueOf(e.getUrl())).getHost());
                if (v != LinkActivity.this.web || !bad.equals(Links.clean(Uri.parse(last).getHost()))) return;   // only a picture or an advertisement in the page
                failed = true; committed = false; status("האתר " + bad + " לא נפתח, כי תעודת האבטחה שלו לא תקינה.\n\nבדוק שהתאריך והשעה בטלפון נכונים.");
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest q, WebResourceError e) { if (q.isForMainFrame() && v == LinkActivity.this.web) { failed = true; committed = false; status("האתר לא נפתח.\n\nבדוק שיש אינטרנט, ולחץ על ↻ למעלה."); } }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int n) { if (v == LinkActivity.this.web) bar.setProgress(n); }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean tapped, android.os.Message m) {
                if (!tapped || v != LinkActivity.this.web || under.size() >= 6) return false;      // only from his own tap, not advertisements
                WebView n = new WebView(LinkActivity.this);
                v.setVisibility(View.INVISIBLE); under.push(v); LinkActivity.this.web = n;
                frame.addView(n, 0, new FrameLayout.LayoutParams(-1, -1));
                setup(n); committed = false; failed = false; locked = null; status("טוען את האתר...");
                ((WebView.WebViewTransport) m.obj).setWebView(n); m.sendToTarget();
                return true;
            }
            @Override public void onCloseWindow(WebView v) { if (v == LinkActivity.this.web && !under.isEmpty()) popWindow(); }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams fp) {
                if (files != null) files.onReceiveValue(null); files = cb;
                try { Intent i = fp.createIntent(); if (fp.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true); startActivityForResult(i, PICK); return true; }
                catch (Exception e) { files = null; say("לא מצאתי בטלפון דרך לבחור קובץ"); return false; }
            }
        });
        web.setDownloadListener((u, ua, cd, mime, len) -> {
            String fn = URLUtil.guessFileName(u, cd, mime);
            if (!committed && !under.isEmpty()) popWindow();
            if (!u.startsWith("http")) { say("את הקובץ הזה אי אפשר להוריד כאן"); return; }
            if (fn.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(apk|apks|xapk|apkm|aab)") || String.valueOf(mime).contains("android.package")) { say("הורדת אפליקציות חסומה"); return; }
            try {
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u)); r.setMimeType(mime); r.addRequestHeader("User-Agent", ua);
                String ck = CookieManager.getInstance().getCookie(u); if (ck != null) r.addRequestHeader("Cookie", ck);
                r.setTitle(fn); r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED); r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fn);
                wantOpen = ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                say("מוריד את הקובץ: " + fn); if (!committed) status("הקובץ יורד, וייפתח לבד.\n\nהוא נשמר גם בתיקיית ההורדות.");
            } catch (Exception e) { say("ההורדה לא הצליחה"); }
        });
    }
    private final Runnable lockSoon = () -> { if (committed && web.getUrl() != null) lock(Links.clean(Uri.parse(web.getUrl()).getHost())); };

    private void openFile(long id) {
        DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE); Uri u = dm.getUriForDownloadedFile(id);
        if (u == null) { say("ההורדה לא הצליחה"); return; }
        try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, dm.getMimeTypeForDownloadedFile(id)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (Exception e) { say("הקובץ נשמר בתיקיית ההורדות"); }
    }

    // ---------- leaving to an app ----------
    private boolean has(String p) { try { getPackageManager().getPackageInfo(p, 0); return true; } catch (Exception e) { return false; } }
    /** links that belong to an app on the phone: WhatsApp chat, Waze, maps */
    private boolean toApp(Uri a) {
        String host = Links.clean(a.getHost()), path = String.valueOf(a.getPath()), pkg = null;
        if ((host.equals("wa.me") || host.equals("api.whatsapp.com") || host.equals("chat.whatsapp.com")) && !path.startsWith("/channel")) pkg = "com.whatsapp";
        else if (host.equals("waze.com") || host.equals("www.waze.com") || host.equals("ul.waze.com")) pkg = "com.waze";
        else if (host.equals("maps.app.goo.gl") || host.equals("maps.google.com")) pkg = "com.google.android.apps.maps";
        // מפגשים: אם האפליקציה מותקנת – פותחים בה; אם לא – מחזירים false כדי שייפתח דרך הדפדפן (עדיין מסונן)
        else if (host.endsWith("zoom.us") && (path.startsWith("/j/") || path.startsWith("/w/") || path.startsWith("/s/") || path.startsWith("/my/") || path.contains("/wc/"))) { if (has("us.zoom.videomeetings")) pkg = "us.zoom.videomeetings"; else return false; }
        else if (host.endsWith("teams.microsoft.com") && path.startsWith("/l/")) { if (has("com.microsoft.teams")) pkg = "com.microsoft.teams"; else return false; }
        else if (host.equals("meet.google.com") && path.length() > 1) { if (has("com.google.android.apps.meet")) pkg = "com.google.android.apps.meet"; else return false; }
        if (pkg == null) return false;
        try { startActivity(new Intent(Intent.ACTION_VIEW, a).setPackage(pkg)); return true; } catch (Exception e) { return false; }
    }
    /** tel:, mailto:, sms:, and "open in the app" links */
    private void outside(String u, String s) {
        try {
            if (s.equals("tel")) { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse(u))); return; }
            if (s.equals("mailto") || s.equals("sms") || s.equals("smsto")) { startActivity(new Intent(Intent.ACTION_SENDTO, Uri.parse(u))); return; }
            if (s.equals("whatsapp") || s.equals("waze") || s.equals("geo")) { startActivity(view(u)); return; }
            if (s.equals("intent")) { Intent in = Intent.parseUri(u, Intent.URI_INTENT_SCHEME); try { in.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(in); return; } catch (Exception no) { String fb = in.getStringExtra("browser_fallback_url"); if (fb != null && fb.startsWith("http") && !route(fb)) web.loadUrl(fb); return; } }
            // כל קישור אחר שמוביל לאפליקציה (zoommtg:, zoomus:, msteams:, sip: וכו') → האפליקציה שמותקנת לזה
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) { say("אין בטלפון אפליקציה שפותחת את זה"); }
    }
    private boolean realBrowser(String u) {
        for (ResolveInfo r : getPackageManager().queryIntentActivities(view("http://example.com"), PackageManager.MATCH_ALL)) {
            String p = r.activityInfo.packageName; if (Prefs.isOwnFamily(this, p)) continue;
            try { startActivity(view(u).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; } catch (Exception ignored) {}
        }
        return false;
    }

    // ---------- small things ----------
    /** a blocked site inside a page: the page stays, and he can open the site with the code */
    private void inside(final String host, final String u) {
        nav++; bar.setVisibility(View.INVISIBLE); Prefs.log(this, "⛔ קישור חסום: " + host);
        new android.app.AlertDialog.Builder(this).setTitle("🛡️ האתר חסום").setMessage(host + "\n\nאפשר לפתוח אותו עם הקוד.")
            .setPositiveButton("פתיחה עם קוד", (d, w) -> startActivity(new Intent(this, BlockActivity.class).putExtra("link", u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)))
            .setNegativeButton("חזרה", null).show();
    }
    private void refuse(String host, String u) {
        if (!committed && !under.isEmpty()) popWindow();      // the new window never opened: the page he came from is still there
        if (committed) inside(host, u); else blocked(host, u);
    }
    private void blocked(String host, String u) {
        nav++; Prefs.log(this, "⛔ קישור חסום: " + host);
        web.stopLoading(); web.loadUrl("about:blank");
        say("האתר " + host + " חסום");
        startActivity(new Intent(this, BlockActivity.class).putExtra("link", u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        close();
    }
    private void status(String t) { msg.setText(t == null ? "" : t); msg.setVisibility(t == null ? View.GONE : View.VISIBLE); web.setVisibility(t == null ? View.VISIBLE : View.INVISIBLE); if (t != null && !t.startsWith("בודק") && !t.startsWith("טוען")) bar.setVisibility(View.INVISIBLE); }
    private void say(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }
    private void close() { if (Build.VERSION.SDK_INT >= 21) finishAndRemoveTask(); else finish(); }
    @Override public void onBackPressed() { if (web.getVisibility() == View.VISIBLE && web.canGoBack()) web.goBack(); else if (!under.isEmpty()) popWindow(); else close(); }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d);
        if (q != PICK || files == null) return;
        Uri[] out = null;
        if (r == RESULT_OK && d != null) {
            if (d.getClipData() != null) { out = new Uri[d.getClipData().getItemCount()]; for (int i = 0; i < out.length; i++) out[i] = d.getClipData().getItemAt(i).getUri(); }
            else if (d.getData() != null) out = new Uri[]{d.getData()};
        }
        files.onReceiveValue(out); files = null;
    }
    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); try { unregisterReceiver(done); } catch (Exception ignored) {} CookieManager.getInstance().flush(); web.destroy(); super.onDestroy(); }
}
