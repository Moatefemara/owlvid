package com.owlvid.player;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

/**
 * الشغل على ملفات الفيديو نفسها: اسم ونقل ونسخ ومسح.
 * القاعدة: مفيش ملف بيتكتب فوق ملف، والأصلي مبيتمسحش غير بعد ما النسخة تتقرا تاني وتطلع زيه بالظبط.
 * كل حاجة هنا بتتنادى في الخلفية.
 */
final class FileJobs {
    private FileJobs() {}

    /** مشكلة كلامها جاهز يتعرض. */
    static final class Fail extends Exception {
        final boolean clash;
        Fail(String m) { this(m, false); }
        Fail(String m, boolean clash) { super(m); this.clash = clash; }
    }

    /** فيديو اتغيّر اسمه أو مكانه. */
    static final class Moved {
        Uri from, to;
        String name, folder;
        final Map<String, String> beside = new LinkedHashMap<>(); // ملفات الترجمة اللي اتنقلت معاه
    }

    static final class Result {
        final List<Moved> done = new ArrayList<>();
        final List<File> cameFrom = new ArrayList<>();
        int failed, renamed;
        String why;
        boolean stopped, crossed;
    }

    interface Progress { boolean on(float f, int at, int of); }

    private static final Uri VIDEOS = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;

    // ---------- المسموح ----------

    /** يقدر يوصل للملفات على طول، من غير ما النظام يسأل عن كل ملف. */
    static boolean direct(Context c) {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    static boolean ours(Uri u) { return u != null && MediaStore.AUTHORITY.equals(u.getAuthority()); }

    @SuppressWarnings("deprecation")
    static File phone() { return Environment.getExternalStorageDirectory(); }

    static boolean onPhone(File f) { return f.getPath().startsWith(phone().getPath() + "/") || f.equals(phone()); }

    /** أندرويد 10 وأقدم مش بيسمح لأي تطبيق يعدّل على كارت الذاكرة. */
    static boolean closed(File f) { return Build.VERSION.SDK_INT < 30 && !onPhone(f); }

    static final String CARD = "أندرويد على الموبايل ده مش بيسمح بالتعديل على كارت الذاكرة";

    @SuppressWarnings("deprecation")
    static File file(Context c, Uri u) {
        try (Cursor q = c.getContentResolver().query(u, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
            if (q != null && q.moveToFirst() && q.getString(0) != null) return new File(q.getString(0));
        } catch (Exception ignored) {}
        return null;
    }

    private static File must(Context c, Uri u) throws Fail {
        File f = file(c, u);
        if (f == null || !f.exists()) throw new Fail(L.t("الفيديو ده مبقاش في مكانه"));
        if (closed(f)) throw new Fail(L.t(CARD));
        return f;
    }

    // ---------- الأسامي ----------

    static String ext(String name) {
        String t = Ui.title(name);
        return name.substring(t.length());
    }

    /** الاسم بعد ما نشيل منه اللي أنظمة الملفات بترفضه. فاضي يعني مينفعش. */
    static String clean(String s) {
        s = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}\u200e\u200f\u202a-\u202e\u2066-\u2069]", " ").replaceAll("\\s+", " ").trim();
        while (s.startsWith(".")) s = s.substring(1).trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        while (s.getBytes(StandardCharsets.UTF_8).length > 200) s = s.substring(0, s.offsetByCodePoints(s.length(), -1)).trim();
        return s;
    }

    /** اسم مش موجود في الفولدر: «الاسم (2)» وهكذا. */
    static File free(File dir, String name) {
        File f = new File(dir, name);
        String x = ext(name), b = name.substring(0, name.length() - x.length());
        for (int i = 2; f.exists(); i++) f = new File(dir, b + " (" + i + ")" + x);
        return f;
    }

    // ---------- الترجمة اللي جنب الفيديو ----------

    private static final String SUB = "\\.([A-Za-z]{2,3}([-_][A-Za-z]{2,4})?\\.)?(srt|ass|ssa|vtt|sub|idx|smi)";

    private static String base(File f) {
        int d = f.getName().lastIndexOf('.');
        return d > 0 ? f.getName().substring(0, d) : f.getName();
    }

    private static Map<File, String> beside(File video) {
        Map<File, String> out = new LinkedHashMap<>();
        File[] all = video.getParentFile() == null ? null : video.getParentFile().listFiles();
        if (all == null) return out;
        String b = base(video);
        for (File f : all)
            if (f.isFile() && f.getName().startsWith(b) && f.getName().substring(b.length()).toLowerCase(Locale.ROOT).matches(SUB))
                out.put(f, f.getName().substring(b.length()));
        return out;
    }

