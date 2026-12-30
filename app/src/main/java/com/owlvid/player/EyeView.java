package com.owlvid.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/** العلامة نفسها وهي عايشة: الكمرتين بيفتحوا ويقفلوا زي الجفون، والبرج بيلف، والبؤبؤ بيبص على صباعك. */
final class EyeView extends View {
    // مقاسات الرسمة الأصلية
    private static final float W = 417, H = 402, TIP = 417, MID = 201, EX = 165, EY = 201, ER = 142;
    private static final float SHUT = 18.8f; // زاوية الكمرة لحد ما توصل للنص

    private static Bitmap[] parts;
    private static final int UP = 0, DOWN = 1, POST = 2, STEEL = 3, RIM = 4, PUPIL = 5;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF(0, 0, W, H);
    private final Path inside = new Path();
    private float open = 1f, openTo = 1f, openV, spin, spinV, lookX, lookY, wantX, wantY;
    private boolean alive, follow, attached;
    private long last, nextBlink, nextLook, blinkAt;

    EyeView(Context c) {
        super(c);
        dark.setColor(0xFF08090A);
        load(c);
        setContentDescription(null);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static void load(Context c) {
        if (parts != null) return;
        int[] id = {R.drawable.eye_up, R.drawable.eye_down, R.drawable.eye_post, R.drawable.eye_steel, R.drawable.eye_rim, R.drawable.eye_pupil};
        Bitmap[] b = new Bitmap[id.length];
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        for (int i = 0; i < id.length; i++) b[i] = BitmapFactory.decodeResource(c.getResources(), id[i], o);
        parts = b;
    }

    /** ترمش وتبص حواليها ويلف البرج، لشاشات الانتظار والفراغ. */
    void setAlive(boolean on) {
        if (alive == on) return;
        alive = on;
        nextBlink = SystemClock.uptimeMillis() + 900;
        nextLook = SystemClock.uptimeMillis() + 500;
        if (!on) { wantX = wantY = 0; }
        kick();
    }

    /** البؤبؤ يمشي ورا الصباع لما يلمسها. */
    void setFollow(boolean on) { follow = on; }

    void setOpen(float to, boolean smooth) {
        openTo = to;
        if (!smooth) { open = to; openV = 0; }
        kick();
    }

    float openness() { return open; }

    void setLook(float x, float y) {
        wantX = Math.max(-1, Math.min(1, x));
        wantY = Math.max(-1, Math.min(1, y));
        kick();
    }

    /** تبص ناحية نقطة على الشاشة. */
    void lookAt(float screenX, float screenY) {
        int[] l = new int[2];
        getLocationOnScreen(l);
        float dx = screenX - (l[0] + getWidth() * EX / W), dy = screenY - (l[1] + getHeight() / 2f);
        float d = (float) Math.hypot(dx, dy), k = d == 0 ? 0 : Math.min(1, d / (getWidth() * .9f)) / d;
        nextLook = SystemClock.uptimeMillis() + 1600;
        setLook(dx * k, dy * k);
    }

    void push(float speed) { spinV += speed; kick(); }

    void blink() { blinkAt = SystemClock.uptimeMillis(); kick(); }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!follow) return super.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) blink();
        if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            setLook(0, 0);
            push(260);
        } else lookAt(e.getRawX(), e.getRawY());
        return true;
    }

    private void kick() {
        if (last == 0) last = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); attached = true; last = 0; kick(); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); attached = false; }

    private boolean move() {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? .016f : Math.min(.05f, (now - last) / 1000f);
        last = now;
        if (alive) {
            if (now > nextBlink) {
                blinkAt = now;
                nextBlink = now + 2200 + (long) (Math.random() * 2600);
            }
            if (now > nextLook) {
                boolean home = Math.random() < .4;
                wantX = home ? 0 : (float) (Math.random() * 1.8 - .9);
                wantY = home ? 0 : (float) (Math.random() * 1.2 - .6);
                nextLook = now + 900 + (long) (Math.random() * 1500);
            }
            spinV += (26 - spinV) * Math.min(1, dt * 2);
        } else spinV *= (float) Math.exp(-dt * 2.2);
        spin = (spin + spinV * dt) % 360;
        lookX += (wantX - lookX) * Math.min(1, dt * 11);
        lookY += (wantY - lookY) * Math.min(1, dt * 11);
        // زنبرك خفيف للفتح والقفل
        openV += ((openTo - open) * 190 - openV * 19) * dt;
        open += openV * dt;
        boolean still = Math.abs(openTo - open) < .002f && Math.abs(openV) < .01f;
        if (still) { open = openTo; openV = 0; }
        return alive || !still || Math.abs(spinV) > 1 || Math.abs(wantX - lookX) + Math.abs(wantY - lookY) > .01f || now - blinkAt < 320;
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean more = ValueAnimator.areAnimatorsEnabled() && move();
        if (!ValueAnimator.areAnimatorsEnabled()) { open = openTo; lookX = wantX; lookY = wantY; }
        float o = Math.max(0, open);
        long since = SystemClock.uptimeMillis() - blinkAt;
        if (blinkAt > 0 && since < 300) o *= Math.abs(since - 130) / 170f > 1 ? 1 : (float) Math.pow(Math.abs(since - 130) / 170f, 1.4);
        float w = getWidth() - getPaddingLeft() - getPaddingRight(), h = getHeight() - getPaddingTop() - getPaddingBottom();
        float s = Math.min(w / W, h / H);
        c.save();
        c.translate(getPaddingLeft() + (w - W * s) / 2, getPaddingTop() + (h - H * s) / 2);
        c.scale(s, s);
        float a = SHUT * (1 - o);
        // اللي باين بين الكمرتين
        double t = Math.toRadians(SHUT - a);
        float gap = (float) (Math.tan(t) * (TIP + 4)) + (o > .02f ? 2 : 0);
        if (o > .02f) {
            inside.rewind();
            inside.moveTo(TIP, MID - 2);
            inside.lineTo(0, MID - gap);
            inside.lineTo(0, MID + gap);
            inside.lineTo(TIP, MID + 2);
            inside.close();
            c.save();
            c.clipPath(inside);
            c.drawPath(inside, dark);
            c.drawBitmap(parts[POST], null, box, p);
            c.save();
            c.rotate(spin, EX, EY);
            c.drawBitmap(parts[STEEL], null, box, p);
            c.restore();
            c.drawBitmap(parts[RIM], null, box, p);
            c.save();
            c.translate(lookX * 34, lookY * 34);
            c.drawBitmap(parts[PUPIL], null, box, p);
            c.restore();
            c.restore();
        }
        c.save();
        c.rotate(a, TIP, MID);
        c.drawBitmap(parts[DOWN], null, box, p);
        c.restore();
        c.save();
        c.rotate(-a, TIP, MID);
        c.drawBitmap(parts[UP], null, box, p);
        c.restore();
        c.restore();
        if (more && attached && isShown()) postInvalidateOnAnimation();
        else last = 0;
    }

    @Override
    protected void onVisibilityChanged(View v, int vis) {
        super.onVisibilityChanged(v, vis);
        if (vis == VISIBLE) kick();
    }
}
