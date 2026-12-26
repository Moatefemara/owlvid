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
                if (v.name == null) v.name = "فيديو";
                v.duration = cur.getLong(2);
                v.size = cur.getLong(3);
                v.folderId = cur.getString(4);
                v.folder = cur.getString(5);
                if (v.folder == null) v.folder = "الذاكرة الداخلية";
                if (v.folderId == null) v.folderId = v.folder;
                v.dateAdded = cur.getLong(6);
                v.width = cur.getInt(7);
                v.height = cur.getInt(8);
                if (v.size <= 0 && v.duration <= 0 && v.width <= 0) continue; // ملف لسه بيتنزل أو بايظ
                out.add(v);
            }
        } catch (SecurityException e) {
            // من غير إذن، القائمة هتفضل فاضية
        } finally {
            if (cur != null) cur.close();
        }
        return out;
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
        if (uri == null) return "فيديو";
        if ("file".equals(uri.getScheme())) {
            String last = uri.getLastPathSegment();
            return last != null ? last : "فيديو";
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
        return last != null ? last : "فيديو";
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
        if (finished || pos < 3000) e.remove("pos:" + uri);
        else e.putLong("pos:" + uri, pos);
        e.putString("last.uri", uri.toString());
        e.putString("last.name", name);
        e.putLong("last.pos", finished ? 0 : pos);
        e.putLong("last.dur", duration);
        e.apply();
    }

    static String lastUri(Context c) { return prefs(c).getString("last.uri", null); }
    static String lastName(Context c) { return prefs(c).getString("last.name", null); }
    static long lastPos(Context c) { return prefs(c).getLong("last.pos", 0); }
    static long lastDuration(Context c) { return prefs(c).getLong("last.dur", 0); }

    static int sortMode(Context c) { return prefs(c).getInt("sort", SORT_DATE); }
    static void setSortMode(Context c, int m) { prefs(c).edit().putInt("sort", m).apply(); }
    static float subtitleSize(Context c) { return prefs(c).getFloat("sub.size", 20f); }
    static void setSubtitleSize(Context c, float s) { prefs(c).edit().putFloat("sub.size", s).apply(); }


    // ---------- التكرار ----------

    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    static int repeatMode(Context c) { return prefs(c).getInt("repeat", REPEAT_OFF); }
    static void setRepeatMode(Context c, int m) { prefs(c).edit().putInt("repeat", m).apply(); }

    // ---------- التشغيل في الخلفية ----------

    static boolean bgAudio(Context c) { return prefs(c).getBoolean("bg.audio", true); }
    static void setBgAudio(Context c, boolean on) { prefs(c).edit().putBoolean("bg.audio", on).apply(); }

    // ---------- إعدادات الصوت والصورة ----------

    static final class AV {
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
                l.name = o.optString("name", "قايمة");
                JSONArray it = o.optJSONArray("items");
                if (it != null) {
                    for (int j = 0; j < it.length(); j++) {
                        JSONObject v = it.getJSONObject(j);
                        Video x = new Video();
                        x.id = v.optLong("id", -1);
                        x.uri = Uri.parse(v.optString("uri"));
                        x.name = v.optString("name", "فيديو");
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
                    final Bitmap b = make(app.getContentResolver(), v);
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
        private static Bitmap make(ContentResolver cr, Video v) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    return cr.loadThumbnail(v.uri, new Size(384, 216), null);
                }
                return MediaStore.Video.Thumbnails.getThumbnail(cr, v.id,
                        MediaStore.Video.Thumbnails.MINI_KIND, null);
            } catch (Throwable t) {
                return null;
            }
        }
    }
}
