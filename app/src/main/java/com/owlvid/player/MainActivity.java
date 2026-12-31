package com.owlvid.player;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** مكتبة الفيديوهات: المجلدات، كل الفيديوهات، المسلسلات، وقوايم التشغيل. */
public class MainActivity extends Activity implements FileActions.Host {
    private static final int REQ_PERMISSION = 7;
    private static final int FOLDERS = 0, ALL = 1, LISTS = 2, SERIES = 3;
    /** ترتيب التبويبات على الشاشة. الأرقام نفسها ثابتة من الإصدارات القديمة. */
    private static final int[] TABS = {FOLDERS, ALL, SERIES, LISTS};
    private static final String[] TAB_NAMES = {"المجلدات", "كل الفيديوهات", "المسلسلات", "قوايم التشغيل"};
    private static boolean opened; // شاشة البداية بتظهر مرة واحدة

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<Media.Video> all = new ArrayList<>();
    private List<Media.Folder> folders = new ArrayList<>();
    private List<Series> series = new ArrayList<>();
    private List<Media.UserList> lists = new ArrayList<>();
    private List<Media.Video> unfinished = new ArrayList<>();
    private Media.Folder openFolder;
    private Media.UserList openList;
    private Series openSeries;
    private int tab;
    private String query = "";
    private boolean askedOnce, loading, loadedOnce;

    private FrameLayout root;
    private EyeView headerEye;
    private ImageView backButton, wordmark, sortBtn;
    private TextView title, subtitle;
    private LinearLayout searchBar;
    private EditText search;
    private TabStrip tabs;
    private Swipe body;
    private ListView list;
    private LinearLayout empty;
    private EyeView emptyEye;
    private TextView emptyText, emptyButton, langButton;
    private LinearLayout undoBar;
    private TextView undoText;
    private Runnable undo;
    private final Adapter adapter = new Adapter();
    private final FileActions files = new FileActions(this, this);

