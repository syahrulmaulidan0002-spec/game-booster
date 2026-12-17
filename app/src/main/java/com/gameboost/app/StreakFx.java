package com.gameboost.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import java.util.Random;

/**
 * Lapisan gambar layar perayaan streak: kilatan cahaya, serpihan warna, petir tebal yang jatuh dan memantul,
 * cahaya di belakangnya, kilau menyapu, dan percikan petir kecil. Tidak ada lingkaran atau medali, hanya petir.
 * Garis waktunya sama dengan prototipe HTML (detik sejak ditampilkan). Letak petir mengikuti pandangan penampung.
 */
final class StreakFx extends View {

    private static final Interpolator SLAM = new PathInterpolator(0.2f, 1.4f, 0.4f, 1f);
    private static final Interpolator FLY = new PathInterpolator(0.1f, 0.8f, 0.3f, 1f);

    private static final float[][] ZAPS = {   // x, y, putaran, jeda
            {-150, -70, -30, 0f}, {150, -50, 35, 0.3f}, {-165, 60, -70, 0.6f},
            {165, 80, 60, 0.9f}, {-95, -150, -10, 1.2f}, {105, -160, 15, 0.45f}};

    private final StreakStyle.Pal pal;
    private final int tier;
    private final float d;
    private final boolean still;
    private final View hero;
    private long t0;
    private boolean running;

    private final Path bolt = StreakStyle.fatBolt();
    private final Path zap = StreakStyle.zapBolt();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bodyP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sweepP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zapP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zapGlowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mx = new Matrix();
    private final RectF rf = new RectF();
    private Bitmap glowBmp, zapGlowBmp;
    private float glowMargin;       // dp di tiap sisi gambar cahaya
    private Shader bodyShader;

    // serpihan
    private static final int N = 46;
    private final float[] pxv = new float[N], pyv = new float[N], prot = new float[N], pdel = new float[N];
    private final int[] pcol = new int[N];

    StreakFx(Context c, StreakStyle.Pal pal, int tier, View hero, boolean still) {
        super(c);
        this.pal = pal;
        this.tier = tier;
        this.hero = hero;
        this.still = still;
        d = c.getResources().getDisplayMetrics().density;
        Random r = new Random();
        int[] cols = {0xFFFFFFFF, pal.g1, pal.g2, 0xFFFFE27A};
        for (int i = 0; i < N; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double dist = 110 + r.nextDouble() * 190;
            pxv[i] = (float) (Math.cos(a) * dist);
            pyv[i] = (float) (Math.sin(a) * dist + 70);
            prot[i] = (float) (r.nextDouble() * 720 - 360);
            pdel[i] = (float) (r.nextDouble() * 0.35 + 0.45);
            pcol[i] = cols[i % 4];
        }
        shadowP.setStyle(Paint.Style.FILL_AND_STROKE);
        shadowP.setStrokeWidth(14f);
        shadowP.setStrokeJoin(Paint.Join.ROUND);
        shadowP.setColor(0x47000000);
        bodyP.setStyle(Paint.Style.FILL_AND_STROKE);
        bodyP.setStrokeWidth(14f);
        bodyP.setStrokeJoin(Paint.Join.ROUND);
        sweepP.setColor(0xA6FFFFFF);
        zapP.setColor(pal.b1);
    }

    /** Mulai garis waktu dari nol. */
    void start() {
        t0 = SystemClock.uptimeMillis();
        running = !still;
        invalidate();
    }

    void stop() {
        running = false;
    }

    // ---------------------------------------------------------------- gambar

