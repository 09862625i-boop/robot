package com.uziel.robot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

// "חיפוש" – a private browser in Hebrew: DuckDuckGo search, no history kept, bookmarks, PDF, share, read aloud
public class SearchActivity extends Activity {
    WebView web;
    EditText bar;
    ProgressBar prog;
    TextToSpeech tts;
    ValueCallback<Uri[]> fileCb;
    static final int GREEN = Color.rgb(0, 128, 105);
    LinearLayout topRow; HorizontalScrollView toolRow; Button exitFull;
    float zoom = 1f;   // "הקטן תצוגה": shrinks the whole page, windows and menus too
    void applyZoom() { web.evaluateJavascript("document.documentElement.style.zoom='" + zoom + "'", null); }
    void setZoom(float z) { zoom = Math.max(0.4f, Math.min(1.6f, z)); getSharedPreferences("s", MODE_PRIVATE).edit().putFloat("zoom", zoom).apply(); applyZoom(); toast("גודל תצוגה: " + Math.round(zoom * 100) + "%"); }

    String ddg(String q) { return "https://duckduckgo.com/?q=" + Uri.encode(q) + "&kl=il-he&kad=he_IL"; }

    Button b(String t, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(t); x.setTextSize(15); x.setAllCaps(false); x.setTextColor(Color.rgb(0, 70, 60));
        x.setBackgroundColor(Color.WHITE); x.setOnClickListener(l); x.setPadding(16, 0, 16, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(3, 4, 3, 4); x.setLayoutParams(lp);
        return x;
    }
    void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // row 1: back / forward / address-search / go
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL); top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(GREEN); top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Button back = b("→", v -> { if (web.canGoBack()) web.goBack(); });
        Button fwd = b("←", v -> { if (web.canGoForward()) web.goForward(); });
        bar = new EditText(this);
        bar.setHint("חפש או כתוב כתובת אתר"); bar.setSingleLine(true); bar.setTextSize(17);
        bar.setBackgroundColor(Color.WHITE); bar.setPadding(18, 10, 18, 10);
        bar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        bar.setImeOptions(EditorInfo.IME_ACTION_GO);
        bar.setTextDirection(View.TEXT_DIRECTION_ANY_RTL);
        bar.setSelectAllOnFocus(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1); blp.setMargins(4, 8, 4, 8);
        bar.setLayoutParams(blp);
        bar.setOnEditorActionListener((v, id, e) -> { go(bar.getText().toString()); return true; });
        Button goB = b("🔎", v -> go(bar.getText().toString()));
        top.addView(back); top.addView(bar); top.addView(goB); top.addView(fwd);
        root.addView(top);

