package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Sebaran jam bermain: 24 batang (00 sampai 23), batang tertinggi disorot. Label 00, 06, 12, 18, 24 di bawah.
 * Batang naik berurutan dari kiri saat pertama muncul.
 */
final class HourBarsView extends View {

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    private final long[] mins = new long[24];
    private long maxMin = 0;
    private int peakHour = -1;
    private float t = 1f;
    private ValueAnimator anim;

    HourBarsView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTextSize(10f * d);
    }

    /** Menit bermain per jam (24 nilai). */
    void setData(long[] perHour) {
        maxMin = 0;
        peakHour = -1;
        for (int i = 0; i < 24; i++) {
            mins[i] = (perHour != null && i < perHour.length) ? Math.max(0, perHour[i]) : 0;
            if (mins[i] > maxMin) {
                maxMin = mins[i];
                peakHour = i;
            }
        }
        invalidate();
    }

    void animateIn(long delayMs) {
        if (anim != null) anim.cancel();
        if (!Motion.enabled(getContext())) {
            t = 1f;
            invalidate();
            return;
        }
        t = 0f;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setStartDelay(delayMs);
        anim.setDuration(900);
        anim.setInterpolator(Motion.IOS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                t = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int mw = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? Math.round(300f * d) : MeasureSpec.getSize(w);
        int mh = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : Math.round(86f * d);
        setMeasuredDimension(mw, mh);
    }

    @Override
    protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        if (W <= 0 || H <= 0) return;
        float labelH = 16f * d;
        float chartH = H - labelH;
        float gap = 3f * d;
        float bw = (W - gap * 23f) / 24f;
        if (bw < 1f) return;
        float minBar = 3f * d;
        for (int i = 0; i < 24; i++) {
            float frac = maxMin <= 0 ? 0f : (float) mins[i] / (float) maxMin;
            // tiap batang mulai sedikit lebih lambat dari tetangga kirinya
            float local = Math.max(0f, Math.min(1f, (t * 1.6f) - (i / 24f) * 0.6f));
            float bh = minBar + (chartH - minBar) * frac * local;
            float x = i * (bw + gap);
            rf.set(x, chartH - bh, x + bw, chartH);
            boolean peak = i == peakHour && maxMin > 0;
            if (mins[i] <= 0) {
                bar.setColor(Tone.dark ? 0x1FFFFFFF : 0x1A15181F);
            } else if (peak) {
                bar.setColor(0xFF1E7CF2);
            } else {
                bar.setColor(Tone.dark ? 0x661E7CF2 : 0x661E7CF2);
            }
            float r = Math.min(bw / 2f, 3f * d);
            c.drawRoundRect(rf, r, r, bar);
        }
        txt.setColor(Ui.MUTED);
        int[] marks = {0, 6, 12, 18, 24};
        for (int m : marks) {
            // 24 ditulis di tepi kanan, sisanya tepat di tengah batangnya
            float cx;
            if (m == 24) cx = W - 8f * d;
            else if (m == 0) cx = 8f * d;
            else cx = m * (bw + gap) + bw / 2f;
            c.drawText(String.format(java.util.Locale.US, "%02d", m), cx, H - 2f * d, txt);
        }
    }
}