    private void buildAssets(float hw, float hh) {
        if (glowBmp != null) return;
        glowMargin = 70f;
        float q = 0.5f * d;
        int bw = Math.max(1, Math.round((190f + glowMargin * 2f) * q));
        int bh = Math.max(1, Math.round((230f + glowMargin * 2f) * q));
        glowBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(glowBmp);
        Paint gp = new Paint(Paint.ANTI_ALIAS_FLAG);
        gp.setStyle(Paint.Style.FILL_AND_STROKE);
        gp.setStrokeWidth(16f);
        gp.setStrokeJoin(Paint.Join.ROUND);
        gp.setColor(pal.g1);
        float gs = Math.min(190f / 100f, 230f / 132f);              // skala kotak 100 x 132 ke 190 x 230 dp
        c.scale(q, q);
        c.translate(glowMargin + (190f - 100f * gs) / 2f, glowMargin + (230f - 132f * gs) / 2f);
        c.scale(gs, gs);
        Paint edge = new Paint(gp);
        edge.setStyle(Paint.Style.STROKE);
        edge.setColor(pal.g2);
        Paint fill = new Paint(gp);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(pal.g1);
        // BlurMaskFilter ikut terskala kanvas: radius dalam satuan gambar = (22 dp / skala) / 0,577
        float rad = 22f / gs / 0.57735f;
        edge.setMaskFilter(new BlurMaskFilter(rad, BlurMaskFilter.Blur.NORMAL));
        fill.setMaskFilter(new BlurMaskFilter(rad, BlurMaskFilter.Blur.NORMAL));
        c.drawPath(bolt, fill);
        c.drawPath(bolt, edge);
        // cahaya percikan: bentuk petir kecil diburamkan (drop-shadow 0 0 6px), dibuat sekali
        float zs = 46f * d, zk = zs / 24f, zm = 12f * d;
        zapGlowBmp = Bitmap.createBitmap(Math.round(zs + zm * 2f), Math.round(zs + zm * 2f), Bitmap.Config.ARGB_8888);
        Canvas zc = new Canvas(zapGlowBmp);
        Paint zp = new Paint(Paint.ANTI_ALIAS_FLAG);
        zp.setColor(pal.g1);
        zp.setMaskFilter(new BlurMaskFilter(3f * d / 0.57735f, BlurMaskFilter.Blur.NORMAL));
        Path zpath = new Path(zap);
        Matrix zmx = new Matrix();
        zmx.setScale(zk, zk);
        zmx.postTranslate(zm, zm);
        zpath.transform(zmx);
        zc.drawPath(zpath, zp);
        bodyShader = tier == 5
                ? new LinearGradient(0, 4f, 0, 128f, new int[]{StreakStyle.HOLO[0], StreakStyle.HOLO[1], StreakStyle.HOLO[2]},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 4f, 0, 128f, pal.g1, pal.g2, Shader.TileMode.CLAMP);
        bodyP.setShader(bodyShader);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0 || hero == null || hero.getWidth() == 0) {
            if (running) postInvalidateOnAnimation();
            return;
        }
        float t = still ? 4f : (SystemClock.uptimeMillis() - t0) / 1000f;
        float hl = hero.getLeft(), ht = hero.getTop();
        float hcx = hl + hero.getWidth() / 2f, hcy = ht + hero.getHeight() / 2f;
        buildAssets(hero.getWidth(), hero.getHeight());
        ColorMatrixColorFilter hf = tier == 5 ? new ColorMatrixColorFilter(StreakStyle.hue((t % 5f) / 5f * 360f)) : null;

        drawFlash(c, t, w, h);
        drawParticles(c, t, hcx, hcy + 31f * d);
        drawGlow(c, t, hcx, hcy, hf);
        drawBolt(c, t, hcx, hcy, hf);
        drawZaps(c, t, hcx, hcy + 63f * d);

