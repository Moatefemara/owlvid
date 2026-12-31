package com.owlvid.player;

import android.app.Activity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** ضبط الصوت والصورة: نفسه في المشغّل وفي صفحة الإعدادات. */
final class Tuning {
    static void fill(final Panel s, final Media.AV av, final Runnable sound, final Runnable picture, final Runnable mirror) {
        final Activity a = s.a;
        s.section(L.t("المعادل"));
        final LinearLayout chips = new LinearLayout(a);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        final List<TextView> all = new ArrayList<>();
        final Runnable style = () -> {
            for (int i = 0; i < all.size(); i++) {
                boolean on = eqAt(i) == Math.max(0, av.eqPreset);
                all.get(i).setBackground(Ui.ripple(on ? Ui.round(Ui.SILVER, s.dp(18)) : Ui.stroke(Ui.SURFACE_2, Ui.LEAD, s.dp(1), s.dp(18)), s.dp(18)));
                all.get(i).setTextColor(on ? Ui.BG : Ui.TEXT);
            }
        };
        for (int i = 0; i < Media.EQ_NAMES.length - 1; i++) {
            final int k = eqAt(i);
            TextView c = Ui.chip(a, L.t(Media.EQ_NAMES[k]));
            c.setOnClickListener(v -> { av.eqPreset = k == 0 ? -1 : k; sound.run(); style.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
            p.setMarginEnd(s.dp(8));
            chips.addView(c, p);
            all.add(c);
        }
        style.run();
        s.body.addView(hs, new LinearLayout.LayoutParams(-1, -2));
        s.toggle(L.t("صوت الليل"), L.t("يعلّي الكلام ويهدّي الدوشة"), av.night, on -> { av.night = on; sound.run(); });
        s.slider(L.t("تعلية الصوت"), 0, 100, av.boost, "%", v -> { av.boost = v; sound.run(); });
        s.slider(L.t("تقوية البيس"), 0, 100, av.bass, "%", v -> { av.bass = v; sound.run(); });
        s.slider(L.t("توازن السماعات"), -100, 100, av.balance, "bal", v -> { av.balance = v; sound.run(); });

        s.section(L.t("الصورة"));
        s.slider(L.t("السطوع"), -100, 100, av.brightness, "±", v -> { av.brightness = v; picture.run(); });
        s.slider(L.t("التباين"), -100, 100, av.contrast, "±", v -> { av.contrast = v; picture.run(); });
        s.slider(L.t("تشبّع الألوان"), -100, 100, av.saturation, "±", v -> { av.saturation = v; picture.run(); });
        s.toggle(L.t("اعكس الصورة زي المراية"), null, av.mirror, on -> { av.mirror = on; mirror.run(); });
    }

    /** «مسطّح» زي «عادي» بالظبط، فمش بيتعرض. */
    private static int eqAt(int i) { return i < 3 ? i : i + 1; }
}
