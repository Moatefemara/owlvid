package com.owlvid.player;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Surface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** المحرّك الأساسي. نسخة واحدة عايشة طول ما التطبيق شغّال، وكل فيديو بيتفتح فيها. */
final class MpvEngine extends Engine implements Native.Events {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Boolean made;

    private final Context ctx;
    private boolean loading, ready, paused = true, ended, opened, attached;
    private long seekTarget = -1, seekUntil;
    private int serial;
    private String af = "", shader = "";
    private int shaderNo;
    private List<Track> audios = new ArrayList<>(), subs = new ArrayList<>();
    private List<Chapter> chapters = new ArrayList<>();
    private String hw = "";

    /** بيرجّع null لو المحرّك مش هيشتغل على الجهاز ده. */
    static MpvEngine make(Context c) {
        if (!Native.OK) return null;
        if (made == null) made = start(c.getApplicationContext());
        return made ? new MpvEngine(c.getApplicationContext()) : null;
    }

    private MpvEngine(Context c) {
        ctx = c;
        Native.events = this;
    }

    private static boolean start(Context c) {
        File fonts = new File(c.getFilesDir(), "fonts");
        copyFont(c, fonts, "plex_medium.ttf");
        copyFont(c, fonts, "plex_semibold.ttf");
        try {
            return Native.create(new String[]{
                    "config", "no", "terminal", "no", "idle", "yes", "keep-open", "yes", "force-window", "no",
                    "vo", "null", "gpu-context", "android", "opengl-es", "yes", "profile", "fast",
                    "hwdec", Media.hardware(c) ? "mediacodec,mediacodec-copy" : "no",
                    "hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
                    "ao", "audiotrack,opensles", "audio-set-media-role", "yes", "audio-fallback-to-null", "yes",
                    "osc", "no", "osd-level", "0", "osd-bar", "no", "input-default-bindings", "no", "input-vo-keyboard", "no",
                    "load-scripts", "no", "ytdl", "no", "audio-display", "no", "hr-seek", "yes", "volume-max", "100",
                    "demuxer-max-bytes", "48MiB", "demuxer-max-back-bytes", "24MiB",
                    "save-position-on-quit", "no", "sub-auto", "no", "slang", "ar,ara,arabic",
                    "sub-fonts-dir", fonts.getAbsolutePath(), "sub-font-provider", "none", "sub-font", "IBM Plex Sans Arabic Medm",
                    "sub-font-size", "46", "sub-border-size", "2.6", "sub-shadow-offset", "0.6", "sub-shadow-color", "#A0000000",
                    "sub-margin-y", "30", "secondary-sub-ass-override", "strip",
                    "screenshot-format", "png", "tone-mapping", "auto"});
        } catch (Throwable t) {
            return false;
        }
    }

    private static void copyFont(Context c, File dir, String name) {
        File f = new File(dir, name);
        if (f.length() > 0) return;
        dir.mkdirs();
        try (InputStream in = c.getAssets().open("fonts/" + name); FileOutputStream out = new FileOutputStream(f)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        } catch (Exception ignored) {}
    }

    // ---------- الفتح والقفل ----------

    @Override
    void open(Uri uri, long at, boolean play) {
        serial++;
        loading = true;
        opened = true;
        ready = ended = false;
        seekTarget = -1;
        audios = new ArrayList<>();
        subs = new ArrayList<>();
        chapters = new ArrayList<>();
        Native.events = this;
        String url;
        try {
            url = "fdclose://" + Native.open(ctx, uri).detachFd();
        } catch (Throwable t) {
            loading = false;
            MAIN.post(() -> { if (listener != null) listener.onError(); });
            return;
        }
        Native.clearTime(at / 1000.0);
        Native.set("start", at > 0 ? sec(at) : "none");
        Native.set("ab-loop-a", "no");
        Native.set("ab-loop-b", "no");
        Native.set("sub-delay", "0");
        Native.set("audio-delay", "0");
        Native.set("secondary-sid", "no");
        Native.set("sid", "auto");
        Native.set("aid", "auto");
        paused = !play;
        Native.set("pause", play ? "no" : "yes");
        Native.set("vid", attached ? "auto" : "no");
        Native.run(false, "loadfile", url, "replace");
    }

    @Override
    void close() {
        serial++;
        opened = loading = ready = false;
        paused = true;
        Native.run(false, "stop");
    }

