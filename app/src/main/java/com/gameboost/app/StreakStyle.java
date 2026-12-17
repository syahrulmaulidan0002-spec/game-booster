package com.gameboost.app;

import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.LinearGradient;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Gaya streak: warna tiap tingkat (tiap 3 hari naik satu tingkat, tanpa batas atas), bentuk petir, dan pembantu gerak.
 * Enam tingkat pertama punya warna tetap; mulai hari ke-18 warnanya terus berganti memutar lingkaran warna.
 * Tingkatan tidak pernah ditampilkan sebagai daftar: pengguna baru tahu saat mencapainya.
 */
final class StreakStyle {

    private StreakStyle() {}

    static final class Pal {
        final int g1, g2, b1, b2, gl;

        Pal(int g1, int g2, int b1, int b2, int gl) {
            this.g1 = g1;
            this.g2 = g2;
            this.b1 = b1;
            this.b2 = b2;
            this.gl = gl;
        }
    }

    private static final Pal[] FIX = {
            new Pal(0xFFFFC83D, 0xFFF59E0B, 0xFFFFB020, 0xFFF59E0B, 0x8CF59E0B),   // 1-2 hari
            new Pal(0xFFFF9A3D, 0xFFFF3D54, 0xFFFFF6C2, 0xFFFFD84D, 0x99FF503C),   // 3-5
            new Pal(0xFF3DD6FF, 0xFF1E6FF2, 0xFFFFFFFF, 0xFFBFF0FF, 0xA62896FF),   // 6-8
            new Pal(0xFFC76BFF, 0xFF6A3DFF, 0xFFFFF0FF, 0xFFF6B8FF, 0xA69650FF),   // 9-11
            new Pal(0xFFFFE27A, 0xFFE7A400, 0xFF7A4B00, 0xFFB87300, 0xA6E7A400),   // 12-14
            new Pal(0xFFFF5F6D, 0xFF3FA7FF, 0xFFFFFFFF, 0xFFFFFFFF, 0xB3FFFFFF)};  // 15-17 (pelangi)

    /** Tiga warna dasar tingkat pelangi (digeser terus waktu tampil). */
    static final int[] HOLO = {0xFFFF5F6D, 0xFFB05CFF, 0xFF3FA7FF};

    private static final String[] MSG = {"", "Mulai menyala!", "Listrik penuh!", "Neon menyala!", "Emas murni!",
            "Kamu legenda!"};
    private static final String[] MSG2 = {"Tak terhentikan!", "Di luar nalar!", "Rajanya streak!", "Mesin petir!",
            "Konsisten banget!", "Sulit dikejar!"};

    /** 0 untuk 1-2 hari, lalu satu tingkat tiap 3 hari. Tanpa batas atas. */
    static int tierOf(int days) {
        return days < 3 ? 0 : days / 3;
    }

    static Pal pal(int t) {
        if (t < FIX.length) return FIX[Math.max(0, t)];
        float h = (t * 47 + 200) % 360;
        return new Pal(hsl(h, 0.96f, 0.62f, 255), hsl((h + 42) % 360, 0.92f, 0.47f, 255),
                hsl(h, 1f, 0.96f, 255), hsl(h, 0.95f, 0.80f, 255), hsl(h, 0.95f, 0.58f, 166));
    }

    static String title(int t, int days) {
        if (t <= 5) return t == 0 ? "Hari ke-" + days : MSG[t];
        return MSG2[(t - 6) % MSG2.length];
    }

    /** Tingkat gerak lencana: 0 diam, 1 petir berkilat, 2 (sama), 3 + percikan, 4 + kilau menyapu. */
    static int fxLevel(int t) {
        return Math.min(t, 4);
    }

    static int textColor(int t) {
        if (t == 0) return 0xFF9A5B00;
        if (t == 4) return 0xFF4A3200;
        return 0xFFFFFFFF;
    }

    // ---------------------------------------------------------------- bentuk

    /** Petir kecil untuk lencana pada kotak 24 x 24. */
    static Path smallBolt() {
        Path p = new Path();
        p.moveTo(13.2f, 1.8f);
        p.lineTo(4.6f, 13.4f);
        p.lineTo(10.6f, 13.4f);
        p.lineTo(9.3f, 22.2f);
        p.lineTo(18.4f, 10f);
        p.lineTo(12.2f, 10f);
        p.close();
        return p;
    }

