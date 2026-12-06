package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/** Bar tipis berujung bulat: nilai 0..100 dengan warna sendiri. */
public class MiniBar extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private int pct = 0;

    public MiniBar(Context c) {
        this(c, null);
    }

    public MiniBar(Context c, AttributeSet a) {
        super(c, a);
        fill.setColor(0xFF30D158);
    }

    public void set(int percent, int color) {
        pct = Math.max(0, Math.min(100, percent));
        fill.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight(), w = getWidth(), rad = h / 2f;
        track.setColor(Ui.ov(0x1F));
        r.set(0, 0, w, h);
        canvas.drawRoundRect(r, rad, rad, track);
        if (pct > 0) {
            r.set(0, 0, Math.max(h, w * pct / 100f), h);
            canvas.drawRoundRect(r, rad, rad, fill);
        }
    }
}
