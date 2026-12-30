package com.owlvid.player;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** لوحة بتطلع من تحت (أو من الجنب والموبايل بالعرض)، وبتتقفل بالسحب. */
final class Sheet {
    interface OnInt { void on(int v); }
    interface OnBool { void on(boolean v); }

    final Activity a;
    final Dialog dialog;
    final LinearLayout body;
    private final LinearLayout panel;
    private final FrameLayout outer;
    final boolean side;
    private boolean closing;
    private Runnable onClose;

    Sheet(Activity a, String title) {
        this.a = a;
        side = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        outer = new FrameLayout(a);
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        outer.setOnClickListener(v -> close());

        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setClickable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.SURFACE);
        float r = dp(26);
        bg.setCornerRadii(side ? new float[]{r, r, 0, 0, 0, 0, r, r} : new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(bg);
        panel.setElevation(dp(12));

        Grip head = new Grip();
        head.setOrientation(LinearLayout.VERTICAL);
        View grip = new View(a);
        grip.setBackground(Ui.round(Ui.LEAD_LIGHT, dp(2)));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(dp(42), dp(4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = dp(10);
        gp.bottomMargin = dp(title == null ? 6 : 12);
        head.addView(grip, gp);
        if (title != null) {
            TextView t = Ui.text(a, title, 18, Ui.TEXT, Ui.BOLD);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            t.setPadding(dp(22), 0, dp(22), dp(10));
            head.addView(t);
        }
        panel.addView(head);

        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(2), dp(22), dp(24));
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.addView(body);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, side ? 0 : -2, side ? 1 : 0);
        panel.addView(sv, bp);

        int w = a.getResources().getDisplayMetrics().widthPixels, h = a.getResources().getDisplayMetrics().heightPixels;
        FrameLayout.LayoutParams lp = side
                ? new FrameLayout.LayoutParams(Math.min(dp(400), w * 6 / 10), -1, Gravity.RIGHT)
                : new FrameLayout.LayoutParams(Math.min(w, dp(560)), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        if (!side) outer.setPadding(0, h / 8, 0, 0);
        outer.addView(panel, lp);
        outer.setOnApplyWindowInsetsListener((v, in) -> {
            int b = in.getSystemWindowInsetBottom();
            body.setPadding(dp(22), dp(2), dp(22) + (side ? in.getSystemWindowInsetRight() : 0), dp(24) + b);
            return in;
        });
        dialog.setContentView(outer);
        dialog.setOnCancelListener(d -> {});
        dialog.setOnKeyListener((d, code, e) -> {
            if (code == android.view.KeyEvent.KEYCODE_BACK && e.getAction() == android.view.KeyEvent.ACTION_UP) { close(); return true; }
            return code == android.view.KeyEvent.KEYCODE_BACK;
        });
        dialog.setOnDismissListener(d -> { if (onClose != null) onClose.run(); });
    }

    Sheet onClose(Runnable r) { onClose = r; return this; }

    @SuppressWarnings("deprecation")
    Sheet show() {
        if (a.isFinishing() || a.isDestroyed()) return this;
        Window w = dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(-1, -1);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setDimAmount(side ? .25f : .55f);
        w.setNavigationBarColor(Ui.SURFACE);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 28) w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (a instanceof PlayerActivity) w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        dialog.show();
        if (side) panel.setTranslationX(dp(420)); else panel.setTranslationY(dp(500));
        panel.animate().translationX(0).translationY(0).setDuration(300).setInterpolator(new DecelerateInterpolator(2.2f)).start();
        return this;
    }

    void close() {
        if (closing) return;
        closing = true;
        if (!dialog.isShowing()) return;
        panel.animate().translationX(side ? panel.getWidth() : 0).translationY(side ? 0 : panel.getHeight()).setDuration(190)
                .withEndAction(this::dismiss).start();
        outer.postDelayed(this::dismiss, 420);
    }

    private void dismiss() {
        try { if (dialog.isShowing()) dialog.dismiss(); } catch (Exception ignored) {}
    }

    /** المكان اللي بتتسحب منه اللوحة عشان تتقفل. */
    private final class Grip extends LinearLayout {
        private float x0, y0;
        private VelocityTracker v;

