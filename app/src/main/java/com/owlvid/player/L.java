package com.owlvid.player;

import android.content.Context;
import android.view.View;

import java.util.Locale;

/** لغة الواجهة. الكلام مكتوب عربي في مكانه، وده بيرجّعه باللغة المختارة. */
final class L {
    static boolean ar = true;

    static void init(Context c) { ar = !"en".equals(Media.lang(c)); }

    static void set(Context c, boolean arabic) {
        if (ar == arabic) return;
        Media.setLang(c, arabic ? "ar" : "en");
        ar = arabic;
        PlayerActivity.settingsChanged();
        PlaybackService.renamed();
    }

    /** الجملة باللغة المختارة. */
    static String t(String s) { return ar || s == null ? s : English.of(s); }

    /** جملة فيها فراغات. */
    static String f(String s, Object... x) { return String.format(Locale.US, t(s), x); }

    static int dir() { return ar ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR; }

    static int text() { return ar ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR; }

    /** فاصل بين معلومتين. العلامة المخفية بتمنع الرقم من إنه يلزق في اللي قبله ويتقلب مكانه. */
    static String dot() { return ar ? " · \u200f" : " · \u200e"; }

    /** الساعة دلوقتي. */
    static String clock(Context c) {
        String f = android.text.format.DateFormat.is24HourFormat(c) ? "H:mm" : "h:mm";
        java.util.Date now = new java.util.Date();
        String t = new java.text.SimpleDateFormat(f, Locale.US).format(now);
        if (f.startsWith("H")) return t;
        boolean am = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) < 12;
        return t + (ar ? am ? " ص" : " م" : am ? " AM" : " PM");
    }

    // ---------- العدد ----------

    /** «3 فيديوهات» و«12 فيديو»، بالطريقة اللي بنقول بيها العدد. */
    private static String count(int n, String one, String single, String two, String many, String en) {
        if (!ar) return n + " " + en + (n == 1 ? "" : "s");
        return n == 1 ? one + " " + single : n == 2 ? two : n + " " + (n >= 3 && n <= 10 ? many : one);
    }

    static String videos(int n) { return count(n, "فيديو", "واحد", "فيديوهين", "فيديوهات", "video"); }

    static String folders(int n) { return count(n, "مجلد", "واحد", "مجلدين", "مجلدات", "folder"); }

    static String episodes(int n) { return count(n, "حلقة", "واحدة", "حلقتين", "حلقات", "episode"); }

    /** فاضل كام يوم والملف يتمسح من السلة. */
    static String daysLeft(long d) {
        if (!ar) return d <= 0 ? "deleted today" : d + (d == 1 ? " day left" : " days left");
        return d <= 0 ? "بيتمسح النهارده" : d == 1 ? "فاضله يوم" : d == 2 ? "فاضله يومين" : "فاضله " + d + (d <= 10 ? " أيام" : " يوم");
    }
}
