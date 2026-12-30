package com.owlvid.player;

import android.content.Context;
import android.net.Uri;
import android.text.Html;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** ترجمات SRT و VTT، وبيتعرف لوحده على ملفات الترجمة العربي القديمة (Windows-1256). */
final class Subtitles {
    static final class Cue {
        long start, end;
        CharSequence text;
    }

    final List<Cue> cues = new ArrayList<>();
    String name = "";

    private static final Pattern TIME = Pattern.compile(
            "(\\d{1,2}:)?(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}:)?(\\d{1,2}):(\\d{1,2})[,.](\\d{1,3})");

    private static byte[] read(Context c, Uri uri) throws Exception {
        InputStream in = c.getContentResolver().openInputStream(uri);
        if (in == null) throw new IllegalStateException("no stream");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 8 * 1024 * 1024) break;
            }
        } finally {
            in.close();
        }
        return bos.toByteArray();
    }

    static Subtitles load(Context c, Uri uri) throws Exception {
        return parse(decode(read(c, uri)));
    }

    /** نسخة بترميز UTF-8 يقدر المحرّك يقراها، مهما كان ترميز الملف الأصلي. */
    static java.io.File utf8(Context c, Uri uri) throws Exception {
        byte[] b = read(c, uri);
        String n = Media.displayName(c, uri).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
        if (n.length() > 90) n = n.substring(n.length() - 90);
        java.io.File dir = new java.io.File(c.getCacheDir(), "subs");
        java.io.File[] past = dir.listFiles();
        if (past != null) for (java.io.File f : past) if (System.currentTimeMillis() - f.lastModified() > 86400000L) f.delete();
        dir.mkdirs();
        java.io.File f = new java.io.File(dir, n);
        boolean text = true;
        for (int i = 0; i < Math.min(b.length, 4096); i++) if (b[i] == 0 && !(b.length > 1 && ((b[0] & 0xFF) >= 0xFE))) text = false;
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(text ? decode(b).getBytes("UTF-8") : b);
        o.close();
        return f;
    }

    static String decode(byte[] b) {
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE)
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16LE"));
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF)
            return new String(b, 2, b.length - 2, Charset.forName("UTF-16BE"));
        try {
            String s = Charset.forName("UTF-8").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b)).toString();
            if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
            return s;
        } catch (CharacterCodingException e) {
            try {
                return new String(b, "windows-1256");
            } catch (Exception e2) {
                return new String(b, Charset.forName("ISO-8859-1"));
            }
        }
    }

    @SuppressWarnings("deprecation")
    static Subtitles parse(String text) {
        Subtitles s = new Subtitles();
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        int i = 0;
        while (i < lines.length) {
            Matcher m = TIME.matcher(lines[i]);
            if (!m.find()) {
                i++;
                continue;
            }
            Cue cue = new Cue();
            cue.start = ms(m.group(1), m.group(2), m.group(3), m.group(4));
            cue.end = ms(m.group(5), m.group(6), m.group(7), m.group(8));
            i++;
            StringBuilder sb = new StringBuilder();
            while (i < lines.length && lines[i].trim().length() > 0) {
                if (TIME.matcher(lines[i]).find()) break;
                if (sb.length() > 0) sb.append("<br>");
                sb.append(lines[i].trim());
                i++;
            }
            String raw = sb.toString().replaceAll("\\{[^}]*\\}", ""); // وسوم ASS زي {\an8}
            CharSequence styled = android.os.Build.VERSION.SDK_INT >= 24
                    ? Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY)
                    : Html.fromHtml(raw);
            cue.text = trim(styled);
            if (cue.end > cue.start && cue.text.length() > 0) s.cues.add(cue);
        }
        java.util.Collections.sort(s.cues, new java.util.Comparator<Cue>() {
            @Override
            public int compare(Cue a, Cue b) {
                return Long.compare(a.start, b.start);
            }
        });
        return s;
    }

    private static CharSequence trim(CharSequence s) {
        int a = 0, b = s.length();
        while (a < b && Character.isWhitespace(s.charAt(a))) a++;
        while (b > a && Character.isWhitespace(s.charAt(b - 1))) b--;
        return s.subSequence(a, b);
    }

    private static long ms(String h, String m, String s, String frac) {
        long hh = h == null ? 0 : Long.parseLong(h.substring(0, h.length() - 1));
        String f = (frac + "00").substring(0, 3);
        return ((hh * 60 + Long.parseLong(m)) * 60 + Long.parseLong(s)) * 1000 + Long.parseLong(f);
    }

    /** النص اللي المفروض يظهر دلوقتي، أو null. */
    CharSequence at(long pos) {
        int lo = 0, hi = cues.size() - 1, found = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cues.get(mid).start <= pos) {
                found = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        // ممكن جملتين متداخلين: نرجع لورا شوية
        for (int k = found; k >= 0 && k > found - 4; k--) {
            Cue c = cues.get(k);
            if (pos >= c.start && pos <= c.end) return c.text;
        }
        return null;
    }
}
