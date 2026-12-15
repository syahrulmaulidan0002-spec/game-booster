package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Penanda satu langkah di layar masuk game: lingkaran kosong (menunggu), cincin berputar (berjalan),
 * lalu lingkaran hijau bercentang (selesai). Ukuran 24 dp, sama dengan prototipe.
 */
final class LaunchStepView extends View {

    static final int IDLE = 0, RUN = 1, OK = 2;
    private static final int RING_IDLE = 0xFFC1CCDD;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF();
    private final Drawable check;
    private final float d;
    private int state = IDLE;
    private float spin = 0f;       // derajat putaran saat berjalan
    private float okT = 0f;        // 0..1 isi hijau membesar saat selesai
    private ValueAnimator spinner, okAnim;

    LaunchStepView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(2f * d);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Dz.OK);
        Drawable ck = c.getResources().getDrawable(R.drawable.dz_check, c.getTheme());
        check = ck == null ? null : ck.mutate();
    }

    int state() {
        return state;
    }

    void setState(int s) {
        if (s == state) return;
        state = s;
        stopSpin();
        if (okAnim != null) okAnim.cancel();
        if (s == RUN) {
            okT = 0f;
            if (Motion.enabled(getContext()) && isAttachedToWindow()) startSpin();
        } else if (s == OK) {
            if (Motion.enabled(getContext())) {
                okT = 0f;
                okAnim = ValueAnimator.ofFloat(0f, 1f);
                okAnim.setDuration(450);
                okAnim.setInterpolator(Motion.IOS);
                okAnim.addUpdateListener(a -> {
                    okT = (float) a.getAnimatedValue();
                    invalidate();
                });
                okAnim.start();
            } else {
                okT = 1f;
            }
        } else {
            okT = 0f;
        }
        invalidate();
    }

    private void startSpin() {
        stopSpin();
        spinner = ValueAnimator.ofFloat(0f, 360f);
        spinner.setDuration(800);
        spinner.setRepeatCount(ValueAnimator.INFINITE);
        spinner.setInterpolator(new LinearInterpolator());
        spinner.addUpdateListener(a -> {
            spin = (float) a.getAnimatedValue();
            invalidate();
        });
        spinner.start();
    }

    private void stopSpin() {
        if (spinner != null) {
            spinner.cancel();
            spinner = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (state == RUN && Motion.enabled(getContext())) startSpin();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopSpin();
        if (okAnim != null) okAnim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int s = Math.round(24f * d);
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas c) {
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float r = Math.min(getWidth(), getHeight()) / 2f - d;   // setengah tebal garis
        arc.set(cx - r, cy - r, cx + r, cy + r);
        if (state == OK) {
            if (okT < 1f) {
                ring.setColor(RING_IDLE);
                ring.setAlpha(Math.round(255 * (1f - okT)));
                c.drawCircle(cx, cy, r, ring);
            }
            c.drawCircle(cx, cy, (r + d) * okT, fill);
            if (check != null) {
                int cs = Math.round(14f * d);
                check.setBounds(Math.round(cx - cs / 2f), Math.round(cy - cs / 2f),
                        Math.round(cx + cs / 2f), Math.round(cy + cs / 2f));
                check.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, (okT - 0.3f) / 0.7f))));
                check.draw(c);
            }
        } else if (state == RUN) {
            ring.setAlpha(255);
            ring.setColor(Dz.PRI);
            ring.setStrokeCap(Paint.Cap.BUTT);
            // lingkaran dengan sisi atas terbuka (seperti border-top transparan), berputar
            c.drawArc(arc, -45f + spin, 270f, false, ring);
        } else {
            ring.setAlpha(255);
            ring.setColor(RING_IDLE);
            c.drawCircle(cx, cy, r, ring);
        }
    }
}
