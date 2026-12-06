package com.gameboost.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Gaya "liquid glass" panel mengambang, dipakai panel asli dan simulasi di Pengaturan. */
final class PanelStyle {

    static final int DEFAULT = 100;         // kepekatan kaca kini tetap; yang bisa diatur pengguna adalah warna sisi panel

    static final String K_MODE = "pc_mode2";      // 0 = satu warna, 1 = kombinasi
    static final String K_SINGLE = "pc_single";  // warna tunggal (ARGB)
    static final String K_COMBO = "pc_combo";    // indeks kombinasi

    static final int[] SINGLE = {0xFF0A84FF, 0xFF30D158, 0xFFBF5AF2, 0xFFFF453A, 0xFFFF9F0A, 0xFF64D2FF, 0xFFFF6482, 0xFFE5E7EB};
    static final String[] SINGLE_NAME = {"Biru", "Hijau", "Ungu", "Merah", "Oranye", "Langit", "Merah muda", "Putih"};
    static final int[][] COMBO = {
            {0xFF0A84FF, 0xFFBF5AF2},
            {0xFFFF9F0A, 0xFFFF375F},
            {0xFF64D2FF, 0xFF30D158},
            {0xFFBF5AF2, 0xFFFF6482},
            {0xFF30D158, 0xFFFFD60A},
            {0xFFFF453A, 0xFFFFD60A, 0xFF30D158, 0xFF0A84FF, 0xFFBF5AF2}};
    static final String[] COMBO_NAME = {"Aurora", "Senja", "Laut", "Bunga", "Hutan", "Pelangi"};

    private PanelStyle() {}

    static int opacity(Context c) {
        return DEFAULT;
    }

    /** Satu warna LED panel: dipakai grafik, ikon, dan cincin FPS supaya semuanya menyatu. */
    static int accent(Context c) {
        return edgeColors(c)[0];
    }

    private static void tint(View v, int accent) {
        if (v instanceof android.widget.ImageView) {
            ((android.widget.ImageView) v).setImageTintList(android.content.res.ColorStateList.valueOf(accent));
        } else if (v instanceof LiveDot) {
            ((LiveDot) v).setAccent(accent);
        } else if (v instanceof SparkView) {
            ((SparkView) v).setColor(accent);
        } else if (v instanceof FpsRing) {
            ((FpsRing) v).setAccent(accent);
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tint(g.getChildAt(i), accent);
        }
    }

    /** Warna sisi panel yang sedang dipilih: satu warna, atau beberapa untuk gradasi. */
    static int[] edgeColors(Context c) {
        android.content.SharedPreferences sp = Prefs.get(c);
        if (sp.getInt(K_MODE, 0) == 1) {
            int i = Math.max(0, Math.min(COMBO.length - 1, sp.getInt(K_COMBO, 0)));
            return COMBO[i];
        }
        return new int[]{sp.getInt(K_SINGLE, SINGLE[0])};
    }

    private static Drawable tile(Context c, int o) {
        return tile(c, o, 18);
    }

    private static Drawable tile(Context c, int o, float r) {
        float a = o / 100f;
        return new GlassDrawable(c, r, 0xFFFFFF, 0.07f, 0.8f);
    }

    private static Drawable pressable(Context c, Drawable content) {
        return pressable(c, content, 18);
    }

    private static Drawable pressable(Context c, Drawable content, float r) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(r * c.getResources().getDisplayMetrics().density);
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), content, mask);
    }

    /** Tombol rekam: kaca kemerahan saat merekam, kaca biasa saat diam. */
    static Drawable recButton(Context c, boolean recording, int o) {
        if (!recording) return pressable(c, new GlassDrawable(c, 16, 0xFFFFFF, 0.07f, 1f), 16);
        return pressable(c, new GlassDrawable(c, 16, accent(c) & 0xFFFFFF, 0.28f, 1f), 16);
    }

    /** Pasang kaca ke kartu, kotak grafik, pil, dan tombol. Aman dipanggil berulang. */
    static void apply(View root, int o) {
        Context c = root.getContext();
        float a = o / 100f;
        View card = root.findViewById(R.id.card);
        if (card != null) {
            int padL = card.getPaddingLeft(), padT = card.getPaddingTop();
            int padR = card.getPaddingRight(), padB = card.getPaddingBottom();
            card.setBackground(new GlassDrawable(c, 22, 0x0E1017, 0.95f, 1f, edgeColors(c)));
            card.setPadding(padL, padT, padR, padB);
        }
        View hero = root.findViewById(R.id.heroCard);
        if (hero != null) hero.setBackground(null);
        tint(root, accent(c));
        int ac = accent(c) & 0xFFFFFF;
        float dd = c.getResources().getDisplayMetrics().density;
        View shield = root.findViewById(R.id.tileShield);
        if (shield != null) {
            GradientDrawable t = new GradientDrawable();
            t.setColor(0x14FFFFFF);
            t.setCornerRadius(10 * dd);
            t.setStroke(Math.round(dd), 0x66000000 | ac);
            shield.setBackground(t);
        }
        View chip = root.findViewById(R.id.tvHint);
        if (chip != null) {
            GradientDrawable t = new GradientDrawable();
            t.setColor(0x4D000000 | ac);
            t.setCornerRadius(100 * dd);
            chip.setBackground(t);
        }
        View bar = root.findViewById(R.id.handleBar);
        if (bar != null) {
            int[] ec = edgeColors(c);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ec[0], ec[ec.length - 1]});
            g.setCornerRadius(3 * c.getResources().getDisplayMetrics().density);
            bar.setBackground(g);
        }
        View net = root.findViewById(R.id.pillNet);
        if (net != null) net.setBackground(tile(c, o, 16));
        int[] btns = {R.id.btnShot, R.id.btnClean, R.id.btnStop};
        for (int id : btns) {
            View v = root.findViewById(id);
            if (v != null) v.setBackground(pressable(c, tile(c, o, 16), 16));
        }
        View rec = root.findViewById(R.id.btnRec);
        if (rec != null && !Boolean.TRUE.equals(rec.getTag())) rec.setBackground(recButton(c, false, o));
    }

    /** Buat satu kotak grafik di baris tertentu; mengembalikan tampilannya. */
    static View addCell(LinearLayout row, String label, int color, float fixedMax, float floor) {
        View v = LayoutInflater.from(row.getContext()).inflate(R.layout.cell_metric, row, false);
        ((TextView) v.findViewById(R.id.cellLabel)).setText(label);
        SparkView sp = v.findViewById(R.id.cellSpark);
        sp.setColor(color);
        sp.setFixedMax(fixedMax, floor);
        row.addView(v);
        return v;
    }
}
