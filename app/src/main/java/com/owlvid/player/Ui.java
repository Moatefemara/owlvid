package com.owlvid.player;

import android.app.Activity;
import android.app.AlertDialog;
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

    static final int BLACK = 0xFF0B0B0C;
    static final int BG = 0xFF121315;
    static final int SURFACE = 0xFF1B1C1F;
    static final int SURFACE_2 = 0xFF24262A;
    static final int LEAD = 0xFF3A3D42;       // رصاصي
    static final int LEAD_LIGHT = 0xFF555A62; // رصاصي فاتح
    static final int GREY = 0xFF9AA0A6;       // رمادي
    static final int SILVER = 0xFFD5D8DC;     // فضي
    static final int TEXT = 0xFFECEDEF;
    static final int TEXT_2 = 0xFFA4A9B0;
    static final int TEXT_3 = 0xFF6F747B;

    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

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
        t.setIncludeFontPadding(true);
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

    static String size(long bytes) {
        if (bytes <= 0) return "";
        double kb = bytes / 1024.0, mb = kb / 1024.0, gb = mb / 1024.0;
        if (gb >= 1) return String.format(Locale.US, "%.2f GB", gb);
        if (mb >= 1) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.0f KB", kb);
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

    // ---------- حقوق الملكية ----------

    static final String OWNER = "Eng. Mohamed Atef Emara";
    static final String COPYRIGHT = "© 2026 " + OWNER;

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    /** سطر الحقوق اللي بيظهر في آخر الإعدادات. */
    static TextView creditLine(Context c) {
        TextView t = text(c, "OWLVID " + version(c) + "  ·  " + COPYRIGHT, 11.5f, TEXT_3, REGULAR);
        t.setGravity(Gravity.CENTER);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        return t;
    }

    static void about(Activity a) {
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(a, 24), dp(a, 26), dp(a, 24), dp(a, 10));
        OwlView owl = new OwlView(a);
        owl.setAlive(true);
        col.addView(owl, new LinearLayout.LayoutParams(dp(a, 96), dp(a, 96)));
        TextView name = text(a, "OWLVID", 24, TEXT, BOLD);
        name.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(a, 12);
        col.addView(name, lp);
        TextView ver = text(a, "الإصدار " + version(a), 13, TEXT_2, REGULAR);
        ver.setGravity(Gravity.CENTER);
        col.addView(ver);
        TextView by = text(a, "تصميم وتطوير", 12.5f, TEXT_3, REGULAR);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
        lp2.topMargin = dp(a, 18);
        col.addView(by, lp2);
        TextView owner = text(a, OWNER, 17, SILVER, MEDIUM);
        owner.setGravity(Gravity.CENTER);
        col.addView(owner);
        TextView rights = text(a, COPYRIGHT + "\nجميع الحقوق محفوظة", 12, TEXT_3, REGULAR);
        rights.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(-2, -2);
        lp3.topMargin = dp(a, 16);
        col.addView(rights, lp3);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setView(col)
                .setPositiveButton("تمام", null)
                .show();
    }
}
