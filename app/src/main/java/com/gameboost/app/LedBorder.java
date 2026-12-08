package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * Latar kartu panel: hitam pekat dengan tepi LED. Cahaya terang mengalir mengelilingi tepi
 * (ekor memudar, ujung putih), ditambah cincin tipis yang selalu menyala dan pendar ke dalam.
 */
final class LedBorder extends Drawable implements Animatable {

    private static final long LOOP_MS = 3200;

    private final float radius, d;
    private final boolean animOk;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint faint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private final RectF rf = new RectF();
    private int[] colors;
    private SweepGradient sweep;
    private float angle = 0f;
    private ValueAnimator anim;
    private boolean running;

    LedBorder(Context c, float radiusDp, int[] colors) {
        d = c.getResources().getDisplayMetrics().density;
        radius = radiusDp * d;
        animOk = Motion.enabled(c);
        this.colors = colors == null || colors.length == 0 ? new int[]{0xFF0A84FF} : colors;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF000000);
        for (Paint p : new Paint[]{ring, faint, glow}) p.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(3f * d);
        faint.setStrokeWidth(3f * d);
        ring.setStrokeCap(Paint.Cap.ROUND);
    }

    /** Ganti warna LED (satu warna atau gradasi beberapa warna). */
    void setColors(int[] cs) {
        if (cs == null || cs.length == 0) return;
        colors = cs;
        build(getBounds());
        invalidateSelf();
    }

    private void build(Rect b) {
        if (b == null || b.isEmpty()) return;
        float cx = b.exactCenterX(), cy = b.exactCenterY();
        int n = colors.length;
        int first = colors[0] & 0x00FFFFFF;
        int last = colors[n - 1] & 0x00FFFFFF;

        // Berkas cahaya: ekor transparan, tengah berwarna, ujung hampir putih lalu putus.
        int[] cs = new int[n + 4];
        float[] ps = new float[n + 4];
        int k = 0;
        cs[k] = first;
        ps[k++] = 0f;
        cs[k] = first;
        ps[k++] = 0.30f;
        for (int i = 0; i < n; i++) {
            cs[k] = 0xC8000000 | (colors[i] & 0x00FFFFFF);
            ps[k++] = n == 1 ? 0.62f : 0.45f + 0.38f * i / (n - 1);
        }
        cs[k] = 0xFF000000 | blendWhite(last, 0.72f);
        ps[k++] = 0.94f;
        cs[k] = 0x00FFFFFF;
        ps[k] = 1f;
        sweep = new SweepGradient(cx, cy, cs, ps);
        ring.setShader(sweep);
        glow.setShader(sweep);

        // Cincin tipis yang tetap menyala, supaya tepi kartu selalu kelihatan.
        int[] fc = new int[n + 1];
        for (int i = 0; i < n; i++) fc[i] = 0x78000000 | (colors[i] & 0x00FFFFFF);
        fc[n] = fc[0];
        faint.setShader(new SweepGradient(cx, cy, fc, null));
        applyAngle();
    }

    private static int blendWhite(int rgb, float t) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, bl = rgb & 0xFF;
        r += Math.round((255 - r) * t);
        g += Math.round((255 - g) * t);
        bl += Math.round((255 - bl) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private void applyAngle() {
        if (sweep == null) return;
        Rect b = getBounds();
        m.setRotate(angle, b.exactCenterX(), b.exactCenterY());
        sweep.setLocalMatrix(m);
    }

    @Override
    protected void onBoundsChange(Rect b) {
        build(b);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        rf.set(b);
        canvas.drawRoundRect(rf, radius, radius, fill);

        // Pendar ke dalam: dua lapis garis tebal yang makin pudar.
        float[] gw = {20f * d, 11f * d};
        int[] ga = {30, 70};
        for (int i = 0; i < gw.length; i++) {
            float inset = gw[i] / 2f;
            glow.setStrokeWidth(gw[i]);
            glow.setAlpha(ga[i]);
            rf.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
            canvas.drawRoundRect(rf, Math.max(0f, radius - inset), Math.max(0f, radius - inset), glow);
        }
        float h = ring.getStrokeWidth() / 2f;
        rf.set(b.left + h, b.top + h, b.right - h, b.bottom - h);
        canvas.drawRoundRect(rf, radius - h, radius - h, faint);
        canvas.drawRoundRect(rf, radius - h, radius - h, ring);
    }

    // ---------------------------------------------------------------- animasi

    @Override
    public void start() {
        if (running) return;
        running = true;
        if (!animOk) return;
        anim = ValueAnimator.ofFloat(angle, angle + 360f);
        anim.setDuration(LOOP_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                angle = ((Float) va.getAnimatedValue()) % 360f;
                applyAngle();
                invalidateSelf();
            }
        });
        anim.start();
    }

    @Override
    public void stop() {
        running = false;
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
