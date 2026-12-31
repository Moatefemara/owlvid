package com.owlvid.player;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** لوحات تعديل ملفات الفيديو: الاسم والنقل والنسخ والمسح والسلة. نفسها في المكتبة وفي المشغّل. */
final class FileActions {
    interface Host {
        /** حاجة اتغيّرت على الموبايل، فالشاشة تقرا من جديد. */
        void filesChanged();
        void undo(String what, Runnable back);
    }

    private static final int CONSENT = 61, ALL = 62, OLD = 63;
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean busy;

    private final Activity a;
    private final Host host;
    private Runnable waiting;

    FileActions(Activity a, Host host) { this.a = a; this.host = host; }

    /** بيتنادى مرة والتطبيق بيفتح: ينضّف نسخ وقفت في النص. */
    static void start(Context c) {
        if (!busy) WORK.execute(() -> { if (!busy) FileJobs.sweep(c.getApplicationContext()); });
    }

    static boolean can(Media.Video v) { return v != null && FileJobs.ours(v.uri); }

    private void toast(String s) { Toast.makeText(a.getApplicationContext(), s, Toast.LENGTH_LONG).show(); }

    private boolean gone() { return a.isFinishing() || a.isDestroyed(); }

    // ---------- الموافقات ----------

    private static List<Uri> uris(List<Media.Video> l) {
        List<Uri> u = new ArrayList<>();
        for (Media.Video v : l) u.add(v.uri);
        return u;
    }

    private void ask(PendingIntent p, Runnable then) {
        waiting = then;
        try {
            a.startIntentSenderForResult(p.getIntentSender(), CONSENT, null, 0, 0, 0);
        } catch (Exception e) {
            waiting = null;
            toast(L.t("النظام رفض التعديل على الملف ده"));
        }
    }

    /** قبل تغيير الاسم. */
    private void toWrite(List<Media.Video> l, Runnable then) {
        if (FileJobs.direct(a)) then.run();
        else if (Build.VERSION.SDK_INT >= 30) ask(MediaStore.createWriteRequest(a.getContentResolver(), uris(l)), then);
        else old(then);
    }

