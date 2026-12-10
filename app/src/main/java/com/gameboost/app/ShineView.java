package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Kilau miring yang bergeser pelan melintasi sebuah kartu (dipasang di atas kartu, tidak menangkap sentuhan).
 * Ujungnya membulat mengikuti sudut kartu. Satu putaran 4,5 detik, jeda di tengahnya.
 */
final class ShineView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rf = new RectF();
    private final float radius;
    private float pos = -1f;
    private ValueAnimator anim;

    ShineView(Context c, float radiusDp) {
        super(c);
        radius = radiusDp * c.getResources().getDisplayMetrics().density;
        setClickable(false);
        setFocusable(false);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!Motion.enabled(getContext())) return;
        anim = ValueAnimator.ofFloat(-0.6f, 1.6f);
        anim.setDuration(4500);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setInterpolator(Motion.IOS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                pos = (Float) a.getAnimatedValue();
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
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || anim == null) return;
        rf.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rf, radius, radius, Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        // pita miring: lebar 40% kartu, bergeser dari kiri ke kanan
        float band = w * 0.4f;
        float x = pos * w;
        c.translate(x, 0);
        c.rotate(18f, 0, h / 2f);
        p.setShader(new LinearGradient(-band, 0, band, 0,
                new int[]{0x00FFFFFF, 0x26FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRect(-band, -h, band, h * 2f, p);
        p.setShader(null);
        c.restore();
    }
}