    /** Petir tebal utama pada kotak 100 x 132. */
    static Path fatBolt() {
        Path p = new Path();
        p.moveTo(60f, 4f);
        p.lineTo(14f, 78f);
        p.lineTo(46f, 78f);
        p.lineTo(34f, 128f);
        p.lineTo(90f, 50f);
        p.lineTo(58f, 50f);
        p.lineTo(80f, 4f);
        p.close();
        return p;
    }

    /** Petir percikan pada kotak 24 x 24. */
    static Path zapBolt() {
        Path p = new Path();
        p.moveTo(14f, 1f);
        p.lineTo(5f, 14f);
        p.lineTo(11f, 14f);
        p.lineTo(9f, 23f);
        p.lineTo(19f, 9f);
        p.lineTo(13f, 9f);
        p.close();
        return p;
    }

    // ---------------------------------------------------------------- warna

    static int hsl(float h, float s, float l, int alpha) {
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float hp = h / 60f;
        float x = c * (1f - Math.abs(hp % 2f - 1f));
        float r = 0, g = 0, b = 0;
        if (hp < 1) { r = c; g = x; }
        else if (hp < 2) { r = x; g = c; }
        else if (hp < 3) { g = c; b = x; }
        else if (hp < 4) { g = x; b = c; }
        else if (hp < 5) { r = x; b = c; }
        else { r = c; b = x; }
        float m = l - c / 2f;
        return Color.argb(alpha, Math.round((r + m) * 255f), Math.round((g + m) * 255f), Math.round((b + m) * 255f));
    }

    static int withAlpha(int color, float mul) {
        int a = Math.round(Color.alpha(color) * Math.max(0f, Math.min(1f, mul)));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    static int clearOf(int color) {
        return color & 0x00FFFFFF;
    }

    /** Sama dengan filter hue-rotate di CSS. */
    static ColorMatrix hue(float deg) {
        double r = Math.toRadians(deg);
        float cs = (float) Math.cos(r), sn = (float) Math.sin(r);
        return new ColorMatrix(new float[]{
                0.213f + cs * 0.787f - sn * 0.213f, 0.715f - cs * 0.715f - sn * 0.715f, 0.072f - cs * 0.072f + sn * 0.928f, 0, 0,
                0.213f - cs * 0.213f + sn * 0.143f, 0.715f + cs * 0.285f + sn * 0.140f, 0.072f - cs * 0.072f - sn * 0.283f, 0, 0,
                0.213f - cs * 0.213f - sn * 0.787f, 0.715f - cs * 0.715f + sn * 0.715f, 0.072f + cs * 0.928f + sn * 0.072f, 0, 0,
                0, 0, 0, 1, 0});
    }

    /** linear-gradient(derajat CSS, ...) pada kotak w x h. */
    static Shader css(float w, float h, double deg, int[] colors, float[] pos) {
        double a = Math.toRadians(deg);
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        float len = Math.abs(w * dx) + Math.abs(h * dy);
        float cx = w / 2f, cy = h / 2f;
        return new LinearGradient(cx - dx * len / 2f, cy - dy * len / 2f, cx + dx * len / 2f, cy + dy * len / 2f,
                colors, pos, Shader.TileMode.CLAMP);
    }

    // ---------------------------------------------------------------- gerak

    static final Interpolator EASE = new PathInterpolator(0.25f, 0.1f, 0.25f, 1f);
    static final Interpolator EASE_IN_OUT = new PathInterpolator(0.42f, 0f, 0.58f, 1f);
    static final Interpolator EASE_OUT = new PathInterpolator(0f, 0f, 0.58f, 1f);

    /** Nilai antar-titik kunci (seperti @keyframes), tiap ruas memakai kurva ip. */
    static float keys(float p, float[] at, float[] v, Interpolator ip) {
        if (p <= at[0]) return v[0];
        for (int i = 1; i < at.length; i++) {
            if (p <= at[i]) {
                float u = (p - at[i - 1]) / (at[i] - at[i - 1]);
                return v[i - 1] + (v[i] - v[i - 1]) * ip.getInterpolation(Math.max(0f, Math.min(1f, u)));
            }
        }
        return v[v.length - 1];
    }
}
