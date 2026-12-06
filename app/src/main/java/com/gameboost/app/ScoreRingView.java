package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Cincin skor kesiapan: busur berwarna sesuai skor, angka besar di tengah. */
public class ScoreRingView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float d;

    private int score = 0;
    private float shown = 0f;
    private int color = 0xFF30D158;
    private ValueAnimator anim;

    public ScoreRingView(Context c) {
        this(c, null);
    }

    public ScoreRingView(Context c, AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(9 * d);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(9 * d);
        arc.setStrokeCap(Paint.Cap.ROUND);
        num.setTextAlign(Paint.Align.CENTER);
        num.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        num.setTextSize(30 * d);
        cap.setTextAlign(Paint.Align.CENTER);
        cap.setTextSize(11 * d);
    }

    public void set(int newScore, int newColor) {
        newScore = Math.max(0, Math.min(100, newScore));
        color = newColor;
        if (newScore == score && shown > 0f) {
            invalidate();
            return;
        }
        score = newScore;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(shown, newScore);
        anim.setDuration(700);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight());
        float pad = 5 * d;
        rect.set((getWidth() - s) / 2f + pad, (getHeight() - s) / 2f + pad,
                (getWidth() + s) / 2f - pad, (getHeight() + s) / 2f - pad);
        track.setColor(Ui.ov(0x1F));
        canvas.drawArc(rect, 0, 360, false, track);
        arc.setColor(color);
        canvas.drawArc(rect, -90, 360f * shown / 100f, false, arc);
        num.setColor(Ui.TEXT);
        cap.setColor(Ui.MUTED);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        canvas.drawText(String.valueOf(Math.round(shown)), cx, cy + 6 * d, num);
        canvas.drawText("skor", cx, cy + 22 * d, cap);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }
}
