package com.owlvid.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** شريط الوقت: فصول وعلامات ومقطع متحدد، ومعاينة صورة فوق الصباع. */
final class TimeBar extends View {
    interface Listener {
        void onScrubStart();
        void onScrub(long ms);
        void onScrubEnd(long ms);
        void onRange(long a, long b, boolean done);
    }

    Listener listener;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path tri = new Path();
    private final float d;
    private long duration, position, scrub = -1;
    private List<Media.Mark> marks = new ArrayList<>();
    private List<Engine.Chapter> chapters = new ArrayList<>();
    private boolean ranging;
    private long a = -1, b = -1;
    private int drag; // 0 المكان، 1 بداية المقطع، 2 نهايته
    private float grow; // الشريط بيتخن وهو ممسوك
    private long lastTick = -1;

    TimeBar(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setContentDescription(L.t("شريط الوقت"));
    }

    void setTimes(long pos, long dur) {
        if (pos == position && dur == duration) return;
        position = pos;
        duration = dur;
        invalidate();
    }

    void setMarks(List<Media.Mark> m, List<Engine.Chapter> c) {
        marks = m;
        chapters = c;
        invalidate();
    }

    void setRange(boolean on, long from, long to) {
        ranging = on;
        a = from;
        b = to;
        invalidate();
    }

    boolean scrubbing() { return scrub >= 0; }