    private void old(Runnable then) {
        waiting = then;
        a.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, OLD);
    }

    /** النقل والنسخ محتاجين يوصلوا لأي مجلد. */
    private void toMove(Runnable then) {
        if (FileJobs.direct(a)) { then.run(); return; }
        if (Build.VERSION.SDK_INT < 30) { old(then); return; }
        access(L.t("عشان ينقل وينسخ لأي مجلد، اسمحله يوصل للملفات. بتعملها مرة واحدة، وبعدها النظام مش هيسألك عن كل ملف."), then);
    }

    /** then ممكن تكون null: من الإعدادات. */
    void access(String why, Runnable then) {
        if (Build.VERSION.SDK_INT < 30) return;
        Sheet s = new Sheet(a, L.t("إذن تعديل الملفات"));
        s.note(why);
        s.note(L.t("\nفي الشاشة اللي هتفتح، شغّل الزرار وارجع هنا."));
        s.button(L.t("افتح الشاشة"), true, () -> {
            s.close();
            openAccess(then);
        });
        s.button(L.t("بعدين"), false, s::close);
        s.show();
    }

    /** شاشة أندرويد اللي فيها زرار الإذن. */
    void openAccess(Runnable then) {
        waiting = then != null ? then : FileJobs.direct(a) ? null : () -> {};
        try {
            a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", a.getPackageName(), null)), ALL);
        } catch (Exception e) {
            try {
                a.startActivityForResult(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), ALL);
            } catch (Exception e2) {
                waiting = null;
                toast(L.t("الشاشة دي مش موجودة على الموبايل ده"));
            }
        }
    }

    boolean result(int code, int result) {
        if (code != CONSENT && code != ALL) return false;
        Runnable w = waiting;
        waiting = null;
        if (w == null) return true;
        if (code == CONSENT ? result == Activity.RESULT_OK : FileJobs.direct(a)) MAIN.post(w);
        else if (code == ALL) toast(L.t("الإذن لسه مقفول، فمفيش حاجة اتغيّرت"));
        return true;
    }

    void permission(int code, int[] r) {
        if (code != OLD || waiting == null) return;
        Runnable w = waiting;
        waiting = null;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) MAIN.post(w);
        else toast(L.t("من غير إذن التخزين مش هقدر أعدّل على الملفات"));
    }

    // ---------- الاسم ----------

    void rename(final Media.Video v) {
        final String x = FileJobs.ext(v.name);
        Sheet s = new Sheet(a, L.t("غيّر اسم الفيديو"));
        final EditText e = field(Ui.title(v.name), L.t("اسم الفيديو"));
        final TextView bad = s.note("");
        bad.setTextColor(Ui.TEXT);
        bad.setPadding(0, Ui.dp(a, 8), 0, 0);
        bad.setVisibility(View.GONE);
        final Runnable go = () -> {
            final String want = e.getText().toString();
            if (FileJobs.clean(want).isEmpty()) { bad.setText(L.t("اكتب اسم للفيديو")); bad.setVisibility(View.VISIBLE); return; }
            if ((FileJobs.clean(want) + x).equals(v.name)) { s.close(); return; }
            toWrite(Collections.singletonList(v), () -> WORK.execute(() -> {
                try {
                    final FileJobs.Moved m = FileJobs.rename(a.getApplicationContext(), v.uri, v.name, want);
                    Media.follow(a.getApplicationContext(), m);
                    final String was = v.name;
                    MAIN.post(() -> {
                        s.close();
                        PlayerActivity.moved(m);
                        changed();
                        if (!gone()) host.undo(L.t("الاسم اتغيّر"), () -> back(m, was));
                    });
                } catch (FileJobs.Fail f) {
                    MAIN.post(() -> {
                        if (gone() || !s.dialog.isShowing()) { toast(f.getMessage()); return; }
                        if (s.side) toast(f.getMessage());
                        bad.setText(f.getMessage());
                        bad.setVisibility(View.VISIBLE);
                    });
                }
            }));
        };
        e.setOnEditorActionListener((t, id, k) -> { go.run(); return true; });
        s.entry(e, s.side ? L.t("احفظ") : L.t("احفظ الاسم"), go);
        s.show();
        focus(e);
    }

    private void back(FileJobs.Moved m, String was) {
        Media.Video v = new Media.Video();
        v.uri = m.to;
        v.name = m.name;
        toWrite(Collections.singletonList(v), () -> WORK.execute(() -> {
            try {
                FileJobs.Moved n = FileJobs.rename(a.getApplicationContext(), m.to, m.name, Ui.title(was));
                Media.follow(a.getApplicationContext(), n);
                MAIN.post(() -> { PlayerActivity.moved(n); changed(); });
            } catch (FileJobs.Fail f) {
                MAIN.post(() -> toast(f.getMessage()));
            }
        }));
    }

    private EditText field(String value, String hint) {
        EditText e = new EditText(a);
        e.setSingleLine(true);
        e.setText(value);
        e.setHint(hint);
        e.setSelectAllOnFocus(true);
        e.setTextColor(Ui.TEXT);
        e.setTypeface(Ui.REGULAR);
        e.setHintTextColor(Ui.TEXT_3);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(180)});
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setBackground(Ui.stroke(Ui.BG, Ui.LEAD_LIGHT, Ui.dp(a, 1), Ui.dp(a, 14)));
        e.setPadding(Ui.dp(a, 16), Ui.dp(a, 13), Ui.dp(a, 16), Ui.dp(a, 13));
        return e;
    }

    private void focus(EditText e) {
        e.requestFocus();
        e.postDelayed(() -> ((InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(e, InputMethodManager.SHOW_IMPLICIT), 320);
    }

    private void changed() { if (!gone()) host.filesChanged(); }

    // ---------- النقل والنسخ ----------

    void transfer(final List<Media.Video> l, final boolean move) {
        if (busy) { toast(L.t("استنى اللي شغّال يخلص الأول")); return; }
        toMove(() -> pick(l, move));
    }

    /** المجلدات اللي فيها فيديوهات، ومعاهم مجلد جديد في ذاكرة الموبايل أو على الكارت. */
    private void pick(final List<Media.Video> l, final boolean move) {
        WORK.execute(() -> {
            final Map<String, Integer> dirs = new LinkedHashMap<>();
            for (Media.Video v : Media.query(a.getApplicationContext())) {
                if (v.path == null) continue;
                File d = new File(v.path).getParentFile();
                if (d == null || FileJobs.closed(d)) continue;
                dirs.merge(d.getPath(), 1, Integer::sum);
            }
            // والمجلدات الفاضية اللي معمولة للأفلام
            for (File r : roots()) {
                File[] in = new File(r, "Movies").listFiles();
                if (in != null) for (File f : in) if (f.isDirectory() && !f.getName().startsWith(".")) dirs.putIfAbsent(f.getPath(), 0);
            }
            String only = null;
            boolean one = true;
            for (Media.Video v : l) {
                File f = FileJobs.file(a, v.uri);
                String d = f == null ? null : f.getParent();
                if (only == null) only = d; else if (!only.equals(d)) one = false;
            }
            final String here = move && one ? only : null;
            final List<File> roots = roots();
            MAIN.post(() -> { if (!gone()) places(l, move, dirs, here, roots); });
        });
    }

    private List<File> roots() {
        List<File> out = new ArrayList<>();
        out.add(FileJobs.phone());
        for (File f : a.getExternalFilesDirs(null)) {
            if (f == null) continue;
            int i = f.getPath().indexOf("/Android/");
            if (i <= 0) continue;
            File r = new File(f.getPath().substring(0, i));
            if (!out.contains(r) && !FileJobs.closed(r)) out.add(r);
        }
        return out;
    }

    private static String where(File r) { return FileJobs.onPhone(r) ? L.t("ذاكرة الموبايل") : L.t("كارت الذاكرة"); }

    private void places(final List<Media.Video> l, final boolean move, Map<String, Integer> dirs, String here, final List<File> roots) {
        Sheet s = new Sheet(a, move ? L.t("انقله لفين؟") : L.t("انسخه لفين؟"));
        for (File r : roots) s.note(L.t("فاضي في ") + where(r) + ": " + Ui.size(r.getUsableSpace())).setPadding(0, 0, 0, Ui.dp(a, 4));
        for (final File r : roots)
            s.go(GlyphDrawable.ADD, L.t("مجلد جديد"), L.t("في ") + where(r), () -> newFolder(r, d -> run(l, d, move)));
        final File films = new File(roots.get(0), "Movies");
        if (!dirs.containsKey(films.getPath()) && !films.getPath().equals(here)) dirs.put(films.getPath(), 0);
        s.section(L.t("مجلداتك"));
        for (Map.Entry<String, Integer> d : dirs.entrySet()) {
            if (d.getKey().equals(here)) continue;
            final File f = new File(d.getKey());
            String n = d.getValue() == 0 ? L.t("فاضي") : L.videos(d.getValue());
            if (roots.size() > 1) n += (n.isEmpty() ? "" : L.dot()) + where(f);
            s.go(GlyphDrawable.FOLDER, f.getName(), n, () -> run(l, f, move));
        }
        s.show();
    }

    private void newFolder(final File root, final java.util.function.Consumer<File> then) {
        Sheet s = new Sheet(a, L.t("مجلد جديد"));
        final EditText e = field("", L.t("اسم المجلد"));
        final Runnable go = () -> {
            String n = FileJobs.clean(e.getText().toString());
            if (n.isEmpty()) return;
            s.close();
            then.accept(new File(new File(root, "Movies"), n));
        };
        e.setOnEditorActionListener((t, id, k) -> { go.run(); return true; });
        s.entry(e, s.side ? L.t("كمّل") : L.t("اعمله وكمّل"), go);
        s.show();
        focus(e);
    }

    @SuppressLint("WakelockTimeout")
    private void run(final List<Media.Video> l, final File dir, final boolean move) {
        if (busy) { toast(L.t("استنى اللي شغّال يخلص الأول")); return; }
        busy = true;
        final Context app = a.getApplicationContext();
        final boolean[] stop = {false};
        final Sheet s = new Sheet(a, move ? L.t("بينقل لـ ") + dir.getName() : L.t("بينسخ لـ ") + dir.getName());
        final TextView label = s.note(L.t("ثواني…"));
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(Sheet.tint(Ui.SILVER));
        bar.setProgressBackgroundTintList(Sheet.tint(Ui.LEAD_LIGHT));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 24));
        lp.topMargin = Ui.dp(a, 8);
        s.body.addView(bar, lp);
        s.button(L.t("وقّف"), false, () -> { stop[0] = true; s.close(); });
        // النقل جوّه نفس الذاكرة بيخلص في لحظة، فاللوحة متظهرش غير لو الشغل طوّل
        final boolean[] over = {false};
        MAIN.postDelayed(() -> { if (!over[0] && !gone()) s.show(); }, 350);
        WORK.execute(() -> {
            PowerManager.WakeLock w = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "owlvid:files");
            FileJobs.Result r;
            w.acquire(3 * 60 * 60 * 1000L);
            try {
                final int[] last = {-1};
                r = FileJobs.transfer(app, l, dir, move, (f, at, of) -> {
                    final int k = Math.round(f * 1000);
                    if (k != last[0]) {
                        last[0] = k;
                        MAIN.post(() -> { bar.setProgress(k); label.setText((of > 1 ? at + L.t(" من ") + of + L.dot() : "") + k / 10 + "%"); });
                    }
                    return !stop[0];
                });
                if (move) for (FileJobs.Moved m : r.done) Media.follow(app, m);
            } finally {
                if (w.isHeld()) w.release();
                busy = false;
            }
            final FileJobs.Result e = r;
            MAIN.post(() -> {
                over[0] = true;
                s.close();
                if (move) for (FileJobs.Moved m : e.done) PlayerActivity.moved(m);
                changed();
                tell(e, l.size(), dir, move);
            });
        });
    }

    private void tell(final FileJobs.Result e, int asked, final File dir, boolean move) {
        int n = e.done.size();
        if (e.failed > 0 && n == 0) { problem(e.why); return; }
        if (e.stopped && n == 0) { toast(move ? L.t("وقفت، والفيديو فضل مكانه") : L.t("وقفت، ومفيش حاجة اتنسخت")); return; }
        String done = (move ? L.t("اتنقل ") : L.t("اتنسخ ")) + (asked == 1 ? "" : L.videos(n) + " ") + L.t("لـ ") + dir.getName();
        if (e.failed > 0) { problem(done + L.f("\n\nوفضل مكانه %s: %s", L.videos(e.failed), e.why)); return; }
        if (e.stopped) { toast(done + L.t("، والباقي فضل مكانه")); return; }
        boolean same = move && !e.crossed && e.renamed == 0 && !gone();
        for (File f : e.cameFrom) same &= f.equals(e.cameFrom.get(0));
        if (!same) { toast(e.renamed > 0 ? done + L.t(". كان فيه فيديو بنفس الاسم، فاتسمّى باسم مختلف") : done); return; }
        final File home = e.cameFrom.get(0);
        final List<Media.Video> back = new ArrayList<>();
        for (FileJobs.Moved m : e.done) {
            Media.Video v = new Media.Video();
            v.uri = m.to;
            v.name = m.name;
            back.add(v);
        }
        host.undo(done, () -> run(back, home, true));
    }

    private void problem(String why) {
        if (gone()) { toast(why); return; }
        Sheet s = new Sheet(a, L.t("متكمّلش"));
        s.note(why);
        s.button(L.t("تمام"), true, s::close);
        s.show();
    }

    // ---------- المسح ----------

    void delete(final List<Media.Video> l) {
        final Context app = a.getApplicationContext();
        final List<Uri> u = uris(l);
        String what = l.size() == 1 ? L.t("«") + Ui.title(l.get(0).name) + L.t("»") : L.videos(l.size());
        if (FileJobs.hasBin() && !FileJobs.direct(a)) {
            ask(MediaStore.createTrashRequest(a.getContentResolver(), u, true), () -> binned(app, u, u.size(), l.size()));
            return;
        }
        Sheet s = new Sheet(a, L.t("تمسح ") + what + L.t("؟"));
        s.note(FileJobs.hasBin() ? L.t("هيروح سلة المحذوفات. تقدر ترجّعه منها خلال 30 يوم، وبعدها بيتمسح نهائي.")
                : L.t("المسح هنا نهائي، ومش هينفع يرجع تاني."));
        s.button(FileJobs.hasBin() ? L.t("امسح") : L.t("امسح نهائي"), true, () -> {
            s.close();
            if (FileJobs.hasBin()) WORK.execute(() -> { int n = FileJobs.bin(app, u, true); MAIN.post(() -> binned(app, u, n, l.size())); });
            else if (FileJobs.direct(a)) finalErase(app, u);
            else old(() -> finalErase(app, u));
        });
        s.button(L.t("سيبه"), false, s::close);
        s.show();
    }

    private void binned(Context app, List<Uri> u, int n, int asked) {
        WORK.execute(() -> {
            final List<Uri> left = new ArrayList<>();
            for (Uri x : u) if (!alive(app, x)) { Media.leaveLists(app, x); Media.notLast(app, x); left.add(x); }
            MAIN.post(() -> {
                for (Uri x : left) PlayerActivity.gone(x);
                changed();
                if (left.isEmpty()) { toast(L.t("النظام رفض يمسح الملف ده")); return; }
                String t = asked == 1 ? L.t("راح سلة المحذوفات") : L.videos(left.size()) + L.t(" راحوا سلة المحذوفات");
                if (gone()) toast(t); else host.undo(t, () -> restore(left));
            });
        });
    }

    /** لسه ظاهر في المكتبة؟ أندرويد بيرجّع سطر الملف حتى وهو في السلة لو سألته عنه بالاسم. */
    private static boolean alive(Context c, Uri u) {
        String bin = Build.VERSION.SDK_INT >= 30 ? MediaStore.MediaColumns.IS_TRASHED : MediaStore.MediaColumns._ID;
        try (android.database.Cursor q = c.getContentResolver().query(u, new String[]{bin}, null, null, null)) {
            return q != null && q.moveToFirst() && (Build.VERSION.SDK_INT < 30 || q.getInt(0) == 0);
        } catch (Exception e) {
            return false;
        }
    }

    private void finalErase(Context app, List<Uri> u) {
        WORK.execute(() -> {
            final List<Uri> left = new ArrayList<>();
            FileJobs.erase(app, u);
            for (Uri x : u) if (!alive(app, x)) { Media.leaveLists(app, x); Media.notLast(app, x); Media.forget(app, x); left.add(x); }
            MAIN.post(() -> {
                for (Uri x : left) PlayerActivity.gone(x);
                changed();
                if (left.size() == u.size()) toast(u.size() == 1 ? L.t("الفيديو اتمسح") : L.videos(u.size()) + L.t(" اتمسحوا"));
                else problem(left.isEmpty() ? L.t("النظام رفض يمسح. لو الفيديو على كارت الذاكرة، ") + L.t(FileJobs.CARD) + "." : L.t("اتمسح ") + L.videos(left.size()) + L.t("، والباقي النظام رفض يمسحه."));
            });
        });
    }

    // ---------- السلة ----------

    private void restore(final List<Uri> u) {
        final Context app = a.getApplicationContext();
        if (FileJobs.direct(a)) WORK.execute(() -> { FileJobs.bin(app, u, false); returned(app, u); });
        else ask(MediaStore.createTrashRequest(a.getContentResolver(), u, false), () -> WORK.execute(() -> returned(app, u)));
    }

    private void returned(Context app, List<Uri> u) {
        int n = 0;
        for (Uri x : u) if (alive(app, x)) { Media.backToLists(app, x); n++; }
        final int k = n;
        MAIN.post(() -> { toast(k == 0 ? L.t("النظام رفض يرجّع الملف ده") : k == 1 ? L.t("الفيديو رجع مكانه") : L.videos(k) + L.t(" رجعوا مكانهم")); changed(); });
    }

    void bin() {
        WORK.execute(() -> {
            final List<FileJobs.Binned> l = FileJobs.binned(a.getApplicationContext());
            MAIN.post(() -> { if (!gone()) binSheet(l); });
        });
    }

    private void binSheet(final List<FileJobs.Binned> l) {
        Sheet s = new Sheet(a, L.t("سلة المحذوفات"));
        if (l.isEmpty()) {
            s.note(L.t("السلة فاضية. أي فيديو تمسحه بيفضل هنا 30 يوم."));
            s.button(L.t("تمام"), true, s::close);
            s.show();
            return;
        }
        s.note(L.t("اضغط على الفيديو عشان ترجّعه أو تمسحه نهائي.")).setPadding(0, 0, 0, Ui.dp(a, 8));
        final List<Uri> all = new ArrayList<>();
        for (final FileJobs.Binned b : l) {
            all.add(b.video.uri);
            long days = Math.max(0, (b.until * 1000 - System.currentTimeMillis() + 43200000L) / 86400000L);
            String t = Ui.size(b.video.size) + (b.until > 0 ? L.dot() + L.daysLeft(days) : "");
            s.go(GlyphDrawable.VIDEO, Ui.title(b.video.name), t, () -> {
                Sheet o = new Sheet(a, Ui.title(b.video.name));
                o.go(GlyphDrawable.REPLAY, L.t("رجّعه مكانه"), null, () -> restore(Collections.singletonList(b.video.uri)));
                o.go(GlyphDrawable.DELETE, L.t("امسحه نهائي"), L.t("مش هينفع يرجع بعدها"), () -> forGood(Collections.singletonList(b.video.uri), L.t("«") + Ui.title(b.video.name) + L.t("»")));
                o.show();
            });
        }
        if (l.size() > 1) s.button(L.t("رجّع الكل"), true, () -> { s.close(); restore(all); });
        s.button(L.t("فضّي السلة"), l.size() == 1, () -> { s.close(); forGood(all, L.videos(l.size())); });
        s.show();
    }

    private void forGood(final List<Uri> u, String what) {
        final Context app = a.getApplicationContext();
        if (!FileJobs.direct(a)) {
            ask(MediaStore.createDeleteRequest(a.getContentResolver(), u), () -> { for (Uri x : u) Media.forget(app, x); toast(L.t("اتمسح نهائي")); changed(); });
            return;
        }
        Sheet s = new Sheet(a, L.t("تمسح ") + what + L.t(" نهائي؟"));
        s.note(L.t("مش هينفع يرجع تاني بعدها."));
        s.button(L.t("امسح نهائي"), true, () -> {
            s.close();
            WORK.execute(() -> {
                int n = FileJobs.erase(app, u);
                for (Uri x : u) Media.forget(app, x);
                MAIN.post(() -> { toast(n > 0 ? L.t("اتمسح نهائي") : L.t("النظام رفض يمسح الملف ده")); changed(); });
            });
        });
        s.button(L.t("سيبه"), false, s::close);
        s.show();
    }

    // ---------- أكتر من فيديو ----------

    void share(List<Media.Video> l) {
        if (l.size() == 1) { Clips.share(a, l.get(0).uri, "video/*"); return; }
        ArrayList<Uri> u = new ArrayList<>(uris(l));
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE).setType("video/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        android.content.ClipData c = android.content.ClipData.newRawUri("", u.get(0));
        for (int k = 1; k < u.size(); k++) c.addItem(new android.content.ClipData.Item(u.get(k)));
        i.setClipData(c);
        try { a.startActivity(Intent.createChooser(i, null)); } catch (Exception ignored) {}
    }
}
