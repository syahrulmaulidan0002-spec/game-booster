package com.gameboost.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Gaya "liquid glass" panel mengambang, dipakai panel asli dan simulasi di Pengaturan. */
final class PanelStyle {

    static final int DEFAULT = 100;         // kepekatan kaca kini tetap; yang bisa diatur pengguna adalah warna sisi panel

    static final String K_MODE = "pc_mode2";      // 0 = satu warna, 1 = kombinasi, 2 = otomatis (ikut mode daya)
    static final String K_SINGLE = "pc_single";  // warna tunggal (ARGB)
    static final String K_COMBO = "pc_combo";    // indeks kombinasi

    static final int[] SINGLE = {0xFF0A84FF, 0xFF30D158, 0xFFBF5AF2, 0xFFFF453A, 0xFFFF9F0A, 0xFF64D2FF, 0xFFFF6482, 0xFFE5E7EB,
            0xFFFFD60A, 0xFF5CF2B0, 0xFF7D5CFF, 0xFFFF2D95};
    static final String[] SINGLE_NAME = {"Biru", "Hijau", "Ungu", "Merah", "Oranye", "Langit", "Merah muda", "Putih",
            "Kuning", "Mint", "Indigo", "Magenta"};
    static final int[][] COMBO = {
            {0xFF0A84FF, 0xFFBF5AF2},
            {0xFFFF9F0A, 0xFFFF375F},
            {0xFF64D2FF, 0xFF30D158},
            {0xFFBF5AF2, 0xFFFF6482},
            {0xFF30D158, 0xFFFFD60A},
            {0xFFFF453A, 0xFFFFD60A, 0xFF30D158, 0xFF0A84FF, 0xFFBF5AF2},
            {0xFF7D5CFF, 0xFF64D2FF},
            {0xFFFF2D95, 0xFFFF9F0A}};
    static final String[] COMBO_NAME = {"Aurora", "Senja", "Laut", "Bunga", "Hutan", "Pelangi", "Galaksi", "Lava"};

