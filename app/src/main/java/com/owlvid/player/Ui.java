package com.owlvid.player;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** ألوان وأدوات واجهة OWLVID: أسود، رمادي، رصاصي. */
final class Ui {
    private Ui() {}

    static final int BG = 0xFF0E0F10;
    static final int SURFACE = 0xFF17191B;
    static final int SURFACE_2 = 0xFF1F2225;
    static final int LEAD = 0xFF31353A;       // رصاصي
    static final int LEAD_LIGHT = 0xFF474C52; // رصاصي فاتح
    static final int GREY = 0xFF8E959D;       // رمادي
    static final int SILVER = 0xFFD3D7DB;     // حديد
    static final int TEXT = 0xFFF2F3F4;
    static final int TEXT_2 = 0xFFA5ABB2;
    static final int TEXT_3 = 0xFF747B83;

    static Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    static void init(Context c) {
        try {
            REGULAR = Typeface.createFromAsset(c.getAssets(), "fonts/plex_regular.ttf");
            MEDIUM = Typeface.createFromAsset(c.getAssets(), "fonts/plex_medium.ttf");
            BOLD = Typeface.createFromAsset(c.getAssets(), "fonts/plex_semibold.ttf");
        } catch (Exception ignored) {}
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable stroke(int fill, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable g = round(fill, radiusPx);
        g.setStroke(strokePx, strokeColor);
        return g;
    }

    /** خلفية بتموّج خفيف عند الضغط. */
    static Drawable ripple(Drawable content, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content,
                round(0xFFFFFFFF, radiusPx));
    }

