package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * Speedometer halaman Jaringan: busur 270 derajat (terbuka di bawah), garis skala, dan jarum yang berayun
 * dari poros di tengah. Nilai 0..1 dari activity menggerakkan jarum dan mengisi busur biru.
 * Jarum bergerak dengan sedikit pantulan, lalu bergetar halus selama tes berjalan.
 * Kotak gambar dasar 220 x 205 dp; poros di (110, 98).
 */
final class NetGaugeView extends View {

    private static final float START = 135f;   // sudut awal (kiri bawah), searah jarum jam
    private static final float SWEEP = 270f;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path needle = new Path();

    private float shown = 0f;       // nilai yang digambar (0..1)
    private float wobble = 0f;      // getar jarum, derajat
    private ValueAnimator anim;
    private ValueAnimator shake;

    NetGaugeView(Context c) {
        super(c);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(Dz.track());
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(Dz.PRI);
        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeCap(Paint.Cap.ROUND);
        needlePaint.setStyle(Paint.Style.FILL);
        needlePaint.setColor(Dz.ink());
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0x26000000);
        hubPaint.setStyle(Paint.Style.FILL);
    }

    /** Nilai jarum 0..1. animate = berayun ke nilai baru, bila tidak langsung loncat. */
    void setProgress(float p, boolean animate) {
        final float target = Math.max(0f, Math.min(1f, p));
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        boolean live = target > 0.002f && target < 0.998f;
        if (!animate || !Motion.enabled(getContext()) || Math.abs(target - shown) < 0.002f) {
            shown = target;
            setShake(live && Motion.enabled(getContext()));
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(shown, target);
        boolean up = target > shown;
        a.setDuration(up ? 650 : 380);
        a.setInterpolator(up ? new OvershootInterpolator(1.4f) : Motion.IOS);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                shown = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        anim = a;
        a.start();
        setShake(live);
    }

    private void setShake(boolean on) {
        if (!on) {
            if (shake != null) {
                shake.cancel();
                shake = null;
            }
            wobble = 0f;
            return;
        }
        if (shake != null) return;
        ValueAnimator s = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
        s.setDuration(900);
        s.setRepeatCount(ValueAnimator.INFINITE);
        s.setInterpolator(new LinearInterpolator());
        s.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                float t = (Float) va.getAnimatedValue();
                wobble = (float) (Math.sin(t) * 0.9 + Math.sin(t * 2.7) * 0.5);
                invalidate();
            }
        });
        shake = s;
        s.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (shake != null) {
            shake.cancel();
            shake = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = getWidth() / 220f;
        if (k <= 0) return;
        float cx = 110f * k, cy = 98f * k;
        float r = 90f * k;
        float w = 11f * k;
        trackPaint.setColor(Dz.track());
        trackPaint.setStrokeWidth(w);
        arcPaint.setStrokeWidth(w);
        box.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(box, START, SWEEP, false, trackPaint);
        float v = Math.max(0f, Math.min(1f, shown));
        if (v > 0.004f) c.drawArc(box, START, SWEEP * v, false, arcPaint);

        // garis skala di dalam busur: 31 garis, tiap 5 lebih panjang
        tickPaint.setColor(Dz.mut());
        for (int i = 0; i <= 30; i++) {
            boolean major = i % 5 == 0;
            double a = Math.toRadians(START + SWEEP * i / 30f);
            float r1 = r - (major ? 25f : 21f) * k, r2 = r - 16f * k;
            tickPaint.setStrokeWidth((major ? 2.2f : 1.4f) * k);
            tickPaint.setAlpha(major ? 150 : 80);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tickPaint);
        }

        // jarum: segitiga meruncing dari poros ke dekat garis skala
        float ang = START + SWEEP * v + wobble;
        c.save();
        c.rotate(ang, cx, cy);
        float len = r - 28f * k;
        needle.reset();
        needle.moveTo(cx - 12f * k, cy);
        needle.lineTo(cx, cy - 4.2f * k);
        needle.lineTo(cx + len, cy - 0.8f * k);
        needle.lineTo(cx + len, cy + 0.8f * k);
        needle.lineTo(cx, cy + 4.2f * k);
        needle.close();
        c.save();
        c.translate(0f, 2f * k);
        c.drawPath(needle, shadowPaint);
        c.restore();
        needlePaint.setColor(Dz.ink());
        c.drawPath(needle, needlePaint);
        c.restore();

        // poros: lingkaran biru dengan cincin putih dan titik tengah
        hubPaint.setColor(Dz.PRI);
        c.drawCircle(cx, cy, 10f * k, hubPaint);
        hubPaint.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, 5.2f * k, hubPaint);
        hubPaint.setColor(Dz.PRI);
        c.drawCircle(cx, cy, 2.6f * k, hubPaint);
    }
}
