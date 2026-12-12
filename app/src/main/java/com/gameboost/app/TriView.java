package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Segitiga peringatan kuning (sama dengan desain): sudut membulat, gradasi kuning, tanda seru gelap. */
public class TriView extends View {

    private final Paint tri = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rr = new RectF();

    public TriView(Context c) {
        super(c);
        tri.setStyle(Paint.Style.FILL_AND_STROKE);
        tri.setStrokeJoin(Paint.Join.ROUND);
        mark.setStyle(Paint.Style.FILL);
        mark.setColor(0xFF3A2A00);
        // Gradasi dipasang di koordinat kotak 64 x 64, ikut skala kanvas saat digambar.
        tri.setShader(new LinearGradient(0, 7f, 0, 55f, 0xFFFFD84D, 0xFFF0A800, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()) / 64f;
        float ox = (getWidth() - 64f * s) / 2f, oy = (getHeight() - 64f * s) / 2f;
        c.save();
        c.translate(ox, oy);
        c.scale(s, s);
        path.reset();
        path.moveTo(32f, 11f);
        path.lineTo(56f, 51f);
        path.lineTo(8f, 51f);
        path.close();
        tri.setStrokeWidth(8f);
        c.drawPath(path, tri);
        rr.set(29.3f, 23f, 34.7f, 39f);
        c.drawRoundRect(rr, 2.7f, 2.7f, mark);
        c.drawCircle(32f, 45.6f, 3.1f, mark);
        c.restore();
    }
}