        Grip() { super(a); setMinimumHeight(dp(28)); }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (v == null) v = VelocityTracker.obtain();
            v.addMovement(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (side) panel.setTranslationX(Math.max(0, e.getRawX() - x0));
                    else panel.setTranslationY(Math.max(0, e.getRawY() - y0));
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.computeCurrentVelocity(1000);
                    float moved = side ? panel.getTranslationX() : panel.getTranslationY(), fast = side ? v.getXVelocity() : v.getYVelocity();
                    v.recycle();
                    v = null;
                    if (moved > dp(110) || (fast > dp(700) && moved > dp(10))) close();
                    else panel.animate().translationX(0).translationY(0).setDuration(200).start();
                    return true;
            }
            return true;
        }
    }

    // ---------- اللي جوّه اللوحة ----------

    TextView section(String s) {
        TextView t = Ui.text(a, s, 13, Ui.GREY, Ui.MEDIUM);
        t.setPadding(0, dp(16), 0, dp(8));
        body.addView(t);
        return t;
    }

    View row(int glyph, String title, String note, Runnable click) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setMinimumHeight(dp(52));
        l.setPadding(dp(8), dp(6), dp(8), dp(6));
        l.setBackground(Ui.ripple(null, dp(14)));
        if (glyph != 0) {
            ImageView i = new ImageView(a);
            i.setImageDrawable(new GlyphDrawable(glyph, Ui.SILVER));
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(24), dp(24));
            ip.setMarginEnd(dp(16));
            l.addView(i, ip);
        }
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(a, title, 15, Ui.TEXT, Ui.MEDIUM);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        if (note != null && !note.isEmpty()) {
            TextView n = Ui.text(a, note, 12.5f, Ui.TEXT_2, Ui.REGULAR);
            n.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            n.setPadding(0, dp(3), 0, 0);
            col.addView(n);
        }
        l.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        l.setOnClickListener(v -> { if (click != null) click.run(); });
        body.addView(l, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    /** صف بيقفل اللوحة وبعدها يعمل حاجته. */
    View go(int glyph, String title, String note, Runnable then) {
        return row(glyph, title, note, () -> { close(); if (then != null) then.run(); });
    }

    View choice(String title, String note, boolean on, Runnable click) {
        LinearLayout l = (LinearLayout) row(0, title, note, click);
        ImageView i = new ImageView(a);
        if (on) i.setImageDrawable(new GlyphDrawable(GlyphDrawable.CHECK, Ui.TEXT));
        l.addView(i, new LinearLayout.LayoutParams(dp(22), dp(22)));
        l.setSelected(on);
        if (on) l.setBackground(Ui.ripple(Ui.round(Ui.SURFACE_2, dp(14)), dp(14)));
        return l;
    }

    static ColorStateList tint(int c) { return ColorStateList.valueOf(c); }

    View toggle(String title, String note, boolean on, OnBool to) {
        LinearLayout l = (LinearLayout) row(0, title, note, null);
        android.widget.Switch s = new android.widget.Switch(a);
        s.setChecked(on);
        s.setClickable(false);
        ColorStateList track = new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.GREY, Ui.LEAD_LIGHT});
        s.setThumbTintList(tint(0xFFFFFFFF));
        s.setTrackTintList(track);
        l.addView(s);
        l.setOnClickListener(v -> { s.toggle(); to.on(s.isChecked()); });
        return l;
    }

    static String fmt(int v, String unit) {
        if ("bal".equals(unit)) return v == 0 ? "في النص" : v < 0 ? "شمال " + (-v) + "%" : "يمين " + v + "%";
        if ("±".equals(unit)) return v == 0 ? "0" : "\u200E" + (v > 0 ? "+" : "−") + Math.abs(v);
        return v + unit;
    }

    SeekBar slider(String label, int min, int max, int value, String unit, OnInt set) {
        LinearLayout head = new LinearLayout(a);
        head.setPadding(0, dp(10), 0, 0);
        head.addView(Ui.text(a, label, 14.5f, Ui.TEXT, Ui.MEDIUM), new LinearLayout.LayoutParams(0, -2, 1));
        TextView val = Ui.text(a, fmt(value, unit), 13.5f, Ui.TEXT_2, Ui.MEDIUM);
        head.addView(val);
        body.addView(head);
        SeekBar sb = new SeekBar(a);
        sb.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setProgressTintList(tint(Ui.SILVER));
        sb.setProgressBackgroundTintList(tint(Ui.LEAD_LIGHT));
        sb.setThumbTintList(tint(Color.WHITE));
        sb.setContentDescription(label);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                int v = p + min;
                if (min < 0 && user && Math.abs(v) <= (max - min) / 60 && v != 0) { s.setProgress(-min); return; }
                val.setText(fmt(v, unit));
                set.on(v);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        body.addView(sb, new LinearLayout.LayoutParams(-1, dp(38)));
        return sb;
    }

    /** زي توقيت الترجمة: زرارين كبار وزرارين صغار والرقم في النص. */
    TextView stepper(String label, long[] value, OnInt set) {
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, dp(10), 0, dp(4));
        l.addView(Ui.text(a, label, 14.5f, Ui.TEXT, Ui.MEDIUM), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout k = new LinearLayout(a);
        k.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        k.setGravity(Gravity.CENTER_VERTICAL);
        TextView v = Ui.text(a, "", 13.5f, Ui.TEXT, Ui.MEDIUM);
        v.setGravity(Gravity.CENTER);
        Runnable show = () -> v.setText(value[0] == 0 ? "0" : String.format(java.util.Locale.US, "%+.1f", value[0] / 1000f));
        int[] by = {-500, -100, 0, 100, 500};
        String[] names = {"−½", "−", "", "+", "+½"};
        for (int i = 0; i < 5; i++) {
            if (by[i] == 0) { k.addView(v, new LinearLayout.LayoutParams(dp(48), -2)); continue; }
            TextView b = Ui.chip(a, names[i]);
            b.setPadding(0, 0, 0, 0);
            final int d = by[i];
            b.setContentDescription(label + " " + (d / 1000f));
            b.setOnClickListener(x -> { value[0] += d; show.run(); set.on((int) value[0]); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(38), dp(36));
            p.setMargins(dp(2), 0, dp(2), 0);
            k.addView(b, p);
        }
        v.setOnClickListener(x -> { value[0] = 0; show.run(); set.on(0); });
        show.run();
        l.addView(k);
        body.addView(l);
        return v;
    }

    /** مربعات صغيرة بأيقونات، 4 في الصف. */
    LinearLayout tiles;
    private int tileCount;

    LinearLayout tile(int glyph, String name, boolean on, Runnable click) {
        if (tileCount % 4 == 0) {
            tiles = new LinearLayout(a);
            tiles.setWeightSum(4);
            body.addView(tiles, new LinearLayout.LayoutParams(-1, -2));
        }
        tileCount++;
        LinearLayout t = new LinearLayout(a);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(dp(2), dp(9), dp(2), dp(7));
        ImageView i = new ImageView(a);
        i.setImageDrawable(new GlyphDrawable(glyph, on ? Ui.BG : Ui.TEXT));
        i.setPadding(dp(14), dp(14), dp(14), dp(14));
        i.setBackground(on ? Ui.round(Ui.SILVER, dp(18)) : Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(18)));
        t.addView(i, new LinearLayout.LayoutParams(dp(54), dp(54)));
        TextView n = Ui.text(a, name, 11.5f, on ? Ui.TEXT : Ui.TEXT_2, Ui.MEDIUM);
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setLines(2);
        n.setPadding(0, dp(7), 0, 0);
        t.addView(n, new LinearLayout.LayoutParams(-1, -2));
        t.setContentDescription(name);
        t.setClickable(true);
        Ui.springy(t);
        t.setOnClickListener(v -> { Ui.tick(v, false); close(); click.run(); });
        tiles.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }

    TextView button(String name, boolean strong, Runnable click) {
        TextView b = Ui.text(a, name, 15, strong ? Ui.BG : Ui.TEXT, Ui.MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(14), dp(18), dp(14));
        b.setBackground(Ui.ripple(strong ? Ui.round(Ui.SILVER, dp(16)) : Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(16)), dp(16)));
        b.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        body.addView(b, p);
        return b;
    }

    /** خانة كتابة وزرارها. والموبايل بالعرض الزرار جنبها، لأن الكيبورد بياخد أغلب الشاشة. */
    void entry(View field, String name, Runnable done) {
        if (!side) {
            body.addView(field, 0, new LinearLayout.LayoutParams(-1, -2));
            button(name, true, done);
            return;
        }
        LinearLayout l = new LinearLayout(a);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        TextView b = button(name, true, done);
        body.removeView(b);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMarginStart(dp(8));
        l.addView(b, p);
        body.addView(l, 0, new LinearLayout.LayoutParams(-1, -2));
    }

    TextView note(String s) {
        TextView t = Ui.text(a, s, 13.5f, Ui.TEXT_2, Ui.REGULAR);
        t.setLineSpacing(0, 1.25f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        body.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    int dp(float v) { return Ui.dp(a, v); }
}
