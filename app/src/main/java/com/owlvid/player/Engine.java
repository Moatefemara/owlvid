package com.owlvid.player;

import android.net.Uri;
import android.view.Surface;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** اللي المشغّل محتاجه من أي محرّك. الأساسي mpv، ومحرّك الموبايل موجود احتياطي. */
abstract class Engine {
    interface Listener {
        void onReady();
        void onSize(int w, int h);
        void onEnded();
        void onError();
        void onBuffering(boolean on);
        void onTracks();
        void onState();
    }

    static final class Track {
        int id;
        String label, extra;
        boolean selected, second, external;
    }

    static final class Chapter {
        long at;
        String title;
    }

    /** شكل الصورة على الشاشة. */
    static final class View {
        int aspect;
        float zoom = 1f, panX, panY; // التحريك كنسبة من حجم الصورة المعروضة
        int rotate;
    }

    Listener listener;

    abstract void open(Uri uri, long at, boolean play);
    abstract void close();
    abstract void surface(Surface s, int w, int h);
    abstract void play();
    abstract void pause();
    abstract boolean ready();
    abstract boolean playing();
    abstract long position();
    abstract long duration();
    abstract void seek(long ms, boolean exact);
    abstract void speed(float s);
    abstract void audio(Media.AV av, float gain);
    abstract void picture(Media.AV av);
    /** بيرجّع false لو المحرّك بيسيب مقاس الصورة للشاشة نفسها. */
    abstract boolean view(View v);

    List<Track> audios() { return Collections.emptyList(); }
    List<Track> subs() { return Collections.emptyList(); }
    List<Chapter> chapters() { return new ArrayList<>(); }
    void pickAudio(int id) {}
    void pickSub(int id) {}
    void pickSecondSub(int id) {}
    boolean addSub(String path) { return false; }
    /** المحرّك بيرسم الترجمة بنفسه؟ */
    boolean drawsSubs() { return false; }
    void subStyle(float scale, int pos, boolean box, boolean visible) {}
    void secondSubTop(int percent) {}
    void subDelay(long ms) {}
    void audioDelay(long ms) {}
    void loop(long a, long b) {}
    void step(int dir) {}
    String decoder() { return ""; }
    /** صورة من اللي معروض دلوقتي في الملف ده. بتتنادى في الخلفية. */
    boolean snapshot(java.io.File out) { return false; }

}
