package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.widget.Button;

/**
 * Tombol utama Beranda: petir kecil berdenyut di depan tulisan (keduanya dipusatkan bersama) dan kilau miring
 * yang melintas pelan. Selebihnya tombol biasa, jadi setText, setEnabled, dan latar tetap seperti sebelumnya.
 */
public class BoltButton extends Button {

    private static final int ICON_DP = 20;
    private static final int GAP_DP = 10;

    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rf = new RectF();
    private final Drawable bolt;
    private final float d;
    private float sweep = -1f;        // posisi kilau, -0,6 .. 1,6 kali lebar
    private float zap = 0f;           // 0..1 denyut petir
    private ValueAnimator sweepAnim, zapAnim;

    public BoltButton(Context c) {
        this(c, null);
    }

    public BoltButton(Context c, AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        Drawable dr = c.getDrawable(R.drawable.ic_bolt);
        bolt = dr == null ? null : dr.mutate();
        if (bolt != null) bolt.setTint(0xFFFFFFFF);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!Motion.enabled(getContext())) return;
        sweepAnim = ValueAnimator.ofFloat(-0.6f, 1.6f);
        sweepAnim.setDuration(4500);
        sweepAnim.setRepeatCount(ValueAnimator.INFINITE);
        sweepAnim.setInterpolator(Motion.IOS);
        sweepAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                sweep = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        sweepAnim.start();
        zapAnim = ValueAnimator.ofFloat(0f, 1f);
        zapAnim.setDuration(900);
        zapAnim.setRepeatCount(ValueAnimator.INFINITE);
        zapAnim.setRepeatMode(ValueAnimator.REVERSE);
        zapAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                zap = (Float) a.getAnimatedValue();
            }
        });
        zapAnim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (sweepAnim != null) sweepAnim.cancel();
        if (zapAnim != null) zapAnim.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        CharSequence label = getText();
        float iconW = ICON_DP * d, gap = GAP_DP * d;
        float tw = label == null ? 0f : getPaint().measureText(label, 0, label.length());
        float avail = w - getPaddingLeft() - getPaddingRight();
        boolean withIcon = bolt != null && label != null && label.length() > 0 && tw + iconW + gap <= avail;

        c.save();
        if (withIcon) {
            // Petir dan tulisan jadi satu kelompok yang tepat di tengah: tulisan digeser setengah (ikon + jarak).
            float start = (w - (iconW + gap + tw)) / 2f;
            float cy = h / 2f;
            float sc = 1f + 0.12f * zap;
            int ix = Math.round(start), iy = Math.round(cy - iconW / 2f);
            bolt.setBounds(ix, iy, ix + Math.round(iconW), iy + Math.round(iconW));
            c.save();
            c.scale(sc, sc, start + iconW / 2f, cy);
            bolt.draw(c);
            c.restore();
            c.translate((iconW + gap) / 2f, 0f);
        }
        super.onDraw(c);
        c.restore();

        // Kilau miring, dipotong mengikuti sudut tombol (20 dp).
        if (sweepAnim != null && isEnabled() && w > 0 && h > 0) {
            float r = 20f * d;
            rf.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(rf, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            float band = w * 0.3f;
            c.translate(sweep * w, 0f);
            c.rotate(18f, 0f, h / 2f);
            shine.setShader(new LinearGradient(-band, 0, band, 0,
                    new int[]{0x00FFFFFF, 0x38FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRect(-band, -h, band, h * 2f, shine);
            shine.setShader(null);
            c.restore();
        }
    }
}
