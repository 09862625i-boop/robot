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

    // ---------- screenshots: by folder/name, or a WhatsApp picture with the shape of a phone screen ----------
    static JSONArray shots(int sw, int sh) {
        JSONArray out = new JSONArray();
        for (Item i : new ArrayList<>(byId.values())) {
            if (!i.kind.equals("img")) continue;
            String p = i.f.getPath().toLowerCase(Locale.ROOT);
            boolean hit = p.contains("screenshot") || p.contains("צילום מסך") || p.contains("צילומי מסך");
            if (!hit && i.wa && !p.contains("whatsapp stickers")) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeFile(i.f.getPath(), o);
                int a = Math.min(o.outWidth, o.outHeight), b = Math.max(o.outWidth, o.outHeight);
                hit = a > 0 && ((a == Math.min(sw, sh) && b == Math.max(sw, sh)) || (b >= 1000 && b >= a * 1.95 && b <= a * 2.5));
            }
            if (hit) out.put(i.id);
        }
        return out;
    }

    // ---------- the same picture saved again in another size or quality ----------
    interface Progress { void at(int n, int total); }
    private static final int G = 32, REC = 4 + G * G;      // ratio + a 32x32 grey miniature
    static class Pic { Item i; float ratio, mean; byte[] g; }

    static JSONArray similar(File cache, Progress pr) throws Exception {
        List<Item> todo = new ArrayList<>();
        for (Item i : byId.values()) if (i.kind.equals("img") && !i.lock && i.size > 0 && !i.f.getPath().contains("WhatsApp Stickers")) todo.add(i);
        // miniatures that were already made, so the next time is quick
        File store = new File(cache, "mini.bin");
        Map<String, byte[]> old = new HashMap<>(), now = new HashMap<>();
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(new FileInputStream(store)))) {
            for (int n = in.readInt(); n > 0; n--) { String k = in.readUTF(); byte[] b = new byte[REC]; in.readFully(b); old.put(k, b); }
        } catch (Exception ignored) {}
        List<Pic> pics = new ArrayList<>();
        int done = 0;
        for (Item i : todo) {
            if (Thread.interrupted()) throw new InterruptedException();
            if (done++ % 20 == 0) pr.at(done, todo.size());
            String key = i.f.getPath() + "|" + i.size + "|" + i.time;
            byte[] rec = old.get(key);
            if (rec == null) rec = mini(i.f);
            if (rec == null) continue;
            now.put(key, rec);
            Pic p = new Pic();
            p.i = i; p.ratio = java.nio.ByteBuffer.wrap(rec).getFloat(); p.g = java.util.Arrays.copyOfRange(rec, 4, REC);
            double sum = 0, sq = 0;
            for (byte b : p.g) { int v = b & 255; sum += v; sq += v * v; }
            p.mean = (float) (sum / p.g.length);
            if (p.ratio > 0 && Math.sqrt(sq / p.g.length - p.mean * p.mean) >= 6) pics.add(p);   // an almost empty picture looks like any other
        }
        try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(new FileOutputStream(store)))) {
            o.writeInt(now.size());
            for (Map.Entry<String, byte[]> e : now.entrySet()) { o.writeUTF(e.getKey()); o.write(e.getValue()); }
        } catch (Exception e) { store.delete(); }
        pics.sort((a, b) -> Float.compare(a.mean, b.mean));
        boolean[] used = new boolean[pics.size()];
        JSONArray out = new JSONArray();
        for (int a = 0; a < pics.size(); a++) {
            if (used[a]) continue;
            Pic x = pics.get(a);
            List<Item> g = new ArrayList<>();
            g.add(x.i);
            for (int b = a + 1; b < pics.size() && pics.get(b).mean - x.mean <= 2.5f; b++)
                if (!used[b] && same(x, pics.get(b))) { used[b] = true; g.add(pics.get(b).i); }
            if (g.size() < 2) continue;
            g.sort((p, q) -> p.size != q.size ? Long.compare(q.size, p.size) : Long.compare(p.time, q.time));   // the biggest is the best quality
            JSONArray ids = new JSONArray();
            for (Item i : g) ids.put(i.id);
            out.put(ids);
        }
        return out;
    }
    /** strict on purpose: two different screenshots of the same app must not be called the same picture */
    private static boolean same(Pic a, Pic b) {
        if (Math.abs(a.ratio - b.ratio) > a.ratio * 0.02f) return false;
        int sum = 0;
        for (int i = 0; i < a.g.length; i++) {
            int d = Math.abs((a.g[i] & 255) - (b.g[i] & 255));
            if (d > 14) return false;
            sum += d;
        }
        return sum <= a.g.length * 2.5;
    }
    private static byte[] mini(File f) {
        try {
            float[] ratio = new float[1];
            android.graphics.Bitmap bm = android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f), (d, info, s) -> {
                int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                ratio[0] = (float) w / h;
                d.setTargetSampleSize(Math.min(8, Integer.highestOneBit(Math.max(1, Math.min(w, h) / 160))));   // 2, 4 or 8: the decoder then averages instead of skipping pixels
                d.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            int w = bm.getWidth(), h = bm.getHeight();
            java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate(REC);
            if (w < G || h < G) return out.array();      // too small to compare: ratio 0
            int[] px = new int[w * h];
            bm.getPixels(px, 0, w, 0, 0, w, h);
            bm.recycle();
            out.putFloat((float) ratio[0]);
            // each cell is the exact average of its part of the picture, so the size of the picture does not matter
            double[] c = new double[G * G];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int p = px[y * w + x], al = p >>> 24;
                double v = ((p >> 16 & 255) * 0.299 + (p >> 8 & 255) * 0.587 + (p & 255) * 0.114) * al / 255 + (255 - al);
                double x0 = (double) x * G / w, x1 = (double) (x + 1) * G / w, y0 = (double) y * G / h, y1 = (double) (y + 1) * G / h;
                for (int cy = (int) y0; cy < G && cy < y1; cy++) for (int cx = (int) x0; cx < G && cx < x1; cx++)
                    c[cy * G + cx] += v * (Math.min(x1, cx + 1) - Math.max(x0, cx)) * (Math.min(y1, cy + 1) - Math.max(y0, cy));
            }
            for (double v : c) out.put((byte) Math.max(0, Math.min(255, Math.round(v))));
            return out.array();
        } catch (Throwable t) { return null; }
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
