package com.owlvid.player;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.LayoutDirection;

/** أيقونات التطبيق مرسومة بالكود (مفيش ملفات صور ولا مكتبات) على مربع 24×24. */
final class GlyphDrawable extends Drawable {
    static final int BACK = 1, PLAY = 2, PAUSE = 3, NEXT = 4, PREV = 5, LOCK = 6, UNLOCK = 7,
            SPEED = 8, SUBTITLES = 9, ASPECT = 10, ROTATE = 11, PIP = 12, SEARCH = 13, SORT = 14,
            FOLDER = 15, CLOSE = 16, REWIND = 17, FORWARD = 18, BRIGHTNESS = 19, VOLUME = 20,
            CHECK = 21, MORE = 22, REPLAY = 23, NIGHT = 24, VIDEO = 25, SEEK = 26, ZOOM = 27,
            REPEAT = 28, REPEAT_ONE = 29, PLAYLIST = 30, ADD = 31, TUNE = 32, INFO = 33, UP = 34,
            DOWN = 35, DELETE = 36, REPEAT_OFF = 37, HEADPHONES = 38, SAVE = 39, MARK = 40, CUT = 41,
            CAMERA = 42, TIMER = 43, GRID = 44, ROWS = 45, SERIES = 46, STEP_BACK = 47, STEP_NEXT = 48,
            VOICE = 49, FLIP = 50, ENGINE = 51, EDGE_A = 52, EDGE_B = 53, TWO_SUBS = 54, SEEN = 55, SHARE = 56,
            RENAME = 57, MOVE = 58, COPY = 59, SELECT = 60, FILES = 61;

    private final int glyph;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();

    GlyphDrawable(int glyph, int color) {
        this.glyph = glyph;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeWidth(2f);
        stroke.setColor(color);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        text.setColor(color);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        text.setTextSize(6.5f);
    }

    /** سهم الرجوع بيبص ناحية بداية الواجهة. Drawable الأصلي بيتجاهل setAutoMirrored، فلازم نرد هنا. */
    @Override
    public boolean isAutoMirrored() { return glyph == BACK; }

    @Override
    public boolean onLayoutDirectionChanged(int direction) { return glyph == BACK; }