    @Override
    void surface(Surface s, int w, int h) {
        if (s == null) {
            if (!attached) return;
            attached = false;
            Native.set("vid", "no");
            Native.detach();
        } else if (!attached) {
            attached = true;
            Native.attach(s, w, h);
            if (opened) Native.set("vid", "auto");
        } else {
            Native.set("android-surface-size", w + "x" + h);
            // والفيديو واقف مفيش كادر جديد ييجي لوحده، فبنطلب رسمة على المقاس الجديد
            for (int ms : new int[]{40, 160, 420}) MAIN.postDelayed(() -> { if (attached && opened && paused) Native.run(false, "show-text", " ", "1"); }, ms);
        }
    }

    // ---------- الأحداث ----------

    @Override
    public void event(int id, int arg) {
        final int now = serial;
        MAIN.post(() -> {
            if (now != serial || !opened) return;
            if (id == Native.FILE_LOADED) {
                ready = true;
                if (listener != null) listener.onReady();
                watch(now, 6000, true);
            } else if (id == Native.RESTART) {
                loading = false;
                seekTarget = -1;
                if (listener != null) listener.onBuffering(false);
            } else if (id == Native.END_FILE && arg != 0) {
                loading = ready = false;
                if (listener != null) listener.onError();
            }
        });
    }

    /**
     * فك الصورة بكارت الموبايل ممكن يقف على بعض الأجهزة من غير ما يقول إن فيه مشكلة، والشاشة بتفضل سودا.
     * لو أول صورة مجتش في وقتها، بنكمّل بالمعالج، ولو برضه مجتش يبقى محرّك الموبايل.
     */
    private void watch(int now, int ms, boolean first) {
        MAIN.postDelayed(() -> {
            if (now != serial || !opened || !loading || !attached) return;
            if (first && Media.hardware(ctx)) {
                if (Media.stuck(ctx)) Media.setHardware(ctx, false);
                hardware(false);
                watch(now, 6000, false);
            } else if (listener != null) {
                loading = ready = false;
                listener.onError();
            }
        }, ms);
    }

    @Override
    public void prop(String name, String v) {
        final int now = serial;
        MAIN.post(() -> {
            if (now != serial || !opened || Native.events != this) return;
            onProp(name, v);
        });
    }

    private void onProp(String name, String v) {
        switch (name) {
            case "pause":
                boolean p = "yes".equals(v);
                if (p != paused || p) {
                    paused = p;
                    if (listener != null) listener.onState();
                }
                break;
            case "eof-reached":
                boolean e = "yes".equals(v);
                if (e && !ended && ready) {
                    ended = true;
                    if (listener != null) listener.onEnded();
                } else if (!e) ended = false;
                break;
            case "paused-for-cache":
                if (listener != null && ready) listener.onBuffering("yes".equals(v));
                break;
            case "video-out-params":
                try {
                    JSONObject o = new JSONObject(v);
                    int w = o.optInt("dw"), h = o.optInt("dh");
                    if (o.optInt("rotate") % 180 != 0) { int t = w; w = h; h = t; }
                    if (w > 0 && h > 0 && listener != null) listener.onSize(w, h);
                } catch (Exception ignored) {}
                break;
            case "track-list":
                tracks(v);
                break;
            case "chapter-list":
                chapters = new ArrayList<>();
                try {
                    JSONArray a = new JSONArray(v);
                    for (int i = 0; i < a.length(); i++) {
                        Chapter c = new Chapter();
                        c.at = Math.round(a.getJSONObject(i).optDouble("time") * 1000);
                        c.title = a.getJSONObject(i).optString("title", "");
                        if (c.title.isEmpty()) c.title = L.t("فصل ") + (i + 1);
                        chapters.add(c);
                    }
                } catch (Exception ignored) {}
                if (listener != null) listener.onTracks();
                break;
            case "hwdec-current":
                hw = v == null ? "" : v;
                break;
        }
    }

    private static final Map<String, String> LANG = new HashMap<>();
    static {
        String[] s = {"ar ara arabic", "عربي", "en eng english", "إنجليزي", "fr fre fra", "فرنساوي", "de ger deu", "ألماني", "es spa", "إسباني",
                "it ita", "إيطالي", "tr tur", "تركي", "ja jpn", "ياباني", "ko kor", "كوري", "zh chi zho", "صيني", "ru rus", "روسي", "hi hin", "هندي",
                "fa per fas", "فارسي", "ur urd", "أردو", "pt por", "برتغالي", "nl dut nld", "هولندي", "pl pol", "بولندي", "sv swe", "سويدي", "el gre ell", "يوناني", "id ind", "إندونيسي"};
        for (int i = 0; i < s.length; i += 2) for (String k : s[i].split(" ")) LANG.put(k, s[i + 1]);
    }

