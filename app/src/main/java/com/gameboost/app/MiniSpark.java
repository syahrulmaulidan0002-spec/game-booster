package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Shader;
import android.view.View;

/** Garis kecil naik-turun untuk satu baris sesi. Digambar pelan dari kiri ke kanan saat muncul. */
final class MiniSpark extends View {

    private static final int MAX_PTS = 24;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path full = new Path();
    private final Path part = new Path();
    private final Path fillPath = new Path();
    private final PathMeasure pm = new PathMeasure();
    private final float d;
    private float[] ys = new float[0];   // 0..1 (1 = tinggi)
    private int color = 0xFF1E7CF2;
    private float t = 1f;
    private ValueAnimator anim;

    MiniSpark(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(1.8f * d);
        area.setStyle(Paint.Style.FILL);
    }

    /** Seri apa pun (nilai < 0 dilewati). Kurang dari 2 titik: tidak menggambar apa-apa. */
    void setSeries(int[] v, int col) {
        color = col;
        int n = 0;
        for (int x : v) if (x >= 0) n++;
        int[] clean = new int[n];
        int k = 0;
        for (int x : v) if (x >= 0) clean[k++] = x;
        // kecilkan jumlah titik dengan merata-ratakan per kelompok
        int m = Math.min(n, MAX_PTS);
        float[] out = new float[m];
        for (int i = 0; i < m; i++) {
            int a = (int) ((long) i * n / m);
            int b = Math.max(a + 1, (int) ((long) (i + 1) * n / m));
            long s = 0;
            for (int j = a; j < b && j < n; j++) s += clean[j];
            out[i] = (float) s / (b - a);
        }
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (float x : out) {
            lo = Math.min(lo, x);
            hi = Math.max(hi, x);
        }
        float span = hi - lo;
        ys = new float[m];
        for (int i = 0; i < m; i++) ys[i] = span < 0.0001f ? 0.5f : (out[i] - lo) / span;
        rebuild();
        invalidate();
    }

    boolean hasData() {
        return ys.length >= 2;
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
        anim.setDuration(800);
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
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        rebuild();
    }

    private void rebuild() {
        full.reset();
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || ys.length < 2) return;
        float pad = 2f * d;
        float ch = h - pad * 2f;
        for (int i = 0; i < ys.length; i++) {
            float x = pad + (w - pad * 2f) * i / (ys.length - 1);
            float y = pad + ch * (1f - ys[i]);
            if (i == 0) full.moveTo(x, y);
            else full.lineTo(x, y);
        }
        pm.setPath(full, false);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0 || ys.length < 2) return;
        float len = pm.getLength();
        if (len <= 0f || t <= 0.001f) return;
        part.reset();
        pm.getSegment(0f, len * t, part, true);
        // area di bawah garis yang sudah tergambar
        float pad = 2f * d;
        float endX = pad + (w - pad * 2f) * t;
        fillPath.reset();
        fillPath.addPath(part);
        fillPath.lineTo(endX, h);
        fillPath.lineTo(pad, h);
        fillPath.close();
        area.setShader(new LinearGradient(0, 0, 0, h, (color & 0x00FFFFFF) | 0x40000000,
                (color & 0x00FFFFFF), Shader.TileMode.CLAMP));
        c.drawPath(fillPath, area);
        area.setShader(null);
        line.setColor(color);
        c.drawPath(part, line);
    }
}
