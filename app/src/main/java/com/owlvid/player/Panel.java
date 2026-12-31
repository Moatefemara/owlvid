package com.owlvid.player;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** صفوف وأزرار ورا بعض: جوّه لوحة طالعة من تحت، أو كارت في صفحة الإعدادات. */
class Panel {
    interface OnInt { void on(int v); }
    interface OnBool { void on(boolean v); }

    final Activity a;
    final LinearLayout body;

    Panel(Activity a) {
        this.a = a;
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
    }

    Panel(Activity a, LinearLayout body) {
        this.a = a;
        this.body = body;
    }

    /** اللوحة بتقفل، والكارت مفيهوش حاجة تتقفل. */
    void close() {}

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
        s.setTextOn(L.t("مفعّل"));
        s.setTextOff(L.t("مقفول"));
        int[][] states = {{android.R.attr.state_checked}, {}};
        ColorStateList track = new ColorStateList(states, new int[]{Ui.SILVER, Ui.LEAD_LIGHT});
        s.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, Ui.GREY}));
        s.setTrackTintList(track);
        l.addView(s);
        l.setOnClickListener(v -> { s.toggle(); to.on(s.isChecked()); });
        return l;
    }

    static String fmt(int v, String unit) {
        if ("bal".equals(unit)) return v == 0 ? L.t("في النص") : v < 0 ? L.t("شمال ") + (-v) + "%" : L.t("يمين ") + v + "%";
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

    TextView note(String s) {
        TextView t = Ui.text(a, s, 13.5f, Ui.TEXT_2, Ui.REGULAR);
        t.setLineSpacing(0, 1.25f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextDirection(L.text());
        body.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    int dp(float v) { return Ui.dp(a, v); }
}
