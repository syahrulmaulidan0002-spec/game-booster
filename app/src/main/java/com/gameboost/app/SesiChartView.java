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

/**
 * Grafik garis detail sesi sesuai prototipe (.svgline): garis biru polos 2,2 tebal, area di bawahnya memudar,
 * tanpa sumbu, garis bantu, atau penanda. Skala tegak: nilai terendah dan tertinggi dengan sisa sedikit di atas dan bawah.
 * Nilai negatif = tidak ada data (dilewati). Garis tergambar dari kiri saat {@link #animateIn()}.
 */
final class SesiChartView extends View {

    private int[] v = new int[0];
    private int color = Dz.PRI;
    private float reveal = 1f;
    private final float u;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path area = new Path();
    private final Path seg = new Path();
    private ValueAnimator anim;

    SesiChartView(Context c) {
        super(c);
        u = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    void setSeries(int[] values, int lineColor) {
        v = values == null ? new int[0] : values;
        color = lineColor;
        invalidate();
    }

    void animateIn() {
        if (anim != null) anim.cancel();
        if (!Motion.enabled(getContext())) {
            reveal = 1f;
            invalidate();
            return;
        }
        reveal = 0f;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setStartDelay(250);
        anim.setDuration(1100);
        anim.setInterpolator(Motion.IOS);
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                reveal = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        reveal = 1f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int hh = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : Math.round(110f * u);
        setMeasuredDimension(MeasureSpec.getSize(w), hh);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int n = v.length;
        if (n < 2 || w <= 0f || h <= 0f) return;
        float mn = Float.MAX_VALUE, mx = -1f;
        int cnt = 0;
        for (int x : v) {
            if (x < 0) continue;
            cnt++;
            if (x < mn) mn = x;
            if (x > mx) mx = x;
        }
        if (cnt < 2) return;
        float pad = Math.max(1f, (mx - mn) * 0.1f);
        mn -= pad;
        mx += pad;

        float inset = 1.5f * u;
        float usable = w - 2f * inset;
        path.reset();
        area.reset();
        boolean first = true;
        float firstX = 0f, lastX = 0f, topY = h;
        for (int i = 0; i < n; i++) {
            if (v[i] < 0) continue;
            float x = inset + i / (float) (n - 1) * usable;
            float y = (104f - (v[i] - mn) / (mx - mn) * 96f) / 110f * h;
            if (first) {
                path.moveTo(x, y);
                firstX = x;
                first = false;
            } else {
                path.lineTo(x, y);
            }
            lastX = x;
            if (y < topY) topY = y;
        }
        area.addPath(path);
        area.lineTo(lastX, h);
        area.lineTo(firstX, h);
        area.close();

        fill.setShader(new LinearGradient(0f, topY, 0f, h,
                Dz.tint(color, 0.28f), Dz.tint(color, 0f), Shader.TileMode.CLAMP));
        fill.setAlpha(Math.round(230f * Math.max(0f, Math.min(1f, reveal))));
        c.drawPath(area, fill);

        line.setColor(color);
        line.setStrokeWidth(2.3f * u);
        if (reveal >= 0.999f) {
            c.drawPath(path, line);
        } else if (reveal > 0f) {
            PathMeasure pm = new PathMeasure(path, false);
            seg.reset();
            pm.getSegment(0f, pm.getLength() * reveal, seg, true);
            seg.rLineTo(0f, 0f);
            c.drawPath(seg, line);
        }
    }
}
