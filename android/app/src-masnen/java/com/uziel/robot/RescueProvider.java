package com.uziel.robot;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * Lets another app of the same owner (the "קלוד" app, signed with the same key) ask whether a typed
 * emergency code is correct – so "forgot the code" there can be opened by this filter's emergency code.
 * It answers only yes/no. The emergency code and its fingerprint never leave this app.
 */
public class RescueProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private boolean sameOwner() {
        String caller = getCallingPackage();
        if (caller == null) return false;
        try { return getContext().getPackageManager().checkSignatures(caller, getContext().getPackageName()) == PackageManager.SIGNATURE_MATCH; }
        catch (Exception e) { return false; }
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle b = new Bundle();
        if (!sameOwner()) return b;                        // only our own apps may ask
        if ("hasRescue".equals(method)) b.putBoolean("ok", Prefs.hasRescue(getContext()));
        else if ("check".equals(method)) b.putBoolean("ok", Prefs.checkRescue(getContext(), arg));
        else if ("parts".equals(method) && "gai".equals(arg)) {
            b.putBoolean("ok", true); b.putBoolean("open", Prefs.isUnlocked(getContext()));
            b.putStringArrayList("allowed", Parts.gaiAllowed(getContext()));
        }
        return b;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
