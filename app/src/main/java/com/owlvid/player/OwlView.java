package com.owlvid.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** البومة بتاعة OWLVID مرسومة بالكود (نفس شكل الأيقونة)، وبترمش لما نطلب. */
final class OwlView extends View {
    private static final int BODY = 0xFF555A62, WING = 0xFF3E4248, FACE = 0xFF6E737B,
            EYE = 0xFFE9EBEE, PUPIL = 0xFF0E0F11, BEAK = 0xFF9AA0A6;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private ValueAnimator anim;
    private float blink = 0f;      // 0 مفتوحة، 1 مقفولة
    private float look = 0f;       // -1 شمال، 1 يمين
    private boolean showPlay = true;

    OwlView(Context c) {
        super(c);
    }

    void setShowPlay(boolean show) {
        showPlay = show;
        invalidate();
    }

    /** ترمش كل كام ثانية وتبص يمين وشمال، مناسبة لشاشات التحميل والفراغ. */
    void setAlive(boolean alive) {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        blink = 0;
        look = 0;
        if (alive) {
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(4200);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator a) {
                    float t = (float) a.getAnimatedValue();
                    // رمشة سريعة حوالين 0.45، ونظرة خفيفة يمين وشمال
                    float d = Math.abs(t - 0.45f);
                    blink = d < 0.035f ? 1f - d / 0.035f : 0f;
                    look = (float) Math.sin(t * Math.PI * 2) * 0.9f;
                    invalidate();
                }
            });
            if (isAttachedToWindow()) anim.start();
        }
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (anim != null && !anim.isStarted()) anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float s = Math.min(w, h) / 100f;
        int save = c.save();
        c.translate(getPaddingLeft() + (w - 100 * s) / 2f, getPaddingTop() + (h - 100 * s) / 2f);
        c.scale(s, s);

        p.setColor(BODY);
        tri(c, 22, 34, 27, 10, 42, 26);
        tri(c, 78, 34, 73, 10, 58, 26);
        p.setColor(WING);
        r.set(12, 48, 34, 88); c.drawOval(r, p);
        r.set(66, 48, 88, 88); c.drawOval(r, p);
        p.setColor(BODY);
        r.set(18, 20, 82, 94); c.drawOval(r, p);
        p.setColor(FACE);
        c.drawCircle(37, 46, 17, p);
        c.drawCircle(63, 46, 17, p);

        eye(c, 37, 46, 38 + look * 2.2f);
        eye(c, 63, 46, 62 + look * 2.2f);

        p.setColor(BEAK);
        tri(c, 45, 58, 55, 58, 50, 67);
        if (showPlay) tri(c, 44, 71, 44, 86, 57.5f, 78.5f);
        c.restoreToCount(save);
    }

    private void eye(Canvas c, float cx, float cy, float px) {
        p.setColor(EYE);
        c.drawCircle(cx, cy, 11.5f, p);
        if (blink < 0.95f) {
            p.setColor(PUPIL);
            c.drawCircle(px, cy + 1, 6.2f, p);
            p.setColor(EYE);
            c.drawCircle(px + 2.3f, cy - 1.8f, 2.1f, p);
        }
        if (blink > 0f) {
            // الجفن نازل من فوق
            p.setColor(FACE);
            int save = c.save();
            path.reset();
            path.addCircle(cx, cy, 11.8f, Path.Direction.CW);
            c.clipPath(path);
            c.drawRect(cx - 12, cy - 12, cx + 12, cy - 12 + 24 * blink, p);
            c.restoreToCount(save);
        }
    }

    private void tri(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3) {
        path.reset();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
        c.drawPath(path, p);
    }
}
