package com.owlvid.player;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** صفحة الإعدادات: كل حاجة بتتحفظ في لحظتها، واللي شغّال في الخلفية بيسمع. */
public class SettingsActivity extends Activity implements FileActions.Host {
    private final FileActions files = new FileActions(this, this);
    private final Handler main = new Handler(Looper.getMainLooper());
    private ScrollView scroll;
    private LinearLayout cards;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        fresh();
        if (state != null) {
            final int y = state.getInt("y");
            scroll.post(() -> scroll.scrollTo(0, y));
        } else for (int i = 0; i < cards.getChildCount(); i++) {
            View c = cards.getChildAt(i);
            c.setAlpha(0);
            c.setTranslationY(dp(26));
            c.animate().alpha(1).translationY(0).setStartDelay(60 + i * 45L).setDuration(320).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("y", scroll.getScrollY());
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        final int y = scroll.getScrollY();
        fresh();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private boolean seen;

    @Override
    protected void onResume() {
        super.onResume();
        if (seen) again(); // راجع من شاشة الإذن
        seen = true;
    }

    @Override
    public void onBackPressed() {
        super.onBackPressed();
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    @Override public void filesChanged() { again(); }
    @Override public void undo(String what, Runnable back) {}

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        files.result(code, result);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        files.permission(code, results);
        again();
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(float v) { return Ui.dp(this, v); }

    // ---------- الصفحة ----------

    private void fresh() {
        getWindow().getDecorView().setLayoutDirection(L.dir());
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Ui.BG);
        col.setFitsSystemWindows(true);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(dp(12), dp(10), dp(16), dp(8));
        ImageView back = Ui.iconButton(this, GlyphDrawable.BACK, 42, 9, Ui.TEXT);
        back.setContentDescription(L.t("رجوع"));
        back.setOnClickListener(v -> onBackPressed());
        head.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView t = Ui.text(this, L.t("الإعدادات"), 20, Ui.TEXT, Ui.BOLD);
        t.setPadding(dp(10), 0, dp(10), 0);
        head.addView(t);
        col.addView(head);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(28));
        FrameLayout mid = new FrameLayout(this);
        cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        int w = getResources().getDisplayMetrics().widthPixels;
        mid.addView(cards, new FrameLayout.LayoutParams(Math.min(w, dp(620)), -2, Gravity.CENTER_HORIZONTAL));
        scroll.addView(mid);
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        fill();
        setContentView(col);
    }