    static Drawable rippleOval() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, mask);
    }

    static TextView text(Context c, CharSequence s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** الكلام يبدأ من ناحية بداية الواجهة (اليمين) حتى لو الاسم إنجليزي. */
    static void alignStart(TextView t) {
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
    }

    static ImageView iconButton(Context c, int glyph, int sizeDp, int padDp, int color) {
        ImageView b = new ImageView(c);
        b.setImageDrawable(new GlyphDrawable(glyph, color));
        int p = dp(c, padDp);
        b.setPadding(p, p, p, p);
        b.setBackground(rippleOval());
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static TextView chip(Context c, String label) {
        TextView t = text(c, label, 13, TEXT, MEDIUM);
        t.setGravity(Gravity.CENTER);
        int h = dp(c, 14), v = dp(c, 7);
        t.setPadding(h, v, h, v);
        t.setBackground(ripple(stroke(SURFACE_2, LEAD, dp(c, 1), dp(c, 18)), dp(c, 18)));
        t.setClickable(true);
        return t;
    }

    static void clipRound(View v, final float radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    /** وقت بصيغة 1:02:03 أو 02:03 (أرقام لاتينية زي كل المشغلات). */
    static String time(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%02d:%02d", m, sec);
    }

    static String signedTime(long ms) {
        return (ms < 0 ? "−" : "+") + time(Math.abs(ms));
    }

    /** فاصل بين معلومتين. العلامة المخفية بتمنع الرقم من إنه يلزق في اللي قبله ويتقلب مكانه. */
    static final String DOT = " · \u200f";

    /** اسم الملف زي ما بيتعرض: من غير الامتداد، عشان الإنجليزي ميدخلش في العربي. */
    static String title(String file) {
        if (file == null) return "";
        int d = file.lastIndexOf('.');
        return d > 0 && file.length() - d <= 6 && file.substring(d + 1).matches("[A-Za-z0-9]*[A-Za-z][A-Za-z0-9]*") ? file.substring(0, d) : file;
    }

    static String size(long bytes) {
        if (bytes <= 0) return "";
        double kb = bytes / 1024.0, mb = kb / 1024.0, gb = mb / 1024.0;
        if (gb >= 1) return String.format(Locale.US, "%.1f جيجا", gb);
        if (mb >= 1) return String.format(Locale.US, mb < 100 ? "%.1f ميجا" : "%.0f ميجا", mb);
        return String.format(Locale.US, "%.0f كيلو", kb);
    }

    static String resolution(int w, int h) {
        int s = Math.min(w, h);
        if (s <= 0) return "";
        if (s >= 2160) return "4K";
        if (s >= 1440) return "1440p";
        if (s >= 1080) return "1080p";
        if (s >= 720) return "720p";
        if (s >= 480) return "480p";
        return s + "p";
    }

    /** هزة خفيفة تأكّد إن اللمسة وصلت. */
    static void tick(View v, boolean strong) {
        v.performHapticFeedback(strong ? android.view.HapticFeedbackConstants.LONG_PRESS : android.view.HapticFeedbackConstants.CLOCK_TICK,
                android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
    }

    /** اللي بيتلمس بيصغّر سنة وبيرجع. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void springy(final View v) {
        v.setOnTouchListener((x, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) v.animate().scaleX(.94f).scaleY(.94f).setDuration(90).start();
            else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
            return false;
        });
    }

    // ---------- الاسم والحقوق ----------

    static final String OWNER = "Mohamed Atef Emara";
    static final String COPYRIGHT = "© 2026 OWLEMAR";

    static ImageView wordmark(Context c) {
        ImageView w = new ImageView(c);
        w.setImageResource(R.drawable.wordmark);
        w.setAdjustViewBounds(true);
        w.setContentDescription("OWLVID");
        return w;
    }

    static ImageView by(Context c) {
        ImageView w = new ImageView(c);
        w.setImageResource(R.drawable.by_owlemar);
        w.setAdjustViewBounds(true);
        w.setContentDescription("by OWLEMAR");
        return w;
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    static void about(Activity a) {
        Sheet s = new Sheet(a, null);
        LinearLayout col = s.body;
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        EyeView eye = new EyeView(a);
        eye.setOpen(0, false);
        eye.setAlive(true);
        eye.setFollow(true);
        LinearLayout.LayoutParams e = new LinearLayout.LayoutParams(dp(a, 170), dp(a, 164));
        e.topMargin = dp(a, 8);
        col.addView(eye, e);
        eye.postDelayed(() -> eye.setOpen(1, true), 260);
        ImageView name = wordmark(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(a, 168), -2);
        lp.topMargin = dp(a, 20);
        col.addView(name, lp);
        TextView ver = text(a, "الإصدار " + version(a), 13, TEXT_2, REGULAR);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(-2, -2);
        vp.topMargin = dp(a, 12);
        col.addView(ver, vp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(a, 176), -2);
        bp.topMargin = dp(a, 26);
        col.addView(by(a), bp);
        TextView owner = text(a, OWNER, 15, SILVER, MEDIUM);
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(-2, -2);
        op.topMargin = dp(a, 14);
        col.addView(owner, op);
        TextView c1 = text(a, COPYRIGHT, 12, TEXT_3, REGULAR);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.topMargin = dp(a, 6);
        col.addView(c1, cp);
        TextView lic = text(a, "رخص المكتبات المستخدمة", 13, TEXT_2, MEDIUM);
        lic.setPadding(dp(a, 16), dp(a, 9), dp(a, 16), dp(a, 9));
        lic.setBackground(ripple(stroke(SURFACE_2, LEAD, dp(a, 1), dp(a, 18)), dp(a, 18)));
        lic.setOnClickListener(v -> licenses(a));
        LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(-2, -2);
        xp.topMargin = dp(a, 22);
        xp.bottomMargin = dp(a, 6);
        col.addView(lic, xp);
        s.show();
    }

    private static void licenses(Activity a) {
        Sheet s = new Sheet(a, "رخص المكتبات المستخدمة");
        TextView t = text(a, "", 11.5f, TEXT_2, Typeface.MONOSPACE);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setTextIsSelectable(true);
        try (java.io.InputStream in = a.getAssets().open("licenses.txt")) {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            byte[] k = new byte[8192];
            for (int n; (n = in.read(k)) > 0; ) b.write(k, 0, n);
            t.setText(b.toString("UTF-8"));
        } catch (Exception ignored) {}
        s.body.addView(t);
        s.show();
    }
}
