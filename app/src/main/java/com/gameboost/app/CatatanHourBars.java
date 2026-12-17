package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.LinearInterpolator;

/** Dua puluh empat batang kecil "jam main favorit" untuk halaman Catatan. Tiga jam terbaik berwarna biru. */
final class CatatanHourBars extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float d;

    private long[] secs = new long[24];
    private int hlStart = -1;
    private float elapsed = 1e9f;
    private ValueAnimator anim;

    CatatanHourBars(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    /** perHourSec: detik main tiap jam (0..23). hlStart: jam awal jendela 3 jam terbaik, atau -1 bila tidak ada. */
    void setData(long[] perHourSec, int hlStart) {
        this.secs = perHourSec;
        this.hlStart = hlStart;
        invalidate();
    }

    void animateIn() {
        if (anim != null) anim.cancel();
        if (!Motion.enabled(getContext())) {
            elapsed = 1e9f;
            invalidate();
            return;
        }
        final float total = 350f + 23 * 25f + 800f;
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

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        elapsed = 1e9f;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        if (W <= 0f || H <= 0f) return;
        boolean dark = Tone.dark;
        long mx = 0;
        for (long s : secs) mx = Math.max(mx, s);
        float gap = 3f * d;
        float bw = (W - gap * 23) / 24f;
        float r = 3f * d;
        int track = dark ? 0x1AFFFFFF : 0xFFE1EAF8;
        int hi0 = dark ? 0xFF4DA0FF : 0xFF3C93FA;
        int hi1 = dark ? 0xFF1E6FE0 : 0xFF1A6BDB;
        for (int i = 0; i < 24; i++) {
            float frac = mx > 0 ? Math.max(secs[i] / (float) mx, 0.06f) : 0.06f;
            float full = Math.max(4f * d, frac * (H - 15f * d));
            float t = 1f;
            if (elapsed < 1e8f) {
                t = Math.max(0f, Math.min(1f, (elapsed - (350f + i * 25f)) / 800f));
                t = Motion.IOS.getInterpolation(t);
            }
            float h = 4f * d + (full - 4f * d) * t;
            float x0 = i * (bw + gap);
            rect.set(x0, H - h, x0 + bw, H);
            boolean hl = hlStart >= 0 && i >= hlStart && i < hlStart + 3;
            if (hl) {
                p.setShader(new LinearGradient(0f, H - h, 0f, H, hi0, hi1, Shader.TileMode.CLAMP));
                p.setColor(0xFFFFFFFF);
            } else {
                p.setShader(null);
                p.setColor(track);
            }
            path.reset();
            path.addRoundRect(rect, r, r, Path.Direction.CW);
            c.drawPath(path, p);
        }
        p.setShader(null);

        // angka (menit) di atas tiga jam terpanjang
        boolean[] top = new boolean[24];
        for (int k = 0; k < 3; k++) {
            int bi = -1;
            for (int i = 0; i < 24; i++) {
                if (!top[i] && secs[i] > 0 && (bi < 0 || secs[i] > secs[bi])) bi = i;
            }
            if (bi >= 0) top[bi] = true;
        }
        if (elapsed > 1e8f || elapsed > 350f + 23 * 25f + 700f) {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 9.5f, getResources().getDisplayMetrics()));
            tp.setTypeface(Dz.tf(800));
            for (int i = 0; i < 24; i++) {
                if (!top[i]) continue;
                float frac = mx > 0 ? Math.max(secs[i] / (float) mx, 0.06f) : 0.06f;
                float full = Math.max(4f * d, frac * (H - 15f * d));
                boolean hl = hlStart >= 0 && i >= hlStart && i < hlStart + 3;
                tp.setColor(hl ? Dz.PRI : Dz.mut());
                long m = Math.round(secs[i] / 60.0);
                String tx = m >= 60 ? SessionLog.dec1(m / 60.0).replace('.', ',') + "j" : m + "m";
                float cx = Math.max(10f * d, Math.min(W - 10f * d, i * (bw + gap) + bw / 2f));
                c.drawText(tx, cx, H - full - 4f * d, tp);
            }
        }
    }
}
