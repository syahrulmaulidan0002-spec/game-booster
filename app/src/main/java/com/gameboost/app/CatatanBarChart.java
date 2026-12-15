package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Grafik batang lama main per hari untuk halaman Catatan (mengikuti prototipe): dua garis putus-putus,
 * batang hari ini dan batang terpilih berwarna biru penuh, sisanya biru muda; ketuk batang untuk memilihnya.
 * Tingginya tetap 150 dp (pasang lewat LayoutParams).
 */
final class CatatanBarChart extends View {

    interface OnPick {
        void pick(int index);
    }

    private static final long DUR = 900L;

    private final Paint barP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lblP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float d;

    private float[] vals = new float[0];
    private String[] labels = new String[0];
    private int sel = -1;
    private boolean thirty;
    private OnPick cb;
    private float max = 0f;
    private float elapsed = 1e9f;
    private ValueAnimator anim;

    CatatanBarChart(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        gridP.setStyle(Paint.Style.STROKE);
        gridP.setStrokeWidth(Math.max(1f, d));
        gridP.setPathEffect(new DashPathEffect(new float[]{3f * d, 3f * d}, 0f));
        lblP.setTextAlign(Paint.Align.CENTER);
        lblP.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, c.getResources().getDisplayMetrics()));
    }

    /** vals: menit per hari (paling lama di akhir = hari ini). labels boleh kosong (30 hari). */
    void setData(float[] vals, String[] labels, boolean thirtyDays) {
        this.vals = vals;
        this.labels = labels;
        this.thirty = thirtyDays;
        max = 0f;
        for (float v : vals) max = Math.max(max, v);
        if (sel < 0 || sel >= vals.length) sel = vals.length - 1;
        invalidate();
    }

    void setSelected(int i) {
        sel = i;
        invalidate();
    }

    void setOnPick(OnPick cb) {
        this.cb = cb;
    }

    /** Batang tumbuh dari bawah satu per satu. */
    void animateIn() {
        if (anim != null) anim.cancel();
        if (!Motion.enabled(getContext())) {
            elapsed = 1e9f;
            invalidate();
            return;
        }
        final float total = 200f + Math.max(0, vals.length - 1) * step() + DUR;
        elapsed = 0f;
        anim = ValueAnimator.ofFloat(0f, total);
        anim.setDuration((long) total);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(a -> {
            elapsed = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    private float step() {
        return thirty ? 12f : 40f;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        elapsed = 1e9f;
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int n = vals.length;
        if (n == 0 || getWidth() <= 0) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return true;
            case MotionEvent.ACTION_UP: {
                int i = (int) (e.getX() / ((float) getWidth() / n));
                i = Math.max(0, Math.min(n - 1, i));
                sel = i;
                invalidate();
                performClick();
                if (cb != null) cb.pick(i);
                return true;
            }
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
        int n = vals.length;
        float W = getWidth(), H = getHeight();
        if (n == 0 || W <= 0f || H <= 0f) return;
        boolean dark = Tone.dark;

        float top = 18f * d;
        float base = H - 19f * d;          // label 14 dp + jarak 5 dp
        float zone = base - top;

        gridP.setColor(Dz.line());
        c.drawLine(0f, top, W, top, gridP);
        float y2 = 0.57f * H;
        c.drawLine(0f, y2, W, y2, gridP);

        float gap = (thirty ? 2f : 7f) * d;
        float colW = (W - gap * (n - 1)) / n;
        float rTop = (thirty ? 3f : 6f) * d;
        float rBot = (thirty ? 1f : 3f) * d;
        float minH = (thirty ? 2f : 3f) * d;
        float[] radii = {rTop, rTop, rTop, rTop, rBot, rBot, rBot, rBot};
        int plain = dark ? 0x4D78AFFF : 0xFFB9D5FA;
        int hi0 = dark ? 0xFF4DA0FF : 0xFF3C93FA;
        int hi1 = dark ? 0xFF1E6FE0 : 0xFF1A6BDB;

        for (int i = 0; i < n; i++) {
            float v = vals[i];
            float pct = max > 0f ? Math.max(v / max, v > 0f ? 0.04f : 0.02f) : 0.02f;
            float p = 1f;
            if (elapsed < 1e8f) {
                float t = (elapsed - (200f + i * step())) / DUR;
                p = Motion.IOS.getInterpolation(Math.max(0f, Math.min(1f, t)));
            }
            float h = Math.max(minH, pct * zone * p);
            float x0 = i * (colW + gap);
            rect.set(x0, base - h, x0 + colW, base);
            boolean on = i == n - 1 || i == sel;
            if (on) {
                barP.setShader(new LinearGradient(0f, base - h, 0f, base, hi0, hi1, Shader.TileMode.CLAMP));
                barP.setColor(0xFFFFFFFF);
            } else {
                barP.setShader(null);
                barP.setColor(plain);
            }
            barP.setAlpha(v <= 0f ? Math.round(barP.getAlpha() * 0.4f) : barP.getAlpha());
            path.reset();
            path.addRoundRect(rect, radii, Path.Direction.CW);
            c.drawPath(path, barP);
        }
        barP.setShader(null);

        if (!thirty && labels.length == n) {
            Paint.FontMetrics fm = lblP.getFontMetrics();
            float by = H - 7f * d - (fm.ascent + fm.descent) / 2f;
            for (int i = 0; i < n; i++) {
                boolean today = i == n - 1;
                lblP.setColor(today ? Dz.PRI : Dz.mut());
                lblP.setTypeface(Dz.tf(today ? 700 : 600));
                c.drawText(labels[i], i * (colW + gap) + colW / 2f, by, lblP);
            }
        }
    }
}
