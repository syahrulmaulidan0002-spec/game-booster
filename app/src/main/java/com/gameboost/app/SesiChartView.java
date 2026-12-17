package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.MotionEvent;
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
    private int series = -1;      // 0 FPS, 1 Ping, 2 Suhu, 3 CPU; -1 = tanpa patokan
    private float div = 1f;
    private int scrub = -1;
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rr = new RectF();

    SesiChartView(Context c) {
        super(c);
        u = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        thin.setStyle(Paint.Style.STROKE);
        thin.setStrokeWidth(Math.max(1f, u));
        dot.setStyle(Paint.Style.FILL);
        txt.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, c.getResources().getDisplayMetrics()));
    }

    /** Deret dengan patokan: series 0 FPS, 1 Ping, 2 Suhu, 3 CPU; div = pembagi nilai tersimpan (suhu 10). */
    void setSeries(int[] values, int lineColor, int seriesIndex, int divisor) {
        series = seriesIndex;
        div = divisor <= 0 ? 1f : divisor;
        scrub = -1;
        setSeries(values, lineColor);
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
        int hh = MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : Math.round(170f * u);
        setMeasuredDimension(MeasureSpec.getSize(w), hh);
    }

    private static String num(float v) {
        return Math.abs(v - Math.round(v)) < 0.05f ? String.valueOf(Math.round(v)) : SessionLog.dec1(v);
    }

    private static float niceStep(float range) {
        float raw = range / 3f;
        float pow = (float) Math.pow(10, Math.floor(Math.log10(Math.max(raw, 0.01f))));
        float f = raw / pow;
        float n = f <= 1f ? 1f : f <= 2f ? 2f : f <= 5f ? 5f : 10f;
        return n * pow;
    }

    /** Batas zona bagus untuk garis pita: {bawah, atas} dalam satuan tampil. */
    private float[] band() {
        switch (series) {
            case 0: return new float[]{55f, Float.MAX_VALUE};
            case 1: return new float[]{-Float.MAX_VALUE, 70f};
            case 2: return new float[]{-Float.MAX_VALUE, 38f};
            case 3: return new float[]{-Float.MAX_VALUE, 70f};
            default: return null;
        }
    }

    private float yOf(float val, float lo, float hi, float top, float bot) {
        return bot - (val - lo) / (hi - lo) * (bot - top);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int n = v.length;
        if (n < 2 || getWidth() <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            case MotionEvent.ACTION_MOVE: {
                float left = 34f * u, right = 8f * u;
                float f = (e.getX() - left) / Math.max(1f, getWidth() - left - right);
                int i = Math.round(Math.max(0f, Math.min(1f, f)) * (n - 1));
                int k = i;
                for (int r = 0; r < n && v[k] < 0; r++) {      // cari sampel terdekat yang ada datanya
                    int a = i - r, b = i + r;
                    if (a >= 0 && v[a] >= 0) { k = a; break; }
                    if (b < n && v[b] >= 0) { k = b; break; }
                }
                if (v[k] >= 0) scrub = k;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
                performClick();
            case MotionEvent.ACTION_CANCEL:
                scrub = -1;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int n = v.length;
        if (n < 2 || w <= 0f || h <= 0f) return;
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE, sum = 0f;
        int cnt = 0, iMin = -1, iMax = -1;
        for (int i = 0; i < n; i++) {
            if (v[i] < 0) continue;
            float x = v[i] / div;
            cnt++;
            sum += x;
            if (x < mn) { mn = x; iMin = i; }
            if (x > mx) { mx = x; iMax = i; }
        }
        if (cnt < 2) return;
        float avg = sum / cnt;
        float pad = Math.max(0.5f, (mx - mn) * 0.14f);
        float lo = mn - pad, hi = mx + pad;
        if (series != 2 && lo < 0f) lo = 0f;
        if (hi - lo < 1f) hi = lo + 1f;
        float step = niceStep(hi - lo);
        lo = (float) Math.floor(lo / step) * step;
        hi = (float) Math.ceil(hi / step) * step;
        if (series != 2 && lo < 0f) lo = 0f;

        float left = 34f * u, right = 8f * u, top = 14f * u, bot = h - 4f * u;
        float usable = w - left - right;
        boolean dark = Tone.dark;

        // pita zona bagus
        float[] bd = band();
        if (bd != null) {
            float b0 = Math.max(lo, bd[0]), b1 = Math.min(hi, bd[1]);
            if (b1 > b0) {
                dot.setColor(Dz.tint(Dz.OK, dark ? 0.12f : 0.10f));
                rr.set(left, yOf(b1, lo, hi, top, bot), w - right, yOf(b0, lo, hi, top, bot));
                c.drawRect(rr, dot);
            }
        }

        // garis bantu dan angka sumbu tegak
        thin.setPathEffect(new DashPathEffect(new float[]{3f * u, 3f * u}, 0f));
        thin.setColor(Dz.line());
        txt.setTextAlign(Paint.Align.RIGHT);
        txt.setColor(Dz.mut());
        txt.setTypeface(Dz.tf(600));
        Paint.FontMetrics fm = txt.getFontMetrics();
        for (float t = lo; t <= hi + step * 0.01f; t += step) {
            float y = yOf(t, lo, hi, top, bot);
            c.drawLine(left, y, w - right, y, thin);
            c.drawText(num(t), left - 6f * u, y - (fm.ascent + fm.descent) / 2f, txt);
        }
        thin.setPathEffect(null);

        // jalur
        path.reset();
        area.reset();
        boolean first = true;
        float firstX = 0f, lastX = 0f, topY = h;
        for (int i = 0; i < n; i++) {
            if (v[i] < 0) continue;
            float x = left + i / (float) (n - 1) * usable;
            float y = yOf(v[i] / div, lo, hi, top, bot);
            if (first) { path.moveTo(x, y); firstX = x; first = false; } else path.lineTo(x, y);
            lastX = x;
            if (y < topY) topY = y;
        }
        area.addPath(path);
        area.lineTo(lastX, bot);
        area.lineTo(firstX, bot);
        area.close();
        fill.setShader(new LinearGradient(0f, topY, 0f, bot,
                Dz.tint(color, 0.26f), Dz.tint(color, 0f), Shader.TileMode.CLAMP));
        fill.setAlpha(Math.round(230f * Math.max(0f, Math.min(1f, reveal))));
        c.drawPath(area, fill);

        // garis rata-rata
        float ya = yOf(avg, lo, hi, top, bot);
        thin.setColor(Dz.tint(Dz.ink(), 0.45f));
        thin.setPathEffect(new DashPathEffect(new float[]{5f * u, 4f * u}, 0f));
        if (reveal > 0.6f) c.drawLine(left, ya, w - right, ya, thin);
        thin.setPathEffect(null);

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
        if (reveal < 0.999f) return;

        txt.setTextAlign(Paint.Align.RIGHT);
        txt.setColor(Dz.mut());
        txt.setTypeface(Dz.tf(700));
        String al = "rata-rata " + num(avg);
        float ay = ya - 4f * u;
        if (ay < top + 8f * u) ay = ya + 13f * u;
        c.drawText(al, w - right - 2f * u, ay, txt);

        // titik terendah dan tertinggi dengan angka
        if (iMin != iMax) {
            markPoint(c, iMin, mn, lo, hi, left, usable, top, bot, n, w, right, mn < avg);
            markPoint(c, iMax, mx, lo, hi, left, usable, top, bot, n, w, right, false);
        }

        // geser: garis tegak, titik zona, gelembung nilai
        if (scrub >= 0 && scrub < n && v[scrub] >= 0) {
            float val = v[scrub] / div;
            float x = left + scrub / (float) (n - 1) * usable;
            float y = yOf(val, lo, hi, top, bot);
            thin.setColor(Dz.tint(Dz.ink(), 0.35f));
            c.drawLine(x, top - 4f * u, x, bot, thin);
            int zc = series >= 0 ? Patokan.color(Patokan.series(series, val)) : color;
            dot.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, 6f * u, dot);
            dot.setColor(zc);
            c.drawCircle(x, y, 4.2f * u, dot);
            String tx = num(val);
            txt.setTextAlign(Paint.Align.CENTER);
            txt.setTypeface(Dz.tf(800));
            float bw = txt.measureText(tx) + 14f * u, bh = 19f * u;
            float bx = Math.max(left, Math.min(w - right - bw, x - bw / 2f));
            float by = Math.max(0f, y - 12f * u - bh);
            dot.setColor(Dz.ink());
            rr.set(bx, by, bx + bw, by + bh);
            c.drawRoundRect(rr, 7f * u, 7f * u, dot);
            txt.setColor(Tone.dark ? 0xFF0E1B33 : 0xFFFFFFFF);
            c.drawText(tx, bx + bw / 2f, by + bh / 2f - (fm.ascent + fm.descent) / 2f, txt);
        }
    }

    private void markPoint(Canvas c, int i, float val, float lo, float hi, float left, float usable,
                           float top, float bot, int n, float w, float right, boolean below) {
        float x = left + i / (float) (n - 1) * usable;
        float y = yOf(val, lo, hi, top, bot);
        int zc = series >= 0 ? Patokan.color(Patokan.series(series, val)) : color;
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(x, y, 4.6f * u, dot);
        dot.setColor(zc);
        c.drawCircle(x, y, 3.2f * u, dot);
        String tx = num(val);
        txt.setTextAlign(Paint.Align.CENTER);
        txt.setTypeface(Dz.tf(800));
        txt.setColor(zc);
        float tw = txt.measureText(tx);
        float cx = Math.max(left + tw / 2f, Math.min(w - right - tw / 2f, x));
        float ty = below ? y + 15f * u : y - 8f * u;
        if (ty > bot) ty = y - 8f * u;
        if (ty < top - 2f * u) ty = y + 15f * u;
        c.drawText(tx, cx, ty, txt);
    }
}
