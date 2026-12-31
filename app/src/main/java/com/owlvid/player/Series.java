package com.owlvid.player;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** بيعرف حلقات المسلسل الواحد من أساميها، ويجمّعها بترتيبها. */
final class Series {
    String title;
    final List<Media.Video> items = new ArrayList<>();
    long latest;

    static final class Episode {
        String title;
        int season = 1, number;
    }

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern[] FORMS = {
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*\\bs(\\d{1,2})[\\s._\\-]*e(?:p)?[\\s._\\-]*(\\d{1,4})(?!\\d)", F),
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*\\bseason[\\s._\\-]*(\\d{1,2})[\\s._\\-]*(?:episode|ep|e)[\\s._\\-]*(\\d{1,4})(?!\\d)", F),
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*(?<!\\d)(\\d{1,2})x(\\d{2,3})(?!\\d)", F),
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*(?:ال)?(?:موسم|جزء)[\\s._\\-]*(\\d{1,2})[\\s._\\-]*(?:ال)?حلق[ةه][\\s._\\-]*(\\d{1,4})", F),
    };
    private static final Pattern[] PLAIN = {
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*(?:ال)?حلق[ةه][\\s._\\-]*(?:رقم[\\s._\\-]*)?(\\d{1,4})(?!\\d)", F),
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*\\b(?:episode|ep|e|part|pt|lesson|lecture|chapter)[\\s._\\-]*(\\d{1,4})(?!\\d)", F),
            Pattern.compile("^(.*?)[\\s._\\-\\[(]*(?:ال)?(?:جزء|درس|محاضر[ةه])[\\s._\\-]*(\\d{1,4})(?!\\d)", F),
            Pattern.compile("^(.*?\\p{L}.*?)[\\s._]+-[\\s._]+(\\d{1,3})(?!\\d)", F),
            Pattern.compile("^(.*?\\p{L}.*?)[\\s._\\-#]+(\\d{1,3})(?:[\\s._]*(?:\\[|\\().*)?$", F),
    };

    static String latinDigits(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') c = (char) ('0' + c - '٠');
            else if (c >= '۰' && c <= '۹') c = (char) ('0' + c - '۰');
            b.append(c);
        }
        return b.toString();
    }

    static Episode parse(String file) {
        String n = latinDigits(file);
        int dot = n.lastIndexOf('.');
        if (dot > 0 && n.length() - dot <= 6) n = n.substring(0, dot);
        n = n.replaceAll("^\\s*\\[[^\\]]*\\]\\s*", "");
        for (Pattern p : FORMS) {
            Matcher m = p.matcher(n);
            if (m.find()) return make(m.group(1), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        }
        for (int i = 0; i < PLAIN.length; i++) {
            Matcher m = PLAIN[i].matcher(n);
            if (!m.find()) continue;
            String t = m.group(1);
            // صور الكاميرا وتسجيل الشاشة أساميها أرقام، ودي مش حلقات
            if (i >= 3 && t.matches("(?i).*(vid|img|video|screen|record|whatsapp|snap|dsc|mov|clip|فيديو|تسجيل)[\\s._-]*[\\d\\s._-]*$")) return null;
            if (i >= 3 && t.matches(".*\\d{4,}.*")) return null;
            return make(t, 1, Integer.parseInt(m.group(2)));
        }
        return null;
    }

    private static Episode make(String title, int season, int number) {
        Episode e = new Episode();
        e.title = title.replaceAll("[._]+", " ").replaceAll("[\\s\\-\\[(]+$", "").replaceAll("\\s+", " ").trim();
        e.season = season;
        e.number = number;
        return e;
    }

    static List<Series> group(List<Media.Video> all) {
        Map<String, Series> map = new LinkedHashMap<>();
        Map<Media.Video, Episode> eps = new java.util.IdentityHashMap<>();
        for (Media.Video v : all) {
            Episode e = parse(v.name);
            if (e == null || "OWLVID".equals(v.folder)) continue; // المقاطع المقصوصة مش حلقات
            String title = e.title.isEmpty() ? v.folder : e.title;
            String key = title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "") + "|" + (e.title.isEmpty() ? v.folderId : "");
            Series s = map.get(key);
            if (s == null) {
                s = new Series();
                s.title = title;
                map.put(key, s);
            }
            s.items.add(v);
            s.latest = Math.max(s.latest, v.dateAdded);
            eps.put(v, e);
        }
        List<Series> out = new ArrayList<>();
        for (Series s : map.values()) {
            if (s.items.size() < 2) continue;
            java.util.Set<Integer> numbers = new java.util.HashSet<>();
            for (Media.Video v : s.items) numbers.add(eps.get(v).season * 10000 + eps.get(v).number);
            if (numbers.size() < 2) continue;
            Collections.sort(s.items, (a, b) -> {
                Episode x = eps.get(a), y = eps.get(b);
                return x.season != y.season ? x.season - y.season : x.number != y.number ? x.number - y.number : a.name.compareTo(b.name);
            });
            out.add(s);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.latest, a.latest));
        return out;
    }

    static String label(Media.Video v) {
        Episode e = parse(v.name);
        if (e == null) return Ui.title(v.name);
        return (e.season > 1 ? L.t("الموسم ") + e.season + L.t("، ") : "") + L.t("الحلقة ") + e.number;
    }

    int seen(Context c) {
        int n = 0;
        for (Media.Video v : items) if (Media.seen(c, v.uri)) n++;
        return n;
    }

    /** الحلقة اللي عليها الدور: اللي واقف في نصها، أو أول واحدة بعد آخر حلقة اتشافت. */
    Media.Video next(Context c) {
        int last = -1;
        for (int i = 0; i < items.size(); i++) {
            if (Media.position(c, items.get(i).uri) > 0) return items.get(i);
            if (Media.seen(c, items.get(i).uri)) last = i;
        }
        return last + 1 < items.size() ? items.get(last + 1) : items.get(0);
    }
}
