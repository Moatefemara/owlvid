package com.owlvid.player;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Locale;

/** اللي بيتحفظ من الفيديو: مقطع، أو الصوت MP3، أو صورة. */
final class Clips {
    private Clips() {}

    private static final int REQ = 52;
    private static Runnable waiting;
    private static volatile boolean busy;

    private interface Work { int run(int out, Native.Job job); }

    // ---------- الإذن على أندرويد القديم ----------

    private static void allowed(Activity a, Runnable then) {
        if (Build.VERSION.SDK_INT < 29 && a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            waiting = then;
            a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ);
        } else then.run();
    }

    static void onPermission(Activity a, int code, int[] results) {
        if (code != REQ || waiting == null) return;
        Runnable w = waiting;
        waiting = null;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) w.run();
        else Toast.makeText(a, L.t("من غير إذن التخزين مش هقدر أحفظ الملف"), Toast.LENGTH_LONG).show();
    }

    // ---------- الأنواع ----------

    static void mp3(Activity a, Uri uri, String name) { mp3(a, uri, name, 0, 0); }

    static void mp3(Activity a, Uri uri, String name, long from, long to) {
        String n = (to > 0 ? L.t("مقطع من ") : "") + clean(name) + ".mp3";
        allowed(a, () -> run(a, uri, L.t("استخراج الصوت MP3"), L.t("بحوّل الصوت"), n, "audio/mpeg", (fd, job) -> {
            try (ParcelFileDescriptor in = Native.open(a, uri)) {
                return Native.mp3(in.getFd(), fd, from, to, job);
            } catch (Exception e) {
                return -1;
            }
        }, new String[]{"", L.t("الفيديو ده مش راضي يتفتح"), L.t("الفيديو ده مفيهوش صوت"), L.t("مش قادر أقرا صوت الفيديو ده"), L.t("ملف الصوت متكتبش، اتأكد إن فيه مساحة فاضية")}));
    }

    static void cut(Activity a, Uri uri, String name, long from, long to) {
        allowed(a, () -> {
            boolean mp4 = true;
            try (ParcelFileDescriptor in = Native.open(a, uri)) {
                mp4 = Native.cutIsMp4(in.getFd());
            } catch (Exception ignored) {}
            final boolean m = mp4;
            run(a, uri, L.t("حفظ المقطع"), L.t("بحفظ المقطع"), L.t("مقطع من ") + clean(name) + (m ? ".mp4" : ".mkv"), m ? "video/mp4" : "video/x-matroska", (fd, job) -> {
                try (ParcelFileDescriptor in = Native.open(a, uri)) {
                    return Native.cut(in.getFd(), fd, m, from, to, job);
                } catch (Exception e) {
                    return -1;
                }
            }, new String[]{"", L.t("الفيديو ده مش راضي يتقرا"), L.t("المقطع متكتبش، اتأكد إن فيه مساحة فاضية"), L.t("المكان ده مفيهوش صورة ولا صوت")});
        });
    }

    /** بيحفظ صورة PNG جاهزة في فولدر الصور. بتتنادى في الخلفية، وبترجّع مكانها أو null. */
    static Uri picture(Context c, File png, String video, long at) {
        String n = clean(video) + " " + stamp(at) + ".png";
        Target t = null;
        try {
            t = Target.make(c, n, "image/png");
            try (FileInputStream in = new FileInputStream(png); FileOutputStream out = new FileOutputStream(t.fd.getFileDescriptor())) {
                byte[] b = new byte[65536];
                for (int k; (k = in.read(b)) > 0; ) out.write(b, 0, k);
            }
            return t.done(c);
        } catch (Throwable e) {
            if (t != null) t.drop(c);
            return null;
        }
    }

    // ---------- الشغل وشاشته ----------

    private static void run(Activity a, Uri uri, String title, String doing, String file, String mime, Work work, String[] errors) {
        Context app = a.getApplicationContext();
        if (!Native.OK) {
            Toast.makeText(app, L.t("الميزة دي مش شغّالة على الموبايل ده"), Toast.LENGTH_LONG).show();
            return;
        }
        if (busy) {
            Toast.makeText(app, L.t("استنى اللي شغّال يخلص الأول"), Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        Handler main = new Handler(Looper.getMainLooper());
        boolean[] stop = {false}, hidden = {false};

        Sheet s = new Sheet(a, title);
        TextView label = s.note(doing + "…");
        ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(Sheet.tint(Ui.SILVER));
        bar.setProgressBackgroundTintList(Sheet.tint(Ui.LEAD_LIGHT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 24));
        lp.topMargin = Ui.dp(a, 8);
        s.body.addView(bar, lp);
        s.button(L.t("وقّف"), false, () -> { stop[0] = true; s.close(); });
        s.onClose(() -> hidden[0] = true);
        s.show();

        Thread t = new Thread(() -> {
            PowerManager.WakeLock wl = null;
            try {
                wl = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "owlvid:save");
                wl.acquire(3 * 60 * 60 * 1000L);
            } catch (Throwable ignored) {}
            int r = -100;
            Uri saved = null;
            Target out = null;
            try {
                out = Target.make(app, file, mime);
                r = work.run(out.fd.getFd(), new Native.Job() {
                    int last = -1;
                    @Override
                    boolean on(float f) {
                        int k = Math.round(f * 1000);
                        if (k != last) {
                            last = k;
                            main.post(() -> {
                                bar.setProgress(k);
                                label.setText(doing + "…  " + k / 10 + "%");
                            });
                        }
                        return !stop[0];
                    }
                });
                if (r == 0) saved = out.done(app); else out.drop(app);
            } catch (Throwable e) {
                if (out != null) out.drop(app);
            }
            if (wl != null && wl.isHeld()) wl.release();
            busy = false;
            final int code = r;
            final Uri u = saved;
            final String where = out == null ? "" : out.shown;
            main.post(() -> {
                if (stop[0]) {
                    Toast.makeText(app, L.t("وقفت، ومفيش حاجة اتحفظت"), Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean here = !hidden[0] && !a.isFinishing() && !a.isDestroyed();
                String msg = u != null ? L.t("اتحفظ، وهتلاقيه في موبايلك") : code < 0 && -code < errors.length ? errors[-code] : L.t("حصلت مشكلة والملف متحفظش");
                if (!here) {
                    Toast.makeText(app, msg, Toast.LENGTH_LONG).show();
                    return;
                }
                s.onClose(null);
                s.close();
                Sheet d = new Sheet(a, u != null ? L.t("تمام، اتحفظ") : L.t("متحفظش"));
                TextView p = d.note(u != null ? where : msg);
                if (u != null) {
                    p.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
                    d.button(L.t("ابعته لحد"), true, () -> { d.close(); share(a, u, mime); });
                    if (mime.startsWith("video")) d.button(L.t("افتحه"), false, () -> {
                        d.close();
                        Intent i = new Intent(a, PlayerActivity.class).setData(u).putExtra(PlayerActivity.EXTRA_NAME, file);
                        a.startActivity(i);
                    });
                }
                d.button(L.t("تمام"), u == null, d::close);
                d.show();
            });
        }, "owl save");
        t.start();
    }

    static void share(Activity a, Uri u, String mime) {
        if ("file".equals(u.getScheme())) {
            Toast.makeText(a, L.t("الملف في ") + u.getPath(), Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(android.content.ClipData.newRawUri("", u));
        try { a.startActivity(Intent.createChooser(i, null)); } catch (Exception ignored) {}
    }

    static String clean(String n) {
        if (n == null || n.isEmpty()) n = "OWLVID";
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 6) n = n.substring(0, dot);
        n = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (n.length() > 70) n = n.substring(0, 70).trim();
        return n.isEmpty() ? "OWLVID" : n;
    }

    static String stamp(long ms) {
        long s = ms / 1000;
        return String.format(Locale.US, "%02d-%02d-%02d", s / 3600, s / 60 % 60, s % 60);
    }

    /** الملف اللي بنكتب فيه، جوّه فولدر باسم OWLVID. */
    private static final class Target {
        ParcelFileDescriptor fd;
        Uri item;
        File file;
        String shown, mime;

        static Target make(Context c, String name, String mime) throws Exception {
            Target t = new Target();
            t.mime = mime;
            String root = mime.startsWith("audio") ? Environment.DIRECTORY_MUSIC : mime.startsWith("image") ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_MOVIES;
            if (Build.VERSION.SDK_INT >= 29) {
                Uri base = mime.startsWith("audio") ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : mime.startsWith("image") ? MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        : MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, root + "/OWLVID");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                t.item = c.getContentResolver().insert(base, v);
                if (t.item == null) throw new IllegalStateException("insert");
                t.fd = c.getContentResolver().openFileDescriptor(t.item, "rw");
                t.shown = root + "/OWLVID/" + name;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(root), "OWLVID");
                if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("mkdir");
                int dot = name.lastIndexOf('.');
                t.file = new File(dir, name);
                for (int k = 2; t.file.exists(); k++) t.file = new File(dir, name.substring(0, dot) + " (" + k + ")" + name.substring(dot));
                t.fd = ParcelFileDescriptor.open(t.file, ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
                t.shown = root + "/OWLVID/" + t.file.getName();
            }
            if (t.fd == null) { t.drop(c); throw new IllegalStateException("fd"); }
            return t;
        }

        Uri done(Context c) throws Exception {
            fd.close();
            if (item != null) {
                ContentResolver cr = c.getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(item, v, null, null);
                return item;
            }
            MediaScannerConnection.scanFile(c, new String[]{file.getAbsolutePath()}, new String[]{mime}, null);
            return Uri.fromFile(file);
        }

        void drop(Context c) {
            try { fd.close(); } catch (Exception ignored) {}
            try { if (item != null) c.getContentResolver().delete(item, null, null); } catch (Exception ignored) {}
            if (file != null) file.delete();
        }
    }
}
