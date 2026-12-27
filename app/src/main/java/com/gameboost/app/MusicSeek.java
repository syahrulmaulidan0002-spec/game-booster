package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * Gelombang lagu sebagai bar progres: bagian yang sudah diputar berwarna gradasi sampul.
 * Bisa diketuk atau digeser untuk melompat. Bentuk gelombangnya tiruan (Android tidak memberi
 * gelombang asli), tetapi tetap sama untuk lagu yang sama.
 */
public class MusicSeek extends View {

    interface Seek {
        void onSeek(float frac);
        void onTouching(boolean touching);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    private float frac = 0f;
    private boolean touching = false, enabledSeek = false;
    private int c1 = 0xFF7DE3FF, c2 = 0xFFA99BFF;
    private float seed = 0f;
    private float[] hs = new float[0];
    private int lastW = -1;
    private Seek cb;

    public MusicSeek(Context c) {
        this(c, null);
    }

    public MusicSeek(Context c, AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
    }

    void setListener(Seek s) {
        cb = s;
    }

    void setColors(int a, int b) {
        c1 = a;
        c2 = b;
        invalidate();
    }

    void setSeekable(boolean on) {
        enabledSeek = on;
        invalidate();
    }

    /** Bentuk gelombang mengikuti lagu: lagu yang sama selalu menghasilkan bentuk yang sama. */
    void setSeed(String key) {
        float s = (Math.abs(key == null ? 0 : key.hashCode()) % 11) * 0.37f;
        if (s != seed) {
            seed = s;
            hs = new float[0];
            lastW = -1;
            invalidate();
        }
    }

    /** Diabaikan saat jari sedang menggeser. */
    void setFraction(float f) {
        if (touching) return;
        float nf = Math.max(0f, Math.min(1f, f));
        if (nf != frac) {
            frac = nf;
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(100, w), (int) (34 * d));
    }

    private int barCount(float w) {
        return Math.max(8, (int) (w / (5f * d)));
    }

    private void build(int n) {
        hs = new float[n];
        for (int k = 0; k < n; k++) {
            double t = seed;
            double v = Math.sin((k + 1) * (1.7 + t * .9) + t * 3) * .5 + Math.sin(k * .55 + t) * .35
                    + Math.sin(k * 1.9 + t * 2) * .15;
            hs[k] = (float) Math.min(1.0, Math.max(0.0, .55 + v * .5));
        }
    }

    private static int lerp(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        int n = barCount(w);
        if (hs.length != n || lastW != getWidth()) {
            build(n);
            lastW = getWidth();
        }
        float gap = 2f * d;
        float bw = (w - (n - 1) * gap) / n;
        int played = (int) Math.floor(frac * n);
        for (int k = 0; k < n; k++) {
            float bh = h * (0.22f + 0.78f * hs[k]);
            float x = k * (bw + gap);
            float cy = h / 2f;
            if (k < played) {
                p.setColor(lerp(c1, c2, n <= 1 ? 0f : k / (float) (n - 1)));
            } else if (k == played && frac > 0f && frac < 1f) {
                p.setColor(0xFFFFFFFF);
                bh = Math.min(h, bh * 1.12f);
            } else {
                p.setColor(0x38FFFFFF);
            }
            rf.set(x, cy - bh / 2f, x + bw, cy + bh / 2f);
            c.drawRoundRect(rf, bw / 2f, bw / 2f, p);
        }
    }

    private float fracOf(MotionEvent e) {
        float w = Math.max(1, getWidth());
        return Math.max(0f, Math.min(1f, e.getX() / w));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!enabledSeek) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (cb != null) cb.onTouching(true);
                frac = fracOf(e);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                frac = fracOf(e);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                frac = fracOf(e);
                touching = false;
                invalidate();
                if (cb != null) {
                    cb.onSeek(frac);
                    cb.onTouching(false);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                invalidate();
                if (cb != null) cb.onTouching(false);
                return true;
            default:
                return true;
        }
    }
}