    /** حاجة اتغيّرت: نفس الصفحة بقيمها الجديدة، ونفس المكان. */
    private void again() {
        if (isFinishing() || isDestroyed()) return;
        final int y = scroll.getScrollY();
        cards.removeAllViews();
        fill();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private Panel card(String title) {
        Panel p = new Panel(this);
        p.body.setPadding(dp(12), 0, dp(12), dp(10));
        p.body.setBackground(Ui.round(Ui.SURFACE, dp(22)));
        p.section(title).setPadding(dp(8), dp(16), dp(8), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(14), dp(6), dp(14), dp(6));
        cards.addView(p.body, lp);
        return p;
    }

    private void fill() {
        Panel p = card(L.t("اللغة"));
        p.choice("العربية", null, L.ar, () -> speak(true));
        p.choice("English", null, !L.ar, () -> speak(false));

        p = card(L.t("المكتبة"));
        p.row(GlyphDrawable.GRID, L.t("شكل الفيديوهات في المكتبة"), Media.grid(this) ? L.t("شبكة صور") : L.t("صفوف"), () -> pick(L.t("شكل الفيديوهات"),
                new String[]{"صفوف", "شبكة صور"}, null, Media.grid(this) ? 1 : 0, k -> Media.setGrid(this, k == 1)));
        p.row(GlyphDrawable.SORT, L.t("الترتيب"), L.t(Media.SORT_NAMES[Media.sortMode(this)]), () -> pick(L.t("رتّب بـ"),
                Media.SORT_NAMES, null, Media.sortMode(this), k -> Media.setSortMode(this, k)));

        p = card(L.t("التشغيل"));
        p.toggle(L.t("كمّل كل فيديو من آخر مكان وقفت عنده"), L.t("لو مقفولة، كل فيديو بيبدأ من الأول"), Media.resume(this), on -> Media.setResume(this, on));
        p.toggle(L.t("شغّل اللي بعده لوحده"), L.t("بعد عدّ خمس ثواني"), Media.nextCard(this), on -> Media.setNextCard(this, on));
        p.toggle(L.t("كمّل الصوت في الخلفية"), L.t("ولما تقفل الشاشة كمان"), Media.bgAudio(this), on -> {
            Media.setBgAudio(this, on);
            PlayerActivity.settingsChanged();
        });
        p.row(GlyphDrawable.ENGINE, L.t("طريقة التشغيل"), L.t(Media.ENGINE_NAMES[Media.engineMode(this)]), () -> pick(L.t("طريقة التشغيل"),
                Media.ENGINE_NAMES, Media.ENGINE_NOTES, Media.engineMode(this), k -> Media.setEngineMode(this, k)));

        p = card(L.t("الصوت والصورة"));
        p.row(GlyphDrawable.TUNE, L.t("المعادل وصوت الليل والسطوع والألوان"), Media.av(this).untouched() ? L.t("زي أصلهم") : L.t("متغيّرين عن أصلهم"), this::tuning);

        subtitles(card(L.t("الترجمة")));

        if (FileJobs.hasBin()) {
            p = card(L.t("ملفاتك"));
            boolean ok = FileJobs.direct(this);
            p.row(GlyphDrawable.FILES, L.t("إذن تعديل الملفات"), ok ? L.t("مسموح") : L.t("مش مسموح"), () -> {
                if (!FileJobs.direct(this)) files.access(L.t("بيخلّي OWLVID ينقل وينسخ ويمسح من غير ما النظام يسألك عن كل ملف."), null);
                else files.openAccess(null);
            });
            p.row(GlyphDrawable.DELETE, L.t("سلة المحذوفات"), L.t("اللي مسحته بيفضل فيها 30 يوم"), files::bin);
        }

        p = card(L.t("التطبيق"));
        p.row(GlyphDrawable.INFO, L.t("عن OWLVID"), L.t("الإصدار ") + Ui.version(this), () -> Ui.about(this));
    }

    private void speak(boolean arabic) {
        if (arabic == L.ar) return;
        final int y = scroll.getScrollY();
        L.set(this, arabic);
        fresh();
        final View all = ((FrameLayout) findViewById(android.R.id.content)).getChildAt(0);
        all.setAlpha(0);
        all.animate().alpha(1).setDuration(260).start();
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void pick(String title, String[] names, String[] notes, int now, Panel.OnInt then) {
        Sheet s = new Sheet(this, title);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            s.choice(L.t(names[i]), notes == null ? null : L.t(notes[i]), i == now, () -> {
                s.close();
                if (k == now) return;
                then.on(k);
                again();
            });
        }
        s.show();
    }

    private void tuning() {
        final Media.AV av = Media.av(this);
        Sheet s = new Sheet(this, L.t("الصوت والصورة"));
        final Runnable save = () -> {
            Media.saveAv(this, av);
            PlayerActivity.settingsChanged();
        };
        final Runnable soon = () -> { main.removeCallbacks(save); main.postDelayed(save, 80); };
        Tuning.fill(s, av, soon, soon, soon);
        s.button(L.t("رجّع الصوت والصورة لأصلهم"), false, () -> { av.reset(); s.close(); });
        s.onClose(() -> { main.removeCallbacks(save); save.run(); again(); });
        s.show();
    }

    // ---------- الترجمة ----------

    /** شاشة صغيرة بتوريه الترجمة بحجمها ومكانها، وبتتغيّر مع كل حركة. */
    private void subtitles(Panel p) {
        final FrameLayout screen = new FrameLayout(this) {
            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                View v = getChildAt(0);
                int h = b - t, y = Math.round(h * Media.subPos(getContext()) / 100f - h * .03f - v.getMeasuredHeight());
                v.layout(v.getLeft(), Math.max(0, y), v.getRight(), Math.max(0, y) + v.getMeasuredHeight());
            }
        };
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4A5057, 0xFF1A1D20});
        sky.setCornerRadius(dp(14));
        screen.setBackground(sky);
        Ui.clipRound(screen, dp(14));
        final TextView line = Ui.text(this, L.t("كده هتبان الترجمة وإنت بتتفرج"), 15, Color.WHITE, Ui.MEDIUM);
        line.setGravity(Gravity.CENTER);
        line.setShadowLayer(5, 0, 2, Color.BLACK);
        line.setPadding(dp(8), dp(2), dp(8), dp(3));
        screen.addView(line, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));
        int w = Math.min(getResources().getDisplayMetrics().widthPixels, dp(620)) - dp(28 + 24 + 16), h = Math.min(w * 9 / 16, dp(230));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, h);
        lp.setMargins(dp(8), dp(4), dp(8), dp(8));
        p.body.addView(screen, lp);
        final Runnable show = () -> {
            line.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, h * .076f * Media.subtitleSize(this) / 20f);
            line.setBackground(Media.subBox(this) ? Ui.round(0xB0000000, dp(6)) : null);
            screen.requestLayout();
            PlayerActivity.settingsChanged();
        };
        show.run();
        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(8), 0, dp(8), 0);
        p.body.addView(in);
        Panel q = new Panel(this, in);
        q.slider(L.t("الحجم"), 50, 250, Math.round(Media.subtitleSize(this) * 5), "%", v -> { Media.setSubStyle(this, v / 5f, Media.subPos(this), Media.subBox(this)); show.run(); });
        q.slider(L.t("المكان"), 40, 100, Media.subPos(this), "%", v -> { Media.setSubStyle(this, Media.subtitleSize(this), v, Media.subBox(this)); show.run(); });
        p.toggle(L.t("خلفية سودا ورا الكلام"), null, Media.subBox(this), on -> { Media.setSubStyle(this, Media.subtitleSize(this), Media.subPos(this), on); show.run(); });
        if (Media.subtitleSize(this) != 20f || Media.subPos(this) != 100 || Media.subBox(this))
            p.row(GlyphDrawable.REPLAY, L.t("رجّع شكل الترجمة لأصله"), null, () -> { Media.setSubStyle(this, 20f, 100, false); again(); PlayerActivity.settingsChanged(); });
    }
}