        if (running) postInvalidateOnAnimation();
    }

    private void drawFlash(Canvas c, float t, int w, int h) {
        float u = (t - 0.35f) / 0.9f;
        if (u <= 0f || u >= 1f) return;
        float op = u < 0.12f ? 0.95f * StreakStyle.EASE_OUT.getInterpolation(u / 0.12f)
                : 0.95f * (1f - StreakStyle.EASE_OUT.getInterpolation((u - 0.12f) / 0.88f));
        float cx = w / 2f, cy = h * 0.38f;
        float rx = Math.max(cx, w - cx) * 1.4142f, ry = Math.max(cy, h - cy) * 1.4142f;
        RadialGradient g = new RadialGradient(0f, 0f, 1f, new int[]{0xFFFFFFFF, pal.gl, StreakStyle.clearOf(pal.gl)},
                new float[]{0f, 0.4f, 0.75f}, Shader.TileMode.CLAMP);
        mx.reset();
        mx.setScale(rx, ry);
        mx.postTranslate(cx, cy);
        g.setLocalMatrix(mx);
        flashP.setShader(g);
        flashP.setAlpha(Math.round(op * 255f));
        c.drawRect(0, 0, w, h, flashP);
    }

    private void drawParticles(Canvas c, float t, float ox, float oy) {
        for (int i = 0; i < N; i++) {
            float u = (t - pdel[i]) / 1.7f;
            if (u <= 0f || u >= 1f) continue;
            float e = FLY.getInterpolation(u);
            float x = ox + pxv[i] * d * e, y = oy + pyv[i] * d * e;
            float sc = 1f - 0.7f * e;
            float op = 1f - e;
            if (op <= 0.01f) continue;
            p.setColor(pcol[i]);
            p.setAlpha(Math.round(op * 255f));
            c.save();
            c.translate(x, y);
            c.rotate(prot[i] * e);
            c.scale(sc, sc);
            float s = 9f * d;
            rf.set(-s / 2f, -s / 2f, s / 2f, s / 2f);
            if (i % 3 == 0) c.drawCircle(0, 0, s / 2f, p);
            else c.drawRoundRect(rf, 2f * d, 2f * d, p);
            c.restore();
        }
    }

    private void drawGlow(Canvas c, float t, float hcx, float hcy, ColorMatrixColorFilter hf) {
        if (t < 0.8f || glowBmp == null) return;
        float u = ((t - 0.8f) % 1.9f) / 1.9f;
        float op = StreakStyle.keys(u, new float[]{0f, 0.5f, 1f}, new float[]{0.5f, 0.95f, 0.5f}, StreakStyle.EASE_IN_OUT);
        float sc = StreakStyle.keys(u, new float[]{0f, 0.5f, 1f}, new float[]{1f, 1.1f, 1f}, StreakStyle.EASE_IN_OUT);
        c.save();
        c.translate(hcx, hcy);
        c.scale(sc, sc);
        float bw = (190f + glowMargin * 2f) * d, bh = (230f + glowMargin * 2f) * d;
        rf.set(-bw / 2f, -bh / 2f, bw / 2f, bh / 2f);
        glowP.setAlpha(Math.round(op * 255f));
        glowP.setColorFilter(hf);
        c.drawBitmap(glowBmp, null, rf, glowP);
        c.restore();
    }

    private void drawBolt(Canvas c, float t, float hcx, float hcy, ColorMatrixColorFilter hf) {
        // jatuh dan memantul: mulai 0,15 dtk, lama 0,75 dtk
        float ty, sc, rot, op;
        float u = (t - 0.15f) / 0.75f;
        if (u <= 0f) return;
        if (u >= 1f) {
            ty = 0f; sc = 1f; rot = 0f; op = 1f;
        } else {
            float[] at = {0f, 0.45f, 0.70f, 1f};
            ty = StreakStyle.keys(u, at, new float[]{-300f, 8f, -4f, 0f}, SLAM);
            sc = StreakStyle.keys(u, at, new float[]{1.5f, 1.04f, 0.99f, 1f}, SLAM);
            rot = StreakStyle.keys(u, at, new float[]{-14f, 2f, -1f, 0f}, SLAM);
            op = Math.max(0f, Math.min(1f, StreakStyle.keys(u, at, new float[]{0f, 1f, 1f, 1f}, SLAM)));
        }
        float beat = 1f;
        if (t >= 1f) {
            float b = ((t - 1f) % 1.9f) / 1.9f;
            beat = StreakStyle.keys(b, new float[]{0f, 0.1f, 0.2f, 0.3f, 0.5f, 1f},
                    new float[]{1f, 1.07f, 0.98f, 1.03f, 1f, 1f}, StreakStyle.EASE);
        }
        int save = -1;
        if (op < 0.999f) save = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(op * 255f));
        c.save();
        c.translate(hcx, hcy + ty * d);
        c.scale(sc, sc);
        c.rotate(rot);
        c.scale(beat, beat);
        c.translate(-hcx, -hcy);
        // kotak 100 x 132 dalam gambar 176 x 212 dp yang berada di tengah penampung 190 x 230 dp
        float k = Math.min(176f / 100f, 212f / 132f) * d;
        float bx = hcx - 100f * k / 2f, by = hcy - 132f * k / 2f;
        c.translate(bx, by);
        c.scale(k, k);
        // bayangan gelap bergeser 5 satuan ke bawah
        c.save();
        c.translate(0f, 5f);
        c.drawPath(bolt, shadowP);
        c.restore();
        bodyP.setColorFilter(hf);
        c.drawPath(bolt, bodyP);
        // kilau putih menyapu, terpotong bentuk petir: mulai 1,1 dtk, ulang tiap 2,4 dtk
        if (t >= 1.1f) {
            float s = ((t - 1.1f) % 2.4f) / 2.4f;
            float x = StreakStyle.keys(s, new float[]{0f, 0.55f, 1f}, new float[]{-140f, 220f, 220f},
                    StreakStyle.EASE_IN_OUT);
            c.save();
            c.clipPath(bolt);
            c.translate(x, 0f);
            c.skew(-(float) Math.tan(Math.toRadians(18)), 0f);
            c.drawRect(0f, -10f, 30f, 150f, sweepP);
            c.restore();
        }
        c.restore();
        if (save >= 0) c.restoreToCount(save);
    }

    private void drawZaps(Canvas c, float t, float ox, float oy) {
        float sz = 46f * d;
        float k = sz / 24f;
        for (float[] z : ZAPS) {
            float u = (t - (z[3] + 0.9f)) / 1.5f;
            if (u <= 0f) continue;
            u = u % 1f;
            float[] at = {0f, 0.08f, 0.22f, 1f};
            float op = StreakStyle.keys(u, at, new float[]{0f, 1f, 0f, 0f}, StreakStyle.EASE_IN_OUT);
            if (op <= 0.01f) continue;
            float tx = StreakStyle.keys(u, at, new float[]{0f, z[0] * 0.5f, z[0], 0f}, StreakStyle.EASE_IN_OUT);
            float ty = StreakStyle.keys(u, at, new float[]{0f, z[1] * 0.5f, z[1], 0f}, StreakStyle.EASE_IN_OUT);
            float sc = StreakStyle.keys(u, at, new float[]{0.3f, 1f, 0.6f, 0.3f}, StreakStyle.EASE_IN_OUT);
            c.save();
            c.translate(ox + tx * d, oy + ty * d);
            c.rotate(z[2]);
            c.scale(sc, sc);
            zapGlowP.setAlpha(Math.round(op * 255f));
            c.drawBitmap(zapGlowBmp, -sz / 2f - 12f * d, -sz / 2f - 12f * d, zapGlowP);
            c.translate(-sz / 2f, -sz / 2f);
            c.scale(k, k);
            zapP.setAlpha(Math.round(op * 255f));
            c.drawPath(zap, zapP);
            c.restore();
        }
    }
}