    private void tracks(String v) {
        List<Track> au = new ArrayList<>(), su = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(v);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String type = o.optString("type");
                boolean sub = "sub".equals(type);
                if (!sub && !"audio".equals(type)) continue;
                List<Track> out = sub ? su : au;
                Track t = new Track();
                t.id = o.optInt("id");
                t.external = o.optBoolean("external");
                t.selected = o.optBoolean("selected") && o.optInt("main-selection", 0) == 0;
                t.second = o.optBoolean("selected") && o.optInt("main-selection", 0) == 1;
                String code = o.optString("lang", ""), lang = L.t(LANG.get(code.split("-")[0].toLowerCase(Locale.ROOT))), title = o.optString("title", "");
                t.label = lang != null ? lang : !title.isEmpty() ? title : code;
                t.extra = lang != null ? title : "";
                if (t.label.isEmpty()) t.label = (sub ? L.t("ترجمة ") : L.t("صوت ")) + (out.size() + 1);
                if (!sub && t.extra.isEmpty()) {
                    int ch = o.optInt("demux-channel-count");
                    t.extra = ch == 1 ? L.t("مونو") : ch == 2 ? L.t("ستيريو") : ch == 6 ? "5.1" : ch == 8 ? "7.1" : "";
                }
                out.add(t);
            }
        } catch (Exception ignored) {}
        audios = au;
        subs = su;
        if (listener != null) listener.onTracks();
    }

    // ---------- التشغيل ----------

    private static String sec(long ms) { return String.format(Locale.US, "%.3f", ms / 1000.0); }

    @Override
    void play() {
        paused = false;
        Native.set("pause", "no");
        if (listener != null) listener.onState();
    }

    @Override
    void pause() {
        paused = true;
        Native.set("pause", "yes");
        if (listener != null) listener.onState();
    }

    @Override boolean ready() { return ready; }
    @Override boolean playing() { return opened && ready && !paused && !ended; }

    @Override
    long position() {
        if (seekTarget >= 0) {
            if (SystemClock.uptimeMillis() < seekUntil) return seekTarget;
            seekTarget = -1;
        }
        return Math.max(0, Math.round(Native.position() * 1000));
    }

    @Override long duration() { return ready ? Math.max(0, Math.round(Native.duration() * 1000)) : 0; }

    @Override
    void seek(long ms, boolean exact) {
        ended = false;
        seekTarget = ms;
        seekUntil = SystemClock.uptimeMillis() + 1500;
        Native.run(false, "seek", sec(ms), exact ? "absolute+exact" : "absolute+keyframes");
    }

    @Override void speed(float s) { Native.set("speed", String.format(Locale.US, "%.2f", s)); }
    @Override void step(int dir) { paused = true; Native.run(false, dir > 0 ? "frame-step" : "frame-back-step"); if (listener != null) listener.onState(); }
    @Override String decoder() { return hw; }

    @Override
    void loop(long a, long b) {
        Native.set("ab-loop-a", a < 0 ? "no" : sec(a));
        Native.set("ab-loop-b", b < 0 ? "no" : sec(b));
    }

    @Override
    boolean snapshot(File out) {
        return Native.run(true, "screenshot-to-file", out.getAbsolutePath(), "video") >= 0 && out.length() > 0;
    }

    // ---------- المسارات والترجمة ----------

    @Override List<Track> audios() { return audios; }
    @Override List<Track> subs() { return subs; }
    @Override List<Chapter> chapters() { return chapters; }
    @Override void pickAudio(int id) { Native.set("aid", String.valueOf(id)); }
    @Override void pickSub(int id) { Native.set("sid", id > 0 ? String.valueOf(id) : "no"); }

    @Override void pickSecondSub(int id) { Native.set("secondary-sid", id > 0 ? String.valueOf(id) : "no"); }
    @Override boolean drawsSubs() { return true; }

    /** بتستنى لحد ما الملف يتقرا، فبتتنادى في الخلفية. */
    @Override boolean addSub(String path) { return Native.run(true, "sub-add", path, "select") >= 0; }

    @Override
    void subStyle(float scale, int pos, boolean box, boolean visible) {
        Native.set("sub-scale", String.format(Locale.US, "%.2f", scale));
        Native.set("sub-pos", String.valueOf(pos));
        Native.set("sub-visibility", visible ? "yes" : "no");
        Native.set("secondary-sub-visibility", visible ? "yes" : "no");
        Native.set("sub-border-style", box ? "background-box" : "outline-and-shadow");
        Native.set("sub-back-color", box ? "#B0000000" : "#00000000");
        Native.set("sub-border-size", box ? "0" : "2.6");
        Native.set("sub-shadow-offset", box ? "8" : "0.6");
    }

    /** نهاية الترجمة التانية من فوق، بالمية من الشاشة. 0 يعني لازقة فوق. */
    @Override void liftSecond(int pos) { Native.set("secondary-sub-pos", String.valueOf(pos)); }
    @Override void subDelay(long ms) { Native.set("sub-delay", sec(ms)); Native.set("secondary-sub-delay", sec(ms)); }
    @Override void audioDelay(long ms) { Native.set("audio-delay", sec(ms)); }

    // ---------- الصوت والصورة ----------

    private static final int[] BANDS = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};

    @Override
    void audio(Media.AV av, float gain) {
        List<String> f = new ArrayList<>();
        // صوت الليل: يقرّب الصوت العالي من الواطي، ويطلّع الكلام
        if (av.night) f.add("bass=g=-5:f=110,equalizer=f=2600:t=o:w=2:g=4,acompressor=threshold=0.05:ratio=7:attack=12:release=350:makeup=5");
        if (av.eqPreset > 0 && av.eqPreset < Media.EQ.length)
            for (int i = 0; i < 10; i++) {
                float g = Media.EQ[av.eqPreset][i];
                if (g != 0) f.add(String.format(Locale.US, "equalizer=f=%d:t=o:w=1:g=%.1f", BANDS[i], g));
            }
        if (av.bass > 0) f.add(String.format(Locale.US, "bass=g=%.1f:f=95:w=0.6", av.bass * 0.12f));
        if (av.balance != 0) f.add(String.format(Locale.US, "aformat=channel_layouts=stereo,pan=stereo|c0=%.2f*c0|c1=%.2f*c1",
                av.balance > 0 ? 1 - av.balance / 100f : 1f, av.balance < 0 ? 1 + av.balance / 100f : 1f));
        if (av.boost > 0) f.add(String.format(Locale.US, "volume=%.1fdB", av.boost * 0.15f));
        if (!f.isEmpty()) f.add("alimiter=limit=0.95:level=false");
        StringBuilder s = new StringBuilder();
        for (String x : f) s.append(s.length() > 0 ? "," : "").append(x);
        String want = s.length() == 0 ? "" : "lavfi=[" + s + "]";
        if (!want.equals(af)) Native.set("af", af = want);
        Native.set("volume", String.valueOf(Math.round(100 * Math.max(0, Math.min(1, gain)))));
    }

    /** الألوان والمراية بيتعملوا على كارت الشاشة من غير ما الترجمة تتأثر. */
    @Override
    void picture(Media.AV av) {
        String s = "";
        if (av.mirror || !av.pictureDefault()) {
            float sat = 1f + av.saturation / 100f, con = 1f + av.contrast / 100f, bri = av.brightness / 100f * 0.47f;
            s = String.format(Locale.US, "//!HOOK MAIN\n//!BIND HOOKED\n//!DESC owl picture\nvec4 hook() {\n    vec2 p = HOOKED_pos;\n%s"
                            + "    vec4 c = HOOKED_tex(p);\n    float y = dot(c.rgb, vec3(0.213, 0.715, 0.072));\n"
                            + "    c.rgb = mix(vec3(y), c.rgb, %.3f);\n    c.rgb = clamp((c.rgb - 0.5) * %.3f + 0.5 + %.3f, 0.0, 1.0);\n    return c;\n}\n",
                    av.mirror ? "    p.x = 1.0 - p.x;\n" : "", sat, con, bri);
        }
        if (s.equals(shader)) return;
        shader = s;
        if (s.isEmpty()) {
            Native.set("glsl-shaders", "");
            return;
        }
        File f = new File(ctx.getCacheDir(), "owl" + (shaderNo = (shaderNo + 1) % 8) + ".glsl");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(s.getBytes("UTF-8"));
        } catch (Exception e) {
            return;
        }
        Native.set("glsl-shaders", f.getAbsolutePath());
    }

    @Override
    boolean view(View v) {
        Native.set("keepaspect", v.aspect == PlayerActivity.STRETCH ? "no" : "yes");
        Native.set("panscan", v.aspect == PlayerActivity.FILL ? "1" : "0");
        Native.set("video-aspect-override", v.aspect == PlayerActivity.R16_9 ? "16:9" : v.aspect == PlayerActivity.R4_3 ? "4:3" : "no");
        Native.set("video-unscaled", v.aspect == PlayerActivity.ORIGINAL ? "yes" : "no");
        Native.set("video-zoom", String.format(Locale.US, "%.4f", Math.log(v.zoom) / Math.log(2)));
        Native.set("video-pan-x", String.format(Locale.US, "%.4f", v.panX));
        Native.set("video-pan-y", String.format(Locale.US, "%.4f", v.panY));
        Native.set("video-rotate", String.valueOf(v.rotate));
        return true;
    }

    static void hardware(boolean on) {
        if (made != null && made) Native.set("hwdec", on ? "mediacodec,mediacodec-copy" : "no");
    }
}
