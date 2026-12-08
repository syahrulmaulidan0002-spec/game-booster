package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/** Batang tipis terisi sebagian (0..1) dengan ujung membulat, dipakai di kotak metrik panel. */
public class MiniBar extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private float frac = 0f, shown = 0f;
    private int c1 = 0xFF0A84FF, c2 = 0xFF64D2FF;
    private ValueAnimator anim;

    public MiniBar(Context c) {
        this(c, null);
    }

    public MiniBar(Context c, AttributeSet a) {
        super(c, a);
        track.setColor(0x1AFFFFFF);
    }

    /** Kompatibel dengan pemakaian lama (layar utama): persen 0-100 dan satu warna. */
    public void set(int percent, int color) {
        setColors(color, color);
        setFraction(Math.max(0, Math.min(100, percent)) / 100f);
    }

    public void setColors(int a, int b) {
        c1 = a;
        c2 = b;
        shade();
        invalidate();
    }

    private void shade() {
        if (getWidth() <= 0) return;
        fill.setShader(new LinearGradient(0, 0, getWidth(), 0, c1, c2, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        shade();
    }

    /** Isi baru; bergeser halus bila gerak aplikasi menyala. */
    public void setFraction(float f) {
        f = Math.max(0f, Math.min(1f, f));
        if (Math.abs(f - frac) < 0.002f) return;
        frac = f;
        if (anim != null) anim.cancel();
        if (!Motion.enabled(getContext())) {
            shown = f;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(shown, f);
        anim.setDuration(600);
        anim.setInterpolator(Motion.IOS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                shown = (Float) va.getAnimatedValue();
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
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = h / 2f;
        rf.set(0, 0, w, h);
        c.drawRoundRect(rf, r, r, track);
        if (shown > 0.001f) {
            rf.set(0, 0, Math.max(h, w * shown), h);
            c.drawRoundRect(rf, r, r, fill);
        }
    }
}