    /** Mode LED "Otomatis": warna mengikuti mode daya panel (Hemat, Seimbang, Performa). */
    static final int[][] AUTO = {
            {0xFF30D158, 0xFF64D2FF},
            {0xFF0A84FF, 0xFF64D2FF},
            {0xFF7D5CFF, 0xFF64D2FF}};
    static final String[] POWER_NAME = {"Hemat", "Seimbang", "Performa"};
    static final String K_POWER = "panel_power";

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
            if ("accent".equals(v.getTag())) {
                ((android.widget.ImageView) v).setImageTintList(android.content.res.ColorStateList.valueOf(accent));
            }
        } else if (v instanceof LiveDot) {
            ((LiveDot) v).setAccent(accent);
        } else if (v instanceof SparkView) {
            ((SparkView) v).setColor(accent);
        } else if (v instanceof FpsRing) {
            ((FpsRing) v).setAccent(accent);
        } else if (v instanceof MiniBar) {
            ((MiniBar) v).setColors(accent, lighter(accent));
        } else if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) tint(g.getChildAt(i), accent);
        }
    }

    /** Mode daya panel: 0 Hemat, 1 Seimbang, 2 Performa. Awalnya ikut setelan "Mode performa". */
    static int power(Context c) {
        android.content.SharedPreferences sp = Prefs.get(c);
        if (sp.contains(K_POWER)) return Math.max(0, Math.min(2, sp.getInt(K_POWER, 1)));
        return Prefs.flag(c, "perf") ? 2 : 1;
    }

    /** Warna sisi panel yang sedang dipilih: satu warna, atau beberapa untuk gradasi. */
    /** Dua warna dari sampul lagu yang sedang diputar; null bila tidak ada. Hanya diisi selama panel hidup. */
    static volatile int[] coverTint = null;

    static int[] edgeColors(Context c) {
        int[] ct = coverTint;
        if (ct != null) return ct;
        android.content.SharedPreferences sp = Prefs.get(c);
        if (sp.getInt(K_MODE, 0) == 2) return AUTO[power(c)];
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
        if (!recording) return pressable(c, box(c, 0xFF0C1016, 0xFF202A38, 16), 16);
        return pressable(c, box(c, 0x44FF3B5C, 0xCCFF5A78, 16), 16);
    }

    static int lighter(int c) {
        int r = ((c >> 16) & 0xFF), g = ((c >> 8) & 0xFF), b = (c & 0xFF);
        r += (255 - r) * 38 / 100;
        g += (255 - g) * 38 / 100;
        b += (255 - b) * 38 / 100;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    static GradientDrawable box(Context c, int fill, int stroke, float rDp) {
        float dd = c.getResources().getDisplayMetrics().density;
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(rDp * dd);
        g.setStroke(Math.max(1, Math.round(dd)), stroke);
        return g;
    }

    static GradientDrawable grad(Context c, int[] ec, float rDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{ec[0], ec[ec.length - 1]});
        g.setCornerRadius(rDp * c.getResources().getDisplayMetrics().density);
        return g;
    }

    private static void bg(View root, int id, Drawable d) {
        View v = root.findViewById(id);
        if (v != null) v.setBackground(d);
    }

    /** LED kartu yang sedang terpasang (atau null). */
    static LedBorder led(View card) {
        if (card == null) return null;
        Drawable d = card.getBackground();
        return d instanceof LedBorder ? (LedBorder) d : null;
    }

    /** Pasang latar hitam + LED ke kartu, dan gaya semua kotak, tombol, serta pilihan mode daya. Aman dipanggil berulang. */
    static void apply(View root, int o) {
        final Context c = root.getContext();
        int[] ec = edgeColors(c);
        int ac = accent(c) & 0xFFFFFF;
        final View card = root.findViewById(R.id.card);
        if (card != null) {
            LedBorder old = led(card);
            boolean was = old != null && old.isRunning();
            if (old != null) old.stop();
            LedBorder led = new LedBorder(c, 30, ec);
            card.setBackground(led);
            if (was) led.start();
            if (card.getTag(R.id.cardBody) == null) {
                card.setTag(R.id.cardBody, Boolean.TRUE);
                card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                    @Override public void onViewAttachedToWindow(View v) {
                        LedBorder l = led(v);
                        if (l != null && v.getVisibility() == View.VISIBLE) l.start();
                    }
                    @Override public void onViewDetachedFromWindow(View v) {
                        LedBorder l = led(v);
                        if (l != null) l.stop();
                    }
                });
            }
        }
        View hero = root.findViewById(R.id.heroCard);
        if (hero != null) hero.setBackground(null);
        tint(root, accent(c));

        final int fill = 0xFF0C1016, line = 0xFF202A38;
        bg(root, R.id.tileShield, grad(c, ec, 13));
        bg(root, R.id.liveRow, box(c, fill, line, 16));
        View play = root.findViewById(R.id.playCard);
        if (play != null) {
            play.setBackground(box(c, fill, line, 16));
            if (Build.VERSION.SDK_INT >= 21) play.setClipToOutline(true);
        }
        View badge = root.findViewById(R.id.badgeBreak);
        if (badge != null) badge.setBackground(box(c, 0x33000000 | ac, 0x66000000 | ac, 99));
        View chip = root.findViewById(R.id.tvHint);
        if (chip != null) chip.setBackground(box(c, 0x2A000000 | ac, 0x77000000 | ac, 99));
        int[] tiles = {R.id.tileTemp, R.id.tileRam, R.id.tilePing, R.id.tileBatt, R.id.tileCpu, R.id.tileGpu, R.id.tileNet};
        for (int id : tiles) bg(root, id, pressable(c, box(c, fill, line, 16), 16));
        bg(root, R.id.segs, box(c, fill, line, 15));
        int pw = power(c);
        int[] segIds = {R.id.segHemat, R.id.segSeimbang, R.id.segPerforma};
        for (int i = 0; i < 3; i++) {
            TextView t = root.findViewById(segIds[i]);
            if (t == null) continue;
            t.setBackground(i == pw ? grad(c, ec, 11) : null);
            t.setTextColor(i == pw ? 0xFFFFFFFF : 0xFF9AA8C7);
        }
        bg(root, R.id.btnClean, pressable(c, grad(c, ec, 16), 16));
        bg(root, R.id.btnShot, pressable(c, box(c, fill, line, 16), 16));
        View rec = root.findViewById(R.id.btnRec);
        if (rec != null && !Boolean.TRUE.equals(rec.getTag())) rec.setBackground(recButton(c, false, o));
        int sheetBg = 0xFF080B12;
        bg(root, R.id.sheet, box(c, sheetBg, 0x77000000 | ac, 24));
        bg(root, R.id.sheetPlay, box(c, sheetBg, 0x77000000 | ac, 24));
        bg(root, R.id.remindCard, box(c, sheetBg, 0x77000000 | ac, 26));
        bg(root, R.id.sheetIconBox, grad(c, ec, 13));
        bg(root, R.id.playIconBox, grad(c, ec, 13));
        bg(root, R.id.remindIconBox, grad(c, new int[]{0xFF2FD6A0, 0xFF3FB6F2}, 32));
        int[] boxes = {R.id.boxMin, R.id.boxAvg, R.id.boxMax};
        for (int id : boxes) bg(root, id, box(c, fill, line, 14));
        bg(root, R.id.btnTestBreak, pressable(c, grad(c, new int[]{0xFF2FD6A0, 0xFF3FB6F2}, 16), 16));
        bg(root, R.id.btnRemindOk, pressable(c, grad(c, new int[]{0xFF2FD6A0, 0xFF3FB6F2}, 16), 16));
        bg(root, R.id.btnRemindLater, pressable(c, box(c, fill, 0xFF2A3647, 16), 16));
        View bar = root.findViewById(R.id.handleBar);
        if (bar != null) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{ec[0], ec[ec.length - 1]});
            g.setCornerRadius(3 * c.getResources().getDisplayMetrics().density);
            bar.setBackground(g);
        }
        View net = root.findViewById(R.id.pillNet);
        if (net != null) net.setBackground(box(c, fill, line, 16));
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
