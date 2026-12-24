package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.app.DownloadManager;
import android.content.ContentValues;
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
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.widget.HorizontalScrollView;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.tts.TextToSpeech;
import android.content.ClipData;
import android.content.ClipboardManager;
import java.io.OutputStream;
import java.util.Locale;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

// "קלוד" (and "תלפיות") – opens a site directly, keeps you signed in, attach files/photos, camera, mic.
public class ClaudeActivity extends Activity {
    static final String URL = BuildConfig.SITE_URL;
    WebView web;
    Lock lock;
    ValueCallback<Uri[]> fileCb;
    PermissionRequest pendingPerm;
    Uri camUri;            // where the camera saves the photo
    boolean directSend;    // photo from the "צלם ושלח" button (not from the + menu)

    Button btn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(17); b.setAllCaps(false);
        b.setTextColor(Color.WHITE); b.setBackgroundColor(Color.rgb(201, 100, 66));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(4, 4, 4, 4); b.setLayoutParams(lp);
        return b;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (BuildConfig.HEB_BAR) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER);
            bar.setBackgroundColor(Color.rgb(245, 240, 232));
            bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            bar.addView(btn("📷 צלם ושלח", v -> { directSend = true; openCamera(); }));
            bar.addView(btn("💬 שיחה חדשה", v -> web.loadUrl("https://claude.ai/new")));
            bar.addView(btn("🗂 השיחות", v -> web.loadUrl("https://claude.ai/recents")));
            root.addView(bar);
        }
        if (BuildConfig.GAI_BAR) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            bar.setBackgroundColor(Color.rgb(232, 238, 252));
            bar.addView(gbtn("📷 צלם ושאל", v -> { directSend = true; openCamera(); }));
            bar.addView(gbtn("🗂 השיחות שלי", v -> { saveConv(this::showConvs); }));
            bar.addView(gbtn("📄 סיכום כקובץ", v -> summaryToFile()));
            bar.addView(gbtn("📝 סכם", v -> askGoogle("סכם את עיקרי הדברים בכל השיחה הזו, בנקודות קצרות וברורות, בעברית.")));
            bar.addView(gbtn("📄 PDF", v -> savePdf()));
            bar.addView(gbtn("📃 Word", v -> saveWord()));
            bar.addView(gbtn("📊 Excel", v -> saveExcel()));
            bar.addView(gbtn("📤 שתף", v -> shareAll()));
            bar.addView(gbtn("🔊 הקרא", v -> readAloud()));
            bar.addView(gbtn("📋 העתק", v -> pageText(t -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("google-ai", t)); toast("✔ כל השיחה הועתקה"); })));
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            hs.addView(bar);
            root.addView(hs);
            tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) tts.setLanguage(new Locale("he", "IL")); });
        }
        if (BuildConfig.GEM_BAR) {
            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            bar.setBackgroundColor(Color.rgb(236, 232, 252));
            bar.addView(gbtn("⬇️ שמור תמונות", v -> saveMedia()));
            bar.addView(gbtn("📷 צלם ושלח", v -> { directSend = true; openCamera(); }));
            bar.addView(gbtn("💬 שיחה חדשה", v -> web.loadUrl("https://gemini.google.com/app")));
            bar.addView(gbtn("📤 שתף", v -> shareAll()));
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            hs.addView(bar);
            root.addView(hs);
        }
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        web.addJavascriptInterface(new Saver(), "UzSaver");
        setContentView(root);
        if (Lock.enabled()) {
            getWindow().setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE);   // hide the chat in the recent-apps screen
            lock = new Lock(this);
            addContentView(lock, new android.widget.FrameLayout.LayoutParams(-1, -1));
            lock.onStart();
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setCacheMode(android.webkit.WebSettings.LOAD_DEFAULT);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replaceAll("Version/[0-9.]+ ", ""));
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { CookieManager.getInstance().flush(); }
            // links to apps (Zoom, WhatsApp, phone, mail, intent://...) open the app instead of "ERR_UNKNOWN_URL_SCHEME"
            @Override public boolean shouldOverrideUrlLoading(WebView v, android.webkit.WebResourceRequest r) { return outside(v, r.getUrl().toString()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) { return outside(v, u); }
            @Override public void doUpdateVisitedHistory(WebView v, String u, boolean reload) {
                if (BuildConfig.GAI_BAR && !gaiAllowed(u)) { gaiBlock(v); return; }
                if (BuildConfig.GAI_BAR) v.postDelayed(() -> saveConv(null), 8000);
            }
            @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap f) {
                CookieManager.getInstance().flush();
                if (BuildConfig.GAI_BAR && !gaiAllowed(u)) gaiBlock(v);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                if (lock != null) lock.enterPicker();
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                Intent ch = Intent.createChooser(i, "בחר קובץ או צלם");
                Intent cam = camIntent();
                if (cam != null) ch.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                try { startActivityForResult(ch, 7); }
                catch (Exception e) { fileCb = null; return false; }
                return true;
            }
            @Override public void onPermissionRequest(final PermissionRequest r) {
                runOnUiThread(() -> {
                    if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                        pendingPerm = r;
                        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 8);
                    } else r.grant(r.getResources());
                });
            }
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            // Gemini: pictures/videos are downloaded by the app itself (with the login cookies) and saved to the gallery
            if (BuildConfig.GEM_BAR && url.startsWith("http")) { nativeSave(url, ua, mime, cd); return; }
            try {
                if (url.startsWith("blob:") || url.startsWith("data:")) {
                    String ext = mime != null && mime.contains("video") ? ".mp4" : mime != null && mime.contains("png") ? ".png" : ".jpg";
                    web.evaluateJavascript("(function(u){fetch(u).then(function(r){return r.blob()}).then(function(b){var f=new FileReader();f.onload=function(){UzSaver.save('" + (BuildConfig.GEM_BAR ? "gemini" : "file") + "_'+Date.now()+'" + ext + "',b.type||'application/octet-stream',String(f.result).split(',')[1])};f.readAsDataURL(b)}).catch(function(e){UzSaver.fail(String(e))})})(" + org.json.JSONObject.quote(url) + ")", null);
                    Toast.makeText(this, "⬇️ שומר...", Toast.LENGTH_SHORT).show(); return;
                }
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                r.addRequestHeader("cookie", CookieManager.getInstance().getCookie(url));
                r.addRequestHeader("User-Agent", ua);
                String name = URLUtil.guessFileName(url, cd, mime);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                Toast.makeText(this, "מוריד: " + name, Toast.LENGTH_SHORT).show();
            } catch (Exception e) { Toast.makeText(this, "ההורדה לא הצליחה", Toast.LENGTH_SHORT).show(); }
        });
        if (BuildConfig.GEM_BAR) web.setOnLongClickListener(v -> {
            WebView.HitTestResult h = web.getHitTestResult();
            int t = h.getType();
            if ((t == WebView.HitTestResult.IMAGE_TYPE || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && h.getExtra() != null && h.getExtra().startsWith("http")) {
                nativeSave(h.getExtra(), null, null, null); return true;
            }
            return false;
        });
        if (b != null) web.restoreState(b); else web.loadUrl(URL);
        if (BuildConfig.GAI_BAR) {
            // check twice a second which page is shown: Google can change tabs without loading a new page
            final android.os.Handler gh = new android.os.Handler(android.os.Looper.getMainLooper());
            gh.post(new Runnable() { public void run() {
                try {
                    String cur = web.getUrl();
                    if (cur != null && !gaiAllowed(cur) && (gaiShield == null || gaiShield.getVisibility() != View.VISIBLE)) gaiBlock(web);
                } catch (Exception ignored) {}
                gh.postDelayed(this, 500);
            }});
        }
    }

    // ================= גוגל AI: סיכום, PDF, Word, Excel, שיתוף, הקראה =================
    TextToSpeech tts;
    interface Got { void got(String t); }
    void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }
    Button gbtn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(15); b.setAllCaps(false);
        b.setTextColor(Color.rgb(26, 60, 160)); b.setBackgroundColor(Color.WHITE);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(4, 6, 4, 6); b.setLayoutParams(lp); b.setPadding(18, 0, 18, 0);
        return b;
    }
    static String jsStr(String r) {
        try { return new org.json.JSONArray("[" + r + "]").getString(0); } catch (Exception e) { return ""; }
    }
    // the text of the whole conversation on the page
    void pageText(Got g) {
        web.evaluateJavascript("(function(){var m=document.querySelector('[role=main]')||document.querySelector('main')||document.body;return (m.innerText||'').replace(/\\n{3,}/g,'\\n\\n').trim();})()",
            r -> { String t = jsStr(r); if (t.length() < 5) toast("אין עדיין שיחה בדף"); else g.got(t); });
    }
    // writes a file into "Downloads" (no permission needed)
    Uri saveDownload(String name, String mime, byte[] data) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            if (Build.VERSION.SDK_INT >= 29) cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/גוגל AI");
            Uri u = getContentResolver().insert(Build.VERSION.SDK_INT >= 29 ? MediaStore.Downloads.EXTERNAL_CONTENT_URI : MediaStore.Files.getContentUri("external"), cv);
            try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(data); }
            return u;
        } catch (Exception e) { toast("לא הצלחתי לשמור: " + e.getMessage()); return null; }
    }
    void offerShare(Uri u, String mime, String name) {
        if (u == null) return;
        toast("✔ נשמר בהורדות ← גוגל AI: " + name);
        try {
            Intent i = new Intent(Intent.ACTION_SEND); i.setType(mime); i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "לשלוח את " + name + " ל...?"));
        } catch (Exception e) {}
    }
    static String esc(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    String stamp() { return new java.text.SimpleDateFormat("dd-MM-yyyy HH-mm", Locale.US).format(new java.util.Date()); }

    void askGoogle(String prompt) {
        String p = org.json.JSONObject.quote(prompt);
        // 1) find Google's question box, focus it and type the request (like real typing)
        String js = "(function(P){var c=[].slice.call(document.querySelectorAll('textarea,[contenteditable=true],[role=textbox],input[type=text],input[name=q]')).filter(function(e){var r=e.getBoundingClientRect();return r.width>40&&r.height>10;});"
            + "var t=c[c.length-1];if(!t)return 'no';t.scrollIntoView({block:'center'});t.focus();t.click();"
            + "try{document.execCommand('selectAll',false,null);document.execCommand('insertText',false,P);}catch(e){}"
            + "var v=(t.value!==undefined?t.value:t.textContent)||'';if(v.indexOf(P.slice(0,10))<0){if(t.tagName=='TEXTAREA'||t.tagName=='INPUT'){var d=Object.getOwnPropertyDescriptor(t.tagName=='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype,'value');d.set.call(t,P);}else{t.textContent=P;}t.dispatchEvent(new Event('input',{bubbles:true}));}"
            + "return 'ok';})(" + p + ")";
        web.evaluateJavascript(js, r -> {
            if (r == null || r.contains("no")) {
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("q", prompt));
                toast("לא מצאתי את תיבת השאלה של גוגל. הבקשה הועתקה – לחץ על התיבה, הדבק ושלח.");
                return;
            }
            // 2) press "send": a real Enter key, and the send button if there is one
            web.postDelayed(() -> {
                web.requestFocus();
                web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER));
                web.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER));
                web.postDelayed(() -> web.evaluateJavascript("(function(P){var b=[].slice.call(document.querySelectorAll('button,[role=button]')).filter(function(x){var l=(x.getAttribute('aria-label')||'')+' '+(x.title||'');return /send|submit|שליחה|שלח/i.test(l)&&x.offsetWidth>0;});"
                    + "var t=[].slice.call(document.querySelectorAll('textarea,[contenteditable=true],[role=textbox]')).pop();var still=t&&((t.value||t.textContent||'').indexOf(P.slice(0,10))>=0);"
                    + "if(still&&b.length){b[b.length-1].click();return 'clicked';}return still?'stuck':'sent';})(" + p + ")", r2 -> {
                        if (r2 != null && r2.contains("stuck")) {
                            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("q", prompt));
                            toast("כתבתי את הבקשה בתיבה – לחץ על כפתור השליחה של גוגל ➤");
                        } else toast("⏳ ביקשתי מגוגל. כשהתשובה מוכנה – לחץ 📄 PDF או 📃 Word כדי לשמור אותה כקובץ");
                    }), 900);
            }, 500);
        });
    }
    // ask Google to summarize, wait (also in the background) until the answer stops growing,
    // then save it by itself as a Word file in Downloads and show a notification
    void summaryToFile() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 11);
        pageText(start -> {
            final int[] last = {start.length()}, still = {0}, rounds = {0};
            askGoogle("סכם את עיקרי הדברים בכל השיחה הזו, בנקודות קצרות וברורות, בעברית.");
            toast("⏳ מבקש סיכום. אפשר לצאת מהאפליקציה – כשיהיה מוכן תקפוץ התראה");
            final Runnable[] poll = new Runnable[1];
            poll[0] = () -> web.evaluateJavascript("(document.body.innerText||'').length", r -> {
                int n = 0; try { n = Integer.parseInt(r.trim()); } catch (Exception e) {}
                rounds[0]++;
                if (n > start.length() + 30 && n == last[0]) still[0]++; else still[0] = 0;
                last[0] = n;
                if (still[0] >= 3) pageText(all -> {
                    String sum = all.startsWith(start.substring(0, Math.min(200, start.length()))) && all.length() > start.length() ? all.substring(start.length()).trim() : all;
                    StringBuilder h = new StringBuilder("<html xmlns:o='urn:schemas-microsoft-com:office:office' xmlns:w='urn:schemas-microsoft-com:office:word'><head><meta charset='utf-8'>"
                        + "<style>body{direction:rtl;font-family:David,Arial;font-size:13pt}</style></head><body dir='rtl'><h2>סיכום – גוגל AI – " + stamp() + "</h2>");
                    for (String line : sum.split("\n")) h.append(line.trim().isEmpty() ? "" : "<p>" + esc(line) + "</p>");
                    h.append("</body></html>");
                    String name = "סיכום גוגל AI " + stamp() + ".doc";
                    Uri u = saveDownload(name, "application/msword", h.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    if (u != null) { notifyReady(name, u); toast("✅ הסיכום נשמר בהורדות ← גוגל AI"); }
                });
                else if (rounds[0] < 60) web.postDelayed(poll[0], 2000);
                else toast("הסיכום לקח יותר מדי זמן. כשהוא מופיע – לחץ 📃 Word או 📄 PDF");
            });
            web.postDelayed(poll[0], 5000);
        });
    }
    void notifyReady(String name, Uri u) {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new android.app.NotificationChannel("gai", "גוגל AI – קבצים", android.app.NotificationManager.IMPORTANCE_DEFAULT));
            Intent v = new Intent(Intent.ACTION_VIEW); v.setDataAndType(u, "application/msword"); v.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(this, 5, v, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new android.app.Notification.Builder(this, "gai") : new android.app.Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("✅ הסיכום מוכן").setContentText(name + " – בהורדות").setContentIntent(pi).setAutoCancel(true);
            nm.notify(77, b.build());
        } catch (Exception e) {}
    }
    void savePdf() {
        try {
            PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
            String n = "שיחה גוגל AI " + stamp();
            pm.print(n, web.createPrintDocumentAdapter(n), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
            toast("בחלון שנפתח: בחר למעלה 'שמור כ-PDF' ולחץ על הסמל הצהוב PDF");
        } catch (Exception e) { toast("PDF לא נוצר: " + e.getMessage()); }
    }
    void saveWord() {
        pageText(t -> {
            StringBuilder h = new StringBuilder("<html xmlns:o='urn:schemas-microsoft-com:office:office' xmlns:w='urn:schemas-microsoft-com:office:word'><head><meta charset='utf-8'>"
                + "<style>body{direction:rtl;font-family:David,Arial;font-size:13pt}</style></head><body dir='rtl'><h2>שיחה עם גוגל AI – " + stamp() + "</h2>");
            for (String line : t.split("\n")) h.append(line.trim().isEmpty() ? "" : "<p>" + esc(line) + "</p>");
            h.append("</body></html>");
            String name = "גוגל AI " + stamp() + ".doc";
            offerShare(saveDownload(name, "application/msword", h.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)), "application/msword", name);
        });
    }
    void saveExcel() {
        String js = "(function(){var ts=document.querySelectorAll('table');if(!ts.length)return '';var out=[];ts.forEach(function(t,k){if(k)out.push('');t.querySelectorAll('tr').forEach(function(r){var c=[];r.querySelectorAll('th,td').forEach(function(x){var v=(x.innerText||'').replace(/\\s+/g,' ').trim().replace(/\"/g,'\"\"');c.push('\"'+v+'\"');});out.push(c.join(','));});});return out.join('\\n');})()";
        web.evaluateJavascript(js, r -> {
            String csv = jsStr(r);
            if (csv.trim().isEmpty()) { askGoogle("סדר את כל המידע החשוב בשיחה הזו בטבלה אחת מסודרת, עם כותרות לעמודות."); toast("אין עדיין טבלה – ביקשתי מגוגל לסדר בטבלה. כשתופיע, לחץ שוב Excel."); return; }
            String name = "גוגל AI " + stamp() + ".csv";
            byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, b = csv.getBytes(java.nio.charset.StandardCharsets.UTF_8), all = new byte[bom.length + b.length];
            System.arraycopy(bom, 0, all, 0, 3); System.arraycopy(b, 0, all, 3, b.length);
            offerShare(saveDownload(name, "text/csv", all), "text/csv", name);
        });
    }
    void shareAll() {
        pageText(t -> {
            try {
                Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, t.length() > 60000 ? t.substring(0, 60000) : t);
                startActivity(Intent.createChooser(i, "לשתף את השיחה עם..."));
            } catch (Exception e) { toast("השיתוף לא נפתח"); }
        });
    }
    void readAloud() {
        if (tts == null) return;
        if (tts.isSpeaking()) { tts.stop(); toast("⏹ הופסק"); return; }
        pageText(t -> {
            String s = t.length() > 3900 ? t.substring(t.length() - 3900) : t;   // the last part = the newest answer
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "g");
            toast("🔊 מקריא... (לחץ שוב 'הקרא' כדי לעצור)");
        });
    }
    // ---------- "השיחות שלי": every conversation is kept on the phone ----------
    interface Done { void done(); }
    org.json.JSONArray convs() {
        try { return new org.json.JSONArray(getSharedPreferences("gai", MODE_PRIVATE).getString("convs", "[]")); } catch (Exception e) { return new org.json.JSONArray(); }
    }
    void putConvs(org.json.JSONArray a) { getSharedPreferences("gai", MODE_PRIVATE).edit().putString("convs", a.toString()).apply(); }
    void saveConv(Done after) {
        final String url = web.getUrl() == null ? "" : web.getUrl();
        web.evaluateJavascript("(function(){var m=document.querySelector('[role=main]')||document.querySelector('main')||document.body;return (m.innerText||'').trim();})()", r -> {
            String t = jsStr(r);
            if (t.length() > 40 && url.contains("google.")) {
                try {
                    String q = Uri.parse(url).getQueryParameter("q");
                    String title = q != null && !q.isEmpty() ? q : t.substring(0, Math.min(50, t.length())).replace("\n", " ");
                    org.json.JSONArray a = convs(), b2 = new org.json.JSONArray();
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("title", title.length() > 60 ? title.substring(0, 60) : title);
                    o.put("at", System.currentTimeMillis()); o.put("url", url);
                    o.put("text", t.length() > 60000 ? t.substring(0, 60000) : t);
                    b2.put(o);
                    for (int i = 0; i < a.length() && b2.length() < 150; i++) {
                        org.json.JSONObject x = a.getJSONObject(i);
                        if (!x.optString("title").equals(o.getString("title"))) b2.put(x);   // the same question = the same conversation, keep the newest
                    }
                    putConvs(b2);
                } catch (Exception e) {}
            }
            if (after != null) after.done();
        });
    }
    void showConvs() {
        final org.json.JSONArray a = convs();
        if (a.length() == 0) { toast("עוד אין שיחות שמורות. כל שיחה נשמרת לבד כשאתה עובר לשאלה חדשה או יוצא."); return; }
        String[] items = new String[a.length()];
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd.MM HH:mm", Locale.US);
        for (int i = 0; i < a.length(); i++) { org.json.JSONObject x = a.optJSONObject(i); items[i] = f.format(new java.util.Date(x.optLong("at"))) + " · " + x.optString("title"); }
        new android.app.AlertDialog.Builder(this).setTitle("🗂 השיחות שלי (" + a.length() + ")")
            .setItems(items, (d, w) -> showOne(a.optJSONObject(w)))
            .setNegativeButton("סגור", null).show();
    }
    void showOne(org.json.JSONObject x) {
        final String t = x.optString("text"), title = x.optString("title");
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(t); tv.setTextSize(17); tv.setPadding(30, 20, 30, 20); tv.setTextIsSelectable(true); tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(this).setTitle(title).setView(sv)
            .setPositiveButton("📤 שתף", (d, w) -> { Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, title + "\n\n" + t); startActivity(Intent.createChooser(i, "לשתף עם...")); })
            .setNeutralButton("🔄 פתח שוב", (d, w) -> { String u = x.optString("url"); if (!u.isEmpty()) web.loadUrl(u); })
            .setNegativeButton("🗑 מחק", (d, w) -> {
                new android.app.AlertDialog.Builder(this).setMessage("למחוק את השיחה \"" + title + "\"?")
                    .setPositiveButton("מחק", (d2, w2) -> { org.json.JSONArray a = convs(), b2 = new org.json.JSONArray();
                        for (int i = 0; i < a.length(); i++) { org.json.JSONObject y = a.optJSONObject(i); if (y.optLong("at") != x.optLong("at")) b2.put(y); }
                        putConvs(b2); toast("נמחקה"); })
                    .setNegativeButton("ביטול", null).show(); })
            .show();
    }

    @Override protected void onDestroy() { if (tts != null) { tts.stop(); tts.shutdown(); } super.onDestroy(); }

    // ---------- saving pictures / videos from the page (Gemini) ----------
    class Saver {
        @android.webkit.JavascriptInterface public void save(String name, String mime, String b64) {
            try {
                byte[] data = android.util.Base64.decode(b64, android.util.Base64.DEFAULT);
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                Uri col;
                if (mime.startsWith("video")) { col = MediaStore.Video.Media.EXTERNAL_CONTENT_URI; if (Build.VERSION.SDK_INT >= 29) cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Gemini"); }
                else { col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI; if (Build.VERSION.SDK_INT >= 29) cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Gemini"); }
                Uri u = getContentResolver().insert(col, cv);
                try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { o.write(data); }
                runOnUiThread(() -> Toast.makeText(ClaudeActivity.this, "✔ נשמר בגלריה", Toast.LENGTH_SHORT).show());
            } catch (Exception e) { runOnUiThread(() -> Toast.makeText(ClaudeActivity.this, "לא נשמר: " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }
        @android.webkit.JavascriptInterface public void url(String u) { runOnUiThread(() -> nativeSave(u, null, null, null)); }
        @android.webkit.JavascriptInterface public void fail(String m) { runOnUiThread(() -> Toast.makeText(ClaudeActivity.this, "לא הצלחתי לשמור (" + m + ")", Toast.LENGTH_LONG).show()); }
        @android.webkit.JavascriptInterface public void done(int n) { runOnUiThread(() -> Toast.makeText(ClaudeActivity.this, n == 0 ? "לא מצאתי תמונות או סרטונים חדשים בשיחה" : "⬇️ שומר " + n + " קבצים לגלריה...", Toast.LENGTH_LONG).show()); }
    }
    // download an http(s) file with the site's login cookies (following redirects to other Google hosts) and put it in the gallery
    void nativeSave(final String url, final String ua, final String mime0, final String cd) {
        Toast.makeText(this, "⬇️ שומר לגלריה...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String u = url; java.net.HttpURLConnection c = null;
                for (int hop = 0; hop < 8; hop++) {
                    c = (java.net.HttpURLConnection) new java.net.URL(u).openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20000); c.setReadTimeout(60000);
                    String ck = CookieManager.getInstance().getCookie(u);
                    if (ck != null) c.setRequestProperty("Cookie", ck);
                    c.setRequestProperty("User-Agent", ua != null ? ua : web.getSettings().getUserAgentString());
                    c.setRequestProperty("Referer", "https://gemini.google.com/");
                    int code = c.getResponseCode();
                    if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { u = new java.net.URL(new java.net.URL(u), c.getHeaderField("Location")).toString(); c.disconnect(); continue; }
                    if (code >= 400) throw new Exception("שגיאה " + code);
                    break;
                }
                String mime = c.getContentType() != null ? c.getContentType().split(";")[0].trim() : (mime0 != null ? mime0 : "image/png");
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close(); c.disconnect();
                String ext = mime.contains("video") ? ".mp4" : mime.contains("jpeg") ? ".jpg" : mime.contains("webp") ? ".webp" : mime.contains("gif") ? ".gif" : ".png";
                new Saver().save("gemini_" + System.currentTimeMillis() + ext, mime.startsWith("video") || mime.startsWith("image") ? mime : "image/png",
                    android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP));
            } catch (Exception e) {
                // last try: let the page fetch it itself
                runOnUiThread(() -> web.evaluateJavascript("(function(u){fetch(u,{credentials:'include'}).then(function(r){return r.blob()}).then(function(b){var f=new FileReader();f.onload=function(){UzSaver.save('gemini_'+Date.now()+(b.type.indexOf('video')>=0?'.mp4':'.png'),b.type||'image/png',String(f.result).split(',')[1])};f.readAsDataURL(b)}).catch(function(x){UzSaver.fail('" + String.valueOf(e.getMessage()).replace("'", "") + "')})})(" + org.json.JSONObject.quote(url) + ")", null));
            }
        }).start();
    }

    // the big pictures and videos in the conversation (not icons) → into the gallery, each one once
    void saveMedia() {
        String js = "(function(){window.__uzSaved=window.__uzSaved||{};var n=0;"
            + "[].slice.call(document.querySelectorAll('img,video,video source')).forEach(function(e){var s=e.currentSrc||e.src;if(!s||window.__uzSaved[s])return;"
            + "var isV=e.tagName!='IMG';if(!isV&&(e.naturalWidth<300||e.naturalHeight<300))return;window.__uzSaved[s]=1;n++;"
            + "if(/^https?:/.test(s)){UzSaver.url(s);return;}"
            + "fetch(s).then(function(r){return r.blob()}).then(function(b){var f=new FileReader();f.onload=function(){var t=b.type||(isV?'video/mp4':'image/png');"
            + "UzSaver.save('gemini_'+Date.now()+'_'+n+(t.indexOf('video')>=0?'.mp4':t.indexOf('jpeg')>=0?'.jpg':'.png'),t,String(f.result).split(',')[1])};f.readAsDataURL(b)})"
            + ".catch(function(x){window.__uzSaved[s]=0;UzSaver.fail(String(x))})});UzSaver.done(n);})()";
        web.evaluateJavascript(js, null);
    }

    // a camera intent that saves the full-size photo into the gallery (no extra permissions needed)
    Intent camIntent() {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "claude_" + System.currentTimeMillis() + ".jpg");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            camUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (camUri == null) return null;
            Intent c = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            c.putExtra(MediaStore.EXTRA_OUTPUT, camUri);
            c.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            return c;
        } catch (Exception e) { return null; }
    }

    void openCamera() {
        if (lock != null) lock.enterPicker();
        Intent c = camIntent();
        if (c == null) { Toast.makeText(this, "המצלמה לא נפתחה", Toast.LENGTH_SHORT).show(); return; }
        try { startActivityForResult(c, 9); }
        catch (Exception e) { Toast.makeText(this, "המצלמה לא נפתחה", Toast.LENGTH_SHORT).show(); }
    }

    boolean hasData(Uri u) {
        try (InputStream in = getContentResolver().openInputStream(u)) { return in != null && in.read() != -1; }
        catch (Exception e) { return false; }
    }

    // shrink the photo (sharp enough to read text) and put it into Claude's message box
    void attachToPage(Uri u) {
        new Thread(() -> {
            try {
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
                int side = Math.max(o.outWidth, o.outHeight), sample = 1;
                while (side / (sample * 2) >= 2000) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options(); o2.inSampleSize = sample;
                Bitmap bm;
                try (InputStream in = getContentResolver().openInputStream(u)) { bm = BitmapFactory.decodeStream(in, null, o2); }
                int rot = 0;
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                    rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
                } catch (Exception e) {}
                if (rot != 0) { Matrix m = new Matrix(); m.postRotate(rot); bm = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true); }
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                bm.compress(Bitmap.CompressFormat.JPEG, 88, bo);
                final String b64 = Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
                final String js = "(function(){try{var b=atob('" + b64 + "'),a=new Uint8Array(b.length);for(var i=0;i<b.length;i++)a[i]=b.charCodeAt(i);"
                    + "var f=new File([a],'photo_'+Date.now()+'.jpg',{type:'image/jpeg'});var dt=new DataTransfer();dt.items.add(f);"
                    + "var inp=document.querySelector('input[type=file]');"
                    + "if(inp){inp.files=dt.files;inp.dispatchEvent(new Event('change',{bubbles:true}));return 'ok';}"
                    + "var t=document.querySelector('[contenteditable=true]')||document.body;"
                    + "t.dispatchEvent(new DragEvent('drop',{bubbles:true,cancelable:true,dataTransfer:dt}));return 'drop';}catch(e){return 'err:'+e.message;}})()";
                runOnUiThread(() -> web.evaluateJavascript(js, r -> {
                    if (r != null && r.contains("err")) Toast.makeText(this, "לא הצלחתי לצרף. לחץ + ובחר את התמונה מהגלריה", Toast.LENGTH_LONG).show();
                    else Toast.makeText(this, "✔ התמונה צורפה – כתוב שאלה ושלח", Toast.LENGTH_SHORT).show();
                }));
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "לא הצלחתי לצרף את התמונה", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); if (web != null) web.saveState(o); }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 9) {
            if (res == RESULT_OK && camUri != null && hasData(camUri)) attachToPage(camUri);
            else if (camUri != null) { try { getContentResolver().delete(camUri, null, null); } catch (Exception e) {} }
            directSend = false; return;
        }
        if (req == 7 && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK) {
                if (data != null && data.getClipData() != null) {
                    int n = data.getClipData().getItemCount(); out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data != null && data.getData() != null) out = new Uri[]{data.getData()};
                else if (camUri != null && hasData(camUri)) out = new Uri[]{camUri};   // photo taken with the camera
            }
            fileCb.onReceiveValue(out); fileCb = null; return;
        }
        super.onActivityResult(req, res, data);
    }

    @Override public void onRequestPermissionsResult(int req, String[] p, int[] g) {
        if (req == 8 && pendingPerm != null) {
            if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) pendingPerm.grant(pendingPerm.getResources()); else pendingPerm.deny();
            pendingPerm = null;
        }
    }

    @Override public void onBackPressed() { if (lock != null && lock.isLocked()) { moveTaskToBack(true); return; } if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onResume() { super.onResume(); if (lock != null) lock.onResumed(); }
    @Override protected void onPause() { super.onPause(); if (lock != null) lock.onPaused(); CookieManager.getInstance().flush(); if (BuildConfig.GAI_BAR && web != null) saveConv(null); }
    @Override protected void onStop() { super.onStop(); CookieManager.getInstance().flush(); }

    // ===== גוגל AI: only the AI-mode conversation is open; everything else shows "המכשיר הזה מוגן" =====
    static boolean gaiAllowed(String u) {
        try {
            Uri x = Uri.parse(u);
            String sc = x.getScheme();
            if (sc == null || !(sc.equals("http") || sc.equals("https"))) return true;
            String h = x.getHost() == null ? "" : x.getHost().toLowerCase(java.util.Locale.ROOT);
            // signing in to the Google account
            if (h.equals("accounts.google.com") || h.equals("consent.google.com") || h.endsWith(".gstatic.com") || h.equals("myaccount.google.com")) return true;
            boolean google = h.equals("google.com") || h.startsWith("www.google.") || h.startsWith("google.");
            if (!google) return false;
            String p = x.getPath() == null ? "" : x.getPath();
            if (p.startsWith("/search")) return "50".equals(x.getQueryParameter("udm"));
            return p.isEmpty() || p.equals("/") || p.startsWith("/sorry") || p.startsWith("/async") || p.startsWith("/gen_204");
        } catch (Exception e) { return false; }
    }

    android.widget.FrameLayout gaiShield;
    void gaiBlock(WebView v) {
        v.stopLoading();
        if (gaiShield == null) {
            gaiShield = new android.widget.FrameLayout(this);
            gaiShield.setBackgroundColor(Color.rgb(74, 6, 20));
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setGravity(android.view.Gravity.CENTER);
            box.setPadding(50, 50, 50, 50);
            android.widget.TextView t = new android.widget.TextView(this);
            t.setText("🛡️\n\nהמכשיר הזה מוגן\nבסייעתא דשמיא\n\nעל ידי תוכנת משמרת הקודש");
            t.setTextSize(26);
            t.setTextColor(Color.rgb(243, 210, 122));
            t.setGravity(android.view.Gravity.CENTER);
            t.setTypeface(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD);
            box.addView(t);
            Button back = new Button(this);
            back.setText("חזרה לשיחה");
            back.setTextSize(20);
            back.setAllCaps(false);
            back.setOnClickListener(x -> { gaiShield.setVisibility(View.GONE); web.loadUrl(URL); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = 60;
            box.addView(back, lp);
            gaiShield.addView(box, new android.widget.FrameLayout.LayoutParams(-1, -1));
            gaiShield.setClickable(true);
            addContentView(gaiShield, new android.view.ViewGroup.LayoutParams(-1, -1));
        }
        gaiShield.setVisibility(View.VISIBLE);
        gaiShield.bringToFront();
    }

    boolean outside(WebView v, String u) {
        if (u == null) return false;
        String lo = u.toLowerCase(java.util.Locale.ROOT);
        if (BuildConfig.GAI_BAR && !gaiAllowed(u)) { gaiBlock(v); return true; }
        if (lo.startsWith("http:") || lo.startsWith("https:") || lo.startsWith("about:") || lo.startsWith("data:") || lo.startsWith("blob:") || lo.startsWith("javascript:") || lo.startsWith("file:")) return false;
        try {
            Intent i = lo.startsWith("intent:") ? Intent.parseUri(u, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, Uri.parse(u));
            i.addCategory(Intent.CATEGORY_BROWSABLE); i.setComponent(null); i.setSelector(null);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            // the app isn't installed – try the web version
            String fb = null;
            try { if (lo.startsWith("intent:")) fb = Intent.parseUri(u, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url"); } catch (Exception x) {}
            if (fb == null && lo.startsWith("zoomus://")) fb = "https://" + u.substring(9);
            if (fb != null) v.loadUrl(fb);
            else android.widget.Toast.makeText(this, "צריך להתקין את האפליקציה שפותחת את הקישור הזה (למשל Zoom)", android.widget.Toast.LENGTH_LONG).show();
        }
        return true;
    }
}
