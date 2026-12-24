package com.uziel.nikayon;

import android.content.Context;
import android.media.MediaScannerConnection;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.webkit.MimeTypeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Everything about files: scan, duplicates, recycle bin. */
class Store {
    static final String BIN = ".nikayon_sal";
    static final long KEEP = 30L * 24 * 3600 * 1000;

    static class Item { long id; File f; long size, time; String kind; boolean wa, down, lock; File root; }

    private static final Map<Long, Item> byId = new ConcurrentHashMap<>();
    private static long next = 1;

    static File fileOf(long id) { Item i = byId.get(id); return i == null ? null : i.f; }

    static List<File> roots(Context c) {
        List<File> r = new ArrayList<>();
        for (StorageVolume v : c.getSystemService(StorageManager.class).getStorageVolumes()) {
            File d = v.getDirectory();
            if (d != null && "mounted".equals(v.getState())) r.add(d);
        }
        return r;
    }

    static String ext(String n) { int d = n.lastIndexOf('.'); return d < 0 ? "" : n.substring(d + 1).toLowerCase(Locale.ROOT); }
    static String mime(String n) { String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext(n)); return m == null ? "application/octet-stream" : m; }

    static String kind(String n) {
        String e = ext(n);
        if (e.equals("apk") || e.equals("apks") || e.equals("xapk") || e.equals("apkm")) return "apk";
        if (" jpg jpeg png webp gif heic heif bmp dng ".contains(" " + e + " ")) return "img";
        if (" mp4 3gp mkv webm mov avi m4v ts ".contains(" " + e + " ")) return "vid";
        if (" mp3 m4a aac ogg opus wav amr flac wma 3ga ".contains(" " + e + " ")) return "aud";
        if (" pdf doc docx xls xlsx ppt pptx txt rtf csv html htm epub odt ".contains(" " + e + " ")) return "doc";
        return "other";
    }

    /** Walks the shared storage. Hidden folders are skipped. */
    static synchronized JSONArray scan(Context c) throws Exception {
        Map<Long, Item> found = new HashMap<>();
        JSONArray out = new JSONArray();
        for (File root : roots(c)) walk(root, root, 0, found, out);
        byId.clear(); byId.putAll(found);
        return out;
    }

    private static void walk(File root, File dir, int depth, Map<Long, Item> found, JSONArray out) throws Exception {
        File[] list = dir.listFiles();
        if (list == null || depth > 25) return;
        for (File f : list) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) { walk(root, f, depth + 1, found, out); continue; }
            if (!f.isFile()) continue;
            Item i = new Item();
            i.id = next++; i.f = f; i.root = root; i.size = f.length(); i.time = f.lastModified(); i.kind = kind(n);
            String rel = f.getPath().substring(root.getPath().length() + 1), low = rel.toLowerCase(Locale.ROOT);
            i.wa = low.startsWith("whatsapp/") || low.startsWith("android/media/com.whatsapp");
            i.down = low.startsWith("download/");
            // the WhatsApp chat backup and data that belongs to games/apps must not be deleted by mistake
            i.lock = (i.wa && (low.contains("/databases/") || low.contains("/backups/"))) || low.startsWith("android/obb/") || low.startsWith("android/data/");
            found.put(i.id, i);
            int cut = rel.lastIndexOf('/');
            out.put(new JSONObject().put("i", i.id).put("n", n).put("d", cut < 0 ? "" : rel.substring(0, cut)).put("s", i.size).put("t", i.time)
                .put("k", i.kind).put("w", i.wa).put("dl", i.down).put("x", i.lock));
        }
    }

    // ---------- duplicates: same size first, then the full content ----------
    static JSONArray dups() throws Exception {
        Map<Long, List<Item>> bySize = new HashMap<>();
        for (Item i : byId.values()) if (i.size > 0 && !i.lock) bySize.computeIfAbsent(i.size, k -> new ArrayList<>()).add(i);
        JSONArray out = new JSONArray();
        for (List<Item> same : bySize.values()) {
            if (same.size() < 2) continue;
            Map<String, List<Item>> head = group(same, 65536);
            for (List<Item> h : head.values()) {
                if (h.size() < 2) continue;
                for (List<Item> g : (h.get(0).size <= 65536 ? java.util.Collections.singletonList(h) : new ArrayList<>(group(h, Long.MAX_VALUE).values()))) {
                    if (g.size() < 2) continue;
                    // the one to keep comes first: the camera folder, then the oldest
                    g.sort((a, b) -> { boolean x = a.f.getPath().contains("/DCIM/"), y = b.f.getPath().contains("/DCIM/"); return x != y ? (x ? -1 : 1) : a.time != b.time ? Long.compare(a.time, b.time) : Long.compare(a.id, b.id); });
                    JSONArray ids = new JSONArray();
                    for (Item i : g) ids.put(i.id);
                    out.put(ids);
                }
            }
        }
        return out;
    }
    private static Map<String, List<Item>> group(List<Item> in, long max) {
        Map<String, List<Item>> m = new HashMap<>();
        for (Item i : in) { String h = hash(i.f, max); if (h != null) m.computeIfAbsent(h, k -> new ArrayList<>()).add(i); }
        return m;
    }
    private static String hash(File f, long max) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[65536]; int n; long left = max;
            while (left > 0 && (n = in.read(b, 0, (int) Math.min(b.length, left))) > 0) { d.update(b, 0, n); left -= n; }
            return new java.math.BigInteger(1, d.digest()).toString(16);
        } catch (Exception e) { return null; }
    }

    // ---------- recycle bin: each file is moved to a hidden folder on the same storage, with a small note of where it was ----------
    static JSONObject toBin(Context c, JSONArray ids) throws Exception {
        JSONArray ok = new JSONArray(), bad = new JSONArray();
        List<String> gone = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (int k = 0; k < ids.length(); k++) {
            long id = ids.getLong(k);
            Item i = byId.get(id);
            if (i == null || i.lock || !i.f.isFile()) { bad.put(id); continue; }
            File bin = new File(i.root, BIN);
            bin.mkdirs();
            try { new File(bin, ".nomedia").createNewFile(); } catch (Exception ignored) {}
            String key = now + "_" + id;
            File note = new File(bin, key + ".json"), body = new File(bin, key + ".bin");
            boolean done = false;
            try {
                write(note, new JSONObject().put("p", i.f.getPath()).put("s", i.size).put("t", now).put("m", i.time).toString(), ids.length() < 200);
                done = i.f.renameTo(body);
            } catch (Exception ignored) {}
            if (done) { ok.put(id); byId.remove(id); gone.add(i.f.getPath()); } else { note.delete(); bad.put(id); }
        }
        rescan(c, gone);
        return new JSONObject().put("ok", ok).put("bad", bad);
    }

    static JSONArray bin(Context c) throws Exception {
        JSONArray out = new JSONArray();
        for (File root : roots(c)) {
            File[] l = new File(root, BIN).listFiles((d, n) -> n.endsWith(".json"));
            if (l == null) continue;
            for (File note : l) {
                File body = body(note);
                if (!body.isFile()) { note.delete(); continue; }
                JSONObject o;
                try { o = new JSONObject(read(note)); } catch (Exception e) { continue; }
                String p = o.getString("p");
                out.put(new JSONObject().put("i", note.getPath()).put("n", new File(p).getName()).put("d", new File(p).getParent().replace(root.getPath(), "").replaceFirst("^/", ""))
                    .put("s", body.length()).put("t", o.getLong("t")).put("k", kind(p)));
            }
        }
        return out;
    }
    private static File body(File note) { String n = note.getPath(); return new File(n.substring(0, n.length() - 5) + ".bin"); }
    /** only notes that really sit inside our own bin */
    private static File noteOf(Context c, String path) throws Exception {
        File f = new File(path).getCanonicalFile();
        for (File r : roots(c)) if (f.getParentFile().equals(new File(r, BIN).getCanonicalFile()) && f.getName().endsWith(".json")) return f;
        return null;
    }
    static File binBody(Context c, String path) { try { File n = noteOf(c, path); return n == null ? null : body(n); } catch (Exception e) { return null; } }
    static String binName(Context c, String path) { try { return new File(new JSONObject(read(noteOf(c, path))).getString("p")).getName(); } catch (Exception e) { return ""; } }

    static JSONObject restore(Context c, JSONArray notes) throws Exception {
        int ok = 0, bad = 0;
        List<String> back = new ArrayList<>();
        for (int k = 0; k < notes.length(); k++) {
            try {
                File note = noteOf(c, notes.getString(k)), body = body(note);
                JSONObject o = new JSONObject(read(note));
                File to = new File(o.getString("p"));
                to.getParentFile().mkdirs();
                String n = to.getName(); int d = n.lastIndexOf('.');
                for (int x = 1; to.exists(); x++) to = new File(to.getParentFile(), (d > 0 ? n.substring(0, d) : n) + " (" + x + ")" + (d > 0 ? n.substring(d) : ""));
                if (body.renameTo(to)) { to.setLastModified(o.optLong("m", System.currentTimeMillis())); note.delete(); back.add(to.getPath()); ok++; } else bad++;
            } catch (Exception e) { bad++; }
        }
        rescan(c, back);
        return new JSONObject().put("ok", ok).put("bad", bad);
    }

    static JSONObject purge(Context c, JSONArray notes) throws Exception {
        int ok = 0, bad = 0;
        for (int k = 0; k < notes.length(); k++) {
            try { File note = noteOf(c, notes.getString(k)), b = body(note); if (b.delete() || !b.exists()) { note.delete(); ok++; } else bad++; } catch (Exception e) { bad++; }
        }
        return new JSONObject().put("ok", ok).put("bad", bad);
    }
    /** files that waited 30 days in the bin */
    static void purgeOld(Context c) {
        try {
            JSONArray all = bin(c), old = new JSONArray();
            for (int i = 0; i < all.length(); i++) { JSONObject o = all.getJSONObject(i); if (System.currentTimeMillis() - o.getLong("t") > KEEP) old.put(o.getString("i")); }
            if (old.length() > 0) purge(c, old);
        } catch (Exception ignored) {}
    }

    private static void rescan(Context c, List<String> paths) { if (!paths.isEmpty()) try { MediaScannerConnection.scanFile(c, paths.toArray(new String[0]), null, null); } catch (Exception ignored) {} }
    private static void write(File f, String s, boolean sync) throws Exception { try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); if (sync) o.getFD().sync(); } }
    private static String read(File f) throws Exception { return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
}
