package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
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
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * 💬 "קלוד שלי" – an icon that opens only claude.ai, behind a 4-digit lock (ClaudeLock).
 * It shares its cookies with LinkActivity, so a sign-in made there counts here too. Links to other sites go to LinkActivity, which filters them.
 */
public class ClaudeWindow extends Activity {
    static final String HOME = "https://claude.ai/new";
    static final int PICK = 81, MIC = 82, CAM = 83;
    private WebView web; private TextView msg; private ClaudeLock lock;
    private ValueCallback<Uri[]> files; private Uri shot;
    private PermissionRequest mic;
    private volatile String ticket = "";      // one download at a time may use the "save" bridge
    private boolean failed;

    /** the hosts that open in this window and not in the link window */
    static boolean mine(String host) { String h = Links.clean(host); return h.equals("claude.ai") || h.equals("www.claude.ai"); }
    /** may the page itself move there (signing in included) */
    private static boolean inside(String host) {
        String h = Links.clean(host);
        return h.equals("claude.ai") || h.endsWith(".claude.ai") || h.equals("claude.com") || h.endsWith(".claude.com") || h.equals("anthropic.com") || h.endsWith(".anthropic.com") || h.equals("accounts.google.com");
    }
    static void open(Context c, String u) { c.startActivity(new Intent(c, ClaudeWindow.class).setData(Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        // no conversation in the recent-apps screen. From Android 13 that is possible without blocking his own screenshots
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        else getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        if (b != null) shot = b.getParcelable("shot");      // the phone closed us while the camera was open
        FrameLayout all = new FrameLayout(this); all.setFitsSystemWindows(true); all.setBackgroundColor(Color.WHITE);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this); bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); bar.setBackgroundColor(Color.rgb(245, 240, 232));
        bar.addView(tab("💬 חדשה", v -> go(HOME)));
        bar.addView(tab("🗂 השיחות", v -> go("https://claude.ai/recents")));
        bar.addView(tab("📷 צלם", v -> takePhoto()));
        bar.addView(tab("↻ רענון", v -> { if (failed || web.getUrl() == null) go(HOME); else web.reload(); }));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout f = new FrameLayout(this); root.addView(f, new LinearLayout.LayoutParams(-1, 0, 1));
        web = new WebView(this); f.addView(web, new FrameLayout.LayoutParams(-1, -1));
        msg = new TextView(this); msg.setTextSize(20); msg.setTextColor(Color.DKGRAY); msg.setBackgroundColor(Color.WHITE); msg.setGravity(Gravity.CENTER); int p = Ui.dp(this, 20); msg.setPadding(p, p, p, p); msg.setVisibility(View.GONE);
        f.addView(msg, new FrameLayout.LayoutParams(-1, -1));
        all.addView(root, new FrameLayout.LayoutParams(-1, -1));
        lock = new ClaudeLock(this); all.addView(lock, new FrameLayout.LayoutParams(-1, -1));
        setContentView(all);
        lock.opened = this::offerIcon;
        lock.onStart();
        note("נפתח");
        setup();
        String u = wanted(getIntent()); go(u == null ? HOME : u);
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); String u = wanted(i); if (u != null) go(u); }
    /** only the Claude site, whoever sent it */
    private static String wanted(Intent i) {
        Uri a = i == null ? null : i.getData();
        return a != null && ("https".equals(a.getScheme()) || "http".equals(a.getScheme())) && mine(a.getHost()) ? a.buildUpon().scheme("https").build().toString() : null;
    }
    private void go(String u) { failed = false; msg.setVisibility(View.GONE); web.loadDataWithBaseURL("https://claude.ai/new", "<body><h1>TESTPAGE</h1><input type=file id=f><script>f.onchange=function(){var x=f.files[0];var i=new Image();i.onload=function(){console.log('UZGOT '+x.name+' '+x.size+' '+i.width+'x'+i.height)};i.src=URL.createObjectURL(x)};console.log('UZPAGE')</script>", "text/html", "utf-8", "https://claude.ai/new"); }

    private TextView tab(String t, View.OnClickListener l) {
        TextView x = new TextView(this); x.setText(t); x.setTextSize(15); x.setGravity(Gravity.CENTER); x.setTextColor(Color.rgb(74, 6, 20)); x.setSingleLine(true);
        int p = Ui.dp(this, 11); x.setPadding(2, p, 2, p); x.setOnClickListener(l); x.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1)); return x;
    }

    private void setup() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setUseWideViewPort(true); s.setLoadWithOverviewMode(true); s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setSupportMultipleWindows(false); s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replace("Version/4.0 ", ""));   // the same as in LinkActivity, so the sign-in stays the same
        CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Save(), "UzSave");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
                Uri a = q.getUrl(); String sc = String.valueOf(a.getScheme());
                if (!q.isForMainFrame()) return !sc.startsWith("http") && !sc.equals("about") && !sc.equals("blob") && !sc.equals("data");
                if (sc.equals("about") || sc.equals("blob") || sc.equals("data")) return false;
                if (sc.startsWith("http") && inside(a.getHost())) return false;
                leave(a); return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
                if (q.isForMainFrame() || !Links.in(Links.BAD, q.getUrl().getHost())) return null;
                return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap i) {
                Uri a = Uri.parse(u);
                if (String.valueOf(a.getScheme()).startsWith("http") && !inside(a.getHost())) { v.stopLoading(); go(HOME); leave(a); }   // moved without asking first
            }
            // the site moves between its screens without loading a page, also right after signing in – keep the sign-in at once
            @Override public void doUpdateVisitedHistory(WebView v, String u, boolean r) { CookieManager.getInstance().flush(); note("בתוך האתר"); }
            @Override public void onPageFinished(WebView v, String u) {
                CookieManager.getInstance().flush();
                // remember the name of a file the page makes by itself (a blob has no name of its own)
                v.evaluateJavascript("(function(){if(window.__uz)return;window.__uz=1;var c=HTMLAnchorElement.prototype.click;HTMLAnchorElement.prototype.click=function(){if(this.download)window.__uzn=this.download;return c.apply(this,arguments)};document.addEventListener('click',function(e){var a=e.target&&e.target.closest&&e.target.closest('a[download]');if(a)window.__uzn=a.download},true)})()", null);
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest q, WebResourceError e) {
                if (q.isForMainFrame()) { failed = true; msg.setText("קלוד לא נפתח.\n\nבדוק שיש אינטרנט, ולחץ על \"↻ רענון\" למעלה."); msg.setVisibility(View.VISIBLE); }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams fp) {
                if (files != null) files.onReceiveValue(null); files = cb; dropShot();
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                Intent ch = Intent.createChooser(i, "בחר קובץ או צלם"), cam = camera();
                if (cam != null) ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                lock.enterPicker();
                try { startActivityForResult(ch, PICK); return true; } catch (Exception e) { files = null; say("לא מצאתי בטלפון דרך לבחור קובץ"); return false; }
            }
            @Override public void onPermissionRequest(final PermissionRequest r) { runOnUiThread(() -> askMic(r)); }
        });
        web.setDownloadListener((u, ua, cd, mime, len) -> download(u, ua, cd, mime));
    }

    /** a link to somewhere else: the filter's own link window decides whether it opens */
    private void leave(Uri a) {
        String sc = String.valueOf(a.getScheme());
        try {
            if (sc.startsWith("http")) startActivity(new Intent(this, LinkActivity.class).setData(a).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            else if (sc.equals("mailto") || sc.equals("sms") || sc.equals("smsto")) startActivity(new Intent(Intent.ACTION_SENDTO, a));
            else if (sc.equals("tel")) startActivity(new Intent(Intent.ACTION_DIAL, a));
            else if (sc.equals("whatsapp") || sc.equals("geo") || sc.equals("waze")) startActivity(new Intent(Intent.ACTION_VIEW, a));
            else say("הקישור הזה לא נפתח מכאן");
        } catch (Exception e) { say("אין בטלפון אפליקציה שפותחת את זה"); }
    }

    // ---------- is the sign-in kept? ----------
    /** writes to the diary only when it changes. Only yes/no – never the value itself */
    private void note(String when) {
        String c = CookieManager.getInstance().getCookie("https://claude.ai/"); boolean in = c != null && c.contains("sessionKey=");
        String now = in ? "יש" : "אין"; android.content.SharedPreferences p = Prefs.sp(this);
        if (now.equals(p.getString("claudeIn", ""))) return;
        p.edit().putString("claudeIn", now).apply(); Prefs.log(this, "💬 קלוד שלי (" + when + "): התחברות שמורה – " + now);
    }

    // ---------- the icon on the home screen ----------
    /** some home screens do not show a second icon of the same app, so it is put there as a shortcut */
    static boolean pin(Activity a) {
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            android.content.pm.ShortcutManager m = a.getSystemService(android.content.pm.ShortcutManager.class);
            if (m == null || !m.isRequestPinShortcutSupported()) return false;
            return m.requestPinShortcut(new android.content.pm.ShortcutInfo.Builder(a, "claude").setShortLabel("קלוד שלי").setIcon(android.graphics.drawable.Icon.createWithResource(a, R.mipmap.ic_claude))
                .setIntent(new Intent(a, ClaudeWindow.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)).build(), null);
        } catch (Exception e) { return false; }
    }
    static void pinOrSay(Activity a) { if (!pin(a)) Toast.makeText(a, "מסך הבית של הטלפון לא מאפשר להוסיף אייקון מכאן", Toast.LENGTH_LONG).show(); }
    private void offerIcon() {
        if (isFinishing() || Prefs.sp(this).getBoolean("claudeIconAsked", false)) return;
        Prefs.sp(this).edit().putBoolean("claudeIconAsked", true).apply();
        new android.app.AlertDialog.Builder(this).setTitle("📌 אייקון במסך הבית").setMessage("להוסיף את \"קלוד שלי\" למסך הבית?\n\nאחר כך ייפתח חלון קטן של הטלפון. לחץ בו על \"הוספה\".")
            .setPositiveButton("כן, להוסיף", (d, w) -> pinOrSay(this)).setNegativeButton("כבר יש לי", null).show();
    }

    // ---------- the microphone ----------
    private void askMic(PermissionRequest r) {
        boolean audio = false; for (String x : r.getResources()) if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(x)) audio = true;
        if (!audio || !mine(r.getOrigin().getHost()) || lock.isLocked()) { r.deny(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { r.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE}); return; }
        if (mic != null) mic.deny();
        mic = r; Prefs.setPicking(this, true);        // the phone's question shows our name; without this the guard would close it
        lock.enterPicker();
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
    }
    @Override public void onRequestPermissionsResult(int q, String[] p, int[] g) {
        if (q != MIC) return;
        Prefs.setPicking(this, false);
        if (mic == null) return;
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) mic.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE}); else { mic.deny(); say("בלי אישור למיקרופון אי אפשר להקליט"); }
        mic = null;
    }

    // ---------- files in ----------
    private Intent camera() {
        try {
            ContentValues cv = new ContentValues(); cv.put(MediaStore.Images.Media.DISPLAY_NAME, "claude_" + System.currentTimeMillis() + ".jpg"); cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            shot = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            return shot == null ? null : new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception e) { shot = null; return null; }
    }
    /** the camera button: straight to the camera, and the picture goes into the message box */
    private void takePhoto() {
        if (lock.isLocked()) return;
        dropShot(); Intent c = camera();
        if (c == null) { say("המצלמה לא נפתחה"); return; }
        lock.enterPicker();
        try { startActivityForResult(c, CAM); } catch (Exception e) { lock.cancelPicker(); dropShot(); say("המצלמה לא נפתחה"); }
    }
    private void attach(Uri u) {
        say("📷 מצרף את התמונה...");
        new Thread(() -> {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
                int side = Math.max(o.outWidth, o.outHeight), k = 1; while (side / (k * 2) >= 2000) k *= 2;
                o = new BitmapFactory.Options(); o.inSampleSize = k; Bitmap m;
                try (InputStream in = getContentResolver().openInputStream(u)) { m = BitmapFactory.decodeStream(in, null, o); }
                int turn = 0;
                try (InputStream in = getContentResolver().openInputStream(u)) { int e = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1); turn = e == 6 ? 90 : e == 3 ? 180 : e == 8 ? 270 : 0; } catch (Exception ignored) {}
                if (turn != 0) { Matrix x = new Matrix(); x.postRotate(turn); m = Bitmap.createBitmap(m, 0, 0, m.getWidth(), m.getHeight(), x, true); }
                ByteArrayOutputStream out = new ByteArrayOutputStream(); m.compress(Bitmap.CompressFormat.JPEG, 88, out);
                String b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                runOnUiThread(() -> put(b64, 20));
            } catch (Exception e) { later(MANUAL); }
        }).start();
    }
    private static final String MANUAL = "התמונה לא צורפה, אבל היא שמורה בגלריה. לחץ על + ובחר אותה";
    /** the page may still be loading, so it is tried again every second */
    private void put(String b64, int left) {
        if (isFinishing() || isDestroyed()) return;
        String at = web.getUrl(); if (at == null || !mine(Uri.parse(at).getHost())) { again(b64, left); return; }
        web.evaluateJavascript("(function(){var i=document.querySelector('input[type=file]');return i?'yes':'no'})()", r -> {
            if (r == null || !r.contains("yes")) { again(b64, left); return; }
            web.evaluateJavascript("(function(){try{var b=atob('" + b64 + "'),a=new Uint8Array(b.length);for(var i=0;i<b.length;i++)a[i]=b.charCodeAt(i);"
                + "var d=new DataTransfer();d.items.add(new File([a],'photo_'+Date.now()+'.jpg',{type:'image/jpeg'}));"
                + "var p=document.querySelector('input[type=file]');p.files=d.files;p.dispatchEvent(new Event('change',{bubbles:true}));return 'ok'}catch(e){return 'err'}})()",
                x -> { if (x == null || !x.contains("ok")) say(MANUAL); });
        });
    }
    private void again(String b64, int left) { if (left <= 0) say(MANUAL); else web.postDelayed(() -> put(b64, left - 1), 1000); }
    private boolean taken() { try (InputStream in = getContentResolver().openInputStream(shot)) { return in != null && in.read() != -1; } catch (Exception e) { return false; } }
    private void dropShot() { if (shot != null) try { getContentResolver().delete(shot, null, null); } catch (Exception ignored) {} shot = null; }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        super.onActivityResult(q, r, d);
        if (q == CAM) { if (r == RESULT_OK && shot != null && taken()) { Uri u = shot; shot = null; attach(u); } else dropShot(); return; }
        if (q != PICK) return;
        Uri[] out = null;
        if (r == RESULT_OK) {
            if (d != null && d.getClipData() != null && d.getClipData().getItemCount() > 0) { out = new Uri[d.getClipData().getItemCount()]; for (int i = 0; i < out.length; i++) out[i] = d.getClipData().getItemAt(i).getUri(); }
            else if (d != null && d.getData() != null) out = new Uri[]{d.getData()};
            else if (shot != null && taken()) { out = new Uri[]{shot}; shot = null; }
        }
        dropShot();                                   // no empty picture is left in the gallery
        if (files != null) files.onReceiveValue(out); files = null;
    }

    // ---------- files out ----------
    private static boolean app(String name, String mime) { return name.toLowerCase(Locale.ROOT).matches(".*\\.(apk|apks|xapk|apkm|aab)") || String.valueOf(mime).contains("android.package"); }
    private void download(String u, String ua, String cd, String mime) {
        if (u.startsWith("blob:") || u.startsWith("data:")) {
            String t = ticket = Long.toHexString(new java.security.SecureRandom().nextLong());
            say("⬇️ שומר...");
            web.evaluateJavascript("(function(u,t){var n=window.__uzn||'';window.__uzn='';fetch(u).then(function(r){return r.blob()}).then(function(b){var f=new FileReader();f.onload=function(){UzSave.save(t,n,b.type||'',String(f.result).split(',')[1]||'')};f.readAsDataURL(b)}).catch(function(){UzSave.save(t,'','','')})})(" + org.json.JSONObject.quote(u) + ",'" + t + "')", null);
            return;
        }
        String n = URLUtil.guessFileName(u, cd, mime);
        if (app(n, mime)) { say("הורדת אפליקציות חסומה"); return; }
        try {
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(u)); r.setMimeType(mime); r.addRequestHeader("User-Agent", ua);
            String ck = CookieManager.getInstance().getCookie(u); if (ck != null) r.addRequestHeader("Cookie", ck);
            r.setTitle(n); r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED); r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, n);
            ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r); say("⬇️ מוריד: " + n);
        } catch (Exception e) { say("ההורדה לא הצליחה"); }
    }
    class Save {
        @JavascriptInterface public void save(String t, String name, String mime, String b64) {
            synchronized (ClaudeWindow.this) { if (ticket.isEmpty() || !ticket.equals(t)) return; ticket = ""; }
            try {
                if (b64 == null || b64.isEmpty()) throw new Exception();
                String m = mime == null || mime.isEmpty() ? "application/octet-stream" : mime.split(";")[0];
                String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
                if (n.isEmpty()) { String x = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(m); n = "claude_" + System.currentTimeMillis() + (x == null ? "" : "." + x); }
                if (app(n, m)) { later("הורדת אפליקציות חסומה"); return; }
                byte[] data = Base64.decode(b64, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT < 29) { later("הטלפון ישן מדי לשמירת הקובץ הזה"); return; }
                ContentValues cv = new ContentValues(); cv.put(MediaStore.MediaColumns.DISPLAY_NAME, n); cv.put(MediaStore.MediaColumns.MIME_TYPE, m);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(data); }
                later("✅ נשמר בתיקיית ההורדות: " + n);
            } catch (Exception e) { later("ההורדה לא הצליחה"); }
        }
    }
    private void later(String t) { runOnUiThread(() -> say(t)); }
    private void say(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    // ---------- coming and going ----------
    @Override public void onBackPressed() {
        if (lock.isLocked()) { if (!lock.back()) moveTaskToBack(true); return; }
        if (web.canGoBack()) web.goBack(); else moveTaskToBack(true);
    }
    @Override protected void onResume() { super.onResume(); lock.onResumed(); }
    @Override protected void onPause() { super.onPause(); lock.onPaused(); note("ביציאה"); CookieManager.getInstance().flush(); }
    @Override protected void onStop() { super.onStop(); CookieManager.getInstance().flush(); }
    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); if (shot != null) o.putParcelable("shot", shot); }
    @Override protected void onDestroy() { CookieManager.getInstance().flush(); if (mic != null) mic.deny(); web.destroy(); super.onDestroy(); }
}
