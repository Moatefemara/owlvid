package com.owlvid.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** مكتبة الفيديوهات: المجلدات، كل الفيديوهات، البحث، والترتيب. */
public class MainActivity extends Activity {
    private static final int REQ_PERMISSION = 7;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<Media.Video> all = new ArrayList<>();
    private List<Media.Folder> folders = new ArrayList<>();
    private Media.Folder openFolder;
    private int tab; // 0 المجلدات، 1 كل الفيديوهات، 2 القوايم
    private List<Media.UserList> lists = new ArrayList<>();
    private Media.UserList openList;
    private static final Object NEW_LIST = new Object();
    private String query = "";
    private boolean askedOnce;
    private boolean loading;

    private LinearLayout header;
    private OwlView headerOwl;
    private ImageView backButton;
    private TextView title, subtitle;
    private EditText search;
    private LinearLayout tabs;
    private TextView tabFolders, tabAll, tabLists;
    private LinearLayout continueCard;
    private TextView continueName;
    private View continueProgress;
    private ListView list;
    private LinearLayout empty;
    private OwlView emptyOwl;
    private TextView emptyText, emptyButton;
    private final Adapter adapter = new Adapter();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.setStatusBarColor(Ui.BG);
        w.setNavigationBarColor(Ui.BG);
        w.getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        setContentView(build());
        if (state != null) {
            tab = state.getInt("tab");
        }
        refreshTabs();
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
            load();
        } else {
            showPermissionState();
            if (!askedOnce) {
                askedOnce = true;
                requestPermission();
            }
        }
    }

    // ---------- الواجهة ----------

    private View build() {
        LinearLayout rootCol = new LinearLayout(this);
        rootCol.setOrientation(LinearLayout.VERTICAL);
        rootCol.setBackgroundColor(Ui.BG);

        // الهيدر: البومة + الاسم + بحث + ترتيب
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPaddingRelative(dp(14), dp(10), dp(8), dp(8));

        headerOwl = new OwlView(this);
        headerOwl.setShowPlay(false);
        header.addView(headerOwl, new LinearLayout.LayoutParams(dp(42), dp(42)));

        backButton = Ui.iconButton(this, GlyphDrawable.BACK, 42, 9, Ui.TEXT);
        backButton.setVisibility(View.GONE);
        backButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBackPressed();
            }
        });
        header.addView(backButton, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(10), 0, dp(10), 0);
        title = Ui.text(this, "OWLVID", 21, Ui.TEXT, Ui.BOLD);
        title.setLetterSpacing(0.08f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = Ui.text(this, "", 12, Ui.TEXT_2, Ui.REGULAR);
        subtitle.setSingleLine(true);
        Ui.alignStart(title);
        Ui.alignStart(subtitle);
        titles.addView(title);
        titles.addView(subtitle);
        header.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView searchBtn = Ui.iconButton(this, GlyphDrawable.SEARCH, 44, 10, Ui.TEXT);
        searchBtn.setContentDescription("بحث");
        searchBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleSearch();
            }
        });
        header.addView(searchBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        final ImageView sortBtn = Ui.iconButton(this, GlyphDrawable.SORT, 44, 10, Ui.TEXT);
        sortBtn.setContentDescription("ترتيب");
        sortBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (openList != null && query.isEmpty()) showListSortMenu(sortBtn);
                else showSortMenu(sortBtn);
            }
        });
        header.addView(sortBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        final ImageView moreBtn = Ui.iconButton(this, GlyphDrawable.MORE, 44, 10, Ui.TEXT);
        moreBtn.setContentDescription("المزيد");
        moreBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                PopupMenu m = new PopupMenu(MainActivity.this, moreBtn);
                m.getMenu().add(0, 1, 0, "قايمة تشغيل جديدة");
                m.getMenu().add(0, 2, 1, "عن OWLVID");
                m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        if (item.getItemId() == 1) createList(null);
                        else Ui.about(MainActivity.this);
                        return true;
                    }
                });
                m.show();
            }
        });
        header.addView(moreBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));
        rootCol.addView(header);

        // البحث
        search = new EditText(this);
        search.setHint("دوّر على فيديو…");
        search.setHintTextColor(Ui.TEXT_3);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(15);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setBackground(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(12)));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        search.setVisibility(View.GONE);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override
            public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                render();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(16), dp(2), dp(16), dp(8));
        rootCol.addView(search, slp);

        // كمّل المشاهدة
        continueCard = new LinearLayout(this);
        continueCard.setOrientation(LinearLayout.HORIZONTAL);
        continueCard.setGravity(Gravity.CENTER_VERTICAL);
        continueCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        continueCard.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(16)), dp(16)));
        ImageView playCircle = new ImageView(this);
        playCircle.setImageDrawable(new GlyphDrawable(GlyphDrawable.PLAY, Ui.BG));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Ui.SILVER);
        playCircle.setBackground(circle);
        playCircle.setPadding(dp(10), dp(10), dp(10), dp(10));
        continueCard.addView(playCircle, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout cc = new LinearLayout(this);
        cc.setOrientation(LinearLayout.VERTICAL);
        cc.setPaddingRelative(dp(12), 0, dp(4), 0);
        cc.addView(Ui.text(this, "كمّل المشاهدة", 12, Ui.TEXT_2, Ui.MEDIUM));
        continueName = Ui.text(this, "", 14, Ui.TEXT, Ui.MEDIUM);
        continueName.setSingleLine(true);
        continueName.setEllipsize(TextUtils.TruncateAt.END);
        Ui.alignStart(continueName);
        cc.addView(continueName);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(Ui.round(Ui.LEAD, dp(2)));
        continueProgress = new View(this);
        continueProgress.setBackground(Ui.round(Ui.SILVER, dp(2)));
        track.addView(continueProgress, new FrameLayout.LayoutParams(0, dp(3)));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        tlp.topMargin = dp(7);
        cc.addView(track, tlp);
        continueCard.addView(cc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        continueCard.setVisibility(View.GONE);
        continueCard.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openLast();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(16), dp(4), dp(16), dp(10));
        rootCol.addView(continueCard, clp);

        // التبويبات
        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(16), 0, dp(16), dp(6));
        tabFolders = Ui.chip(this, "المجلدات");
        tabAll = Ui.chip(this, "كل الفيديوهات");
        tabLists = Ui.chip(this, "قوايم التشغيل");
        tabFolders.setOnClickListener(tabClick(0));
        tabAll.setOnClickListener(tabClick(1));
        tabLists.setOnClickListener(tabClick(2));
        tabs.addView(tabFolders);
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        t2.setMarginStart(dp(8));
        tabs.addView(tabAll, t2);
        LinearLayout.LayoutParams t3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        t3.setMarginStart(dp(8));
        tabs.addView(tabLists, t3);
        rootCol.addView(tabs);

        // القائمة + حالة الفراغ
        FrameLayout body = new FrameLayout(this);
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        list.setClipToPadding(false);
        list.setPadding(0, dp(4), 0, dp(24));
        list.setFastScrollEnabled(true);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                onItem(position);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                return onItemLong(position);
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView v, int s) {
                if (s == SCROLL_STATE_TOUCH_SCROLL) hideKeyboard();
            }
            @Override public void onScroll(AbsListView v, int a, int b, int c) {}
        });
        body.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        empty = new LinearLayout(this);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(32), 0, dp(32), dp(48));
        emptyOwl = new OwlView(this);
        empty.addView(emptyOwl, new LinearLayout.LayoutParams(dp(140), dp(140)));
        emptyText = Ui.text(this, "", 15, Ui.TEXT_2, Ui.REGULAR);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setLineSpacing(0, 1.25f);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(18);
        empty.addView(emptyText, elp);
        emptyButton = Ui.text(this, "", 15, Ui.BG, Ui.MEDIUM);
        emptyButton.setGravity(Gravity.CENTER);
        emptyButton.setPadding(dp(22), dp(12), dp(22), dp(12));
        emptyButton.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(24)), dp(24)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(20);
        empty.addView(emptyButton, blp);
        empty.setVisibility(View.GONE);
        body.addView(empty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rootCol.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return rootCol;
    }

    private View.OnClickListener tabClick(final int t) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                tab = t;
                openFolder = null;
                openList = null;
                refreshTabs();
                render();
            }
        };
    }

    private void refreshTabs() {
        styleTab(tabFolders, tab == 0);
        styleTab(tabAll, tab == 1);
        styleTab(tabLists, tab == 2);
    }

    private void styleTab(TextView t, boolean selected) {
        if (selected) {
            t.setBackground(Ui.ripple(Ui.round(Ui.SILVER, dp(18)), dp(18)));
            t.setTextColor(Ui.BG);
        } else {
            t.setBackground(Ui.ripple(Ui.stroke(Ui.SURFACE, Ui.LEAD, dp(1), dp(18)), dp(18)));
            t.setTextColor(Ui.TEXT_2);
        }
    }

    // ---------- البيانات ----------

    private void load() {
        if (loading) return;
        loading = true;
        if (all.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            emptyOwl.setAlive(true);
            emptyText.setText("بدوّر على الفيديوهات…");
            emptyButton.setVisibility(View.GONE);
        }
        io.execute(new Runnable() {
            @Override
            public void run() {
                final List<Media.Video> v = Media.query(MainActivity.this);
                Media.sort(v, Media.sortMode(MainActivity.this));
                final List<Media.Folder> f = Media.folders(v);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        loading = false;
                        if (isFinishing() || isDestroyed()) return;
                        all = v;
                        folders = f;
                        if (openFolder != null) {
                            Media.Folder same = null;
                            for (Media.Folder x : folders) if (x.id.equals(openFolder.id)) same = x;
                            openFolder = same;
                        }
                        render();
                    }
                });
            }
        });
    }

    private final List<Object> rows = new ArrayList<>();

    private void render() {
        rows.clear();
        boolean searching = query.length() > 0;
        if (searching) {
            String q = query.toLowerCase(Locale.ROOT);
            for (Media.Video v : all) if (v.name.toLowerCase(Locale.ROOT).contains(q)) rows.add(v);
        } else if (openList != null) {
            rows.addAll(openList.items);
        } else if (openFolder != null) {
            List<Media.Video> sorted = new ArrayList<>(openFolder.videos);
            Media.sort(sorted, Media.sortMode(this));
            rows.addAll(sorted);
        } else if (tab == 1) {
            rows.addAll(all);
        } else if (tab == 2) {
            rows.add(NEW_LIST);
            rows.addAll(lists);
        } else {
            rows.addAll(folders);
        }
        adapter.notifyDataSetChanged();

        boolean inList = openList != null && !searching;
        boolean inFolder = (openFolder != null || inList) && !searching;
        headerOwl.setVisibility(inFolder ? View.GONE : View.VISIBLE);
        backButton.setVisibility(inFolder ? View.VISIBLE : View.GONE);
        tabs.setVisibility(inFolder || searching ? View.GONE : View.VISIBLE);
        if (inList) {
            title.setText(openList.name);
            title.setLetterSpacing(0f);
            subtitle.setText(openList.items.size() + " فيديو · " + Ui.time(totalDuration(openList)));
        } else if (inFolder) {
            title.setText(openFolder.name);
            title.setLetterSpacing(0f);
            subtitle.setText(openFolder.videos.size() + " فيديو · " + Ui.size(openFolder.totalSize));
        } else {
            title.setText("OWLVID");
            title.setLetterSpacing(0.08f);
            subtitle.setText(all.isEmpty() ? "مشغّل الفيديو بتاعك"
                    : all.size() + " فيديو · " + folders.size() + " مجلد");
        }
        updateContinueCard(searching || inFolder);

        if (rows.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            emptyOwl.setAlive(true);
            emptyButton.setVisibility(View.GONE);
            emptyText.setText(searching ? "مفيش فيديو بالاسم ده"
                    : inList ? "القايمة فاضية\nاضغط ضغطة طويلة على أي فيديو عشان تضيفه هنا"
                    : "مفيش فيديوهات على الجهاز لسه\nالبومة صاحية ومستنية");
        } else {
            empty.setVisibility(View.GONE);
            emptyOwl.setAlive(false);
        }
    }

    private void updateContinueCard(boolean hide) {
        String uri = Media.lastUri(this);
        long pos = Media.lastPos(this), dur = Media.lastDuration(this);
        if (hide || uri == null || pos <= 0) {
            continueCard.setVisibility(View.GONE);
            return;
        }
        continueCard.setVisibility(View.VISIBLE);
        continueName.setText(Media.lastName(this) + "  ·  " + Ui.time(pos));
        final float frac = dur > 0 ? Math.min(1f, pos / (float) dur) : 0f;
        continueCard.post(new Runnable() {
            @Override
            public void run() {
                View track = (View) continueProgress.getParent();
                ViewGroup.LayoutParams lp = continueProgress.getLayoutParams();
                lp.width = Math.max(dp(3), Math.round(track.getWidth() * frac));
                continueProgress.setLayoutParams(lp);
            }
        });
    }

    private void onItem(int position) {
        Object o = rows.get(position);
        if (o == NEW_LIST) {
            createList(null);
            return;
        }
        if (o instanceof Media.UserList) {
            openList = (Media.UserList) o;
            render();
            list.setSelection(0);
            return;
        }
        if (o instanceof Media.Folder) {
            openFolder = (Media.Folder) o;
            render();
            list.setSelection(0);
            return;
        }
        List<Media.Video> playlist = new ArrayList<>();
        for (Object r : rows) if (r instanceof Media.Video) playlist.add((Media.Video) r);
        play(playlist, (Media.Video) o);
    }

    private void play(List<Media.Video> playlist, Media.Video v) {
        Media.Playlist.items = playlist;
        Intent i = new Intent(this, PlayerActivity.class);
        i.setData(v.uri);
        i.putExtra(PlayerActivity.EXTRA_NAME, v.name);
        startActivity(i);
    }

    private void openLast() {
        String uri = Media.lastUri(this);
        if (uri == null) return;
        Uri u = Uri.parse(uri);
        for (Media.Video v : all) {
            if (v.uri.equals(u)) {
                List<Media.Video> pl = new ArrayList<>();
                for (Media.Folder f : folders) if (f.id.equals(v.folderId)) {
                    pl.addAll(f.videos);
                    Media.sort(pl, Media.sortMode(this));
                }
                if (pl.isEmpty()) pl.add(v);
                play(pl, v);
                return;
            }
        }
        Media.Playlist.items = new ArrayList<>();
        Intent i = new Intent(this, PlayerActivity.class);
        i.setData(u);
        i.putExtra(PlayerActivity.EXTRA_NAME, Media.lastName(this));
        startActivity(i);
    }

    private void showSortMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        Menu menu = m.getMenu();
        String[] names = {"الأحدث", "الاسم", "الحجم", "المدة"};
        int cur = Media.sortMode(this);
        for (int i = 0; i < names.length; i++) {
            menu.add(0, i, i, names[i]).setCheckable(true).setChecked(i == cur);
        }
        menu.setGroupCheckable(0, true, true);
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                Media.setSortMode(MainActivity.this, item.getItemId());
                Media.sort(all, item.getItemId());
                render();
                return true;
            }
        });
        m.show();
    }

    private void toggleSearch() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (search.getVisibility() == View.VISIBLE) {
            search.setText("");
            search.setVisibility(View.GONE);
            hideKeyboard();
        } else {
            search.setVisibility(View.VISIBLE);
            search.requestFocus();
            imm.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    @Override
    public void onBackPressed() {
        if (search.getVisibility() == View.VISIBLE) {
            toggleSearch();
        } else if (openList != null) {
            openList = null;
            render();
        } else if (openFolder != null) {
            openFolder = null;
            render();
        } else {
            super.onBackPressed();
        }
    }

    // ---------- قوايم التشغيل ----------

    private static long totalDuration(Media.UserList l) {
        long t = 0;
        for (Media.Video v : l.items) t += Math.max(0, v.duration);
        return t;
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private EditText nameField(String value) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setHint("اسم القايمة");
        e.setText(value);
        e.setSelection(e.getText().length());
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.TEXT_3);
        return e;
    }

    private View padded(View v) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(22), dp(8), dp(22), 0);
        f.addView(v);
        return f;
    }

    /** يعمل قايمة جديدة، ولو فيه فيديو بيضيفه فيها على طول. */
    private void createList(final Media.Video add) {
        final EditText e = nameField("قايمة " + (lists.size() + 1));
        dialog().setTitle("قايمة تشغيل جديدة")
                .setView(padded(e))
                .setPositiveButton("اعمل", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        String n = e.getText().toString().trim();
                        if (n.isEmpty()) n = "قايمة " + (lists.size() + 1);
                        Media.UserList l = Media.newList(lists, n);
                        if (add != null) l.items.add(add);
                        Media.saveLists(MainActivity.this, lists);
                        toast(add != null ? "اتضاف لـ " + n : "اتعملت قايمة " + n);
                        render();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private boolean onItemLong(int position) {
        Object o = rows.get(position);
        if (o instanceof Media.Video) {
            final Media.Video v = (Media.Video) o;
            if (openList != null && query.isEmpty()) {
                final int idx = openList.items.indexOf(v);
                String[] opts = {"شغّل من هنا", "طلّعه لفوق", "نزّله لتحت", "شيله من القايمة", "استخرج الصوت MP3"};
                dialog().setTitle(v.name).setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) onItem(rows.indexOf(v));
                        else if (which == 1) moveItem(idx, -1);
                        else if (which == 2) moveItem(idx, 1);
                        else if (which == 3) removeItem(idx);
                        else AudioExtractor.start(MainActivity.this, v.uri, v.name);
                    }
                }).show();
            } else {
                String[] opts = {"ضيف لقايمة تشغيل", "استخرج الصوت MP3"};
                dialog().setTitle(v.name).setItems(opts, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) addToListDialog(v);
                        else AudioExtractor.start(MainActivity.this, v.uri, v.name);
                    }
                }).show();
            }
            return true;
        }
        if (o instanceof Media.UserList) {
            listOptions((Media.UserList) o);
            return true;
        }
        return false;
    }

    private void addToListDialog(final Media.Video v) {
        final String[] items = new String[lists.size() + 1];
        items[0] = "+ قايمة جديدة";
        for (int i = 0; i < lists.size(); i++) {
            Media.UserList l = lists.get(i);
            items[i + 1] = l.name + (Media.contains(l, v) ? "  ✓" : "");
        }
        dialog().setTitle("ضيف لقايمة تشغيل").setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                if (which == 0) {
                    createList(v);
                    return;
                }
                Media.UserList l = lists.get(which - 1);
                if (Media.contains(l, v)) {
                    toast("موجود في " + l.name + " أصلاً");
                    return;
                }
                l.items.add(v);
                Media.saveLists(MainActivity.this, lists);
                toast("اتضاف لـ " + l.name);
            }
        }).show();
    }

    private void listOptions(final Media.UserList l) {
        String[] opts = {"شغّل القايمة", "غيّر الاسم", "امسح القايمة"};
        dialog().setTitle(l.name).setItems(opts, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                if (which == 0) {
                    if (l.items.isEmpty()) toast("القايمة فاضية");
                    else play(new ArrayList<>(l.items), l.items.get(0));
                } else if (which == 1) {
                    final EditText e = nameField(l.name);
                    dialog().setTitle("غيّر الاسم").setView(padded(e))
                            .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d2, int w) {
                                    String n = e.getText().toString().trim();
                                    if (!n.isEmpty()) l.name = n;
                                    Media.saveLists(MainActivity.this, lists);
                                    render();
                                }
                            })
                            .setNegativeButton("إلغاء", null).show();
                } else {
                    dialog().setTitle("تمسح \"" + l.name + "\"؟")
                            .setMessage("الفيديوهات نفسها مش هتتمسح من الموبايل، القايمة بس.")
                            .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface d2, int w) {
                                    lists.remove(l);
                                    if (openList == l) openList = null;
                                    Media.saveLists(MainActivity.this, lists);
                                    render();
                                }
                            })
                            .setNegativeButton("إلغاء", null).show();
                }
            }
        }).show();
    }

    private void moveItem(int idx, int dir) {
        if (openList == null) return;
        int to = idx + dir;
        if (idx < 0 || to < 0 || to >= openList.items.size()) return;
        Collections.swap(openList.items, idx, to);
        Media.saveLists(this, lists);
        render();
    }

    private void removeItem(int idx) {
        if (openList == null || idx < 0 || idx >= openList.items.size()) return;
        openList.items.remove(idx);
        Media.saveLists(this, lists);
        render();
    }

    private void showListSortMenu(View anchor) {
        PopupMenu m = new PopupMenu(this, anchor);
        Menu menu = m.getMenu();
        menu.add(0, 0, 0, "رتّب بالاسم (أ ← ي)");
        menu.add(0, 1, 1, "رتّب بالاسم (ي ← أ)");
        menu.add(0, 2, 2, "الأقصر الأول");
        menu.add(0, 3, 3, "الأطول الأول");
        menu.add(0, 4, 4, "اعكس الترتيب");
        menu.add(0, 5, 5, "لخبط الترتيب");
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                final int id = item.getItemId();
                if (openList == null) return true;
                List<Media.Video> it = openList.items;
                if (id == 4) Collections.reverse(it);
                else if (id == 5) Collections.shuffle(it);
                else Collections.sort(it, new Comparator<Media.Video>() {
                    @Override
                    public int compare(Media.Video a, Media.Video b) {
                        switch (id) {
                            case 0: return a.name.toLowerCase(Locale.ROOT).compareTo(b.name.toLowerCase(Locale.ROOT));
                            case 1: return b.name.toLowerCase(Locale.ROOT).compareTo(a.name.toLowerCase(Locale.ROOT));
                            case 2: return Long.compare(a.duration, b.duration);
                            default: return Long.compare(b.duration, a.duration);
                        }
                    }
                });
                Media.saveLists(MainActivity.this, lists);
                render();
                return true;
            }
        });
        m.show();
    }

    private void toast(String t) {
        android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_SHORT).show();
    }

    // ---------- الإذن ----------

    private boolean granted(String p) {
        return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
    }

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

    private void requestPermission() {
        requestPermissions(permissions(), REQ_PERMISSION);
    }

    private void showPermissionState() {
        rows.clear();
        adapter.notifyDataSetChanged();
        continueCard.setVisibility(View.GONE);
        empty.setVisibility(View.VISIBLE);
        emptyOwl.setAlive(true);
        emptyText.setText("OWLVID محتاج يشوف الفيديوهات اللي على موبايلك\nعشان يعرضهالك في مكان واحد");
        emptyButton.setVisibility(View.VISIBLE);
        final boolean blocked = askedOnce && !shouldShowRequestPermissionRationale(permissions()[0]);
        emptyButton.setText(blocked ? "افتح الإعدادات" : "اسمح بالوصول");
        emptyButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (blocked) {
                    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", getPackageName(), null));
                    startActivity(i);
                } else {
                    requestPermission();
                }
            }
        });
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        AudioExtractor.onPermission(this, code, results);
        if (code != REQ_PERMISSION) return;
        if (hasPermission()) load();
        else showPermissionState();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---------- القائمة ----------

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i) instanceof Media.Video ? 1 : 0; }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Object o = rows.get(position);
            if (!(o instanceof Media.Video)) {
                FolderRow row = convert != null ? (FolderRow) convert.getTag() : new FolderRow();
                if (o == NEW_LIST) {
                    row.bind(GlyphDrawable.ADD, "قايمة تشغيل جديدة", "اعمل قايمة ورتّبها على مزاجك");
                } else if (o instanceof Media.UserList) {
                    Media.UserList l = (Media.UserList) o;
                    row.bind(GlyphDrawable.PLAYLIST, l.name, l.items.size() + " فيديو · " + Ui.time(totalDuration(l)));
                } else {
                    Media.Folder f = (Media.Folder) o;
                    row.bind(GlyphDrawable.FOLDER, f.name, f.videos.size() + " فيديو · " + Ui.size(f.totalSize));
                }
                return row.view;
            }
            VideoRow row = convert != null ? (VideoRow) convert.getTag() : new VideoRow();
            boolean editing = openList != null && query.isEmpty();
            row.bind((Media.Video) o, editing ? position : -1);
            return row.view;
        }
    }

    private final class FolderRow {
        final LinearLayout view;
        final TextView name, meta;
        final ImageView icon;
        final GlyphDrawable[] glyphs = new GlyphDrawable[40];

        FolderRow() {
            view = new LinearLayout(MainActivity.this);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(16), dp(8), dp(16), dp(8));
            view.setBackground(Ui.ripple(null, 0));
            icon = new ImageView(MainActivity.this);
            icon.setImageDrawable(new GlyphDrawable(GlyphDrawable.FOLDER, Ui.GREY));
            icon.setPadding(dp(13), dp(13), dp(13), dp(13));
            icon.setBackground(Ui.round(Ui.SURFACE_2, dp(14)));
            view.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPaddingRelative(dp(14), 0, 0, 0);
            name = Ui.text(MainActivity.this, "", 16, Ui.TEXT, Ui.MEDIUM);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            meta = Ui.text(MainActivity.this, "", 12.5f, Ui.TEXT_2, Ui.REGULAR);
            Ui.alignStart(name);
            Ui.alignStart(meta);
            col.addView(name);
            col.addView(meta);
            view.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            view.setTag(this);
        }

        void bind(int glyph, String n, String m) {
            if (glyphs[glyph] == null) glyphs[glyph] = new GlyphDrawable(glyph, Ui.GREY);
            icon.setImageDrawable(glyphs[glyph]);
            name.setText(n);
            meta.setText(m);
        }
    }

    private final class VideoRow {
        final LinearLayout view;
        final ImageView thumb;
        final TextView duration, name, meta;
        final View progress;
        final LinearLayout edit;
        final ImageView up, down, del;
        int index = -1;

        VideoRow() {
            view = new LinearLayout(MainActivity.this);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(dp(16), dp(7), dp(16), dp(7));
            view.setBackground(Ui.ripple(null, 0));

            FrameLayout frame = new FrameLayout(MainActivity.this);
            frame.setBackground(Ui.round(Ui.SURFACE_2, dp(10)));
            Ui.clipRound(frame, dp(10));
            ImageView placeholder = new ImageView(MainActivity.this);
            placeholder.setImageDrawable(new GlyphDrawable(GlyphDrawable.VIDEO, Ui.LEAD_LIGHT));
            frame.addView(placeholder, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
            thumb = new ImageView(MainActivity.this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(thumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            duration = Ui.text(MainActivity.this, "", 11, Color.WHITE, Ui.MEDIUM);
            duration.setBackground(Ui.round(0xCC000000, dp(5)));
            duration.setPadding(dp(5), dp(1), dp(5), dp(1));
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.LEFT);
            dlp.setMargins(dp(5), 0, dp(5), dp(6));
            frame.addView(duration, dlp);
            progress = new View(MainActivity.this);
            progress.setBackgroundColor(Ui.SILVER);
            frame.addView(progress, new FrameLayout.LayoutParams(0, dp(3), Gravity.BOTTOM | Gravity.LEFT));
            view.addView(frame, new LinearLayout.LayoutParams(dp(132), dp(76)));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPaddingRelative(dp(14), 0, 0, 0);
            name = Ui.text(MainActivity.this, "", 14.5f, Ui.TEXT, Ui.MEDIUM);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            meta = Ui.text(MainActivity.this, "", 12, Ui.TEXT_2, Ui.REGULAR);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = dp(4);
            Ui.alignStart(name);
            Ui.alignStart(meta);
            col.addView(name);
            col.addView(meta, mlp);
            view.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            edit = new LinearLayout(MainActivity.this);
            edit.setOrientation(LinearLayout.VERTICAL);
            edit.setGravity(Gravity.CENTER);
            LinearLayout arrows = new LinearLayout(MainActivity.this);
            arrows.setOrientation(LinearLayout.HORIZONTAL);
            up = Ui.iconButton(MainActivity.this, GlyphDrawable.UP, 36, 7, Ui.TEXT_2);
            up.setContentDescription("لفوق");
            down = Ui.iconButton(MainActivity.this, GlyphDrawable.DOWN, 36, 7, Ui.TEXT_2);
            down.setContentDescription("لتحت");
            del = Ui.iconButton(MainActivity.this, GlyphDrawable.DELETE, 36, 8, Ui.TEXT_3);
            del.setContentDescription("شيله من القايمة");
            up.setFocusable(false);
            down.setFocusable(false);
            del.setFocusable(false);
            arrows.addView(up, new LinearLayout.LayoutParams(dp(36), dp(36)));
            arrows.addView(down, new LinearLayout.LayoutParams(dp(36), dp(36)));
            // العرض لازم يتحدد: من غيره سهم «لتحت» كان بيتقص ومش بيبان
            edit.addView(arrows, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            edit.addView(del, new LinearLayout.LayoutParams(dp(36), dp(36)));
            up.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { moveItem(index, -1); }
            });
            down.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { moveItem(index, 1); }
            });
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { removeItem(index); }
            });
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.setMarginStart(dp(4));
            view.addView(edit, elp);
            view.setTag(this);
        }

        void bind(Media.Video v, int listIndex) {
            index = listIndex;
            edit.setVisibility(listIndex >= 0 ? View.VISIBLE : View.GONE);
            if (listIndex >= 0) {
                up.setAlpha(listIndex > 0 ? 1f : 0.3f);
                down.setAlpha(openList != null && listIndex < openList.items.size() - 1 ? 1f : 0.3f);
            }
            name.setText(v.name);
            StringBuilder m = new StringBuilder();
            String res = Ui.resolution(v.width, v.height);
            if (!res.isEmpty()) m.append(res);
            String sz = Ui.size(v.size);
            if (!sz.isEmpty()) {
                if (m.length() > 0) m.append(" · ");
                m.append(sz);
            }
            float p = Media.progress(MainActivity.this, v);
            if (p > 0) {
                if (m.length() > 0) m.append(" · ");
                m.append("شفت ").append(Math.round(p * 100)).append("%");
            }
            meta.setText(m.toString());
            duration.setText(Ui.time(v.duration));
            duration.setVisibility(v.duration > 0 ? View.VISIBLE : View.GONE);
            ViewGroup.LayoutParams lp = progress.getLayoutParams();
            lp.width = Math.round(dp(132) * p);
            progress.setLayoutParams(lp);
            Media.Thumbs.load(MainActivity.this, v, thumb);
        }
    }
}
