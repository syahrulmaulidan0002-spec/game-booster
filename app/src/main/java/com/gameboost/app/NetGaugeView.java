package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Cincin pengukur halaman Jaringan, sama dengan prototipe: lingkaran penuh (garis 10, jari-jari 88 dari kotak 200),
 * jalur abu-abu muda dan busur biru berujung bulat yang mulai dari atas searah jarum jam.
 */
final class NetGaugeView extends View {

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float shown = 0f;
    private ValueAnimator anim;

    NetGaugeView(Context c) {
        super(c);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setColor(Dz.track());
        arcPaint.setStyle(Paint.Style.STROKE);
        arcPaint.setStrokeCap(Paint.Cap.ROUND);
        arcPaint.setColor(Dz.PRI);
    }

    /** Isi busur 0..1. animate = bergerak halus ke nilai baru, bila tidak langsung loncat. */
    void setProgress(float p, boolean animate) {
        final float target = Math.max(0f, Math.min(1f, p));
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        if (!animate || !Motion.enabled(getContext()) || Math.abs(target - shown) < 0.002f) {
            shown = target;
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(shown, target);
        a.setDuration(target < shown ? 200 : 420);
        a.setInterpolator(Motion.IOS);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                shown = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        anim = a;
        a.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight());
        if (s <= 0) return;
        float k = s / 200f;
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = 88f * k;
        trackPaint.setStrokeWidth(10f * k);
        arcPaint.setStrokeWidth(10f * k);
        c.drawCircle(cx, cy, r, trackPaint);
        if (shown > 0.002f) {
            box.set(cx - r, cy - r, cx + r, cy + r);
            c.drawArc(box, -90f, 360f * Math.min(1f, shown), false, arcPaint);
        }
    }
}