    // اختيار أكتر من فيديو
    private final java.util.LinkedHashMap<Uri, Media.Video> picked = new java.util.LinkedHashMap<>();
    private boolean picking;
    private LinearLayout pickBar, headButtons;
    private TextView pickAll;
    private final List<View> pickButtons = new ArrayList<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        tab = state != null ? state.getInt("tab") : Media.lastTab(this);
        fresh();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Ui.BG));
        if (!opened && state == null) opening();
        opened = true;
    }

    private boolean ar;

    private void fresh() {
        ar = L.ar;
        getWindow().getDecorView().setLayoutDirection(L.dir());
        pickButtons.clear();
        picked.clear();
        picking = false;
        query = "";
        setContentView(build());
        tabs.select(tab, false);
    }

    /** اللغة اتغيّرت من الإعدادات: الشاشة بتتبني من جديد في مكانها. */
    @Override
    protected void onStart() {
        super.onStart();
        if (ar == L.ar) return;
        fresh();
        if (loadedOnce) render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lists = Media.lists(this);
        if (openList != null) {
            Media.UserList same = null;
            for (Media.UserList l : lists) if (l.id == openList.id) same = l;
            openList = same;
        }
        if (hasPermission()) {
            if (loadedOnce) render();
            load();
        } else {
            showPermissionState();
            if (!askedOnce) {
                askedOnce = true;
                main.postDelayed(() -> { if (!isFinishing() && !hasPermission()) requestPermission(); }, 700);
            }
        }
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (loadedOnce) render();
    }

    // ---------- شاشة البداية ----------

    /** نفس العلامة اللي النظام فتح بيها: بترمش، ويبان الاسم، وبعدين تروح مكانها فوق. */
    private void opening() {
        final FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(Ui.BG);
        cover.setClickable(true);
        final EyeView eye = new EyeView(this);
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(dp(132), dp(127), Gravity.CENTER);
        cover.addView(eye, ep);
        eye.setTranslationX(dp(6));
        final ImageView word = Ui.wordmark(this);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(dp(172), -2, Gravity.CENTER);
        cover.addView(word, wp);
        word.setTranslationY(dp(118));
        word.setAlpha(0f);
        final ImageView by = Ui.by(this);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(150), -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        bp.bottomMargin = dp(54);
        cover.addView(by, bp);
        by.setAlpha(0f);
        root.addView(cover, new FrameLayout.LayoutParams(-1, -1));
        eye.push(420);
        main.postDelayed(eye::blink, 260);
        word.animate().alpha(1).translationY(dp(104)).setStartDelay(260).setDuration(420).setInterpolator(new DecelerateInterpolator(2)).start();
        by.animate().alpha(1).setStartDelay(480).setDuration(420).start();
        main.postDelayed(() -> {
            if (isDestroyed()) return;
            int[] a = new int[2], b = new int[2];
            eye.getLocationOnScreen(a);
            headerEye.getLocationOnScreen(b);
            float k = headerEye.getWidth() / (float) Math.max(1, eye.getWidth());
            eye.setPivotX(0);
            eye.setPivotY(0);
            float dy = (headerEye.getHeight() - eye.getHeight() * k) / 2;
            headerEye.setAlpha(0f);
            eye.push(500);
            eye.animate().scaleX(k).scaleY(k).translationXBy(b[0] - a[0]).translationYBy(b[1] - a[1] + dy).setDuration(460)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
            word.animate().alpha(0).setStartDelay(0).setDuration(180).start();
            by.animate().alpha(0).setStartDelay(0).setDuration(180).start();
            android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofArgb(Ui.BG, Ui.BG & 0xFFFFFF);
            fade.setDuration(420);
            fade.addUpdateListener(x -> cover.setBackgroundColor((int) x.getAnimatedValue()));
            fade.start();
            cover.setClickable(false);
            main.postDelayed(() -> { headerEye.setAlpha(1f); root.removeView(cover); }, 480);
            stagger();
        }, 1250);
    }

    // ---------- الواجهة ----------

    private View build() {
        root = new FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                // العين اللي فوق بتبص على مكان صباعك
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    if (headerEye.getVisibility() == VISIBLE) headerEye.lookAt(e.getRawX(), e.getRawY());
                    if (empty.getVisibility() == VISIBLE) emptyEye.lookAt(e.getRawX(), e.getRawY());
                } else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) headerEye.setLook(0, 0);
                return super.dispatchTouchEvent(e);
            }
        };
        root.setBackgroundColor(Ui.BG);
        root.setFitsSystemWindows(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(dp(16), dp(10), dp(8), dp(8));
        headerEye = new EyeView(this);
        headerEye.setOnClickListener(v -> { headerEye.blink(); headerEye.push(700); Ui.about(this); });
        headerEye.setContentDescription(L.t("عن OWLVID"));
        headerEye.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        header.addView(headerEye, new LinearLayout.LayoutParams(dp(42), dp(42)));
        backButton = Ui.iconButton(this, GlyphDrawable.BACK, 42, 9, Ui.TEXT);
        backButton.setContentDescription(L.t("رجوع"));
        backButton.setVisibility(View.GONE);
        backButton.setOnClickListener(v -> onBackPressed());
        header.addView(backButton, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, dp(12), 0);
        wordmark = Ui.wordmark(this);
        titles.addView(wordmark, new LinearLayout.LayoutParams(dp(92), -2));
        title = Ui.text(this, "", 19, Ui.TEXT, Ui.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = Ui.text(this, "", 12, Ui.TEXT_2, Ui.REGULAR);
        subtitle.setSingleLine(true);
        subtitle.setPadding(0, dp(5), 0, 0);
        Ui.alignStart(title);
        Ui.alignStart(subtitle);
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));

        pickAll = Ui.text(this, L.t("الكل"), 14.5f, Ui.TEXT, Ui.MEDIUM);
        pickAll.setPadding(dp(16), dp(10), dp(16), dp(10));
        pickAll.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(20)), dp(20)));
        pickAll.setVisibility(View.GONE);
        pickAll.setOnClickListener(v -> {
            boolean none = picked.size() >= shown.size();
            picked.clear();
            if (!none) for (Media.Video x : shown) if (FileActions.can(x)) picked.put(x.uri, x);
            render();
        });
        header.addView(pickAll);
        headButtons = new LinearLayout(this);
        header.addView(headButtons);
        ImageView searchBtn = Ui.iconButton(this, GlyphDrawable.SEARCH, 44, 10, Ui.TEXT);
        searchBtn.setContentDescription(L.t("بحث"));
        searchBtn.setOnClickListener(v -> toggleSearch());
        headButtons.addView(searchBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        sortBtn = Ui.iconButton(this, GlyphDrawable.SORT, 44, 10, Ui.TEXT);
        sortBtn.setContentDescription(L.t("الترتيب والشكل"));
        sortBtn.setOnClickListener(v -> viewSheet());
        headButtons.addView(sortBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        ImageView moreBtn = Ui.iconButton(this, GlyphDrawable.MORE, 44, 10, Ui.TEXT);
        moreBtn.setContentDescription(L.t("المزيد"));
        moreBtn.setOnClickListener(v -> moreSheet());
        headButtons.addView(moreBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        col.addView(header);

        // البحث
        searchBar = new LinearLayout(this);
        searchBar.setGravity(Gravity.CENTER_VERTICAL);
        searchBar.setBackground(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(16)));
        search = new EditText(this);
        search.setHint(L.t("دوّر على فيديو أو مجلد…"));
        search.setHintTextColor(Ui.TEXT_3);
        search.setTextColor(Ui.TEXT);
        search.setTypeface(Ui.REGULAR);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setBackground(null);
        search.setPadding(dp(16), dp(11), dp(8), dp(11));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                render();
                list.setSelection(0);
            }
        });
        searchBar.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView clear = Ui.iconButton(this, GlyphDrawable.CLOSE, 40, 11, Ui.TEXT_2);
        clear.setContentDescription(L.t("اقفل البحث"));
        clear.setOnClickListener(v -> toggleSearch());
        searchBar.addView(clear, new LinearLayout.LayoutParams(dp(40), dp(40)));
        searchBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
        slp.setMargins(dp(16), dp(2), dp(16), dp(8));
        col.addView(searchBar, slp);

        tabs = new TabStrip();
        col.addView(tabs, new LinearLayout.LayoutParams(-1, -2));

        body = new Swipe();
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(28));
        list.setVerticalScrollBarEnabled(false);
        list.setFastScrollEnabled(true);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            private int first, top;
            @Override public void onScrollStateChanged(AbsListView v, int s) {
                if (s == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(AbsListView v, int f, int n, int total) {
                View c = v.getChildAt(0);
                int t = c == null ? 0 : c.getTop(), d = f != first ? (f > first ? 24 : -24) : top - t;
                first = f;
                top = t;
                if (d != 0 && headerEye.getVisibility() == View.VISIBLE) headerEye.push(Math.max(-60, Math.min(60, d * 1.4f)));
            }
        });
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));

        empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(32), 0, dp(32), dp(48));
        emptyEye = new EyeView(this);
        emptyEye.setFollow(true);
        empty.addView(emptyEye, new LinearLayout.LayoutParams(dp(150), dp(145)));
        emptyText = Ui.text(this, "", 15, Ui.TEXT_2, Ui.REGULAR);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setLineSpacing(0, 1.3f);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-2, -2);
        elp.topMargin = dp(24);
        empty.addView(emptyText, elp);
        emptyButton = Ui.text(this, "", 15, Ui.BG, Ui.MEDIUM);
        emptyButton.setGravity(Gravity.CENTER);
        emptyButton.setPadding(dp(26), dp(13), dp(26), dp(13));
        emptyButton.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(24)), dp(24)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.topMargin = dp(22);
        empty.addView(emptyButton, blp);
        // اللي مش بيقرا عربي يلاقي الإنجليزي من أول شاشة
        langButton = Ui.text(this, ar ? "English" : "العربية", 14, Ui.TEXT_2, Ui.MEDIUM);
        langButton.setPadding(dp(22), dp(11), dp(22), dp(11));
        langButton.setBackground(Ui.ripple(null, dp(20)));
        langButton.setOnClickListener(v -> {
            L.set(this, !L.ar);
            fresh();
            showPermissionState();
        });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.topMargin = dp(10);
        empty.addView(langButton, glp);
        empty.setVisibility(View.GONE);
        body.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        col.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        pickBar = new LinearLayout(this);
        pickBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        pickBar.setBackground(Ui.stroke(Ui.SURFACE_2, Ui.LEAD_LIGHT, dp(1), dp(22)));
        pickBar.setElevation(dp(8));
        pickBar.setClickable(true);
        pickButton(GlyphDrawable.MOVE, L.t("نقل"), l -> files.transfer(l, true));
        pickButton(GlyphDrawable.COPY, L.t("نسخ"), l -> files.transfer(l, false));
        pickButton(GlyphDrawable.PLAYLIST, L.t("لقايمة"), this::addToList);
        pickButton(GlyphDrawable.SHARE, L.t("إرسال"), files::share);
        pickButton(GlyphDrawable.DELETE, L.t("مسح"), files::delete);
        pickBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        pp.setMargins(dp(14), 0, dp(14), dp(16));
        root.addView(pickBar, pp);

        // «رجّعه» بعد أي مسح
        undoBar = new LinearLayout(this);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.setPadding(dp(18), dp(6), dp(8), dp(6));
        undoBar.setBackground(Ui.stroke(Ui.SURFACE_2, Ui.LEAD_LIGHT, dp(1), dp(18)));
        undoBar.setElevation(dp(8));
        undoText = Ui.text(this, "", 14, Ui.TEXT, Ui.REGULAR);
        undoText.setSingleLine(true);
        undoText.setEllipsize(TextUtils.TruncateAt.END);
        Ui.alignStart(undoText);
        undoBar.addView(undoText, new LinearLayout.LayoutParams(0, -2, 1));
        TextView u = Ui.text(this, L.t("رجّعه"), 14.5f, Ui.TEXT, Ui.BOLD);
        u.setPadding(dp(16), dp(10), dp(16), dp(10));
        u.setBackground(Ui.ripple(null, dp(12)));
        u.setOnClickListener(v -> {
            Runnable r = undo;
            hideUndo();
            if (r != null) r.run();
        });
        undoBar.addView(u);
        undoBar.setVisibility(View.GONE);
        FrameLayout.LayoutParams up = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        up.setMargins(dp(16), 0, dp(16), dp(20));
        root.addView(undoBar, up);
        return root;
    }

    // ---------- اختيار أكتر من فيديو ----------

    private void pickButton(int glyph, String name, java.util.function.Consumer<List<Media.Video>> then) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(9), 0, dp(8));
        b.setBackground(Ui.ripple(null, dp(16)));
        ImageView i = new ImageView(this);
        i.setImageDrawable(new GlyphDrawable(glyph, Ui.TEXT));
        b.addView(i, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = Ui.text(this, name, 11.5f, Ui.TEXT, Ui.MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(5), 0, 0);
        b.addView(t);
        b.setContentDescription(name);
        Ui.springy(b);
        b.setOnClickListener(v -> {
            if (picked.isEmpty()) return;
            List<Media.Video> l = new ArrayList<>(picked.values());
            Ui.tick(v, false);
            endPick();
            then.accept(l);
        });
        pickButtons.add(b);
        pickBar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void startPick(Media.Video first) {
        hideKeyboard();
        hideUndo();
        picked.clear();
        if (first != null) picked.put(first.uri, first);
        picking = true;
        // الاختيار من الفيديوهات نفسها، فلو واقفين على المجلدات بنفتح «كل الفيديوهات»
        if (!inside() && query.isEmpty() && tab != ALL) {
            tab = ALL;
            Media.setLastTab(this, ALL);
            tabs.select(ALL, false);
            list.setSelection(0);
        }
        render();
        pickBar.setTranslationY(dp(110));
        pickBar.animate().translationY(0).setDuration(300).setInterpolator(new OvershootInterpolator(1.1f)).start();
    }

    private void endPick() {
        picking = false;
        picked.clear();
        render();
    }

    private void pick(Media.Video v) {
        if (!FileActions.can(v)) return;
        if (picked.remove(v.uri) == null) picked.put(v.uri, v);
        Ui.tick(list, false);
        render();
    }

    private void addToList(final List<Media.Video> l) {
        Sheet s = new Sheet(this, L.t("ضيف ") + L.videos(l.size()) + L.t(" لقايمة"));
        s.go(GlyphDrawable.ADD, L.t("قايمة جديدة"), null, () -> {
            String def = L.t("قايمة ") + (lists.size() + 1);
            ask(L.t("قايمة تشغيل جديدة"), def, L.t("اعملها"), n -> {
                Media.UserList u = Media.newList(lists, n.isEmpty() ? def : n);
                u.items.addAll(l);
                Media.saveLists(this, lists);
                toast(L.t("اتضافوا لـ ") + u.name);
                render();
            });
        });
        for (final Media.UserList u : lists) s.go(GlyphDrawable.PLAYLIST, u.name, L.videos(u.items.size()), () -> {
            int n = 0;
            for (Media.Video v : l) if (!Media.contains(u, v)) { u.items.add(v); n++; }
            Media.saveLists(this, lists);
            toast(n == 0 ? L.t("موجودين في ") + u.name + L.t(" أصلاً") : L.t("اتضاف ") + L.videos(n) + L.t(" لـ ") + u.name);
            render();
        });
        s.show();
    }

    /** التبويبات، والخلفية الفضي بتتزحلق للمختار. */
    private final class TabStrip extends HorizontalScrollView {
        private final FrameLayout in = new FrameLayout(MainActivity.this);
        private final LinearLayout line = new LinearLayout(MainActivity.this);
        private final View pill = new View(MainActivity.this);
        private final TextView[] names = new TextView[TABS.length];
        private int at = -1;

        TabStrip() {
            super(MainActivity.this);
            setHorizontalScrollBarEnabled(false);
            setClipToPadding(false);
            setPadding(dp(14), 0, dp(14), dp(8));
            pill.setBackground(Ui.round(Ui.SILVER, dp(19)));
            in.addView(pill, new FrameLayout.LayoutParams(dp(10), dp(38), Gravity.LEFT));
            in.addView(line);
            for (int i = 0; i < TABS.length; i++) {
                final int t = TABS[i];
                TextView n = names[i] = Ui.text(MainActivity.this, L.t(TAB_NAMES[i]), 13.5f, Ui.TEXT_2, Ui.MEDIUM);
                n.setGravity(Gravity.CENTER);
                n.setPadding(dp(15), 0, dp(15), 0);
                n.setBackground(Ui.ripple(null, dp(19)));
                n.setOnClickListener(v -> openTab(t, 0));
                line.addView(n, new LinearLayout.LayoutParams(-2, dp(38)));
            }
            addView(in);
            line.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) place(false); });
        }

        void select(int t, boolean smooth) {
            int k = 0;
            for (int i = 0; i < TABS.length; i++) if (TABS[i] == t) k = i;
            if (k == at) return;
            at = k;
            for (int i = 0; i < names.length; i++) {
                names[i].setTextColor(i == k ? Ui.BG : Ui.TEXT_2);
                names[i].setSelected(i == k);
            }
            place(smooth);
        }

        private void place(boolean smooth) {
            if (at < 0 || names[at].getWidth() == 0) return;
            TextView n = names[at];
            final int w0 = pill.getWidth(), w1 = n.getWidth(), x0 = Math.round(pill.getTranslationX()), x1 = n.getLeft() + line.getLeft();
            pill.animate().cancel();
            if (smooth) {
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0, 1);
                a.setDuration(260);
                a.setInterpolator(new DecelerateInterpolator(1.8f));
                a.addUpdateListener(v -> {
                    float f = (float) v.getAnimatedValue();
                    pill.setTranslationX(x0 + (x1 - x0) * f);
                    pill.getLayoutParams().width = Math.round(w0 + (w1 - w0) * f);
                    pill.requestLayout();
                });
                a.start();
            } else {
                pill.setTranslationX(x1);
                pill.getLayoutParams().width = w1;
                post(pill::requestLayout);
            }
            post(() -> smoothScrollTo(n.getLeft() - (getWidth() - n.getWidth()) / 2, 0));
        }
    }

    /** dir: 0 ضغطة على التبويب، 1 اللي بعده، -1 اللي قبله (بالسحب). */
    private void openTab(int t, int dir) {
        if (t == tab && !inside()) { list.smoothScrollToPosition(0); return; }
        tab = t;
        Media.setLastTab(this, t);
        openFolder = null;
        openList = null;
        openSeries = null;
        tabs.select(t, true);
        render();
        list.setSelection(0);
        if (dir == 0) stagger();
    }

    /** الصفوف بتدخل ورا بعضها. */
    private void stagger() {
        list.post(() -> {
            for (int i = 0; i < list.getChildCount() && i < 12; i++) {
                View c = list.getChildAt(i);
                c.setAlpha(0);
                c.setTranslationY(dp(26));
                c.animate().alpha(1).translationY(0).setStartDelay(i * 28L).setDuration(300).setInterpolator(new DecelerateInterpolator(1.8f)).start();
            }
        });
    }

    // ---------- البيانات ----------

    @Override
    public void filesChanged() {
        lists = Media.lists(this);
        if (openList != null) {
            Media.UserList same = null;
            for (Media.UserList l : lists) if (l.id == openList.id) same = l;
            openList = same;
        }
        if (hasPermission()) load();
    }

    @Override
    public void undo(String what, Runnable back) {
        offerUndo(what, back);
        main.removeCallbacks(hideUndo);
        main.postDelayed(hideUndo, 9000); // ملف اتحرّك فعلًا، فالوقت أطول
    }

    private boolean again;

    private void load() {
        if (loading) { again = true; return; }
        loading = true;
        if (!loadedOnce) {
            empty.setVisibility(View.VISIBLE);
            emptyEye.setAlive(true);
            emptyText.setText(L.t("بدوّر على الفيديوهات…"));
            emptyButton.setVisibility(View.GONE);
            langButton.setVisibility(View.GONE);
        }
        io.execute(() -> {
            final List<Media.Video> v = Media.query(this);
            Media.sort(v, Media.sortMode(this));
            final List<Media.Folder> f = Media.folders(v);
            final List<Series> s = Series.group(v);
            main.post(() -> {
                loading = false;
                if (isFinishing() || isDestroyed()) return;
                if (again) {
                    again = false;
                    load(); // حاجة اتغيّرت وإحنا بنقرا
                    if (loadedOnce) return;
                }
                boolean first = !loadedOnce;
                loadedOnce = true;
                all = v;
                folders = f;
                series = s;
                if (openFolder != null) {
                    Media.Folder same = null;
                    for (Media.Folder x : folders) if (x.id.equals(openFolder.id)) same = x;
                    openFolder = same;
                }
                if (openSeries != null) {
                    Series same = null;
                    for (Series x : series) if (x.title.equals(openSeries.title)) same = x;
                    openSeries = same;
                }
                if (picking) {
                    java.util.Set<Uri> here = new java.util.HashSet<>();
                    for (Media.Video x : all) here.add(x.uri);
                    picked.keySet().retainAll(here);
                }
                render();
                if (first) stagger();
            });
        });
    }

    private boolean inside() { return openFolder != null || openList != null || openSeries != null; }

    private static final Object NEW_LIST = new Object(), CONTINUE = new Object();

    private static final class Line { // صف من الشبكة
        final List<Media.Video> videos = new ArrayList<>();
    }

    private final List<Object> rows = new ArrayList<>();
    private List<Media.Video> shown = new ArrayList<>();

    private void render() {
        if (!hasPermission()) return;
        rows.clear();
        shown = new ArrayList<>();
        boolean searching = query.length() > 0;
        unfinished = Media.unfinished(this, all);
        if (searching) {
            String q = fold(query);
            for (Series s : series) if (fold(s.title).contains(q)) rows.add(s);
            for (Media.Folder f : folders) if (fold(f.name).contains(q)) rows.add(f);
            for (Media.Video v : all) if (fold(v.name).contains(q)) shown.add(v);
        } else if (openList != null) {
            shown.addAll(openList.items);
        } else if (openSeries != null) {
            shown.addAll(openSeries.items);
        } else if (openFolder != null) {
            shown.addAll(openFolder.videos);
            Media.sort(shown, Media.sortMode(this));
        } else {
            if (!unfinished.isEmpty() && tab != LISTS) rows.add(CONTINUE);
            if (tab == ALL) shown.addAll(all);
            else if (tab == LISTS) { rows.add(NEW_LIST); rows.addAll(lists); }
            else if (tab == SERIES) rows.addAll(series);
            else rows.addAll(folders);
        }
        if (picking) rows.clear();
        boolean grid = Media.grid(this) && openList == null && openSeries == null;
        if (grid) {
            int n = columns();
            for (int i = 0; i < shown.size(); i += n) {
                Line l = new Line();
                l.videos.addAll(shown.subList(i, Math.min(shown.size(), i + n)));
                rows.add(l);
            }
        } else rows.addAll(shown);
        adapter.notifyDataSetChanged();
        list.setFastScrollEnabled(rows.size() > 24);

        boolean in = inside() && !searching || picking;
        headerEye.setVisibility(in ? View.GONE : View.VISIBLE);
        backButton.setVisibility(in ? View.VISIBLE : View.GONE);
        wordmark.setVisibility(in ? View.GONE : View.VISIBLE);
        title.setVisibility(in ? View.VISIBLE : View.GONE);
        tabs.setVisibility(in || searching ? View.GONE : View.VISIBLE);
        pickBar.setVisibility(picking ? View.VISIBLE : View.GONE);
        pickAll.setVisibility(picking ? View.VISIBLE : View.GONE);
        headButtons.setVisibility(picking ? View.GONE : View.VISIBLE);
        backButton.setImageDrawable(new GlyphDrawable(picking ? GlyphDrawable.CLOSE : GlyphDrawable.BACK, Ui.TEXT));
        backButton.setContentDescription(picking ? L.t("اقفل الاختيار") : L.t("رجوع"));
        list.setPadding(0, dp(4), 0, dp(picking ? 100 : 28));
        if (picking) {
            long total = 0;
            for (Media.Video v : picked.values()) total += Math.max(0, v.size);
            title.setText(picked.isEmpty() ? L.t("اختار فيديوهات") : L.f("اخترت %s", L.videos(picked.size())));
            subtitle.setText(picked.isEmpty() ? L.t("اضغط على الفيديو عشان تختاره") : Ui.size(total));
            pickAll.setText(!shown.isEmpty() && picked.size() >= shown.size() ? L.t("ولا واحد") : L.t("الكل"));
            for (View b : pickButtons) {
                b.setEnabled(!picked.isEmpty());
                b.setAlpha(picked.isEmpty() ? .35f : 1f);
            }
        } else if (openList != null && in) {
            title.setText(openList.name);
            subtitle.setText(L.videos(openList.items.size()) + L.dot() + Ui.time(totalDuration(openList.items)));
        } else if (openSeries != null && in) {
            title.setText(openSeries.title);
            subtitle.setText(L.episodes(openSeries.items.size()) + L.dot() + L.f("شفت %s", openSeries.seen(this)));
        } else if (in) {
            title.setText(openFolder.name);
            subtitle.setText(L.videos(openFolder.videos.size()) + L.dot() + Ui.size(openFolder.totalSize));
        } else {
            subtitle.setText(all.isEmpty() ? L.t("مشغّل الفيديو بتاعك") : L.videos(all.size()) + L.dot() + L.folders(folders.size()));
        }

        boolean none = rows.isEmpty() || rows.size() == 1 && rows.get(0) == CONTINUE && tab == SERIES;
        empty.setVisibility(none ? View.VISIBLE : View.GONE);
        emptyEye.setAlive(none);
        if (none) {
            emptyButton.setVisibility(View.GONE);
            langButton.setVisibility(View.GONE);
            emptyText.setText(!loadedOnce ? L.t("بدوّر على الفيديوهات…") : searching ? L.t("مفيش حاجة بالاسم ده")
                    : openList != null ? L.t("القايمة فاضية\nاضغط ضغطة طويلة على أي فيديو عشان تضيفه هنا")
                    : tab == SERIES && !all.isEmpty() ? L.t("لسه مفيش مسلسلات\nأول ما يكون عندك حلقتين من نفس المسلسل هيتجمّعوا هنا لوحدهم")
                    : L.t("مفيش فيديوهات على الموبايل لسه"));
        }
    }

    /** البحث مايفرقش بين الألف بهمزة ومن غيرها ولا بين التاء والهاء. */
    private static String fold(String s) {
        return Series.latinDigits(s).toLowerCase(Locale.ROOT).replaceAll("[\u064B-\u0652\u0640]", "").replaceAll("[أإآ]", "ا").replace('ة', 'ه').replace('ى', 'ي');
    }

    private int columns() {
        int w = getResources().getConfiguration().screenWidthDp;
        return Math.max(2, w / 190);
    }

    private static long totalDuration(List<Media.Video> l) {
        long t = 0;
        for (Media.Video v : l) t += Math.max(0, v.duration);
        return t;
    }

    // ---------- الفتح والتشغيل ----------

    private void open(Object o) {
        hideKeyboard();
        if (searchBar.getVisibility() == View.VISIBLE) closeSearch();
        openFolder = o instanceof Media.Folder ? (Media.Folder) o : null;
        openList = o instanceof Media.UserList ? (Media.UserList) o : null;
        openSeries = o instanceof Series ? (Series) o : null;
        render();
        list.setSelection(0);
        stagger();
        if (openSeries != null) {
            int at = openSeries.items.indexOf(openSeries.next(this));
            if (at > 3) list.post(() -> list.setSelectionFromTop(at, dp(80)));
        }
    }

    private void play(List<Media.Video> playlist, Media.Video v) { play(playlist, v, false); }

    /** goOn: داس «كمّل» بنفسه، فبنكمّل حتى لو الإعداد مقفول. */
    private void play(List<Media.Video> playlist, Media.Video v, boolean goOn) {
        Media.Playlist.items = playlist;
        Intent i = new Intent(this, PlayerActivity.class);
        i.setData(v.uri);
        i.putExtra(PlayerActivity.EXTRA_NAME, v.name);
        i.putExtra(PlayerActivity.EXTRA_GO_ON, goOn);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** يكمّل فيديو من «كمّل المشاهدة»، واللي بعده من نفس المسلسل أو المجلد. */
    private void resume(Media.Video v) {
        List<Media.Video> pl = new ArrayList<>();
        for (Series s : series) if (pl.isEmpty() && s.items.contains(v)) pl.addAll(s.items);
        if (pl.isEmpty()) for (Media.Folder f : folders) if (f.id.equals(v.folderId)) {
            pl.addAll(f.videos);
            Media.sort(pl, Media.sortMode(this));
        }
        play(pl, v, true);
    }

    // ---------- لوحات الهيدر ----------

    private void viewSheet() {
        if (openList != null && query.isEmpty()) { listSortSheet(); return; }
        Sheet s = new Sheet(this, L.t("الترتيب والشكل"));
        s.section(L.t("رتّب بـ"));
        String[] names = Media.SORT_NAMES;
        int cur = Media.sortMode(this);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            s.choice(L.t(names[i]), null, i == cur, () -> {
                s.close();
                Media.setSortMode(this, k);
                Media.sort(all, k);
                render();
                stagger();
            });
        }
        s.section(L.t("شكل الفيديوهات"));
        boolean g = Media.grid(this);
        s.choice(L.t("صفوف"), null, !g, () -> { s.close(); Media.setGrid(this, false); render(); stagger(); });
        s.choice(L.t("شبكة صور"), null, g, () -> { s.close(); Media.setGrid(this, true); render(); stagger(); });
        s.show();
    }

    private void listSortSheet() {
        Sheet s = new Sheet(this, L.t("رتّب القايمة"));
        String[] names = {L.t("بالاسم (أ ← ي)"), L.t("بالاسم (ي ← أ)"), L.t("الأقصر الأول"), L.t("الأطول الأول"), L.t("اعكس الترتيب"), L.t("لخبط الترتيب")};
        for (int i = 0; i < names.length; i++) {
            final int id = i;
            s.go(0, names[i], null, () -> {
                if (openList == null) return;
                List<Media.Video> it = openList.items;
                final List<Media.Video> was = new ArrayList<>(it);
                if (id == 4) Collections.reverse(it);
                else if (id == 5) Collections.shuffle(it);
                else {
                    Comparator<Media.Video> byName = (a, b) -> a.name.toLowerCase(Locale.ROOT).compareTo(b.name.toLowerCase(Locale.ROOT));
                    Comparator<Media.Video> byTime = (a, b) -> Long.compare(a.duration, b.duration);
                    Collections.sort(it, id == 0 ? byName : id == 1 ? Collections.reverseOrder(byName) : id == 2 ? byTime : Collections.reverseOrder(byTime));
                }
                Media.saveLists(this, lists);
                render();
                stagger();
                final Media.UserList l = openList;
                offerUndo(L.t("القايمة اترتّبت"), () -> { l.items.clear(); l.items.addAll(was); Media.saveLists(this, lists); render(); });
            });
        }
        s.show();
    }

    private void moreSheet() {
        Sheet s = new Sheet(this, L.t("المزيد"));
        s.go(GlyphDrawable.PLAYLIST, L.t("قايمة تشغيل جديدة"), null, () -> createList(null));
        if (!all.isEmpty()) s.go(GlyphDrawable.SELECT, L.t("اختار أكتر من فيديو"), L.t("انقلهم أو انسخهم أو امسحهم مرة واحدة"), () -> startPick(null));
        if (FileJobs.hasBin()) s.go(GlyphDrawable.DELETE, L.t("سلة المحذوفات"), L.t("رجّع اللي مسحته"), files::bin);
        s.go(GlyphDrawable.TUNE, L.t("الإعدادات"), L.t("اللغة والشكل والصوت والترجمة"), () -> {
            startActivity(new Intent(this, SettingsActivity.class));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        });
        s.go(GlyphDrawable.INFO, L.t("عن OWLVID"), null, () -> Ui.about(this));
        s.show();
    }

    // ---------- البحث ----------

    private void toggleSearch() {
        if (searchBar.getVisibility() == View.VISIBLE) { closeSearch(); return; }
        searchBar.setVisibility(View.VISIBLE);
        searchBar.setAlpha(0);
        searchBar.setTranslationY(-dp(12));
        searchBar.animate().alpha(1).translationY(0).setDuration(200).start();
        search.requestFocus();
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeSearch() {
        search.setText("");
        searchBar.setVisibility(View.GONE);
        hideKeyboard();
    }

    private void hideKeyboard() {
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    @Override
    public void onBackPressed() {
        if (picking) endPick();
        else if (searchBar.getVisibility() == View.VISIBLE) closeSearch();
        else if (inside()) {
            openList = null;
            openFolder = null;
            openSeries = null;
            render();
            stagger();
        } else super.onBackPressed();
    }

    // ---------- قوايم التشغيل ----------

    private void ask(String heading, String value, String ok, java.util.function.Consumer<String> then) {
        Sheet s = new Sheet(this, heading);
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setHint(L.t("اسم القايمة"));
        e.setText(value);
        e.setSelectAllOnFocus(true);
        e.setTextColor(Ui.TEXT);
        e.setTypeface(Ui.REGULAR);
        e.setHintTextColor(Ui.TEXT_3);
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setBackground(Ui.stroke(Ui.BG, Ui.LEAD_LIGHT, dp(1), dp(14)));
        e.setPadding(dp(16), dp(13), dp(16), dp(13));
        s.body.addView(e, new LinearLayout.LayoutParams(-1, -2));
        s.button(ok, true, () -> { s.close(); then.accept(e.getText().toString().trim()); });
        s.show();
        e.requestFocus();
        e.postDelayed(() -> ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT), 320);
    }

    /** يعمل قايمة جديدة، ولو فيه فيديو بيضيفه فيها على طول. */
    private void createList(final Media.Video add) {
        String def = L.t("قايمة ") + (lists.size() + 1);
        ask(L.t("قايمة تشغيل جديدة"), def, L.t("اعملها"), n -> {
            if (n.isEmpty()) n = def;
            Media.UserList l = Media.newList(lists, n);
            if (add != null) l.items.add(add);
            Media.saveLists(this, lists);
            toast(add != null ? L.t("اتضاف لـ ") + n : L.t("القايمة اتعملت"));
            render();
        });
    }

    private void addToList(final Media.Video v) {
        if (lists.isEmpty()) { createList(v); return; }
        Sheet s = new Sheet(this, L.t("ضيف لقايمة تشغيل"));
        s.go(GlyphDrawable.ADD, L.t("قايمة جديدة"), null, () -> createList(v));
        for (final Media.UserList l : lists) {
            boolean in = Media.contains(l, v);
            s.choice(l.name, L.videos(l.items.size()), in, () -> {
                s.close();
                if (in) { toast(L.t("موجود في ") + l.name + L.t(" أصلاً")); return; }
                l.items.add(v);
                Media.saveLists(this, lists);
                toast(L.t("اتضاف لـ ") + l.name);
            });
        }
        s.show();
    }

    private void listOptions(final Media.UserList l) {
        Sheet s = new Sheet(this, l.name);
        s.go(GlyphDrawable.PLAY, L.t("شغّل القايمة"), null, () -> {
            if (l.items.isEmpty()) toast(L.t("القايمة فاضية"));
            else play(new ArrayList<>(l.items), l.items.get(0));
        });
        s.go(GlyphDrawable.TUNE, L.t("غيّر الاسم"), null, () -> ask(L.t("غيّر الاسم"), l.name, L.t("احفظ"), n -> {
            if (n.isEmpty()) return;
            l.name = n;
            Media.saveLists(this, lists);
            render();
        }));
        s.go(GlyphDrawable.DELETE, L.t("امسح القايمة"), L.t("الفيديوهات نفسها مش هتتمسح"), () -> {
            final int at = lists.indexOf(l);
            if (at < 0) return;
            lists.remove(l);
            Media.saveLists(this, lists);
            render();
            offerUndo(L.t("اتمسحت «") + l.name + L.t("»"), () -> {
                lists.add(Math.min(at, lists.size()), l);
                Media.saveLists(this, lists);
                render();
            });
        });
        s.show();
    }

    private void moveItem(int from, int to) {
        if (openList == null) return;
        List<Media.Video> it = openList.items;
        if (from < 0 || from >= it.size() || to < 0 || to >= it.size() || from == to) return;
        it.add(to, it.remove(from));
        Media.saveLists(this, lists);
        render();
    }

    private void removeItem(final int idx) {
        if (openList == null || idx < 0 || idx >= openList.items.size()) return;
        final Media.UserList l = openList;
        final Media.Video v = l.items.remove(idx);
        Media.saveLists(this, lists);
        render();
        offerUndo(L.t("اتشال من القايمة"), () -> {
            l.items.add(Math.min(idx, l.items.size()), v);
            Media.saveLists(this, lists);
            render();
        });
    }

    private void offerUndo(String what, Runnable back) {
        undo = back;
        undoText.setText(what);
        undoBar.setVisibility(View.VISIBLE);
        undoBar.setTranslationY(dp(90));
        undoBar.animate().translationY(0).setDuration(280).setInterpolator(new OvershootInterpolator(1.1f)).start();
        main.removeCallbacks(hideUndo);
        main.postDelayed(hideUndo, 5000);
    }

    private final Runnable hideUndo = this::hideUndo;

    private void hideUndo() {
        undo = null;
        main.removeCallbacks(hideUndo);
        undoBar.animate().translationY(dp(90)).setDuration(180).withEndAction(() -> { if (undo == null) undoBar.setVisibility(View.GONE); }).start();
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show(); }

    // ---------- لوحة الفيديو ----------

    private void videoSheet(final Media.Video v) {
        Ui.tick(list, true);
        Sheet s = new Sheet(this, null);
        // معاينة بتتحرك من جوّه الفيديو نفسه
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(Ui.round(Ui.SURFACE_2, dp(16)));
        Ui.clipRound(frame, dp(16));
        final ImageView a = new ImageView(this), b = new ImageView(this);
        for (ImageView i : new ImageView[]{a, b}) {
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(i, new FrameLayout.LayoutParams(-1, -1));
        }
        Bitmap first = Media.Thumbs.cached(v);
        if (first != null) a.setImageBitmap(first); else Media.Thumbs.load(this, v, a);
        s.body.addView(frame, new LinearLayout.LayoutParams(-1, dp(178)));
        final boolean[] gone = {false};
        s.onClose(() -> gone[0] = true);
        preview(v, a, b, gone);
        TextView n = Ui.text(this, Ui.title(v.name), 16, Ui.TEXT, Ui.MEDIUM);
        n.setMaxLines(3);
        Ui.alignStart(n);
        n.setPadding(0, dp(14), 0, dp(4));
        s.body.addView(n);
        String info = info(v);
        s.note(info + (v.folder == null || v.folder.isEmpty() ? "" : L.t("\nفي مجلد ") + v.folder)).setPadding(0, 0, 0, dp(8));

        final long pos = Media.position(this, v.uri);
        if (pos > 0) {
            s.go(GlyphDrawable.PLAY, L.t("كمّل من ") + Ui.time(pos), null, () -> play(new ArrayList<>(shown.contains(v) ? shown : Collections.singletonList(v)), v, true));
            s.go(GlyphDrawable.REPLAY, L.t("شغّله من الأول"), null, () -> { Media.forgetPosition(this, v.uri); onVideo(v); });
        } else s.go(GlyphDrawable.PLAY, L.t("شغّل"), null, () -> onVideo(v));
        if (FileActions.can(v)) {
            s.section(L.t("الملف"));
            s.tile(GlyphDrawable.RENAME, L.t("غيّر الاسم"), false, () -> files.rename(v));
            s.tile(GlyphDrawable.MOVE, L.t("انقله"), false, () -> files.transfer(Collections.singletonList(v), true));
            s.tile(GlyphDrawable.COPY, L.t("انسخه"), false, () -> files.transfer(Collections.singletonList(v), false));
            s.tile(GlyphDrawable.DELETE, L.t("امسحه"), false, () -> files.delete(Collections.singletonList(v)));
        }
        final boolean seen = Media.seen(this, v.uri);
        s.go(GlyphDrawable.SEEN, seen ? L.t("علّم إنك لسه مشوفتوش") : L.t("علّم إنك شفته"), null, () -> markSeen(v));
        s.go(GlyphDrawable.ADD, L.t("ضيف لقايمة تشغيل"), null, () -> addToList(v));
        s.go(GlyphDrawable.HEADPHONES, L.t("استخرج الصوت MP3"), null, () -> Clips.mp3(this, v.uri, v.name));
        if (v.id >= 0) s.go(GlyphDrawable.SHARE, L.t("ابعته لحد"), null, () -> Clips.share(this, v.uri, "video/*"));
        if (FileActions.can(v)) s.go(GlyphDrawable.SELECT, L.t("اختار معاه فيديوهات تانية"), null, () -> startPick(v));
        s.go(GlyphDrawable.INFO, L.t("التفاصيل"), null, () -> details(v));
        final int idx = openList != null && query.isEmpty() ? openList.items.indexOf(v) : -1;
        if (idx >= 0) {
            s.section(L.t("في القايمة"));
            if (idx > 0) s.go(GlyphDrawable.UP, L.t("طلّعه لفوق"), null, () -> moveItem(idx, idx - 1));
            if (idx < openList.items.size() - 1) s.go(GlyphDrawable.DOWN, L.t("نزّله لتحت"), null, () -> moveItem(idx, idx + 1));
            s.go(GlyphDrawable.DELETE, L.t("شيله من القايمة"), null, () -> removeItem(idx));
        }
        s.show();
    }

    private void details(Media.Video v) {
        Sheet s = new Sheet(this, L.t("التفاصيل"));
        java.io.File f = v.path != null ? new java.io.File(v.path) : FileJobs.file(this, v.uri);
        String x = FileJobs.ext(v.name).replace(".", "").toUpperCase(Locale.ROOT);
        String day = "";
        if (v.dateAdded > 0) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(v.dateAdded * 1000);
            day = c.get(java.util.Calendar.DAY_OF_MONTH) + "/" + (c.get(java.util.Calendar.MONTH) + 1) + "/" + c.get(java.util.Calendar.YEAR);
        }
        String[][] all = {{L.t("الاسم"), Ui.title(v.name)}, {L.t("النوع"), x}, {L.t("المدة"), v.duration > 0 ? Ui.time(v.duration) : ""},
                {L.t("المقاس"), v.width > 0 ? "\u200e" + v.width + " × " + v.height : ""}, {L.t("الحجم"), Ui.size(v.size)}, {L.t("اتضاف يوم"), day},
                {L.t("مكانه"), f == null || f.getParent() == null ? "" : "\u200e" + f.getParent()}};
        for (String[] l : all) {
            if (l[1].isEmpty()) continue;
            s.section(l[0]);
            TextView t = s.note(l[1]);
            t.setTextColor(Ui.TEXT);
            t.setTextIsSelectable(true);
            t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        }
        s.show();
    }

    private void preview(final Media.Video v, final ImageView a, final ImageView b, final boolean[] gone) {
        new Thread(() -> {
            Native.Grabber g = Native.Grabber.open(getApplicationContext(), v.uri);
            if (g == null) return;
            try {
                final List<Bitmap> f = new ArrayList<>();
                for (int i = 0; i < 8 && !gone[0]; i++) {
                    final Bitmap p = g.at(g.duration * (2 * i + 1) / 16, 640, 360);
                    if (p != null) f.add(p);
                }
                if (f.size() < 2) return;
                for (int i = 0; !gone[0]; i++) {
                    final Bitmap p = f.get(i % f.size());
                    final ImageView top = i % 2 == 0 ? b : a, under = i % 2 == 0 ? a : b;
                    main.post(() -> {
                        if (gone[0]) return;
                        top.setImageBitmap(p);
                        top.bringToFront();
                        top.setAlpha(0f);
                        top.setScaleX(1.08f);
                        top.setScaleY(1.08f);
                        top.animate().alpha(1).scaleX(1).scaleY(1).setDuration(420).start();
                    });
                    Thread.sleep(1150);
                }
            } catch (Throwable ignored) {
            } finally {
                g.close();
            }
        }, "owl preview").start();
    }

    private void markSeen(Media.Video v) {
        final boolean was = Media.seen(this, v.uri);
        Media.setSeen(this, v.uri, !was);
        render();
        toast(was ? L.t("رجع كأنك مشوفتوش") : L.t("اتعلّم إنك شفته"));
    }

    private String info(Media.Video v) {
        StringBuilder m = new StringBuilder();
        for (String x : new String[]{v.duration > 0 ? Ui.time(v.duration) : "", Ui.resolution(v.width, v.height), Ui.size(v.size)}) {
            if (x.isEmpty()) continue;
            if (m.length() > 0) m.append(L.dot());
            m.append(x);
        }
        return m.toString();
    }

    private void onVideo(Media.Video v) {
        if (picking) pick(v);
        else play(new ArrayList<>(shown.contains(v) ? shown : Collections.singletonList(v)), v);
    }

    // ---------- الإذن ----------

    private boolean granted(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private boolean hasPermission() {
        if (Build.VERSION.SDK_INT >= 34 && granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")) return true;
        if (Build.VERSION.SDK_INT >= 33) return granted("android.permission.READ_MEDIA_VIDEO");
        return granted(Manifest.permission.READ_EXTERNAL_STORAGE);
    }

    private String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34)
            return new String[]{"android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"};
        if (Build.VERSION.SDK_INT >= 33) return new String[]{"android.permission.READ_MEDIA_VIDEO"};
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private void requestPermission() { requestPermissions(permissions(), REQ_PERMISSION); }

    private void showPermissionState() {
        rows.clear();
        adapter.notifyDataSetChanged();
        empty.setVisibility(View.VISIBLE);
        emptyEye.setAlive(true);
        emptyText.setText(L.t("OWLVID محتاج يشوف الفيديوهات اللي على موبايلك\nعشان يعرضهالك في مكان واحد"));
        emptyButton.setVisibility(View.VISIBLE);
        langButton.setVisibility(View.VISIBLE);
        final boolean blocked = askedOnce && !shouldShowRequestPermissionRationale(permissions()[0]);
        emptyButton.setText(blocked ? L.t("افتح الإعدادات") : L.t("اسمح بالوصول"));
        emptyButton.setOnClickListener(v -> {
            if (blocked) startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
            else requestPermission();
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        Clips.onPermission(this, code, results);
        files.permission(code, results);
        if (code != REQ_PERMISSION) return;
        if (hasPermission()) load();
        else showPermissionState();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        files.result(code, result);
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(float v) { return Ui.dp(this, v); }

    // ---------- السحب ----------

    /** السحب بالعرض: بين التبويبات، أو على صف الفيديو نفسه، أو تحريك صف في القايمة. */
    private final class Swipe extends FrameLayout {
        private final int slop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float x0, y0;
        private VideoRow row;
        private boolean on, passed;
        private VelocityTracker speed;

        Swipe() { super(MainActivity.this); }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (drag != null) {
                int a = e.getActionMasked();
                if (a != MotionEvent.ACTION_UP && a != MotionEvent.ACTION_CANCEL) return true;
                drag.move(e); // اترفع من غير ما يتحرّك
                return false;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getX();
                    y0 = e.getY();
                    on = false;
                    row = null;
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dx = Math.abs(e.getX() - x0), dy = Math.abs(e.getY() - y0);
                    if (!on && dx > slop * 1.5f && dx > dy * 1.8f && !onStrip()) return begin(e);
            }
            return false;
        }

        private View child() {
            int at = list.pointToPosition((int) x0, (int) y0);
            return at < 0 ? null : list.getChildAt(at - list.getFirstVisiblePosition());
        }

        private boolean onStrip() {
            View c = child();
            return c != null && c.getTag() instanceof Strip;
        }

        private boolean begin(MotionEvent e) {
            if (picking || !hasPermission() || !query.isEmpty() && !inside()) return false;
            if (inside()) {
                View c = child();
                if (c == null || !(c.getTag() instanceof VideoRow)) return false;
                row = (VideoRow) c.getTag();
            }
            on = true;
            passed = false;
            speed = VelocityTracker.obtain();
            x0 = e.getX();
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }

        @Override
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        public boolean onTouchEvent(MotionEvent e) {
            if (drag != null) { drag.move(e); return true; }
            if (!on) return true;
            speed.addMovement(e);
            float dx = e.getX() - x0;
            boolean end = e.getActionMasked() == MotionEvent.ACTION_UP, cancel = e.getActionMasked() == MotionEvent.ACTION_CANCEL;
            if (row != null) {
                float go = Math.signum(dx) * (float) (dp(150) * (1 - Math.exp(-Math.abs(dx) / dp(130))));
                boolean far = Math.abs(dx) > dp(90);
                if (far != passed) { passed = far; Ui.tick(this, false); }
                row.reveal(go, far);
                if (end || cancel) {
                    final VideoRow r = row;
                    r.front.animate().translationX(0).setDuration(240).setInterpolator(new DecelerateInterpolator(2)).withEndAction(() -> {
                        r.back.setVisibility(View.INVISIBLE);
                        if (far && end) r.swiped(dx > 0);
                    }).start();
                }
            } else {
                int k = 0;
                for (int i = 0; i < TABS.length; i++) if (TABS[i] == tab) k = i;
                int to = k + (dx > 0 == L.ar ? 1 : -1); // التبويبات ماشية مع اتجاه اللغة
                boolean can = to >= 0 && to < TABS.length;
                View moving = empty.getVisibility() == VISIBLE ? empty : list;
                list.setTranslationX(can ? dx * .55f : dx * .14f);
                empty.setTranslationX(list.getTranslationX());
                moving.setAlpha(1 - Math.min(.7f, Math.abs(list.getTranslationX()) / getWidth()));
                if (end || cancel) {
                    speed.computeCurrentVelocity(1000);
                    float vx = speed.getXVelocity();
                    boolean change = can && end && (Math.abs(dx) > getWidth() * .3f || Math.abs(vx) > dp(550) && Math.signum(vx) == Math.signum(dx));
                    if (change) {
                        final float out = Math.signum(dx) * getWidth() * .5f;
                        final int t = TABS[to];
                        slide(out, 0f, 110, () -> {
                            openTab(t, dx > 0 ? 1 : -1);
                            list.setTranslationX(-out * .5f);
                            empty.setTranslationX(-out * .5f);
                            slide(0, 1f, 220, null);
                        });
                    } else slide(0, 1f, 200, null);
                }
            }
            if (end || cancel) {
                on = false;
                speed.recycle();
                speed = null;
            }
            return true;
        }

        private void slide(float x, float alpha, int ms, Runnable then) {
            for (View v : new View[]{list, empty})
                v.animate().translationX(x).alpha(alpha).setDuration(ms).setInterpolator(new DecelerateInterpolator(1.6f)).withEndAction(v == list ? then : null).start();
        }
    }

    private Drag drag;

    /** صف ممسوك بيتنقل لمكانه الجديد في القايمة. */
    private final class Drag {
        final ImageView ghost = new ImageView(MainActivity.this);
        final int from;
        final float grab;
        int at;

        Drag(VideoRow r, float rawY) {
            at = from = r.index;
            Bitmap b = Bitmap.createBitmap(Math.max(1, r.view.getWidth()), Math.max(1, r.view.getHeight()), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(Ui.SURFACE_2);
            r.front.draw(c);
            ghost.setImageBitmap(b);
            ghost.setElevation(dp(10));
            Ui.clipRound(ghost, dp(14));
            int[] l = new int[2];
            body.getLocationOnScreen(l);
            grab = rawY - l[1] - r.view.getTop() - list.getTop();
            body.addView(ghost, new FrameLayout.LayoutParams(b.getWidth(), b.getHeight()));
            ghost.setTranslationY(r.view.getTop());
            ghost.animate().scaleX(1.03f).scaleY(1.03f).setDuration(120).start();
            Ui.tick(ghost, true);
        }

        void move(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                body.removeView(ghost);
                drag = null;
                Media.saveLists(MainActivity.this, lists);
                render();
                return;
            }
            float y = e.getY() - grab, mid = y + ghost.getHeight() / 2f;
            ghost.setTranslationY(y);
            if (mid < dp(70)) list.scrollListBy(-dp(9));
            else if (mid > body.getHeight() - dp(70)) list.scrollListBy(dp(9));
            int p = list.pointToPosition(list.getWidth() / 2, Math.round(Math.max(1, Math.min(body.getHeight() - 2, mid))));
            if (p >= 0 && p != at && openList != null && p < openList.items.size()) {
                openList.items.add(p, openList.items.remove(at));
                at = p;
                Ui.tick(ghost, false);
                render();
            }
        }
    }

    // ---------- الصفوف ----------

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 5; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return false; }

        @Override
        public int getItemViewType(int i) {
            Object o = rows.get(i);
            return o == CONTINUE ? 2 : o instanceof Media.Video ? 1 : o instanceof Line ? 3 : o instanceof Series ? 4 : 0;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            final Object o = rows.get(position);
            if (o == CONTINUE) {
                Strip s = convert != null ? (Strip) convert.getTag() : new Strip();
                s.bind();
                return s.view;
            }
            if (o instanceof Line) {
                GridLine g = convert != null && ((GridLine) convert.getTag()).cells.length == columns() ? (GridLine) convert.getTag() : new GridLine(columns());
                g.bind((Line) o);
                return g.view;
            }
            if (o instanceof Series) {
                SeriesRow r = convert != null ? (SeriesRow) convert.getTag() : new SeriesRow();
                r.bind((Series) o);
                return r.view;
            }
            if (o instanceof Media.Video) {
                VideoRow r = convert != null ? (VideoRow) convert.getTag() : new VideoRow();
                r.bind((Media.Video) o, openList != null && query.isEmpty() ? position : -1);
                return r.view;
            }
            FolderRow r = convert != null ? (FolderRow) convert.getTag() : new FolderRow();
            r.view.setOnLongClickListener(null);
            r.view.setLongClickable(false);
            if (o == NEW_LIST) {
                r.bind(GlyphDrawable.ADD, L.t("قايمة تشغيل جديدة"), L.t("اعمل قايمة ورتّبها على مزاجك"), null);
                r.view.setOnClickListener(v -> createList(null));
            } else if (o instanceof Media.UserList) {
                final Media.UserList l = (Media.UserList) o;
                r.bind(GlyphDrawable.PLAYLIST, l.name, L.videos(l.items.size()) + L.dot() + Ui.time(totalDuration(l.items)), l.items.isEmpty() ? null : l.items.get(0));
                r.view.setOnClickListener(v -> open(l));
                r.view.setOnLongClickListener(v -> { Ui.tick(v, true); listOptions(l); return true; });
            } else {
                final Media.Folder f = (Media.Folder) o;
                r.bind(GlyphDrawable.FOLDER, f.name, L.videos(f.videos.size()) + L.dot() + Ui.size(f.totalSize), f.videos.isEmpty() ? null : f.videos.get(0));
                r.view.setOnClickListener(v -> open(f));
            }
            return r.view;
        }
    }

    private TextView small(String s, float size, int color) {
        TextView t = Ui.text(this, s, size, color, Ui.REGULAR);
        Ui.alignStart(t);
        t.setTextDirection(L.text());
        return t;
    }

    private final class FolderRow {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final TextView name, meta;
        final ImageView icon = new ImageView(MainActivity.this), badge = new ImageView(MainActivity.this);
        final Thumb cover = new Thumb(13);

        FolderRow() {
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(16), dp(8), dp(16), dp(8));
            view.setBackground(Ui.ripple(null, 0));
            // صورة أول فيديو، وعليها علامة مجلد أو قايمة. والفاضي بعلامته بس.
            FrameLayout pic = new FrameLayout(MainActivity.this);
            icon.setPadding(dp(17), dp(17), dp(17), dp(17));
            icon.setBackground(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(13)));
            pic.addView(icon, new FrameLayout.LayoutParams(-1, -1));
            pic.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            badge.setBackground(Ui.round(0xD0101112, dp(8)));
            badge.setPadding(dp(5), dp(5), dp(5), dp(5));
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.BOTTOM | Gravity.LEFT);
            bp.setMargins(dp(5), 0, 0, dp(5));
            pic.addView(badge, bp);
            view.addView(pic, new LinearLayout.LayoutParams(dp(104), dp(60)));
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPaddingRelative(dp(15), 0, 0, 0);
            name = Ui.text(MainActivity.this, "", 16, Ui.TEXT, Ui.MEDIUM);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            Ui.alignStart(name);
            meta = small("", 12.5f, Ui.TEXT_2);
            meta.setPadding(0, dp(5), 0, 0);
            col.addView(name);
            col.addView(meta);
            view.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            Ui.springy(view);
            view.setTag(this);
        }

        void bind(int glyph, String n, String m, Media.Video first) {
            icon.setImageDrawable(new GlyphDrawable(glyph, Ui.SILVER));
            badge.setImageDrawable(new GlyphDrawable(glyph, Ui.TEXT));
            badge.setVisibility(first == null ? View.GONE : View.VISIBLE);
            cover.setVisibility(first == null ? View.GONE : View.VISIBLE);
            if (first != null) cover.only(first);
            name.setText(n);
            meta.setText(m);
        }
    }

    /** صورة الفيديو ومدته وشريط اللي اتشاف. */
    private final class Thumb extends FrameLayout {
        final ImageView image = new ImageView(MainActivity.this), check = new ImageView(MainActivity.this);
        final TextView time;
        final ImageView pick = new ImageView(MainActivity.this);
        private float seen;
        private final android.graphics.Paint bar = new android.graphics.Paint();

        Thumb(int radius) {
            super(MainActivity.this);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setBackground(Ui.round(Ui.SURFACE_2, dp(radius)));
            Ui.clipRound(this, dp(radius));
            ImageView none = new ImageView(MainActivity.this);
            none.setImageDrawable(new GlyphDrawable(GlyphDrawable.VIDEO, Ui.LEAD_LIGHT));
            addView(none, new LayoutParams(dp(30), dp(30), Gravity.CENTER));
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(image, new LayoutParams(-1, -1));
            time = Ui.text(MainActivity.this, "", 11, Color.WHITE, Ui.MEDIUM);
            time.setBackground(Ui.round(0xC8000000, dp(6)));
            time.setPadding(dp(6), dp(2), dp(6), dp(2));
            LayoutParams tp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.LEFT);
            tp.setMargins(dp(6), 0, dp(6), dp(8));
            addView(time, tp);
            check.setImageDrawable(new GlyphDrawable(GlyphDrawable.CHECK, Ui.BG));
            check.setBackground(Ui.round(Ui.SILVER, dp(11)));
            check.setPadding(dp(4), dp(4), dp(4), dp(4));
            check.setContentDescription(L.t("اتشاف"));
            LayoutParams cp = new LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.RIGHT);
            cp.setMargins(dp(6), dp(6), dp(6), 0);
            addView(check, cp);
            pick.setPadding(dp(6), dp(6), dp(6), dp(6));
            LayoutParams kp = new LayoutParams(dp(30), dp(30), Gravity.CENTER);
            addView(pick, kp);
            pick.setVisibility(GONE);
        }

        /** دايرة الاختيار فوق الصورة. */
        private void pickState(Media.Video v) {
            boolean on = picking && picked.containsKey(v.uri);
            pick.setVisibility(picking ? VISIBLE : GONE);
            if (!picking) return;
            pick.setBackground(on ? Ui.round(Ui.SILVER, dp(15)) : Ui.stroke(0x99000000, Ui.TEXT, dp(1.6f), dp(15)));
            pick.setImageDrawable(on ? new GlyphDrawable(GlyphDrawable.CHECK, Ui.BG) : null);
            image.setAlpha(on ? 1f : .62f);
        }

        /** الصورة لوحدها، من غير مدة ولا علامات. */
        void only(Media.Video v) {
            Media.Thumbs.load(MainActivity.this, v, image);
            time.setVisibility(GONE);
            check.setVisibility(GONE);
            pick.setVisibility(GONE);
            seen = 0;
            invalidate();
        }

        void bind(Media.Video v) {
            Media.Thumbs.load(MainActivity.this, v, image);
            time.setText(Ui.time(v.duration));
            time.setVisibility(v.duration > 0 ? VISIBLE : GONE);
            seen = Media.progress(MainActivity.this, v);
            boolean done = Media.seen(MainActivity.this, v.uri);
            check.setVisibility(done && seen == 0 ? VISIBLE : GONE);
            image.setAlpha(done && seen == 0 ? .55f : 1f);
            pickState(v);
            invalidate();
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (seen <= 0) return;
            bar.setColor(0x99000000);
            c.drawRect(0, getHeight() - dp(4), getWidth(), getHeight(), bar);
            bar.setColor(Ui.TEXT);
            c.drawRect(0, getHeight() - dp(4), Math.max(dp(4), getWidth() * seen), getHeight(), bar);
        }
    }

    private String meta(Media.Video v) {
        StringBuilder m = new StringBuilder();
        String res = Ui.resolution(v.width, v.height), sz = Ui.size(v.size);
        m.append(res);
        if (!sz.isEmpty()) m.append(m.length() > 0 ? L.dot() : "").append(sz);
        float p = Media.progress(this, v);
        String s = p > 0 ? L.f("شفت %s", Math.max(1, Math.round(p * 100)) + "%") : Media.seen(this, v.uri) ? L.t("اتشاف") : "";
        if (!s.isEmpty()) m.append(m.length() > 0 ? L.dot() : "").append(s);
        return m.toString();
    }

    private final class VideoRow {
        final FrameLayout view = new FrameLayout(MainActivity.this), back = new FrameLayout(MainActivity.this);
        final LinearLayout front = new LinearLayout(MainActivity.this);
        final Thumb thumb = new Thumb(13);
        final TextView name, meta, hintR, hintL;
        final ImageView handle, more;
        int index = -1;
        Media.Video video;

        VideoRow() {
            back.setBackgroundColor(Ui.SURFACE);
            hintR = hint(Gravity.RIGHT);
            hintL = hint(Gravity.LEFT);
            back.setVisibility(View.INVISIBLE);
            view.addView(back, new FrameLayout.LayoutParams(-1, -1));
            front.setGravity(Gravity.CENTER_VERTICAL);
            front.setPadding(dp(16), dp(7), dp(8), dp(7));
            front.setPaddingRelative(dp(16), dp(7), dp(8), dp(7));
            front.setBackground(Ui.ripple(new android.graphics.drawable.ColorDrawable(Ui.BG), 0));
            front.addView(thumb, new LinearLayout.LayoutParams(dp(136), dp(78)));
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPaddingRelative(dp(14), 0, dp(4), 0);
            name = Ui.text(MainActivity.this, "", 14.5f, Ui.TEXT, Ui.MEDIUM);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setLineSpacing(0, 1.1f);
            Ui.alignStart(name);
            meta = small("", 12, Ui.TEXT_2);
            meta.setPadding(0, dp(6), 0, 0);
            col.addView(name);
            col.addView(meta);
            front.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            handle = Ui.iconButton(MainActivity.this, GlyphDrawable.ROWS, 44, 12, Ui.TEXT_3);
            handle.setContentDescription(L.t("امسك وحرّك"));
            handle.setOnTouchListener((v, e) -> {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN && drag == null && index >= 0) {
                    drag = new Drag(this, e.getRawY());
                    return true;
                }
                return drag != null;
            });
            front.addView(handle, new LinearLayout.LayoutParams(dp(44), dp(60)));
            more = Ui.iconButton(MainActivity.this, GlyphDrawable.MORE, 40, 10, Ui.TEXT_3);
            more.setContentDescription(L.t("خيارات"));
            more.setOnClickListener(v -> videoSheet(video));
            front.addView(more, new LinearLayout.LayoutParams(dp(40), dp(44)));
            front.setOnClickListener(v -> onVideo(video));
            front.setOnLongClickListener(v -> { if (picking) pick(video); else videoSheet(video); return true; });
            view.addView(front);
            view.setTag(this);
        }

        private TextView hint(int side) {
            TextView t = Ui.text(MainActivity.this, "", 14, Ui.TEXT_2, Ui.MEDIUM);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-2, -2, side | Gravity.CENTER_VERTICAL);
            p.setMargins(dp(24), 0, dp(24), 0);
            back.addView(t, p);
            return t;
        }

        void bind(Media.Video v, int listIndex) {
            video = v;
            index = listIndex;
            front.setTranslationX(0);
            handle.setVisibility(listIndex >= 0 && !picking ? View.VISIBLE : View.GONE);
            more.setVisibility(picking ? View.GONE : View.VISIBLE);
            boolean on = picking && picked.containsKey(v.uri);
            front.setBackground(Ui.ripple(new android.graphics.drawable.ColorDrawable(on ? Ui.SURFACE_2 : Ui.BG), 0));
            front.setContentDescription(picking ? (on ? L.t("مختار، ") : "") + Ui.title(v.name) : null);
            view.setAlpha(drag != null && drag.at == listIndex ? .15f : 1f);
            name.setText(openSeries != null && query.isEmpty() ? Series.label(v) : Ui.title(v.name));
            meta.setText(meta(v));
            thumb.bind(v);
        }

        /** السحب لليمين: علامة «اتشاف». لليسار: القايمة. */
        void reveal(float x, boolean far) {
            back.setVisibility(View.VISIBLE);
            front.setTranslationX(x);
            hintL.setText(Media.seen(MainActivity.this, video.uri) ? L.t("لسه مشوفتوش") : L.t("شفته"));
            hintR.setText(index >= 0 ? L.t("شيله") : L.t("ضيف لقايمة"));
            hintL.setVisibility(x > 0 ? View.VISIBLE : View.INVISIBLE);
            hintR.setVisibility(x < 0 ? View.VISIBLE : View.INVISIBLE);
            hintL.setTextColor(far ? Ui.TEXT : Ui.TEXT_3);
            hintR.setTextColor(far ? Ui.TEXT : Ui.TEXT_3);
            back.setBackgroundColor(far ? Ui.LEAD : Ui.SURFACE);
        }

        void swiped(boolean right) {
            if (right) markSeen(video);
            else if (index >= 0) removeItem(index);
            else addToList(video);
        }
    }

    private final class GridLine {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final LinearLayout[] cells;
        final Thumb[] thumbs;
        final TextView[] names, metas;
        final ImageView[] mores;

        GridLine(int n) {
            view.setPadding(dp(11), dp(6), dp(11), dp(8));
            cells = new LinearLayout[n];
            thumbs = new Thumb[n];
            names = new TextView[n];
            metas = new TextView[n];
            mores = new ImageView[n];
            for (int i = 0; i < n; i++) {
                LinearLayout c = cells[i] = new LinearLayout(MainActivity.this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setPadding(dp(5), dp(2), dp(5), dp(2));
                thumbs[i] = new Thumb(15);
                int w = (getResources().getDisplayMetrics().widthPixels - dp(22)) / n - dp(10);
                c.addView(thumbs[i], new LinearLayout.LayoutParams(-1, w * 9 / 16));
                names[i] = Ui.text(MainActivity.this, "", 13.5f, Ui.TEXT, Ui.MEDIUM);
                names[i].setMaxLines(2);
                names[i].setEllipsize(TextUtils.TruncateAt.END);
                names[i].setPadding(dp(3), dp(8), dp(3), 0);
                Ui.alignStart(names[i]);
                LinearLayout under = new LinearLayout(MainActivity.this);
                LinearLayout words = new LinearLayout(MainActivity.this);
                words.setOrientation(LinearLayout.VERTICAL);
                words.addView(names[i]);
                under.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                mores[i] = Ui.iconButton(MainActivity.this, GlyphDrawable.MORE, 34, 8, Ui.TEXT_3);
                mores[i].setContentDescription(L.t("خيارات"));
                under.addView(mores[i], new LinearLayout.LayoutParams(dp(32), dp(38)));
                c.addView(under);
                metas[i] = small("", 11.5f, Ui.TEXT_2);
                metas[i].setSingleLine(true);
                metas[i].setPadding(dp(3), dp(3), dp(3), 0);
                words.addView(metas[i]);
                Ui.springy(c);
                view.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
            }
            view.setTag(this);
        }

        void bind(Line l) {
            for (int i = 0; i < cells.length; i++) {
                final Media.Video v = i < l.videos.size() ? l.videos.get(i) : null;
                cells[i].setVisibility(v == null ? View.INVISIBLE : View.VISIBLE);
                if (v == null) continue;
                thumbs[i].bind(v);
                names[i].setText(Ui.title(v.name));
                metas[i].setText(meta(v));
                cells[i].setOnClickListener(x -> onVideo(v));
                cells[i].setOnLongClickListener(x -> { if (picking) pick(v); else videoSheet(v); return true; });
                cells[i].setContentDescription(picking && picked.containsKey(v.uri) ? L.t("مختار، ") + Ui.title(v.name) : null);
                mores[i].setVisibility(picking ? View.GONE : View.VISIBLE);
                mores[i].setOnClickListener(x -> videoSheet(v));
            }
        }
    }

    private final class SeriesRow {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final Thumb thumb = new Thumb(13);
        final TextView name, meta, next;

        SeriesRow() {
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(16), dp(9), dp(16), dp(7));
            view.setBackground(Ui.ripple(null, 0));
            // الحلقات فوق بعضها
            FrameLayout pile = new FrameLayout(MainActivity.this);
            for (int i = 0; i < 2; i++) {
                View b = new View(MainActivity.this);
                b.setBackground(Ui.round(i == 0 ? Ui.LEAD : Ui.LEAD_LIGHT, dp(12)));
                FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, dp(40), Gravity.TOP);
                p.setMargins(dp(i == 0 ? 18 : 9), dp(i == 0 ? 0 : 5), dp(i == 0 ? 18 : 9), 0);
                pile.addView(b, p);
            }
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, dp(78));
            tp.topMargin = dp(10);
            pile.addView(thumb, tp);
            view.addView(pile, new LinearLayout.LayoutParams(dp(136), dp(88)));
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPaddingRelative(dp(14), dp(8), 0, 0);
            name = Ui.text(MainActivity.this, "", 16, Ui.TEXT, Ui.MEDIUM);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            Ui.alignStart(name);
            meta = small("", 12.5f, Ui.TEXT_2);
            meta.setPadding(0, dp(4), 0, 0);
            next = Ui.text(MainActivity.this, "", 12.5f, Ui.TEXT, Ui.MEDIUM);
            next.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE_2, Ui.LEAD, dp(1), dp(14)), dp(14)));
            next.setPadding(dp(12), dp(6), dp(12), dp(6));
            col.addView(name);
            col.addView(meta);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
            np.topMargin = dp(7);
            col.addView(next, np);
            view.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            Ui.springy(view);
            view.setTag(this);
        }

        void bind(final Series s) {
            final Media.Video v = s.next(MainActivity.this);
            thumb.bind(v);
            name.setText(s.title);
            int seen = s.seen(MainActivity.this);
            meta.setText(L.episodes(s.items.size()) + (seen > 0 ? L.dot() + L.f("شفت %s", seen) : ""));
            next.setText((Media.position(MainActivity.this, v.uri) > 0 ? L.t("كمّل ") : L.t("شغّل ")) + Series.label(v));
            next.setOnClickListener(x -> play(new ArrayList<>(s.items), v, true));
            view.setOnClickListener(x -> open(s));
        }
    }

    /** «كمّل المشاهدة»: كل اللي لسه مخلصش، جنب بعضه. */
    private final class Strip {
        final LinearLayout view = new LinearLayout(MainActivity.this), line = new LinearLayout(MainActivity.this);
        final HorizontalScrollView scroll = new HorizontalScrollView(MainActivity.this);
        private String was = "";

        Strip() {
            view.setOrientation(LinearLayout.VERTICAL);
            TextView t = Ui.text(MainActivity.this, L.t("كمّل المشاهدة"), 13.5f, Ui.GREY, Ui.MEDIUM);
            t.setPadding(dp(18), dp(4), dp(18), dp(8));
            Ui.alignStart(t);
            view.addView(t);
            scroll.setHorizontalScrollBarEnabled(false);
            line.setPadding(dp(11), 0, dp(11), 0);
            scroll.addView(line);
            view.addView(scroll);
            view.setPadding(0, 0, 0, dp(10));
            view.setTag(this);
        }

        void bind() {
            StringBuilder k = new StringBuilder();
            for (Media.Video v : unfinished) k.append(v.uri).append(Media.position(MainActivity.this, v.uri)).append('|');
            if (was.contentEquals(k)) return;
            was = k.toString();
            line.removeAllViews();
            for (final Media.Video v : unfinished) {
                LinearLayout c = new LinearLayout(MainActivity.this);
                c.setOrientation(LinearLayout.VERTICAL);
                c.setPadding(dp(5), 0, dp(5), 0);
                Thumb th = new Thumb(16);
                th.bind(v);
                long left = v.duration - Media.position(MainActivity.this, v.uri);
                th.time.setText(L.f("فاضل %s", Ui.time(left)));
                th.time.setVisibility(v.duration > 0 ? View.VISIBLE : View.GONE);
                ImageView play = new ImageView(MainActivity.this);
                play.setImageDrawable(new GlyphDrawable(GlyphDrawable.PLAY, Ui.TEXT));
                play.setBackground(Ui.round(0x99000000, dp(20)));
                play.setPadding(dp(11), dp(11), dp(11), dp(11));
                th.addView(play, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
                c.addView(th, new LinearLayout.LayoutParams(dp(196), dp(110)));
                TextView n = Ui.text(MainActivity.this, Ui.title(v.name), 13, Ui.TEXT, Ui.MEDIUM);
                n.setSingleLine(true);
                n.setEllipsize(TextUtils.TruncateAt.END);
                n.setPadding(dp(4), dp(8), dp(4), dp(2));
                Ui.alignStart(n);
                c.addView(n, new LinearLayout.LayoutParams(dp(196), -2));
                Ui.springy(c);
                c.setContentDescription(L.t("كمّل ") + Ui.title(v.name));
                c.setOnClickListener(x -> resume(v));
                c.setOnLongClickListener(x -> {
                    Ui.tick(x, true);
                    Sheet s = new Sheet(MainActivity.this, Ui.title(v.name));
                    s.go(GlyphDrawable.PLAY, L.t("كمّل"), null, () -> resume(v));
                    s.go(GlyphDrawable.MORE, L.t("خيارات الفيديو"), null, () -> videoSheet(v));
                    s.go(GlyphDrawable.CLOSE, L.t("شيله من هنا"), L.t("الفيديو نفسه مش هيتمسح"), () -> { Media.forgetPosition(MainActivity.this, v.uri); render(); });
                    s.show();
                    return true;
                });
                line.addView(c);
            }
            scroll.post(() -> scroll.fullScroll(L.ar ? View.FOCUS_RIGHT : View.FOCUS_LEFT));
        }
    }
}