    static Bitmap bitmap(int glyph, int color, int px) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        GlyphDrawable d = new GlyphDrawable(glyph, color);
        d.setBounds(0, 0, px, px);
        d.draw(new Canvas(b));
        return b;
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        int save = c.save();
        c.translate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
        c.scale(s, s);
        if (isAutoMirrored() && getLayoutDirection() == LayoutDirection.RTL) {
            c.scale(-1, 1, 12, 12);
        }
        path.reset();
        switch (glyph) {
            case BACK:
                c.drawLine(19, 12, 5.5f, 12, stroke);
                poly(true, 11, 6, 5, 12, 11, 18);
                c.drawPath(path, stroke);
                break;
            case PLAY:
                roundTri(7.5f, 4.5f, 7.5f, 19.5f, 19.5f, 12);
                break;
            case PAUSE:
                r.set(6, 5, 10, 19); c.drawRoundRect(r, 1.2f, 1.2f, fill);
                r.set(14, 5, 18, 19); c.drawRoundRect(r, 1.2f, 1.2f, fill);
                break;
            case NEXT:
                roundTri(5, 5.5f, 5, 18.5f, 15, 12);
                c.drawPath(path, fill);
                r.set(16, 5.5f, 18.5f, 18.5f); c.drawRoundRect(r, 1, 1, fill);
                break;
            case PREV:
                roundTri(19, 5.5f, 19, 18.5f, 9, 12);
                c.drawPath(path, fill);
                r.set(5.5f, 5.5f, 8, 18.5f); c.drawRoundRect(r, 1, 1, fill);
                break;
            case LOCK:
            case UNLOCK:
                r.set(5, 10.5f, 19, 20.5f); c.drawRoundRect(r, 2.2f, 2.2f, fill);
                path.moveTo(8, 10.5f);
                path.lineTo(8, 7.5f);
                r.set(8, 3.5f, 16, 11.5f);
                path.arcTo(r, 180, 180, false);
                if (glyph == LOCK) path.lineTo(16, 10.5f);
                c.drawPath(path, stroke);
                break;
            case SPEED:
                r.set(3.5f, 4.5f, 20.5f, 21.5f);
                c.drawArc(r, 160, 220, false, stroke);
                c.drawLine(12, 13, 16.5f, 8, stroke);
                c.drawCircle(12, 13, 1.8f, fill);
                break;
            case SUBTITLES:
                r.set(3, 5, 21, 19); c.drawRoundRect(r, 2.5f, 2.5f, stroke);
                c.drawLine(6.5f, 12.5f, 10, 12.5f, stroke);
                c.drawLine(12.5f, 12.5f, 17.5f, 12.5f, stroke);
                c.drawLine(6.5f, 15.5f, 14, 15.5f, stroke);
                break;
            case ASPECT:
                r.set(3, 5.5f, 21, 18.5f); c.drawRoundRect(r, 2.2f, 2.2f, stroke);
                poly(false, 6.5f, 11, 6.5f, 8.5f, 9, 8.5f); c.drawPath(path, stroke);
                path.reset();
                poly(false, 17.5f, 13, 17.5f, 15.5f, 15, 15.5f); c.drawPath(path, stroke);
                break;
            case ROTATE:
                r.set(4.5f, 4.5f, 19.5f, 19.5f);
                c.drawArc(r, -60, 290, false, stroke);
                poly(true, 15.5f, 3.5f, 16.2f, 7.4f, 12.4f, 7.8f);
                c.drawPath(path, fill);
                r.set(9.5f, 9, 14.5f, 15); c.drawRoundRect(r, 1, 1, stroke);
                break;
            case PIP:
                r.set(3, 5, 21, 19); c.drawRoundRect(r, 2.5f, 2.5f, stroke);
                r.set(12, 11.5f, 18, 16); c.drawRoundRect(r, 1, 1, fill);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6, stroke);
                c.drawLine(15, 15, 20, 20, stroke);
                break;
            case SORT:
                c.drawLine(4, 7, 20, 7, stroke);
                c.drawLine(4, 12, 15, 12, stroke);
                c.drawLine(4, 17, 10, 17, stroke);
                break;
            case FOLDER:
                poly(true, 3, 7, 3, 5.5f, 9.5f, 5.5f, 11.5f, 7.5f, 21, 7.5f, 21, 19, 3, 19);
                c.drawPath(path, fill);
                break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, stroke);
                c.drawLine(18, 6, 6, 18, stroke);
                break;
            case REWIND:
            case FORWARD: {
                int save2 = c.save();
                if (glyph == REWIND) c.scale(-1, 1, 12, 12);
                r.set(4, 4, 20, 20);
                c.drawArc(r, -80, 300, false, stroke);
                poly(true, 11, 1.5f, 15, 4.2f, 11, 7);
                c.drawPath(path, fill);
                c.restoreToCount(save2);
                c.drawText("10", 12, 14.4f, text);
                break;
            }
            case BRIGHTNESS:
                c.drawCircle(12, 12, 4, fill);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    float x1 = (float) (12 + Math.cos(a) * 6.8), y1 = (float) (12 + Math.sin(a) * 6.8);
                    float x2 = (float) (12 + Math.cos(a) * 9), y2 = (float) (12 + Math.sin(a) * 9);
                    c.drawLine(x1, y1, x2, y2, stroke);
                }
                break;
            case NIGHT:
                path.addCircle(12, 12, 8, Path.Direction.CW);
                Path cut = new Path();
                cut.addCircle(16, 8.5f, 7, Path.Direction.CW);
                path.op(cut, Path.Op.DIFFERENCE);
                c.drawPath(path, fill);
                break;
            case VOLUME:
                poly(true, 3.5f, 9, 7.5f, 9, 12.5f, 4.5f, 12.5f, 19.5f, 7.5f, 15, 3.5f, 15);
                c.drawPath(path, fill);
                r.set(10, 8, 17, 16); c.drawArc(r, -50, 100, false, stroke);
                r.set(10, 4.5f, 20.5f, 19.5f); c.drawArc(r, -50, 100, false, stroke);
                break;
            case CHECK:
                poly(false, 5, 12.5f, 10, 17, 19, 7);
                c.drawPath(path, stroke);
                break;
            case MORE:
                c.drawCircle(12, 5.5f, 1.9f, fill);
                c.drawCircle(12, 12, 1.9f, fill);
                c.drawCircle(12, 18.5f, 1.9f, fill);
                break;
            case REPLAY:
                r.set(4.5f, 4.5f, 19.5f, 19.5f);
                c.drawArc(r, -100, 300, false, stroke);
                poly(true, 9.2f, 2.2f, 13.2f, 4.6f, 9.4f, 7.4f);
                c.drawPath(path, fill);
                break;
            case VIDEO:
                r.set(2.5f, 6, 15.5f, 18); c.drawRoundRect(r, 2.2f, 2.2f, fill);
                poly(true, 16.5f, 10.5f, 21.5f, 7.5f, 21.5f, 16.5f, 16.5f, 13.5f);
                c.drawPath(path, fill);
                break;
            case SEEK:
                roundTri(3, 6, 3, 18, 12, 12);
                path.moveTo(12, 6); path.lineTo(21, 12); path.lineTo(12, 18); path.close();
                c.drawPath(path, fill);
                break;
            case ZOOM:
                c.drawCircle(10.5f, 10.5f, 6, stroke);
                c.drawLine(15, 15, 20, 20, stroke);
                c.drawLine(8, 10.5f, 13, 10.5f, stroke);
                c.drawLine(10.5f, 8, 10.5f, 13, stroke);
                break;
            case REPEAT:
            case REPEAT_ONE:
            case REPEAT_OFF:
                poly(false, 6, 10, 6, 7, 18, 7);
                c.drawPath(path, stroke);
                path.reset();
                poly(true, 16, 4, 19.5f, 7, 16, 10);
                c.drawPath(path, fill);
                path.reset();
                poly(false, 18, 14, 18, 17, 6, 17);
                c.drawPath(path, stroke);
                path.reset();
                poly(true, 8, 14, 4.5f, 17, 8, 20);
                c.drawPath(path, fill);
                if (glyph == REPEAT_ONE) {
                    text.setTextSize(7.5f);
                    c.drawText("1", 12, 14.6f, text);
                    text.setTextSize(6.5f);
                }
                if (glyph == REPEAT_OFF) c.drawLine(4, 4, 20, 20, stroke);
                break;
            case PLAYLIST:
                c.drawLine(4, 6.5f, 16, 6.5f, stroke);
                c.drawLine(4, 11.5f, 16, 11.5f, stroke);
                c.drawLine(4, 16.5f, 11, 16.5f, stroke);
                poly(true, 14, 14, 14, 21, 20, 17.5f);
                c.drawPath(path, fill);
                break;
            case ADD:
                c.drawLine(12, 5, 12, 19, stroke);
                c.drawLine(5, 12, 19, 12, stroke);
                break;
            case TUNE:
                c.drawLine(4, 7, 20, 7, stroke);
                c.drawLine(4, 12, 20, 12, stroke);
                c.drawLine(4, 17, 20, 17, stroke);
                c.drawCircle(9, 7, 2.3f, fill);
                c.drawCircle(15.5f, 12, 2.3f, fill);
                c.drawCircle(7.5f, 17, 2.3f, fill);
                break;
            case INFO:
                c.drawCircle(12, 12, 9, stroke);
                c.drawLine(12, 11, 12, 16.5f, stroke);
                c.drawCircle(12, 7.6f, 1.3f, fill);
                break;
            case UP:
                poly(false, 6, 15, 12, 9, 18, 15);
                c.drawPath(path, stroke);
                break;
            case DOWN:
                poly(false, 6, 9, 12, 15, 18, 9);
                c.drawPath(path, stroke);
                break;
            case RENAME: // قلم وتحته خط
                poly(true, 5, 15.5f, 15.2f, 5.3f, 18.7f, 8.8f, 8.5f, 19, 4.6f, 19.4f);
                path.close();
                c.drawPath(path, stroke);
                c.drawLine(12.8f, 7.7f, 16.3f, 11.2f, stroke);
                c.drawLine(13.5f, 19.8f, 20, 19.8f, stroke);
                break;
            case MOVE: // مجلد وسهم داخل
                poly(true, 3.5f, 18.5f, 3.5f, 5.5f, 9.3f, 5.5f, 11.3f, 8, 20.5f, 8, 20.5f, 18.5f);
                path.close();
                c.drawPath(path, stroke);
                path.reset();
                c.drawLine(8, 13.3f, 15.5f, 13.3f, stroke);
                poly(false, 13, 10.8f, 15.6f, 13.3f, 13, 15.8f);
                c.drawPath(path, stroke);
                break;
            case COPY:
                r.set(8.5f, 8.5f, 20, 20); c.drawRoundRect(r, 2.4f, 2.4f, stroke);
                poly(false, 5.5f, 15.5f, 4, 15.5f, 4, 4, 15.5f, 4, 15.5f, 5.5f);
                c.drawPath(path, stroke);
                break;
            case SELECT:
                r.set(4, 4, 20, 20); c.drawRoundRect(r, 5, 5, stroke);
                poly(false, 8, 12.2f, 11, 15.2f, 16.2f, 9.2f);
                c.drawPath(path, stroke);
                break;
            case FILES: // ملف وقلم صغير: إذن التعديل
                poly(false, 11, 20, 5, 20, 5, 4, 13, 4, 18, 9, 18, 11);
                c.drawPath(path, stroke);
                path.reset();
                poly(true, 13, 20.3f, 13.4f, 17.8f, 18.4f, 12.8f, 20.6f, 15, 15.6f, 20);
                path.close();
                c.drawPath(path, stroke);
                break;
            case DELETE:
                c.drawLine(4.5f, 6.5f, 19.5f, 6.5f, stroke);
                poly(false, 9.5f, 6.5f, 9.5f, 4, 14.5f, 4, 14.5f, 6.5f);
                c.drawPath(path, stroke);
                path.reset();
                poly(true, 6.5f, 6.5f, 7.5f, 20, 16.5f, 20, 17.5f, 6.5f);
                c.drawPath(path, stroke);
                break;
            case HEADPHONES:
                path.reset();
                path.addArc(new android.graphics.RectF(4.5f, 4.5f, 19.5f, 19.5f), 180, 180);
                c.drawPath(path, stroke);
                path.reset();
                c.drawLine(4.5f, 12, 4.5f, 16, stroke);
                c.drawLine(19.5f, 12, 19.5f, 16, stroke);
                c.drawRoundRect(new android.graphics.RectF(3.5f, 13, 8.5f, 20.5f), 1.8f, 1.8f, fill);
                c.drawRoundRect(new android.graphics.RectF(15.5f, 13, 20.5f, 20.5f), 1.8f, 1.8f, fill);
                break;
            case SAVE:
                c.drawLine(12, 3.5f, 12, 14.5f, stroke);
                poly(false, 7.5f, 10.5f, 12, 15, 16.5f, 10.5f);
                c.drawPath(path, stroke);
                path.reset();
                poly(false, 4.5f, 15.5f, 4.5f, 19.5f, 19.5f, 19.5f, 19.5f, 15.5f);
                c.drawPath(path, stroke);
                path.reset();
                break;
            case MARK:
                poly(true, 6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12, 16, 6.5f, 20.5f);
                c.drawPath(path, stroke);
                break;
            case CUT:
                c.drawCircle(6.5f, 7, 2.6f, stroke);
                c.drawCircle(6.5f, 17, 2.6f, stroke);
                c.drawLine(8.7f, 8.5f, 20, 16.5f, stroke);
                c.drawLine(8.7f, 15.5f, 20, 7.5f, stroke);
                break;
            case CAMERA:
                r.set(3, 7, 21, 19.5f); c.drawRoundRect(r, 2.5f, 2.5f, stroke);
                poly(false, 8, 7, 9.5f, 4.5f, 14.5f, 4.5f, 16, 7); c.drawPath(path, stroke);
                c.drawCircle(12, 13, 3.2f, stroke);
                break;
            case TIMER:
                c.drawCircle(12, 13.5f, 7.5f, stroke);
                c.drawLine(12, 13.5f, 12, 9.5f, stroke);
                c.drawLine(12, 13.5f, 14.8f, 15.2f, stroke);
                c.drawLine(9.5f, 2.8f, 14.5f, 2.8f, stroke);
                break;
            case GRID:
                for (int i = 0; i < 4; i++) {
                    float x = i % 2 == 0 ? 4 : 13.5f, y = i < 2 ? 4 : 13.5f;
                    r.set(x, y, x + 6.5f, y + 6.5f); c.drawRoundRect(r, 1.4f, 1.4f, stroke);
                }
                break;
            case ROWS:
                for (int i = 0; i < 3; i++) {
                    float y = 4.5f + i * 6;
                    r.set(3.5f, y, 8.5f, y + 3.5f); c.drawRoundRect(r, .8f, .8f, fill);
                    c.drawLine(12, y + 1.8f, 20.5f, y + 1.8f, stroke);
                }
                break;
            case SERIES:
                r.set(3, 9, 21, 20.5f); c.drawRoundRect(r, 2.2f, 2.2f, stroke);
                c.drawLine(5.5f, 6, 18.5f, 6, stroke);
                c.drawLine(8, 3, 16, 3, stroke);
                poly(true, 10.3f, 12, 10.3f, 17.5f, 15, 14.75f); c.drawPath(path, fill);
                break;
            case STEP_BACK:
            case STEP_NEXT: {
                int s2 = c.save();
                if (glyph == STEP_BACK) c.scale(-1, 1, 12, 12);
                r.set(6, 5, 8.6f, 19); c.drawRoundRect(r, 1, 1, fill);
                poly(false, 12, 6.5f, 17.5f, 12, 12, 17.5f); c.drawPath(path, stroke);
                c.restoreToCount(s2);
                break;
            }
            case VOICE:
                c.drawLine(4, 10, 4, 14, stroke);
                c.drawLine(8, 6.5f, 8, 17.5f, stroke);
                c.drawLine(12, 9, 12, 15, stroke);
                c.drawLine(16, 4.5f, 16, 19.5f, stroke);
                c.drawLine(20, 9.5f, 20, 14.5f, stroke);
                break;
            case FLIP:
                c.drawLine(12, 3.5f, 12, 20.5f, stroke);
                poly(true, 9, 7, 9, 17, 3.5f, 17); c.drawPath(path, fill);
                path.reset();
                poly(true, 15, 7, 15, 17, 20.5f, 17); c.drawPath(path, stroke);
                break;
            case ENGINE:
                r.set(6, 6, 18, 18); c.drawRoundRect(r, 2, 2, stroke);
                r.set(10, 10, 14, 14); c.drawRoundRect(r, .8f, .8f, fill);
                for (int i = 0; i < 2; i++) {
                    float q = 9.5f + i * 5;
                    c.drawLine(q, 2.8f, q, 5, stroke); c.drawLine(q, 19, q, 21.2f, stroke);
                    c.drawLine(2.8f, q, 5, q, stroke); c.drawLine(19, q, 21.2f, q, stroke);
                }
                break;
            case EDGE_A:
            case EDGE_B: {
                int s3 = c.save();
                if (glyph == EDGE_B) c.scale(-1, 1, 12, 12);
                poly(false, 11, 4.5f, 6.5f, 4.5f, 6.5f, 19.5f, 11, 19.5f); c.drawPath(path, stroke);
                c.drawLine(12, 12, 19, 12, stroke);
                path.reset();
                poly(false, 14.8f, 8.8f, 11.6f, 12, 14.8f, 15.2f); c.drawPath(path, stroke);
                c.restoreToCount(s3);
                break;
            }
            case TWO_SUBS:
                r.set(3, 4, 21, 20); c.drawRoundRect(r, 2.5f, 2.5f, stroke);
                c.drawLine(8, 8, 16, 8, stroke);
                c.drawLine(6.5f, 16, 17.5f, 16, stroke);
                break;
            case SEEN:
                path.moveTo(2.8f, 12);
                path.quadTo(12, 2.5f, 21.2f, 12);
                path.quadTo(12, 21.5f, 2.8f, 12);
                path.close();
                c.drawPath(path, stroke);
                c.drawCircle(12, 12, 2.7f, fill);
                break;
            case SHARE:
                c.drawLine(8, 11, 16, 6.8f, stroke);
                c.drawLine(8, 13, 16, 17.2f, stroke);
                c.drawCircle(6, 12, 2.6f, fill);
                c.drawCircle(17.8f, 6, 2.6f, fill);
                c.drawCircle(17.8f, 18, 2.6f, fill);
                break;
        }
        if (glyph == PLAY) c.drawPath(path, fill);
        c.restoreToCount(save);
    }

    private void poly(boolean close, float... p) {
        path.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        if (close) path.close();
    }

    private void roundTri(float x1, float y1, float x2, float y2, float x3, float y3) {
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        path.lineTo(x3, y3);
        path.close();
    }

    @Override public void setAlpha(int alpha) {
        stroke.setAlpha(alpha); fill.setAlpha(alpha); text.setAlpha(alpha);
        invalidateSelf();
    }
    @Override public void setColorFilter(ColorFilter cf) {
        stroke.setColorFilter(cf); fill.setColorFilter(cf); text.setColorFilter(cf);
        invalidateSelf();
    }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return -1; }
    @Override public int getIntrinsicHeight() { return -1; }
}
