package com.owlvid.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.Surface;

import java.io.File;
import java.nio.charset.StandardCharsets;

/** المحرّك والأدوات المكتوبة بـ C: التشغيل بـ mpv، والصور من الفيديو، وقص المقاطع، و MP3. */
final class Native {
    private Native() {}

    static final boolean OK;

    static {
        boolean ok = false;
        try {
            for (String l : new String[]{"avutil", "swresample", "swscale", "avcodec", "avformat", "avfilter", "mpv", "owl"})
                System.loadLibrary(l);
            ok = true;
        } catch (Throwable ignored) {
            // الجهاز ده مش هيقدر يشغّل المحرّك الجديد، فالتطبيق هيشتغل بمحرّك الموبايل
        }
        OK = ok;
    }

    // ---------- المحرّك ----------

    static final int START_FILE = 6, END_FILE = 7, FILE_LOADED = 8, RESTART = 21;

    interface Events {
        void event(int id, int arg);
        void prop(String name, String value);
    }

    static volatile Events events;

    static native boolean create(String[] options);
    static native int command(byte[][] args, boolean wait);
    static native int set(String name, byte[] value);
    static native byte[] get(String name);
    static native double position();
    static native double duration();
    static native void clearTime(double at);
    static native void attach(Surface s, int w, int h);
    static native void detach();
    static native String error(int code);

    // بيتنادوا من C
    static void onEvent(int id, int arg) {
        Events e = events;
        if (e != null) e.event(id, arg);
    }

    static void onProp(String name, byte[] value) {
        Events e = events;
        if (e != null) e.prop(name, value == null ? null : new String(value, StandardCharsets.UTF_8));
    }

    static void set(String name, String value) {
        set(name, value.getBytes(StandardCharsets.UTF_8));
    }

    static int run(boolean wait, String... args) {
        byte[][] b = new byte[args.length][];
        for (int i = 0; i < args.length; i++) b[i] = args[i].getBytes(StandardCharsets.UTF_8);
        return command(b, wait);
    }

    // ---------- الأدوات ----------

    /** بيتنادى وصل لفين (من 0 لـ 1)، ولو رجّع false الشغل بيقف. */
    abstract static class Job {
        abstract boolean on(float f);
        @SuppressWarnings("unused") // من C
        final boolean tick(float f) { return on(Math.max(0, Math.min(1, f))); }
    }

    static native long grabOpen(int fd);
    static native void grabClose(long h);
    static native long[] grabInfo(long h);
    static native boolean grabAt(long h, long ms, Bitmap out);
    static native boolean cutIsMp4(int fd);
    static native int cut(int in, int out, boolean mp4, long from, long to, Job job);
    static native int mp3(int in, int out, long from, long to, Job job);

    static ParcelFileDescriptor open(Context c, Uri u) throws Exception {
        if ("file".equals(u.getScheme()) || u.getScheme() == null)
            return ParcelFileDescriptor.open(new File(u.getPath()), ParcelFileDescriptor.MODE_READ_ONLY);
        ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(u, "r");
        if (p == null) throw new java.io.FileNotFoundException(String.valueOf(u));
        return p;
    }

    /** فيديو مفتوح بناخد منه صور. كل حاجة هنا بتتنادى من خيط واحد في الخلفية. */
    static final class Grabber {
        private long h;
        private ParcelFileDescriptor fd;
        long duration;
        int w, height, rot;
        boolean picture, sound;

        static Grabber open(Context c, Uri u) {
            if (!OK) return null;
            Grabber g = new Grabber();
            try {
                g.fd = Native.open(c, u);
                g.h = grabOpen(g.fd.getFd());
            } catch (Throwable t) {
                g.close();
                return null;
            }
            if (g.h == 0) {
                g.close();
                return null;
            }
            long[] i = grabInfo(g.h);
            g.duration = i[0];
            g.w = (int) i[1];
            g.height = (int) i[2];
            g.rot = (int) i[3];
            g.picture = i[4] != 0;
            g.sound = i[5] != 0;
            return g;
        }

        /** العرض والطول زي ما بيبانوا بعد الدوران. */
        int shownW() { return rot % 180 == 0 ? w : height; }
        int shownH() { return rot % 180 == 0 ? height : w; }

        Bitmap at(long ms, int maxW, int maxH) {
            if (h == 0 || !picture || w <= 0 || height <= 0) return null;
            if (rot % 180 != 0) { int t = maxW; maxW = maxH; maxH = t; }
            float k = Math.min(1f, Math.min(maxW / (float) w, maxH / (float) height));
            Bitmap b = Bitmap.createBitmap(Math.max(2, Math.round(w * k)), Math.max(2, Math.round(height * k)), Bitmap.Config.ARGB_8888);
            if (!grabAt(h, ms, b)) return null;
            if (rot == 0) return b;
            Matrix m = new Matrix();
            m.postRotate(rot);
            return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }

        void close() {
            if (h != 0) grabClose(h);
            h = 0;
            try { if (fd != null) fd.close(); } catch (Exception ignored) {}
            fd = null;
        }
    }
}