    /** فيه فيديو تاني بنفس الاسم وامتداد مختلف، فالترجمة بتاعت الاتنين. */
    private static boolean shared(File video) {
        File[] all = video.getParentFile() == null ? null : video.getParentFile().listFiles();
        if (all == null) return false;
        for (File f : all) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (!f.equals(video) && base(f).equals(base(video)) && n.matches(".*\\.(mp4|m4v|mkv|webm|avi|mov|3gp|ts|m2ts|mpg|mpeg|wmv|flv)")) return true;
        }
        return false;
    }

    /** بينقل الترجمة ورا الفيديو. مشكلة هنا مبتوقفش حاجة: الترجمة بتفضل مكانها. */
    private static void takeBeside(Map<File, String> subs, boolean copy, File video, Moved m) {
        for (Map.Entry<File, String> e : subs.entrySet()) {
            File to = new File(video.getParentFile(), base(video) + e.getValue());
            if (to.exists()) continue;
            try {
                if (copy || !e.getKey().renameTo(to)) {
                    duplicate(e.getKey(), to, null, 0, 1);
                    if (!copy) e.getKey().delete();
                }
                m.beside.put(e.getKey().getPath(), to.getPath());
            } catch (Exception ignored) {}
        }
    }

    // ---------- الاسم ----------

    static Moved rename(Context c, Uri uri, String was, String want) throws Fail {
        String b = clean(want);
        if (b.isEmpty()) throw new Fail(L.t("اكتب اسم للفيديو"));
        String name = b + ext(was);
        Moved m = new Moved();
        m.from = m.to = uri;
        m.name = name;
        if (name.equals(was)) return m;
        final Fail clash = new Fail(L.t("فيه فيديو تاني بالاسم ده في نفس المجلد"), true);
        if (direct(c)) {
            File f = must(c, uri), to = new File(f.getParentFile(), name);
            boolean same = to.getPath().equalsIgnoreCase(f.getPath()); // تغيير حروف كبيرة وصغيرة بس
            if (to.exists() && !same) throw clash;
            Map<File, String> subs = beside(f);
            boolean both = shared(f);
            if (same) {
                File t = free(f.getParentFile(), "owl " + name);
                if (!f.renameTo(t)) throw new Fail(L.t("النظام رفض يغيّر اسم الملف ده"));
                if (!t.renameTo(to)) { t.renameTo(f); throw new Fail(L.t("النظام رفض يغيّر اسم الملف ده")); }
            } else if (!f.renameTo(to)) throw new Fail(L.t("النظام رفض يغيّر اسم الملف ده"));
            if (!same) takeBeside(subs, both, to, m);
            m.to = follow(c, uri, f, to);
            return m;
        }
        // النظام سأل المستخدم ووافق على الملف ده
        File f = file(c, uri);
        if (f != null && new File(f.getParentFile(), name).exists() && !name.equalsIgnoreCase(was)) throw clash;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        try {
            if (c.getContentResolver().update(uri, v, null, null) < 1) throw new Fail(L.t("النظام رفض يغيّر اسم الملف ده"));
        } catch (Fail e) {
            throw e;
        } catch (Exception e) {
            throw new Fail(L.t("النظام رفض يغيّر اسم الملف ده"));
        }
        File now = file(c, uri);
        if (now != null) m.name = now.getName();
        return m;
    }

    // ---------- النقل والنسخ ----------

    static Result transfer(Context c, List<Media.Video> videos, File dir, boolean move, Progress p) {
        Result r = new Result();
        long total = 0, gone = 0;
        for (Media.Video v : videos) total += Math.max(1, v.size);
        for (int i = 0; i < videos.size(); i++) {
            Media.Video v = videos.get(i);
            final long before = gone, size = Math.max(1, v.size), all = total;
            final int at = i;
            Progress one = (f, a, b) -> p.on((before + size * f) / all, at + 1, videos.size());
            try {
                if (!one.on(0, 0, 0)) { r.stopped = true; break; }
                File from = must(c, v.uri);
                r.done.add(one(c, v, from, dir, move, one, r));
                r.cameFrom.add(from.getParentFile());
            } catch (Stopped e) {
                r.stopped = true;
                break;
            } catch (Fail e) {
                r.failed++;
                r.why = e.getMessage();
            } catch (Exception e) {
                r.failed++;
                r.why = L.t("حصلت مشكلة، والفيديو فضل مكانه زي ما هو");
            }
            gone += size;
        }
        return r;
    }

    private static final class Stopped extends IOException {}

    private static Moved one(Context c, Media.Video v, File from, File dir, boolean move, Progress p, Result r) throws Exception {
        if (closed(dir)) throw new Fail(L.t(CARD));
        if (!dir.isDirectory() && !dir.mkdirs()) throw new Fail(L.t("مش قادر أعمل المجلد ده"));
        Moved m = new Moved();
        m.from = m.to = v.uri;
        m.name = from.getName();
        m.folder = dir.getName();
        if (move && dir.getCanonicalPath().equals(from.getParentFile().getCanonicalPath())) return m;
        File to = free(dir, from.getName());
        if (!to.getName().equals(from.getName())) r.renamed++;
        m.name = to.getName();
        Map<File, String> subs = beside(from);
        boolean both = !move || shared(from);
        if (move && from.renameTo(to)) {
            takeBeside(subs, both, to, m);
            m.to = follow(c, v.uri, from, to);
            return m;
        }
        r.crossed = true;
        long need = from.length();
        if (dir.getUsableSpace() < need + (8 << 20)) throw new Fail(L.t("المساحة الفاضية هناك مش كفاية"));
        File part = new File(dir, ".owlvid-" + System.nanoTime() + ".part");
        Media.setPart(c, part.getPath());
        try {
            duplicate(from, part, p, 0, 1);
            to = free(dir, to.getName());
            m.name = to.getName();
            if (!part.renameTo(to)) throw new Fail(L.t("النظام رفض يكتب في المجلد ده"));
        } finally {
            if (part.exists()) part.delete();
            Media.setPart(c, null);
        }
        to.setLastModified(from.lastModified());
        takeBeside(subs, both, to, m);
        Uri made = scan(c, to);
        if (!move) {
            m.to = made;
            return m;
        }
        if (made == null) throw new Fail(L.t("النسخة الجديدة اتعملت، والأصلي فضل مكانه"));
        if (!from.delete() && from.exists()) throw new Fail(L.t("النسخة الجديدة اتعملت، بس الأصلي متمسحش"));
        forgetRow(c, v.uri, from);
        m.to = made;
        return m;
    }

    /** نسخة كاملة، وبعدها بنقراها تاني ونقارنها بالأصلي. لو فيه أي فرق النسخة بتتشال. */
    private static void duplicate(File from, File to, Progress p, float a, float b) throws Exception {
        CRC32 x = new CRC32(), y = new CRC32();
        byte[] buf = new byte[1 << 20];
        long size = Math.max(1, from.length()), n = 0;
        boolean ok = false;
        try {
            try (FileInputStream in = new FileInputStream(from); FileOutputStream out = new FileOutputStream(to)) {
                for (int k; (k = in.read(buf)) > 0; ) {
                    out.write(buf, 0, k);
                    x.update(buf, 0, k);
                    n += k;
                    if (p != null && !p.on(a + (b - a) * .7f * n / size, 0, 0)) throw new Stopped();
                }
                out.getFD().sync();
            } catch (Stopped e) {
                throw e;
            } catch (IOException e) {
                throw new Fail(L.t("النسخ وقف في النص، والفيديو الأصلي سليم مكانه"));
            }
            long again = 0;
            try (FileInputStream in = new FileInputStream(to)) {
                for (int k; (k = in.read(buf)) > 0; ) {
                    y.update(buf, 0, k);
                    again += k;
                    if (p != null && !p.on(a + (b - a) * (.7f + .3f * again / size), 0, 0)) throw new Stopped();
                }
            }
            if (n != again || n != from.length() || x.getValue() != y.getValue()) throw new Fail(L.t("النسخة طلعت ناقصة فاتشالت، والأصلي سليم مكانه"));
            ok = true;
        } finally {
            if (!ok) to.delete();
        }
    }

    /** لو التطبيق اتقفل في نص نسخ، النص المكتوب بيتشال. */
    static void sweep(Context c) {
        String part = Media.part(c);
        if (part == null) return;
        File f = new File(part);
        if (f.getName().startsWith(".owlvid-") && f.getName().endsWith(".part")) f.delete();
        Media.setPart(c, null);
    }

    // ---------- سجل الفيديوهات بتاع النظام ----------

    /** بعد تغيير المكان: رقم الفيديو عند النظام لو فضل زي ما هو، أو رقمه الجديد. */
    @SuppressWarnings("deprecation")
    private static Uri follow(Context c, Uri old, File from, File to) {
        if (to.equals(file(c, old))) { scan(c, to); return old; }
        if (Build.VERSION.SDK_INT < 30) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DATA, to.getPath());
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, to.getName());
            v.put(MediaStore.MediaColumns.TITLE, base(to));
            try { c.getContentResolver().update(old, v, null, null); } catch (Exception ignored) {}
            if (to.equals(file(c, old))) { scan(c, to); return old; }
        }
        Uri made = scan(c, to);
        if (made == null) return old;
        if (!made.equals(old)) forgetRow(c, old, from);
        return made;
    }

    /** سطر قديم لملف اتنقل خلاص. المسح هنا للسطر بس، والملف لازم ميكونش موجود. */
    private static void forgetRow(Context c, Uri old, File was) {
        if (was.exists()) return;
        try { c.getContentResolver().delete(old, null, null); } catch (Exception ignored) {}
    }

    private static Uri scan(Context c, File f) {
        final Uri[] got = {null};
        final CountDownLatch done = new CountDownLatch(1);
        MediaScannerConnection.scanFile(c.getApplicationContext(), new String[]{f.getPath()}, null, (p, u) -> { got[0] = u; done.countDown(); });
        try { done.await(20, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
        long id = -1;
        try { if (got[0] != null) id = ContentUris.parseId(got[0]); } catch (Exception ignored) {}
        if (id < 0) id = idOf(c, f);
        return id < 0 ? null : ContentUris.withAppendedId(VIDEOS, id);
    }

    @SuppressWarnings("deprecation")
    private static long idOf(Context c, File f) {
        try (Cursor q = c.getContentResolver().query(VIDEOS, new String[]{MediaStore.Video.Media._ID}, MediaStore.MediaColumns.DATA + "=?", new String[]{f.getPath()}, null)) {
            if (q != null && q.moveToFirst()) return q.getLong(0);
        } catch (Exception ignored) {}
        return -1;
    }

    // ---------- المسح والسلة ----------

    static boolean hasBin() { return Build.VERSION.SDK_INT >= 30; }

    /** on: للسلة. غير كده: يرجع منها. بترجّع عدد اللي نجح. */
    static int bin(Context c, List<Uri> uris, boolean on) {
        int n = 0;
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_TRASHED, on ? 1 : 0);
        Bundle b = new Bundle();
        b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE);
        for (Uri u : uris) {
            try { n += Math.min(1, c.getContentResolver().update(u, v, b)); } catch (Exception ignored) {}
        }
        return n;
    }

    /** مسح نهائي. */
    static int erase(Context c, List<Uri> uris) {
        int n = 0;
        ContentResolver cr = c.getContentResolver();
        for (Uri u : uris) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    Bundle b = new Bundle();
                    b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE);
                    n += Math.min(1, cr.delete(u, b));
                    continue;
                }
                File f = file(c, u);
                if (f != null && (closed(f) || f.exists() && !f.delete())) continue;
                cr.delete(u, null, null);
                n++;
            } catch (Exception ignored) {}
        }
        return n;
    }

    static final class Binned {
        Media.Video video;
        long until; // بالثواني
    }

    static List<Binned> binned(Context c) {
        List<Binned> out = new ArrayList<>();
        if (!hasBin()) return out;
        Bundle b = new Bundle();
        b.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY);
        String[] p = {MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE,
                MediaStore.MediaColumns.DATE_EXPIRES, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT};
        try (Cursor q = c.getContentResolver().query(VIDEOS, p, b, null)) {
            while (q != null && q.moveToNext()) {
                Binned t = new Binned();
                Media.Video v = t.video = new Media.Video();
                v.id = q.getLong(0);
                v.uri = ContentUris.withAppendedId(VIDEOS, v.id);
                v.name = q.getString(1) == null ? L.t("فيديو") : q.getString(1).replaceFirst("^\\.trashed-\\d+-", "");
                v.duration = q.getLong(2);
                v.size = q.getLong(3);
                t.until = q.getLong(4);
                v.width = q.getInt(5);
                v.height = q.getInt(6);
                out.add(t);
            }
        } catch (Exception ignored) {}
        out.sort((x, y) -> Long.compare(y.until, x.until));
        return out;
    }
}
