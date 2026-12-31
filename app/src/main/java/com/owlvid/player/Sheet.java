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
final class Sheet extends Panel {
    final Dialog dialog;
    private final LinearLayout panel;
    private final FrameLayout outer;
    final boolean side;
    private boolean closing;
    private Runnable onClose;

    Sheet(Activity a, String title) {
        super(a);
        side = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        outer = new FrameLayout(a);
        outer.setLayoutDirection(L.dir());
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

    @Override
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
}
