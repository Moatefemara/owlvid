package com.owlvid.player;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** كل حاجة ليها علاقة بالفيديوهات: القراءة من الجهاز، المجلدات، الصور المصغرة، ومكان الاستكمال. */
final class Media {
    private Media() {}

    static final class Video {
        long id;
        Uri uri;
        String name;
        String folder;
        String folderId;
        long duration;
        long size;
        long dateAdded;
        int width, height;
        String path;
    }

    static final class Folder {
        String id;
        String name;
        final List<Video> videos = new ArrayList<>();
        long totalSize;
        long latest;
    }

    static final int SORT_DATE = 0, SORT_NAME = 1, SORT_SIZE = 2, SORT_DURATION = 3;

    // ---------- قراءة الفيديوهات ----------

    static List<Video> query(Context c) {
        List<Video> out = new ArrayList<>();
        Uri base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.BUCKET_ID,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.DATA,
        };
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(base, proj, null, null,
                    MediaStore.Video.Media.DATE_ADDED + " DESC");
            if (cur == null) return out;
            while (cur.moveToNext()) {
                Video v = new Video();
                v.id = cur.getLong(0);
                v.uri = ContentUris.withAppendedId(base, v.id);
                v.name = cur.getString(1);
                if (v.name == null) v.name = L.t("فيديو");
                v.duration = cur.getLong(2);
                v.size = cur.getLong(3);
                v.folderId = cur.getString(4);
                v.folder = cur.getString(5);
                if (v.folder == null) v.folder = L.t("الذاكرة الداخلية");
                if (v.folderId == null) v.folderId = v.folder;
                v.dateAdded = cur.getLong(6);
                v.width = cur.getInt(7);
                v.height = cur.getInt(8);
                v.path = cur.getString(9);
                if (v.size <= 0 && v.duration <= 0 && v.width <= 0) continue; // ملف لسه بيتنزل أو بايظ
                if (v.duration <= 0 && v.name.toLowerCase(Locale.ROOT).endsWith(".ts") && !videoTs(c, v.uri)) continue; // ملف كود مش فيديو
                out.add(v);
            }
        } catch (SecurityException e) {
            // من غير إذن، القائمة هتفضل فاضية
        } finally {
            if (cur != null) cur.close();
        }
        return out;
    }

    private static boolean videoTs(Context c, Uri u) {
        try (java.io.InputStream in = c.getContentResolver().openInputStream(u)) {
            byte[] b = new byte[400];
            int n = in == null ? 0 : in.read(b);
            return n > 192 && (b[0] == 0x47 && b[188] == 0x47 || b[4] == 0x47 && b[196] == 0x47);
        } catch (Exception e) {
            return false;
        }
    }

    static List<Folder> folders(List<Video> all) {
        Map<String, Folder> map = new LinkedHashMap<>();
        for (Video v : all) {
            Folder f = map.get(v.folderId);
            if (f == null) {
                f = new Folder();
                f.id = v.folderId;
                f.name = v.folder;
                map.put(v.folderId, f);
            }
            f.videos.add(v);
            f.totalSize += v.size;
            f.latest = Math.max(f.latest, v.dateAdded);
        }
        List<Folder> list = new ArrayList<>(map.values());
        Collections.sort(list, new Comparator<Folder>() {
            @Override
            public int compare(Folder a, Folder b) {
                return Long.compare(b.latest, a.latest);
            }
        });
        return list;
    }

    static void sort(List<Video> list, final int mode) {
        Collections.sort(list, new Comparator<Video>() {
            @Override
            public int compare(Video a, Video b) {
                switch (mode) {
                    case SORT_NAME: return a.name.toLowerCase(Locale.ROOT).compareTo(b.name.toLowerCase(Locale.ROOT));
                    case SORT_SIZE: return Long.compare(b.size, a.size);
                    case SORT_DURATION: return Long.compare(b.duration, a.duration);
                    default: return Long.compare(b.dateAdded, a.dateAdded);
                }
            }
        });
    }

    /** اسم الملف لما يتفتح من برنامج تاني (مدير ملفات مثلاً). */
    static String displayName(Context c, Uri uri) {
        if (uri == null) return L.t("فيديو");
        if ("file".equals(uri.getScheme())) {
            String last = uri.getLastPathSegment();
            return last != null ? last : L.t("فيديو");
        }
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                String n = cur.getString(0);
                if (n != null) return n;
            }
        } catch (Exception ignored) {
        } finally {
            if (cur != null) cur.close();
        }
        String last = uri.getLastPathSegment();
        return last != null ? last : L.t("فيديو");
    }

    // ---------- قائمة التشغيل الحالية (التالي/السابق) ----------

    static final class Playlist {
        static List<Video> items = new ArrayList<>();
    }

    // ---------- الاستكمال من آخر مكان ----------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("owlvid", Context.MODE_PRIVATE);
    }

    static long position(Context c, Uri uri) {
        return prefs(c).getLong("pos:" + uri, 0);
    }

    static float progress(Context c, Video v) {
        long p = position(c, v.uri);
        if (p <= 0 || v.duration <= 0) return 0;
        return Math.min(1f, p / (float) v.duration);
    }

    static void savePosition(Context c, Uri uri, String name, long pos, long duration) {
        if (uri == null) return;
        SharedPreferences.Editor e = prefs(c).edit();
        boolean finished = duration > 0 && pos > duration - 4000;
        if (duration > 60000 && pos > duration * 0.92f) e.putBoolean("seen:" + uri, true);
        else if (finished) e.putBoolean("seen:" + uri, true);
        if (finished || pos < 3000) e.remove("pos:" + uri);
        else e.putLong("pos:" + uri, pos).putLong("when:" + uri, System.currentTimeMillis());
        e.putString("last.uri", uri.toString());
        e.putString("last.name", name);
        e.putLong("last.pos", finished || pos < 3000 ? 0 : pos);
        e.putLong("last.dur", duration);
        e.apply();
    }

    /** اتشاف لآخره قبل كده. */
    static boolean seen(Context c, Uri uri) { return prefs(c).getBoolean("seen:" + uri, false); }

    static void setSeen(Context c, Uri uri, boolean on) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (on) e.putBoolean("seen:" + uri, true).remove("pos:" + uri);
        else e.remove("seen:" + uri);
        e.apply();
    }

    /** اللي لسه مخلصش، وآخر واحد اتفتح في الأول. */
    static List<Video> unfinished(final Context c, List<Video> all) {
        final SharedPreferences p = prefs(c);
        final String last = lastUri(c);
        List<Video> out = new ArrayList<>();
        boolean found = false;
        for (Video v : all) {
            if (p.getLong("pos:" + v.uri, 0) <= 0) continue;
            boolean l = v.uri.toString().equals(last);
            if (!l && !p.contains("when:" + v.uri)) continue;
            found |= l;
            out.add(v);
        }
        final Map<Video, Long> when = new java.util.IdentityHashMap<>();
        for (Video v : out) when.put(v, v.uri.toString().equals(last) ? Long.MAX_VALUE : p.getLong("when:" + v.uri, 0));
        Collections.sort(out, (a, b) -> Long.compare(when.get(b), when.get(a)));
        if (!found && last != null && lastPos(c) > 0) {
            Video v = new Video(); // فيديو اتفتح من تطبيق تاني
            v.id = -last.hashCode() - 1L;
            v.uri = Uri.parse(last);
            v.name = lastName(c) == null ? L.t("فيديو") : lastName(c);
            v.duration = lastDuration(c);
            out.add(0, v);
        }
        return out.size() > 12 ? new ArrayList<>(out.subList(0, 12)) : out;
    }

    static void forgetPosition(Context c, Uri uri) {
        SharedPreferences.Editor e = prefs(c).edit().remove("pos:" + uri).remove("when:" + uri);
        if (uri.toString().equals(lastUri(c))) e.putLong("last.pos", 0);
        e.apply();
    }

    static String lastUri(Context c) { return prefs(c).getString("last.uri", null); }
    static String lastName(Context c) { return prefs(c).getString("last.name", null); }
    static long lastPos(Context c) { return prefs(c).getLong("last.pos", 0); }
    static long lastDuration(Context c) { return prefs(c).getLong("last.dur", 0); }

    static String lang(Context c) { return prefs(c).getString("lang", "ar"); }
    static void setLang(Context c, String s) { prefs(c).edit().putString("lang", s).apply(); }
    static boolean resume(Context c) { return prefs(c).getBoolean("resume", true); }
    static void setResume(Context c, boolean on) { prefs(c).edit().putBoolean("resume", on).apply(); }
    static final String[] SORT_NAMES = {"الأحدث", "الاسم", "الحجم", "المدة"};
    static int sortMode(Context c) { return prefs(c).getInt("sort", SORT_DATE); }
    static void setSortMode(Context c, int m) { prefs(c).edit().putInt("sort", m).apply(); }
    static float subtitleSize(Context c) { return prefs(c).getFloat("sub.size", 20f); }
    static void setSubtitleSize(Context c, float s) { prefs(c).edit().putFloat("sub.size", s).apply(); }


    // ---------- لما الملف نفسه يتغيّر ----------

    private static final String[] KEYS = {"pos:", "when:", "seen:", "marks:", "subfile:", "broke:"};

    /** المكان والعلامات وقوايم التشغيل بيمشوا ورا الفيديو لاسمه أو مكانه الجديد. */
    static void follow(Context c, FileJobs.Moved m) {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor e = p.edit();
        Map<String, ?> had = p.getAll();
        if (!m.from.equals(m.to)) for (String k : KEYS) {
            Object v = had.get(k + m.from);
            if (v == null) continue;
            if (v instanceof Long) e.putLong(k + m.to, (Long) v);
            else if (v instanceof Boolean) e.putBoolean(k + m.to, (Boolean) v);
            else e.putString(k + m.to, String.valueOf(v));
            e.remove(k + m.from);
        }
        for (Map.Entry<String, String> b : m.beside.entrySet()) {
            String was = Uri.fromFile(new java.io.File(b.getKey())).toString();
            if (was.equals(had.get("subfile:" + m.from))) e.putString("subfile:" + m.to, Uri.fromFile(new java.io.File(b.getValue())).toString());
        }
        if (m.from.toString().equals(lastUri(c))) e.putString("last.uri", m.to.toString()).putString("last.name", m.name);
        e.commit();
        List<UserList> l = lists(c);
        boolean any = false;
        for (UserList u : l) for (Video v : u.items) if (m.from.equals(v.uri)) {
            v.uri = m.to;
            v.name = m.name;
            if (m.folder != null) v.folder = m.folder;
            try { v.id = ContentUris.parseId(m.to); } catch (Exception ignored) {}
            any = true;
        }
        if (any) saveLists(c, l);
    }

    /** الممسوح بيتشال من القوايم، ومكانه بيتحفظ عشان لو رجع من السلة. */
    static void leaveLists(Context c, Uri uri) {
        List<UserList> l = lists(c);
        JSONArray places = new JSONArray();
        try {
            for (UserList u : l) for (int i = u.items.size() - 1; i >= 0; i--) if (uri.equals(u.items.get(i).uri)) {
                Video v = u.items.remove(i);
                places.put(new JSONObject().put("l", u.id).put("i", i).put("n", v.name).put("f", v.folder).put("d", v.duration).put("s", v.size)
                        .put("a", v.dateAdded).put("w", v.width).put("h", v.height));
            }
        } catch (Exception ignored) {}
        if (places.length() == 0) return;
        prefs(c).edit().putString("was:" + uri, places.toString()).commit();
        saveLists(c, l);
    }

    static void backToLists(Context c, Uri uri) {
        String s = prefs(c).getString("was:" + uri, null);
        if (s == null) return;
        List<UserList> l = lists(c);
        try {
            JSONArray places = new JSONArray(s);
            for (int k = places.length() - 1; k >= 0; k--) {
                JSONObject o = places.getJSONObject(k);
                for (UserList u : l) if (u.id == o.getLong("l")) {
                    Video v = new Video();
                    v.uri = uri;
                    v.id = ContentUris.parseId(uri);
                    v.name = o.optString("n", L.t("فيديو"));
                    v.folder = v.folderId = o.optString("f");
                    v.duration = o.optLong("d");
                    v.size = o.optLong("s");
                    v.dateAdded = o.optLong("a");
                    v.width = o.optInt("w");
                    v.height = o.optInt("h");
                    u.items.add(Math.min(o.getInt("i"), u.items.size()), v);
                }
            }
        } catch (Exception ignored) {}
        prefs(c).edit().remove("was:" + uri).commit();
        saveLists(c, l);
    }

    /** مسح نهائي: كل اللي محفوظ عن الفيديو بيروح معاه. */
    static void forget(Context c, Uri uri) {
        SharedPreferences.Editor e = prefs(c).edit().remove("was:" + uri);
        for (String k : KEYS) e.remove(k + uri);
        e.commit();
    }

    /** اللي كان آخر فيديو اتفتح ميفضلش في «كمّل المشاهدة» وهو ممسوح. */
    static void notLast(Context c, Uri uri) {
        if (uri.toString().equals(lastUri(c))) prefs(c).edit().putLong("last.pos", 0).commit();
    }

    static String part(Context c) { return prefs(c).getString("part", null); }
    static void setPart(Context c, String path) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (path == null) e.remove("part"); else e.putString("part", path);
        e.commit();
    }

    // ---------- شكل الترجمة ----------

    static int subPos(Context c) { return prefs(c).getInt("sub.pos", 100); }
    static boolean subBox(Context c) { return prefs(c).getBoolean("sub.box", false); }
    static void setSubStyle(Context c, float size, int pos, boolean box) {
        prefs(c).edit().putFloat("sub.size", size).putInt("sub.pos", pos).putBoolean("sub.box", box).apply();
    }

    static Uri subFile(Context c, Uri video) {
        String s = prefs(c).getString("subfile:" + video, null);
        return s == null ? null : Uri.parse(s);
    }
    static void setSubFile(Context c, Uri video, Uri sub) { prefs(c).edit().putString("subfile:" + video, String.valueOf(sub)).apply(); }

    // ---------- المحرّك ----------

    /** بترجّع true لو الموضوع اتكرر، يعني العيب في الجهاز مش في الفيديو. */
    static boolean stuck(Context c) {
        int n = prefs(c).getInt("hw.stuck", 0) + 1;
        prefs(c).edit().putInt("hw.stuck", n).apply();
        return n > 1;
    }

    /** 0 تلقائي، 1 بالمعالج، 2 محرّك الموبايل. */
    static final String[] ENGINE_NAMES = {"تلقائي", "بالمعالج", "محرّك الموبايل"};
    static final String[] ENGINE_NOTES = {"الأنسب لأغلب الفيديوهات، وأوفر للبطارية", "جرّبها لو الصورة بتقطّع أو ألوانها غلط", "بيشغّل الصيغ اللي الموبايل بيدعمها بس"};
    static int engineMode(Context c) { return systemEngine(c) ? 2 : hardware(c) ? 0 : 1; }
    static void setEngineMode(Context c, int k) {
        setSystemEngine(c, k == 2);
        if (k == 2) return;
        setHardware(c, k == 0);
        MpvEngine.hardware(k == 0);
    }
    static boolean hardware(Context c) { return prefs(c).getBoolean("hw", true); }
    static void setHardware(Context c, boolean on) { prefs(c).edit().putBoolean("hw", on).apply(); }
    static boolean systemEngine(Context c) { return prefs(c).getBoolean("engine.system", false); }
    static void setSystemEngine(Context c, boolean on) { prefs(c).edit().putBoolean("engine.system", on).apply(); }

    /** لو التطبيق وقف فجأة وهو بيفتح فيديو، الفيديو ده يتفتح المرة الجاية بمحرّك الموبايل. */
    static void opening(Context c, Uri uri) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (uri == null) e.remove("opening"); else e.putString("opening", uri.toString());
        e.commit();
    }

    static boolean brokeOn(Context c, Uri uri) {
        String u = uri.toString();
        if (u.equals(prefs(c).getString("opening", null))) {
            prefs(c).edit().putBoolean("broke:" + u, true).remove("opening").commit();
        }
        return prefs(c).getBoolean("broke:" + u, false);
    }

    // ---------- العلامات ----------

    static final class Mark {
        long at;
        String name;
    }

    static List<Mark> marks(Context c, Uri uri) {
        List<Mark> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("marks:" + uri, "[]"));
            for (int i = 0; i < a.length(); i++) {
                Mark m = new Mark();
                m.at = a.getJSONObject(i).getLong("t");
                m.name = a.getJSONObject(i).optString("n", "");
                out.add(m);
            }
        } catch (Exception ignored) {}
        return out;
    }

    static void saveMarks(Context c, Uri uri, List<Mark> marks) {
        Collections.sort(marks, (a, b) -> Long.compare(a.at, b.at));
        JSONArray a = new JSONArray();
        try {
            for (Mark m : marks) a.put(new JSONObject().put("t", m.at).put("n", m.name));
        } catch (Exception ignored) {}
        if (marks.isEmpty()) prefs(c).edit().remove("marks:" + uri).apply();
        else prefs(c).edit().putString("marks:" + uri, a.toString()).apply();
    }

    // ---------- شكل المكتبة ----------

    static boolean grid(Context c) { return prefs(c).getBoolean("grid", false); }
    static void setGrid(Context c, boolean on) { prefs(c).edit().putBoolean("grid", on).apply(); }
    static boolean nextCard(Context c) { return prefs(c).getBoolean("auto.next", true); }
    static void setNextCard(Context c, boolean on) { prefs(c).edit().putBoolean("auto.next", on).apply(); }
    static int lastTab(Context c) { return prefs(c).getInt("tab", 0); }
    static void setLastTab(Context c, int t) { prefs(c).edit().putInt("tab", t).apply(); }

    // ---------- التكرار ----------

    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    static int repeatMode(Context c) { return prefs(c).getInt("repeat", REPEAT_OFF); }
    static void setRepeatMode(Context c, int m) { prefs(c).edit().putInt("repeat", m).apply(); }

    // ---------- التشغيل في الخلفية ----------

    static boolean bgAudio(Context c) { return prefs(c).getBoolean("bg.audio", true); }
    static void setBgAudio(Context c, boolean on) { prefs(c).edit().putBoolean("bg.audio", on).apply(); }

    // ---------- إعدادات الصوت والصورة ----------

    /** نفس ترتيب أوضاع أندرويد، عشان اللي مختار وضع من قبل كده يفضل عليه. كل وضع 10 درجات من 31 لـ 16000 هرتز. */
    static final String[] EQ_NAMES = {"عادي", "كلاسيك", "رقص", "مسطّح", "فولك", "ميتال", "هيب هوب", "جاز", "بوب", "روك", "كلام أوضح", "أفلام"};
    static final float[][] EQ = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {5, 4, 3, 2, -1, -1, 0, 2, 3, 4}, {6, 5, 2, 0, 0, -2, -1, 1, 3, 4}, {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {3, 3, 1, 0, 0, 0, 0, 2, 2, -1}, {4, 3, 0, 3, 6, 5, 3, 2, 3, 3}, {5, 5, 3, 1, -1, -1, 1, 0, 2, 3}, {4, 3, 1, 2, -2, -2, 0, 1, 3, 4},
            {-1, 0, 2, 4, 5, 4, 2, 0, -1, -2}, {5, 4, 3, 1, -1, -1, 1, 3, 4, 5}, {-4, -3, -1, 0, 2, 4, 5, 4, 1, -1}, {5, 4, 2, 0, -1, 1, 3, 3, 2, 2}};

    static final class AV {
        boolean night;          // صوت الليل
        int eqPreset = -1;      // -1 = من غير معادل
        int boost = 0;          // تعلية الصوت 0..100
        int balance = 0;        // -100 (شمال) .. 100 (يمين)
        int bass = 0;           // تقوية البيس 0..100
        int brightness = 0;     // -100..100
        int contrast = 0;       // -100..100
        int saturation = 0;     // -100..100
        boolean mirror = false;

        boolean pictureDefault() {
            return brightness == 0 && contrast == 0 && saturation == 0;
        }

        boolean untouched() {
            return pictureDefault() && !night && !mirror && eqPreset < 1 && boost == 0 && balance == 0 && bass == 0;
        }

        void reset() {
            night = mirror = false;
            eqPreset = -1;
            boost = balance = bass = brightness = contrast = saturation = 0;
        }
    }

    static AV av(Context c) {
        SharedPreferences p = prefs(c);
        AV a = new AV();
        a.eqPreset = p.getInt("av.eq", -1);
        a.boost = p.getInt("av.boost", 0);
        a.balance = p.getInt("av.balance", 0);
        a.bass = p.getInt("av.bass", 0);
        a.brightness = p.getInt("av.bright", 0);
        a.contrast = p.getInt("av.contrast", 0);
        a.saturation = p.getInt("av.sat", 0);
        a.mirror = p.getBoolean("av.mirror", false);
        a.night = p.getBoolean("av.night", false);
        if (a.eqPreset >= EQ.length) a.eqPreset = -1;
        return a;
    }

    static void saveAv(Context c, AV a) {
        prefs(c).edit()
                .putInt("av.eq", a.eqPreset)
                .putInt("av.boost", a.boost)
                .putInt("av.balance", a.balance)
                .putInt("av.bass", a.bass)
                .putInt("av.bright", a.brightness)
                .putInt("av.contrast", a.contrast)
                .putInt("av.sat", a.saturation)
                .putBoolean("av.mirror", a.mirror)
                .putBoolean("av.night", a.night)
                .apply();
    }

    // ---------- قوايم التشغيل اللي بيعملها المستخدم ----------

    static final class UserList {
        long id;
        String name;
        final List<Video> items = new ArrayList<>();
    }

    static List<UserList> lists(Context c) {
        List<UserList> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(c).getString("lists", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                UserList l = new UserList();
                l.id = o.optLong("id");
                l.name = o.optString("name", L.t("قايمة"));
                JSONArray it = o.optJSONArray("items");
                if (it != null) {
                    for (int j = 0; j < it.length(); j++) {
                        JSONObject v = it.getJSONObject(j);
                        Video x = new Video();
                        x.id = v.optLong("id", -1);
                        x.uri = Uri.parse(v.optString("uri"));
                        x.name = v.optString("name", L.t("فيديو"));
                        x.folder = v.optString("folder", "");
                        x.folderId = x.folder;
                        x.duration = v.optLong("dur");
                        x.size = v.optLong("size");
                        x.dateAdded = v.optLong("date");
                        x.width = v.optInt("w");
                        x.height = v.optInt("h");
                        l.items.add(x);
                    }
                }
                out.add(l);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void saveLists(Context c, List<UserList> lists) {
        try {
            JSONArray arr = new JSONArray();
            for (UserList l : lists) {
                JSONObject o = new JSONObject();
                o.put("id", l.id);
                o.put("name", l.name);
                JSONArray it = new JSONArray();
                for (Video v : l.items) {
                    JSONObject x = new JSONObject();
                    x.put("id", v.id);
                    x.put("uri", String.valueOf(v.uri));
                    x.put("name", v.name);
                    x.put("folder", v.folder == null ? "" : v.folder);
                    x.put("dur", v.duration);
                    x.put("size", v.size);
                    x.put("date", v.dateAdded);
                    x.put("w", v.width);
                    x.put("h", v.height);
                    it.put(x);
                }
                o.put("items", it);
                arr.put(o);
            }
            prefs(c).edit().putString("lists", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static UserList newList(List<UserList> lists, String name) {
        UserList l = new UserList();
        l.id = System.currentTimeMillis();
        l.name = name;
        lists.add(l);
        return l;
    }

    static boolean contains(UserList l, Video v) {
        String u = String.valueOf(v.uri);
        for (Video x : l.items) if (u.equals(String.valueOf(x.uri))) return true;
        return false;
    }

    // ---------- الصور المصغرة ----------

    static final class Thumbs {
        private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
        private static final Handler MAIN = new Handler(Looper.getMainLooper());
        private static final LruCache<Long, Bitmap> CACHE =
                new LruCache<Long, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 8)) {
                    @Override
                    protected int sizeOf(Long key, Bitmap value) {
                        return value.getByteCount();
                    }
                };

        static void load(final Context ctx, final Video v, final ImageView target) {
            target.setTag(v.id);
            Bitmap cached = CACHE.get(v.id);
            if (cached != null) {
                target.setImageBitmap(cached);
                return;
            }
            target.setImageDrawable(null);
            final Context app = ctx.getApplicationContext();
            POOL.execute(new Runnable() {
                @Override
                public void run() {
                    final Bitmap b = make(app, v);
                    if (b == null) return;
                    CACHE.put(v.id, b);
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            Object tag = target.getTag();
                            if (tag instanceof Long && (Long) tag == v.id) target.setImageBitmap(b);
                        }
                    });
                }
            });
        }

        @SuppressWarnings("deprecation")
        private static Bitmap make(Context app, Video v) {
            ContentResolver cr = app.getContentResolver();
            Bitmap b = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) b = cr.loadThumbnail(v.uri, new Size(384, 216), null);
                else b = MediaStore.Video.Thumbnails.getThumbnail(cr, v.id, MediaStore.Video.Thumbnails.MINI_KIND, null);
            } catch (Throwable ignored) {}
            if (b != null && b.getWidth() > 1) return b;
            // الموبايل مش عارف الصيغة دي: ناخد الصورة بنفسنا
            Native.Grabber g = Native.Grabber.open(app, v.uri);
            if (g == null) return null;
            try {
                if (v.duration <= 0) v.duration = g.duration;
                if (v.width <= 0) { v.width = g.shownW(); v.height = g.shownH(); }
                b = g.at(Math.min(g.duration / 10, 60000), 480, 270);
                return b != null ? b : g.at(0, 480, 270);
            } catch (Throwable e) {
                return null;
            } finally {
                g.close();
            }
        }

        static Bitmap cached(Video v) { return CACHE.get(v.id); }
    }
}
