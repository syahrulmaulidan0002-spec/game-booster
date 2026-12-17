package com.gameboost.app;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Patokan angka untuk semua grafik: batas bagus / sedang / buruk dan warnanya, plus lembar info "Patokan angka". */
final class Patokan {

    static final int GOOD = 0, MID = 1, BAD = 2;

    private Patokan() {}

    static int color(int zone) {
        return zone == GOOD ? Dz.OK : zone == MID ? Dz.WARN : Dz.BAD;
    }

    /** Ping (ms): bagus sampai 70, sedang sampai 130. */
    static int ping(float ms) { return ms <= 70f ? GOOD : ms <= 130f ? MID : BAD; }

    /** Jitter (ms). */
    static int jitter(float ms) { return ms <= 20f ? GOOD : ms <= 40f ? MID : BAD; }

    /** FPS: 55 ke atas mulus, 40 sampai 54 cukup. */
    static int fps(float f) { return f >= 55f ? GOOD : f >= 40f ? MID : BAD; }

    /** Suhu (derajat C). */
    static int temp(float c) { return c <= 38f ? GOOD : c <= 43f ? MID : BAD; }

    /** Beban CPU (persen). */
    static int cpu(float p) { return p <= 70f ? GOOD : p <= 90f ? MID : BAD; }

    /** Unduh (Mbps). */
    static int down(float m) { return m >= 25f ? GOOD : m >= 8f ? MID : BAD; }

    /** Unggah (Mbps). */
    static int up(float m) { return m >= 5f ? GOOD : m >= 2f ? MID : BAD; }

    /** Lama main per hari (menit): sehat sampai 2 jam, lama sampai 4 jam. */
    static int play(float min) { return min <= 120f ? GOOD : min <= 240f ? MID : BAD; }

    /** Skor kesiapan 0..100. */
    static int ready(float s) { return s >= 80f ? GOOD : s >= 60f ? MID : BAD; }

    /** Zona untuk deret grafik sesi: 0 FPS, 1 Ping, 2 Suhu (nilai sudah dalam derajat), 3 CPU. */
    static int series(int series, float v) {
        switch (series) {
            case 0: return fps(v);
            case 1: return ping(v);
            case 2: return temp(v);
            default: return cpu(v);
        }
    }

    private static final String[][] ROWS = {
        {"Ping", "≤ 70 ms", "71–130 ms", "> 130 ms"},
        {"Jitter", "≤ 20 ms", "21–40 ms", "> 40 ms"},
        {"FPS", "≥ 55", "40–54", "< 40"},
        {"Suhu", "≤ 38 °C", "39–43 °C", "> 43 °C"},
        {"CPU", "≤ 70 %", "71–90 %", "> 90 %"},
        {"Unduh", "≥ 25 Mbps", "8–24 Mbps", "< 8 Mbps"},
        {"Unggah", "≥ 5 Mbps", "2–4 Mbps", "< 2 Mbps"},
        {"Main per hari", "≤ 2 jam", "2–4 jam", "> 4 jam"},
        {"Skor kesiapan", "≥ 80", "60–79", "< 60"},
    };

    /** Lembar bawah berisi tabel patokan. */
    static void show(Activity a) {
        final DzSheet s = DzSheet.bottom(a);
        LinearLayout b = s.box();
        DzSheet.head(a, b, R.drawable.dz_info, Dz.PRI, "Patokan angka",
                "Warna di grafik mengikuti batas ini. Hijau bagus, kuning sedang, merah perlu diperhatikan.");

        LinearLayout hd = new LinearLayout(a);
        hd.setOrientation(LinearLayout.HORIZONTAL);
        hd.addView(cell(a, "", Dz.mut(), 1.25f, 600, Gravity.START));
        hd.addView(cell(a, "Bagus", Dz.OK, 1f, 700, Gravity.CENTER_HORIZONTAL));
        hd.addView(cell(a, "Sedang", Dz.WARN, 1f, 700, Gravity.CENTER_HORIZONTAL));
        hd.addView(cell(a, "Buruk", Dz.BAD, 1f, 700, Gravity.CENTER_HORIZONTAL));
        b.addView(hd, Dz.mw(a, 14));

        for (String[] r : ROWS) {
            View ln = new View(a);
            ln.setBackgroundColor(Dz.line());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Dz.dp(a, 1)));
            lp.topMargin = Dz.dp(a, 8);
            b.addView(ln, lp);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Dz.dp(a, 9), 0, 0);
            row.addView(cell(a, r[0], Dz.ink(), 1.25f, 700, Gravity.START));
            row.addView(cell(a, r[1], Dz.ink(), 1f, 600, Gravity.CENTER_HORIZONTAL));
            row.addView(cell(a, r[2], Dz.ink(), 1f, 600, Gravity.CENTER_HORIZONTAL));
            row.addView(cell(a, r[3], Dz.ink(), 1f, 600, Gravity.CENTER_HORIZONTAL));
            b.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        s.show();
    }

    private static TextView cell(Activity a, String text, int color, float weight, int w, int grav) {
        TextView t = Dz.t(a, text, 12.5f, color, w);
        t.setGravity(grav);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight));
        return t;
    }

    /** Tombol kecil "i" untuk dipasang di kepala kartu grafik; membuka lembar patokan. */
    static View infoButton(final Activity a) {
        TextView t = Dz.t(a, "i", 12.5f, Dz.chipInk(), 800);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Dz.chip());
        t.setBackground(g);
        t.setContentDescription("Patokan angka");
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                show(a);
            }
        });
        int s = Dz.dp(a, 24);
        t.setLayoutParams(new LinearLayout.LayoutParams(s, s));
        return t;
    }
}
