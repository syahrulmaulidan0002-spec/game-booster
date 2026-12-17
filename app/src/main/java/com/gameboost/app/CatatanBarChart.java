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

    private static String dur(float min) {
        int m = Math.round(min);
        if (m < 60) return m + " m";
        float h = min / 60f;
        return (Math.abs(h - Math.round(h)) < 0.05f ? String.valueOf(Math.round(h)) : SessionLog.dec1(h).replace('.', ',')) + " j";
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = vals.length;
        float W = getWidth(), H = getHeight();
        if (n == 0 || W <= 0f || H <= 0f) return;
        boolean dark = Tone.dark;

        float top = 22f * d;
        float base = H - 19f * d;          // label 14 dp + jarak 5 dp
        float zone = base - top;
        float scaleMax = Math.max(max, 150f);   // supaya garis batas sehat 2 jam selalu terlihat

        // garis bantu: atas dan tengah
        gridP.setColor(Dz.line());
        c.drawLine(0f, top, W, top, gridP);
        float yh = base - 120f / scaleMax * zone;
        // garis batas sehat 2 jam
        Paint.FontMetrics fm0 = lblP.getFontMetrics();
        gridP.setColor(Dz.tint(Dz.OK, 0.85f));
        c.drawLine(0f, yh, W, yh, gridP);
        lblP.setTextAlign(Paint.Align.RIGHT);
        lblP.setTypeface(Dz.tf(700));
        lblP.setColor(Dz.OK);
        String hl = "batas sehat 2 j";
        float tw = lblP.measureText(hl);
        barP.setShader(null);
        barP.setColor(Dz.cardSolid());
        barP.setAlpha(210);
        c.drawRect(W - tw - 6f * d, yh - 7f * d, W, yh + 7f * d, barP);
        c.drawText(hl, W - 2f * d, yh - (fm0.ascent + fm0.descent) / 2f, lblP);
        lblP.setTextAlign(Paint.Align.CENTER);

        float gap = (thirty ? 2f : 7f) * d;
        float colW = (W - gap * (n - 1)) / n;
        float rTop = (thirty ? 3f : 6f) * d;
        float rBot = (thirty ? 1f : 3f) * d;
        float minH = (thirty ? 2f : 3f) * d;
        float[] radii = {rTop, rTop, rTop, rTop, rBot, rBot, rBot, rBot};

        float selTop = 0f, selX = 0f;
        for (int i = 0; i < n; i++) {
            float v = vals[i];
            float pct = Math.max(v / scaleMax, v > 0f ? 0.03f : 0.015f);
            float p = 1f;
            if (elapsed < 1e8f) {
                float t = (elapsed - (200f + i * step())) / DUR;
                p = Motion.IOS.getInterpolation(Math.max(0f, Math.min(1f, t)));
            }
            float h = Math.max(minH, pct * zone * p);
            float x0 = i * (colW + gap);
            rect.set(x0, base - h, x0 + colW, base);
            boolean on = i == sel;
            int zc = Patokan.color(Patokan.play(v));
            if (v <= 0f) {
                barP.setShader(null);
                barP.setColor(Dz.track());
            } else if (on) {
                barP.setShader(new LinearGradient(0f, base - h, 0f, base, Dz.tint(zc, 1f), Dz.tint(zc, 0.78f), Shader.TileMode.CLAMP));
                barP.setColor(0xFFFFFFFF);
            } else {
                barP.setShader(null);
                barP.setColor(Dz.tint(zc, dark ? 0.42f : 0.5f));
            }
            path.reset();
            path.addRoundRect(rect, radii, Path.Direction.CW);
            c.drawPath(path, barP);
            if (on) { selTop = base - h; selX = x0 + colW / 2f; }

            // angka di atas batang (7 hari: semua; 30 hari: lewat gelembung)
            if (!thirty && p > 0.95f && v > 0f) {
                lblP.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10f, getResources().getDisplayMetrics()));
                lblP.setTypeface(Dz.tf(on ? 800 : 700));
                lblP.setColor(on ? zc : Dz.mut());
                c.drawText(dur(v), x0 + colW / 2f, base - h - 5f * d, lblP);
                lblP.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, getResources().getDisplayMetrics()));
            }
        }
        barP.setShader(null);

        // gelembung nilai batang terpilih pada tampilan 30 hari
        if (thirty && sel >= 0 && sel < n && vals[sel] > 0f) {
            String tx = dur(vals[sel]);
            lblP.setTypeface(Dz.tf(800));
            float bw = lblP.measureText(tx) + 14f * d, bh = 19f * d;
            float bx = Math.max(0f, Math.min(W - bw, selX - bw / 2f));
            float by = Math.max(0f, selTop - 6f * d - bh);
            barP.setColor(Dz.ink());
            rect.set(bx, by, bx + bw, by + bh);
            c.drawRoundRect(rect, 7f * d, 7f * d, barP);
            lblP.setColor(Tone.dark ? 0xFF0E1B33 : 0xFFFFFFFF);
            Paint.FontMetrics f2 = lblP.getFontMetrics();
            c.drawText(tx, bx + bw / 2f, by + bh / 2f - (f2.ascent + f2.descent) / 2f, lblP);
        }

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