    private float left() { return 12 * d; }
    private float right() { return getWidth() - 12 * d; }
    float xOf(long ms) { return duration <= 0 ? left() : left() + (right() - left()) * Math.max(0, Math.min(1, ms / (float) duration)); }
    private long msAt(float x) { return Math.round(Math.max(0, Math.min(1, (x - left()) / (right() - left()))) * (double) duration); }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (duration <= 0) return true;
        float x = e.getX();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                drag = 0;
                if (ranging && a >= 0 && b >= 0) {
                    float da = Math.abs(x - xOf(a)), db = Math.abs(x - xOf(b));
                    if (Math.min(da, db) < 26 * d) drag = da < db || (da == db && x < xOf(a)) ? 1 : 2;
                }
                lastTick = -1;
                if (listener != null) listener.onScrubStart();
                apply(x);
                break;
            case MotionEvent.ACTION_MOVE:
                apply(x);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                long at = scrub;
                scrub = -1;
                if (listener != null && at >= 0) {
                    if (drag != 0) listener.onRange(a, b, true);
                    listener.onScrubEnd(at);
                }
                invalidate();
                break;
        }
        return true;
    }

    private void apply(float x) {
        long ms = msAt(x);
        if (drag == 1) ms = a = Math.min(ms, b - 500);
        else if (drag == 2) ms = b = Math.max(ms, a + 500);
        else {
            // يمسك في العلامات والفصول القريبة
            for (Media.Mark m : marks) if (Math.abs(xOf(m.at) - x) < 6 * d) ms = snap(m.at);
            for (Engine.Chapter c : chapters) if (c.at > 0 && Math.abs(xOf(c.at) - x) < 4 * d) ms = snap(c.at);
        }
        scrub = Math.max(0, Math.min(duration, ms));
        if (listener != null) {
            if (drag != 0) listener.onRange(a, b, false);
            listener.onScrub(scrub);
        }
        invalidate();
    }

    private long snap(long at) {
        if (lastTick != at) Ui.tick(this, false);
        lastTick = at;
        return at;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean held = scrub >= 0;
        float want = held ? 1 : 0;
        if (Math.abs(want - grow) > .02f) { grow += (want - grow) * .3f; postInvalidateOnAnimation(); } else grow = want;
        float cy = getHeight() / 2f, half = (1.6f + grow * 1.2f) * d;
        long shown = held && drag == 0 ? scrub : position;
        float x = xOf(shown);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x55A5ABB2);
        bar(c, left(), right(), cy, half);
        p.setColor(Ui.SILVER);
        bar(c, left(), x, cy, half);
        if (ranging && a >= 0) {
            float xa = xOf(a), xb = b >= 0 ? xOf(b) : x;
            p.setColor(0x40FFFFFF);
            r.set(xa, cy - 11 * d, xb, cy + 11 * d);
            c.drawRoundRect(r, 3 * d, 3 * d, p);
            p.setColor(0xFFFFFFFF);
            c.drawRect(xa, cy - 11 * d, xb, cy - 9.4f * d, p);
            c.drawRect(xa, cy + 9.4f * d, xb, cy + 11 * d, p);
            handle(c, xa, cy);
            if (b >= 0) handle(c, xb, cy);
        }
        p.setColor(Ui.BG);
        for (Engine.Chapter k : chapters) if (k.at > 0) {
            float q = xOf(k.at);
            c.drawRect(q - 1 * d, cy - half - .5f * d, q + 1 * d, cy + half + .5f * d, p);
        }
        for (Media.Mark m : marks) {
            float q = xOf(m.at);
            p.setColor(m.at <= shown ? 0xFFFFFFFF : Ui.GREY);
            tri.rewind();
            tri.moveTo(q, cy - half - 1.5f * d);
            tri.lineTo(q - 4 * d, cy - half - 8.5f * d);
            tri.lineTo(q + 4 * d, cy - half - 8.5f * d);
            tri.close();
            c.drawPath(tri, p);
        }
        // المقبض: سهم العلامة نفسها
        float g = (6.5f + grow * 2.5f) * d;
        tri.rewind();
        tri.moveTo(x + g, cy);
        tri.lineTo(x - g * .8f, cy - g);
        tri.lineTo(x - g * .8f, cy + g);
        tri.close();
        p.setColor(0xFFFFFFFF);
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(2.4f * d);
        c.drawPath(tri, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.BG);
        c.drawCircle(x - g * .18f, cy, g * .34f, p);
    }

    private void handle(Canvas c, float x, float cy) {
        p.setColor(0xFFFFFFFF);
        r.set(x - 4.5f * d, cy - 13 * d, x + 4.5f * d, cy + 13 * d);
        c.drawRoundRect(r, 3.5f * d, 3.5f * d, p);
        p.setColor(Ui.LEAD);
        c.drawRect(x - .8f * d, cy - 5 * d, x + .8f * d, cy + 5 * d, p);
    }

    private void bar(Canvas c, float x0, float x1, float cy, float half) {
        r.set(x0, cy - half, Math.max(x0, x1), cy + half);
        c.drawRoundRect(r, half, half, p);
    }

    // ---------- المعاينة ----------

    /** بتجيب الصور في الخلفية، وآخر مكان مطلوب بس هو اللي بيتجاب. */
    static final class Frames {
        interface Out { void on(long at, Bitmap b); }

        private final Context ctx;
        private final Handler main = new Handler(Looper.getMainLooper());
        private HandlerThread thread;
        private Handler work;
        private Native.Grabber grab;
        private volatile Uri uri;
        private Uri opened;
        private volatile long want = -1;
        private final Out out;

        Frames(Context c, Out o) { ctx = c.getApplicationContext(); out = o; }

        void open(Uri u) { uri = u; want = -1; }

        void ask(long ms) {
            if (!Native.OK || uri == null) return;
            if (thread == null) {
                thread = new HandlerThread("owl frames", android.os.Process.THREAD_PRIORITY_BACKGROUND);
                thread.start();
                work = new Handler(thread.getLooper());
            }
            want = ms;
            work.removeCallbacks(job);
            work.post(job);
        }

        private final Runnable job = new Runnable() {
            @Override
            public void run() {
                final Uri u = uri;
                final long at = want;
                if (u == null || at < 0) return;
                if (!u.equals(opened)) {
                    if (grab != null) grab.close();
                    grab = Native.Grabber.open(ctx, u);
                    opened = u;
                }
                if (grab == null) return;
                final Bitmap b = grab.at(at, 400, 300);
                if (b != null) main.post(() -> { if (u.equals(uri) && want >= 0) out.on(at, b); });
            }
        };

        void idle() { want = -1; }

        void close() {
            uri = null;
            want = -1;
            if (thread == null) return;
            work.post(() -> { if (grab != null) grab.close(); grab = null; opened = null; });
            thread.quitSafely();
            thread = null;
            work = null;
        }
    }
}
