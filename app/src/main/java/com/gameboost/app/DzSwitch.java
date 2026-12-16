package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/**
 * Saklar desain baru (51 x 31 dp): jalur biru saat nyala, kenop putih yang bergeser halus.
 * Ketukan tidak mengubah status sendiri: halaman yang memutuskan (bisa menolak karena izin belum ada)
 * lalu memanggil {@link #setChecked(boolean, boolean)}.
 */
public class DzSwitch extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean checked;
    private float pos;            // 0 = mati, 1 = nyala
    private ValueAnimator anim;
    private final float d;

    public DzSwitch(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        setClickable(true);
        setContentDescription("Saklar");
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean on, boolean animate) {
        if (on == checked && ((on ? 1f : 0f) == pos)) return;
        boolean changed = on != checked;
        checked = on;
        if (changed && animate && isAttachedToWindow()) Sfx.play(getContext(), on ? Sfx.ON : Sfx.OFF);
        if (anim != null) anim.cancel();
        if (!animate || !Motion.enabled(getContext()) || !isAttachedToWindow()) {
            pos = on ? 1f : 0f;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(pos, on ? 1f : 0f);
        anim.setDuration(320);
        anim.setInterpolator(Motion.IOS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                pos = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(Math.round(51 * d), Math.round(31 * d));
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int off = Tone.dark ? 0x40FFFFFF : 0xFFC5D0E2;
        int on = Dz.PRI;
        paint.setColor(mix(off, on, pos));
        rect.set(0, 0, w, h);
        c.drawRoundRect(rect, h / 2f, h / 2f, paint);
        float r = 13.5f * d;
        float cx = 2f * d + r + pos * (w - 4f * d - 2f * r);
        float cy = h / 2f;
        paint.setColor(0x26000000);
        c.drawCircle(cx, cy + 1.2f * d, r, paint);
        paint.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, r, paint);
    }

    private static int mix(int a, int b, float t) {
        int aa = (a >>> 24), ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = (b >>> 24), br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