        // row 2: tools
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL); tools.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tools.setBackgroundColor(Color.rgb(230, 244, 240));
        tools.addView(b("⛶ מסך מלא", v -> full(true)));
        tools.addView(b("🔍− הקטן", v -> setZoom(zoom - 0.15f)));
        tools.addView(b("🔍+ הגדל", v -> setZoom(zoom + 0.15f)));
        tools.addView(b("🏠 בית", v -> home()));
        tools.addView(b("🔄 רענן", v -> web.reload()));
        tools.addView(b("⭐ שמור", v -> addBookmark()));
        tools.addView(b("📑 מועדפים", v -> showBookmarks()));
        tools.addView(b("📄 PDF", v -> savePdf()));
        tools.addView(b("📤 שתף", v -> share()));
        tools.addView(b("🔊 הקרא", v -> readAloud()));
        tools.addView(b("📋 העתק קישור", v -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("url", web.getUrl())); toast("✔ הקישור הועתק"); }));
        HorizontalScrollView hs = new HorizontalScrollView(this); hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); hs.addView(tools);
        root.addView(hs);

        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(100); prog.setVisibility(View.GONE);
        root.addView(prog, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 8));

        web = new WebView(this);
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        topRow = top; toolRow = hs;
        // full screen: the bars hide, a small round button brings them back
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.addView(root);
        exitFull = new Button(this);
        exitFull.setText("⛶"); exitFull.setTextSize(20); exitFull.setTextColor(Color.WHITE);
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setShape(android.graphics.drawable.GradientDrawable.OVAL); gd.setColor(Color.argb(190, 0, 128, 105));
        exitFull.setBackground(gd);
        android.widget.FrameLayout.LayoutParams fl = new android.widget.FrameLayout.LayoutParams(130, 130, Gravity.BOTTOM | Gravity.LEFT);
        fl.setMargins(24, 24, 24, 40);
        exitFull.setLayoutParams(fl); exitFull.setVisibility(View.GONE);
        exitFull.setOnClickListener(v -> full(false));
        frame.addView(exitFull);
        setContentView(frame);

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true); ws.setUseWideViewPort(true);
        ws.setSupportZoom(true); ws.setBuiltInZoomControls(true); ws.setDisplayZoomControls(false);
        ws.setSaveFormData(false);
        ws.setUserAgentString(ws.getUserAgentString().replace("; wv", "").replaceAll("Version/[0-9.]+ ", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String u) {
                if (u.startsWith("http")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) {}
                return true;
            }
            @Override public void onPageFinished(WebView v, String u) {
                if (zoom != 1f) applyZoom();
                if (u != null && u.startsWith("http") && !u.startsWith("https://home.local") && !bar.hasFocus()) bar.setText(pretty(u));
                if (u != null && u.startsWith("https://home.local")) bar.setText("");
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView v, int p) { prog.setProgress(p); prog.setVisibility(p < 100 ? View.VISIBLE : View.GONE); }
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
                try { startActivityForResult(Intent.createChooser(i, "בחר קובץ"), 7); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        web.setDownloadListener((url, ua, cd, mime, len) -> {
            try {
                if (url.startsWith("blob:") || url.startsWith("data:")) { toast("את הקובץ הזה אי אפשר להוריד מכאן"); return; }
                DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
                r.addRequestHeader("cookie", CookieManager.getInstance().getCookie(url));
                r.addRequestHeader("User-Agent", ua);
                String name = URLUtil.guessFileName(url, cd, mime);
                r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name);
                r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                ((DownloadManager) getSystemService(DOWNLOAD_SERVICE)).enqueue(r);
                toast("⬇️ מוריד: " + name);
            } catch (Exception e) { toast("ההורדה לא הצליחה"); }
        });
        tts = new TextToSpeech(this, st -> { if (st == TextToSpeech.SUCCESS) tts.setLanguage(new Locale("he", "IL")); });
        zoom = getSharedPreferences("s", MODE_PRIVATE).getFloat("zoom", 1f);
        home();
    }

    void full(boolean on) {
        topRow.setVisibility(on ? View.GONE : View.VISIBLE);
        toolRow.setVisibility(on ? View.GONE : View.VISIBLE);
        exitFull.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) toast("מסך מלא. כדי לחזור – לחץ על העיגול הירוק ⛶ למטה");
    }

    String pretty(String u) { return u.startsWith("https://duckduckgo.com/") && Uri.parse(u).getQueryParameter("q") != null ? Uri.parse(u).getQueryParameter("q") : u; }

    void go(String t) {
        t = t.trim();
        if (t.isEmpty() || t.startsWith("https://home.local")) {   // on the home page – search what was typed in the big box
            web.evaluateJavascript("(function(){var i=document.querySelector('input[name=q]');return i?i.value:''})()", r -> {
                String q = ""; try { q = new JSONArray("[" + r + "]").getString(0); } catch (Exception e) {}
                if (q.trim().isEmpty()) { bar.requestFocus(); toast("כתוב מה לחפש"); } else go(q);
            });
            return;
        }
        String u;
        if (t.startsWith("http://") || t.startsWith("https://")) u = t;
        else if (!t.contains(" ") && t.contains(".") && !t.endsWith(".")) u = "https://" + t;
        else u = ddg(t);
        web.loadUrl(u);
        bar.clearFocus();
        ((InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(bar.getWindowToken(), 0);
    }

    // ---------- home page: a big search box + your shortcuts and bookmarks ----------
    void home() {
        StringBuilder h = new StringBuilder("<!DOCTYPE html><html dir='rtl' lang='he'><head><meta name='viewport' content='width=device-width,initial-scale=1'><meta charset='utf-8'>"
            + "<style>body{font-family:sans-serif;background:#f3f7f6;margin:0;padding:18px;text-align:center}h1{color:#008069;font-size:30px;margin:18px 0 14px}"
            + "form{display:flex;flex-direction:column;gap:8px}input{font-size:19px;padding:12px 16px;border-radius:26px;border:2px solid #008069;outline:none}"
            + "button{font-size:20px;padding:12px;border:0;border-radius:26px;background:#008069;color:#fff}"
            + ".g{display:grid;grid-template-columns:1fr 1fr 1fr;gap:10px;margin-top:22px}.g a{display:block;background:#fff;border-radius:14px;padding:14px 4px;text-decoration:none;color:#033;font-size:15px;box-shadow:0 1px 3px #0002}"
            + ".g a b{display:block;font-size:26px;margin-bottom:4px}h3{text-align:right;color:#555;margin:22px 4px 4px;font-size:16px}p{color:#888;font-size:13px;margin-top:26px}</style></head><body>"
            + "<h1>🔎 חיפוש</h1><form onsubmit=\"location.href='https://duckduckgo.com/?kl=il-he&kad=he_IL&q='+encodeURIComponent(this.q.value);return false\">"
            + "<input name='q' placeholder='מה לחפש?' autocomplete='off' enterkeyhint='search'><button>🔎 חפש</button></form><div class='g'>");
        String[][] fav = {{"🎓", "תלפיות", "https://moodle4.talpiot.ac.il/"}, {"📁", "דרייב", "https://drive.google.com/"}, {"✉️", "ג'ימייל", "https://mail.google.com/"},
            {"💻", "GitHub", "https://github.com/09862625i-boop/robot"}, {"🗓", "יומן", "https://calendar.google.com/"}, {"🌤", "מזג אוויר", "https://duckduckgo.com/?q=" + Uri.encode("מזג אוויר רעננה") + "&kl=il-he"}};
        for (String[] f : fav) h.append("<a href='").append(f[2]).append("'><b>").append(f[0]).append("</b>").append(f[1]).append("</a>");
        h.append("</div>");
        JSONArray bm = bookmarks();
        if (bm.length() > 0) {
            h.append("<h3>⭐ המועדפים שלי</h3><div class='g'>");
            for (int i = 0; i < bm.length(); i++) { JSONObject o = bm.optJSONObject(i);
                h.append("<a href='").append(o.optString("u").replace("'", "%27")).append("'><b>⭐</b>").append(esc(o.optString("t"))).append("</a>"); }
            h.append("</div>");
        }
        h.append("<p>היסטוריה לא נשמרת. כשסוגרים את האפליקציה – הכול נמחק (חוץ מהמועדפים וההתחברויות).</p></body></html>");
        web.loadDataWithBaseURL("https://home.local/", h.toString(), "text/html", "utf-8", null);
        bar.setText("");
    }
    static String esc(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    // ---------- bookmarks ----------
    JSONArray bookmarks() { try { return new JSONArray(getSharedPreferences("s", MODE_PRIVATE).getString("bm", "[]")); } catch (Exception e) { return new JSONArray(); } }
    void saveBm(JSONArray a) { getSharedPreferences("s", MODE_PRIVATE).edit().putString("bm", a.toString()).apply(); }
    void addBookmark() {
        String u = web.getUrl();
        if (u == null || !u.startsWith("http") || u.startsWith("https://home.local")) { toast("פתח קודם אתר, ואז שמור אותו"); return; }
        EditText name = new EditText(this); name.setText(web.getTitle()); name.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this).setTitle("⭐ שם למועדף").setView(name)
            .setPositiveButton("שמור", (d, w) -> { try { JSONArray a = bookmarks(); JSONObject o = new JSONObject(); o.put("t", name.getText().toString().trim()); o.put("u", u); a.put(o); saveBm(a); toast("⭐ נשמר במועדפים"); } catch (Exception e) {} })
            .setNegativeButton("ביטול", null).show();
    }
    void showBookmarks() {
        final JSONArray a = bookmarks();
        if (a.length() == 0) { toast("עוד אין מועדפים. פתח אתר ולחץ ⭐ שמור"); return; }
        String[] items = new String[a.length()];
        for (int i = 0; i < a.length(); i++) items[i] = "⭐ " + a.optJSONObject(i).optString("t");
        new AlertDialog.Builder(this).setTitle("📑 המועדפים שלי")
            .setItems(items, (d, w) -> web.loadUrl(a.optJSONObject(w).optString("u")))
            .setNeutralButton("🗑 מחק מועדף", (d, w) -> new AlertDialog.Builder(this).setTitle("איזה למחוק?").setItems(items, (d2, k) -> {
                JSONArray n = new JSONArray(); for (int i = 0; i < a.length(); i++) if (i != k) n.put(a.optJSONObject(i)); saveBm(n); toast("נמחק"); }).show())
            .setNegativeButton("סגור", null).show();
    }

    // ---------- tools ----------
    void savePdf() {
        try {
            String n = "חיפוש – " + (web.getTitle() == null ? "דף" : web.getTitle());
            ((PrintManager) getSystemService(PRINT_SERVICE)).print(n, web.createPrintDocumentAdapter(n), new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build());
            toast("בחלון שנפתח: בחר למעלה 'שמור כ-PDF' ולחץ על הסמל הצהוב PDF");
        } catch (Exception e) { toast("PDF לא נוצר"); }
    }
    void share() {
        try { Intent i = new Intent(Intent.ACTION_SEND); i.setType("text/plain"); i.putExtra(Intent.EXTRA_TEXT, (web.getTitle() == null ? "" : web.getTitle() + "\n") + web.getUrl());
            startActivity(Intent.createChooser(i, "לשתף את הדף עם...")); } catch (Exception e) {}
    }
    void readAloud() {
        if (tts.isSpeaking()) { tts.stop(); toast("⏹ הופסק"); return; }
        web.evaluateJavascript("(function(){var m=document.querySelector('article')||document.querySelector('main')||document.body;return (m.innerText||'').slice(0,3900);})()", r -> {
            String t = ""; try { t = new JSONArray("[" + r + "]").getString(0); } catch (Exception e) {}
            if (t.trim().isEmpty()) { toast("אין טקסט להקראה"); return; }
            tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "s"); toast("🔊 מקריא... (לחץ שוב כדי לעצור)");
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) { int n = data.getClipData().getItemCount(); out = new Uri[n]; for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri(); }
                else if (data.getData() != null) out = new Uri[]{data.getData()};
            }
            fileCb.onReceiveValue(out); fileCb = null; return;
        }
        super.onActivityResult(req, res, data);
    }
    @Override public void onBackPressed() { if (exitFull.getVisibility() == View.VISIBLE) { full(false); return; } if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    // no history: when the app closes, the history, cache and typed form data are erased (bookmarks and logins stay)
    @Override protected void onDestroy() {
        try { web.clearHistory(); web.clearCache(true); web.clearFormData(); android.webkit.WebStorage.getInstance(); } catch (Exception e) {}
        if (tts != null) { tts.stop(); tts.shutdown(); }
        super.onDestroy();
    }
    @Override protected void onPause() { super.onPause(); CookieManager.getInstance().flush(); }
}
