package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Batang progres lagu yang bisa diketuk atau digeser. Tinggi sentuhan lebih besar dari garisnya. */
public class MusicSeek extends View {

    interface Seek {
        void onSeek(float frac);
        void onTouching(boolean touching);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final float d;
    private float frac = 0f;
    private boolean touching = false, enabledSeek = false;
    private int c1 = 0xFF7DE3FF, c2 = 0xFFA99BFF;
    private Seek cb;

    public MusicSeek(Context c) {
        this(c, null);
    }

    public MusicSeek(Context c, AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        track.setColor(0x2EFFFFFF);
        thumb.setColor(0xFFFFFFFF);
    }

    void setListener(Seek s) {
        cb = s;
    }

    void setColors(int a, int b) {
        c1 = a;
        c2 = b;
        fillP.setShader(null);
        invalidate();
    }

    void setSeekable(boolean on) {
        enabledSeek = on;
        invalidate();
    }

    /** Diabaikan saat jari sedang menggeser. */
    void setFraction(float f) {
        if (touching) return;
        frac = Math.max(0f, Math.min(1f, f));
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(100, w), (int) (28 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), cy = getHeight() / 2f, th = 4f * d;
        float l = 2f * d, r = w - 2f * d;
        rf.set(l, cy - th / 2, r, cy + th / 2);
        c.drawRoundRect(rf, th / 2, th / 2, track);
        float x = l + (r - l) * frac;
        if (frac > 0f) {
            if (fillP.getShader() == null) fillP.setShader(new LinearGradient(l, 0, r, 0, c1, c2, Shader.TileMode.CLAMP));
            rf.set(l, cy - th / 2, Math.max(x, l + th), cy + th / 2);
            c.drawRoundRect(rf, th / 2, th / 2, fillP);
        }
        if (enabledSeek) c.drawCircle(x, cy, (touching ? 6.5f : 4.5f) * d, thumb);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!enabledSeek) return false;
        float l = 2f * d, r = getWidth() - 2f * d;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                if (cb != null) cb.onTouching(true);
                frac = Math.max(0f, Math.min(1f, (e.getX() - l) / (r - l)));
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                frac = Math.max(0f, Math.min(1f, (e.getX() - l) / (r - l)));
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                frac = Math.max(0f, Math.min(1f, (e.getX() - l) / (r - l)));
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
