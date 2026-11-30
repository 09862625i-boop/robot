package com.uziel.robot;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.media.AudioManager;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.webkit.ValueCallback;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class MainActivity extends Activity {
    static final String URL = "https://09862625i-boop.github.io/robot/robot.html";
    WebView web;
    ValueCallback<Uri[]> fileCb;   // for the 📎 button (choose a photo / file)
    boolean ringMuted = false;
    String lastCallNum = "";

    // ---- incoming calls: tell the robot who is calling, and quiet the ring ----
    final BroadcastReceiver callRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String st = i.getStringExtra(TelephonyManager.EXTRA_STATE);
            if (TelephonyManager.EXTRA_STATE_RINGING.equals(st)) {
                String num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
                if (num == null) return;                 // Android sends this twice – the 2nd one has the number
                if (num.equals(lastCallNum)) return;
                lastCallNum = num;
                String name = contactName(num);
                muteRing(true);
                js("window.onIncomingCall && window.onIncomingCall(" + q(name) + "," + q(num) + ")");
            } else if (st != null) {                     // answered or ended
                lastCallNum = "";
                muteRing(false);
                js("window.onCallEnded && window.onCallEnded(" + q(st) + ")");
            }
        }
    };
    String contactName(String num) {
        try {
            Cursor cur = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)),
                new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur != null) { try { if (cur.moveToFirst()) return cur.getString(0); } finally { cur.close(); } }
        } catch (Exception e) {}
        return "";
    }
    void muteRing(boolean on) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (on && !ringMuted) { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0); ringMuted = true; }
            else if (!on && ringMuted) { am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0); ringMuted = false; }
        } catch (Exception e) {
            js("window.techLogNative && window.techLogNative(" + q("לא הצלחתי להשתיק צלצול: " + e.getMessage()) + ")");
        }
    }
    String q(String x) { return "'" + (x == null ? "" : x.replace("\\", "").replace("'", "").replace("\n", " ")) + "'"; }
    void js(final String code) { runOnUiThread(new Runnable() { public void run() { if (web != null) web.evaluateJavascript(code, null); } }); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);   // always take the newest robot version
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) {
                // first run: put the built-in keys into the robot's settings (only if there are none yet)
                String k = BuildConfig.GEMINI_KEYS.replace("\\", "").replace("'", "").replace("\"", "").trim();
                if (k.length() > 0) {
                    v.evaluateJavascript("(function(){try{if(!localStorage.getItem('gkeys')||localStorage.getItem('gkeys')==='[]'){" +
                        "localStorage.setItem('gkeys', JSON.stringify('" + k + "'.split(',').map(function(x){return x.trim();}).filter(Boolean)));" +
                        "location.reload();}}catch(e){}})();", null);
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
        String[] need = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS};
        if (Build.VERSION.SDK_INT >= 23) {
            java.util.ArrayList<String> miss = new java.util.ArrayList<>();
            for (String pm : need) if (checkSelfPermission(pm) != PackageManager.PERMISSION_GRANTED) miss.add(pm);
            if (!miss.isEmpty()) requestPermissions(miss.toArray(new String[0]), 1);
        }
        try { registerReceiver(callRx, new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)); } catch (Exception e) {}
        web.loadUrl(URL + "?t=" + System.currentTimeMillis());
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == 7 && fileCb != null) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                if (data.getClipData() != null) {           // several files chosen at once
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
    public void onRequestPermissionsResult(int code, String[] p, int[] res) {
        web.reload();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(callRx); } catch (Exception e) {}
        muteRing(false);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
