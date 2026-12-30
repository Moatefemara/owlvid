package com.owlvid.player;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.animation.DecelerateInterpolator;

/** زرار التشغيل: كمرتين بيعملوا سهم، ولما الفيديو يشتغل بيبقوا علامة الإيقاف. */
final class PlayIcon extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float from = 0, to = 0;
    private long start;
    private final DecelerateInterpolator ease = new DecelerateInterpolator(1.8f);

    PlayIcon(int color) { fill.setColor(color); }

    void setPlaying(boolean playing, boolean smooth) {
        float want = playing ? 1 : 0;
        if (want == to) return;
        from = smooth ? now() : want;
        to = want;
        start = SystemClock.uptimeMillis();
        invalidateSelf();
    }

    boolean playing() { return to == 1; }

    private float now() {
        float t = Math.min(1, (SystemClock.uptimeMillis() - start) / 260f);
        return from + (to - from) * ease.getInterpolation(t);
    }

    // نصّين: من سهم مقسوم بالطول لعمودين
    private static final float[] PLAY_L = {5.5f, 3.2f, 12.6f, 7.1f, 12.6f, 16.9f, 5.5f, 20.8f};
    private static final float[] PLAY_R = {12.5f, 7.05f, 21.5f, 12, 21.5f, 12, 12.5f, 16.95f};
    private static final float[] PAUSE_L = {5.6f, 4, 10, 4, 10, 20, 5.6f, 20};
    private static final float[] PAUSE_R = {14, 4, 18.4f, 4, 18.4f, 20, 14, 20};

    @Override
    public void draw(Canvas c) {
        float k = now(), s = Math.min(getBounds().width(), getBounds().height()) / 24f;
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(s, s);
        half(c, PLAY_L, PAUSE_L, k);
        half(c, PLAY_R, PAUSE_R, k);
        c.restore();
        if (k != to) invalidateSelf();
    }

    private void half(Canvas c, float[] a, float[] b, float k) {
        path.rewind();
        for (int i = 0; i < 8; i += 2) {
            float x = a[i] + (b[i] - a[i]) * k, y = a[i + 1] + (b[i + 1] - a[i + 1]) * k;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, fill);
    }

    @Override public void setAlpha(int a) { fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
