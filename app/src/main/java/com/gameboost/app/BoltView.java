package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

/**
 * Petir logo GameBoost sebagai gambar sendiri. Dua cara pakai:
 * 1) hiasan: petir utuh berwarna samar di dalam kartu. Saat muncul, isinya naik dari bawah seperti mengisi daya;
 *    lalu bernapas pelan (membesar sedikit, naik turun tipis) dan tiap beberapa detik ada kilau energi yang menyapu ke atas;
 * 2) alat ukur: petir yang terisi dari bawah sesuai persen, dengan angka tepat di tengahnya.
 * Bentuknya sama dengan logo: titik-titik di kotak desain 38 x 70.
 */
public final class BoltView extends View {

    /** Titik petir pada kotak 38 x 70 (sudut kiri atas kotak = 0,0). */
    static final float[] PTS = {26f, 4f, 4f, 38f, 17f, 38f, 11f, 66f, 34f, 28f, 20f, 28f};
    static final float BOX_W = 38f, BOX_H = 70f;

    private final Path shape = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txtBig = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txtSmall = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float d;

    // gaya
    private int colTop = 0xFF1E7CF2, colBottom = 0xFF0A4FC4;
    private int alpha = 255;
    private float progress = -1f;          // < 0: hiasan polos; 0..1: alat ukur
    private boolean breathe = false;
    private boolean glow = false;
    private String small = "";
    private String bigText = "";
    private int countTo = -1;
    private float bigSp = 20f, smallSp = 9.5f;

    // gerak
    private float t = 1f;                  // 0..1: masuk
    private float bt = 0f;                 // 0..1: napas
    private float sweep = -1f;             // 0..1: kilau energi naik; < 0 = tidak aktif
    private ValueAnimator intro, pulse, sweepAnim;
    private final Path clip = new Path();

    BoltView(Context c) {
        this(c, null);
    }

    /** Dipakai saat dipasang dari layout XML (hiasan di kartu utama Beranda). */
    public BoltView(Context c, android.util.AttributeSet attrs) {
        super(c, attrs);
        d = c.getResources().getDisplayMetrics().density;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeJoin(Paint.Join.ROUND);
        txtBig.setTypeface(Typeface.DEFAULT_BOLD);
        txtBig.setTextAlign(Paint.Align.CENTER);
        txtBig.setColor(0xFFFFFFFF);
        txtSmall.setTypeface(Typeface.DEFAULT_BOLD);
        txtSmall.setTextAlign(Paint.Align.CENTER);
        txtSmall.setColor(0xFFFFFFFF);
        // bayangan biru tua supaya angka putih tetap terbaca di bagian petir yang belum terisi / di luar petir
        txtBig.setShadowLayer(3f * d, 0f, 1f * d, 0xB0083A8F);
        txtSmall.setShadowLayer(3f * d, 0f, 1f * d, 0xB0083A8F);
    }

    /** Hiasan polos: gradasi dari atas ke bawah dengan transparansi 0..255. */
    BoltView decoration(int top, int bottom, int alpha255, boolean breathing) {
        colTop = top;
        colBottom = bottom;
        alpha = alpha255;
        progress = -1f;
        breathe = breathing;
        glow = false;
        invalidate();
        return this;
    }

    /** Alat ukur: isi 0..1 dari bawah. Angka tengah diatur lewat {@link #setCount}. */
    BoltView gauge(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        alpha = 255;
        breathe = false;
        glow = true;
        invalidate();
        return this;
    }

    /** Angka di tengah petir (naik dari 0 saat masuk) dan satuan kecil di bawahnya. */
    void setCount(int to, String smallText, float bigSize, float smallSize) {
        countTo = Math.max(0, to);
        small = smallText == null ? "" : smallText;
        bigSp = bigSize;
        smallSp = smallSize;
        invalidate();
    }

    /** Mulai gerak masuk (isi naik, angka menghitung). Dilewati bila animasi sistem dimatikan. */
    void animateIn(long delayMs) {
        if (intro != null) intro.cancel();
        if (!Motion.enabled(getContext())) {
            t = 1f;
            invalidate();
            return;
        }
        t = 0f;
        intro = ValueAnimator.ofFloat(0f, 1f);
        intro.setStartDelay(delayMs);
        intro.setDuration(1100);
        intro.setInterpolator(Motion.IOS);
        intro.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        intro.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (breathe && progress < 0f && Motion.enabled(getContext())) {
            // satu putaran 5,6 detik: kilau menyapu bawah ke atas di 1,5 detik pertama, sisanya jeda
            sweepAnim = ValueAnimator.ofFloat(0f, 1f);
            sweepAnim.setDuration(5600);
            sweepAnim.setRepeatCount(ValueAnimator.INFINITE);
            sweepAnim.setInterpolator(new android.view.animation.LinearInterpolator());
            sweepAnim.addUpdateListener(a -> {
                float f = (float) a.getAnimatedValue() / 0.27f;       // 0.27 x 5600 ms = 1,5 detik
                sweep = f <= 1f ? f * f * (3f - 2f * f) : -1f;       // halus di awal dan akhir
                invalidate();
            });
            sweepAnim.start();
        }
        if ((breathe || glow) && Motion.enabled(getContext())) {
            pulse = ValueAnimator.ofFloat(0f, 1f);
            pulse.setDuration(2600);
            pulse.setRepeatCount(ValueAnimator.INFINITE);
            pulse.setRepeatMode(ValueAnimator.REVERSE);
            pulse.addUpdateListener(a -> {
                bt = (float) a.getAnimatedValue();
                invalidate();
            });
            pulse.start();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (intro != null) intro.cancel();
        if (pulse != null) pulse.cancel();
        if (sweepAnim != null) sweepAnim.cancel();
        sweep = -1f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int mw = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? Math.round(BOX_W * 2f * d) : MeasureSpec.getSize(w);
        int mh = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? Math.round(BOX_H * 2f * d) : MeasureSpec.getSize(h);
        setMeasuredDimension(mw, mh);
    }

    private void buildShape(float cx, float cy, float h) {
        float s = h / BOX_H;
        float x0 = cx - BOX_W * s / 2f, y0 = cy - h / 2f;
        shape.reset();
        for (int i = 0; i < PTS.length; i += 2) {
            float x = x0 + PTS[i] * s, y = y0 + PTS[i + 1] * s;
            if (i == 0) shape.moveTo(x, y);
            else shape.lineTo(x, y);
        }
        shape.close();
        box.set(x0, y0, x0 + BOX_W * s, y0 + h);
    }

    /** Pita cahaya putih lembut setinggi {@code halfFrac} x tinggi petir di sekitar garis {@code y}, hanya di dalam petir. */
    private void glint(Canvas c, float y, float halfFrac, int a255) {
        float half = box.height() * halfFrac;
        a255 = Math.max(0, Math.min(255, a255));
        if (a255 == 0) return;
        c.save();
        clip.set(shape);
        c.clipPath(clip);
        fill.setStyle(Paint.Style.FILL);
        fill.setShader(new LinearGradient(0, y - half, 0, y + half,
                new int[]{0x00FFFFFF, (a255 << 24) | 0xFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        fill.setAlpha(255);
        c.drawRect(box.left - 4f, y - half, box.right + 4f, y + half, fill);
        fill.setShader(null);
        c.restore();
    }

    @Override
    protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        if (W <= 0 || H <= 0) return;
        float h = Math.min(H, W * BOX_H / BOX_W);
        float cx = W / 2f, cy = H / 2f;
        buildShape(cx, cy, h);

        float scale = 1f + (breathe ? 0.04f * bt : 0f);
        if (progress < 0f) scale *= 0.9f + 0.1f * t;                 // muncul: dari sedikit lebih kecil
        c.save();
        c.translate(0f, progress < 0f && breathe ? -2f * d * bt : 0f);   // naik turun tipis, tetap di dalam kartu
        c.scale(scale, scale, cx, cy);

        if (progress < 0f) {
            // hiasan: isi naik dari bawah saat muncul, lalu bernapas
            int a = Math.round(alpha * (breathe ? (0.8f + 0.4f * bt) : 1f) * Math.min(1f, t * 3f));
            a = Math.max(0, Math.min(255, a));
            float revealTop = box.bottom + 2f - (box.height() + 4f) * t;
            c.save();
            c.clipRect(box.left - 4f, revealTop, box.right + 4f, box.bottom + 4f);
            fill.setStyle(Paint.Style.FILL);
            fill.setShader(new LinearGradient(0, box.top, 0, box.bottom, colTop, colBottom, Shader.TileMode.CLAMP));
            fill.setAlpha(a);
            c.drawPath(shape, fill);
            fill.setShader(null);
            c.restore();

            // pita cahaya: di tepi isi yang naik saat muncul, dan kilau energi yang menyapu tiap beberapa detik
            if (t < 0.999f) {
                glint(c, revealTop, 0.16f, Math.round(150 * Math.min(1f, a / 60f)));
            } else if (sweep >= 0f) {
                float y = box.bottom - (box.height() + box.height() * 0.3f) * sweep + box.height() * 0.05f;
                glint(c, y, 0.16f, Math.round(130 * Math.min(1f, a / 60f)));
            }
        } else {
            // alat ukur: bayangan lembut, jalur kosong, lalu isi dari bawah
            if (glow) {
                edge.setStrokeWidth(5f * d);
                edge.setColor(0xFF1E7CF2);
                edge.setAlpha(Math.round(30 + 40 * bt));
                c.drawPath(shape, edge);
            }
            fill.setStyle(Paint.Style.FILL);
            fill.setShader(null);
            fill.setColor(Tone.dark ? 0xFF25354F : 0xFFCFE0FA);
            c.drawPath(shape, fill);
            float level = box.bottom - box.height() * progress * t;
            if (progress * t > 0.001f) {
                c.save();
                c.clipPath(shape);
                fill.setShader(new LinearGradient(0, box.top, 0, box.bottom, colTop, colBottom, Shader.TileMode.CLAMP));
                c.drawRect(box.left - 2f, level, box.right + 2f, box.bottom + 2f, fill);
                fill.setShader(null);
                c.restore();
            }
            edge.setStrokeWidth(Math.max(1f, 0.8f * d));
            edge.setColor(0xFF1E7CF2);
            edge.setAlpha(150);
            c.drawPath(shape, edge);
        }
        c.restore();

        if (countTo >= 0) {
            float ta = Math.max(0f, Math.min(1f, (t - 0.25f) / 0.5f));
            int a = Math.round(255 * ta);
            txtBig.setTextSize(bigSp * d);
            txtSmall.setTextSize(smallSp * d);
            txtBig.setAlpha(a);
            txtSmall.setAlpha(a);
            String s = String.valueOf(Math.round(countTo * t));
            float bigH = bigSp * d, smallH = smallSp * d;
            float blockH = bigH * 0.78f + (small.isEmpty() ? 0f : smallH + 2f * d);
            float top = cy - blockH / 2f;
            c.drawText(s, cx, top + bigH * 0.78f, txtBig);
            if (!small.isEmpty()) c.drawText(small, cx, top + bigH * 0.78f + 2f * d + smallH * 0.9f, txtSmall);
        }
    }
}
