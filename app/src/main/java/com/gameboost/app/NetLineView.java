package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * Grafik garis polos halaman Jaringan (tanpa sumbu), sama dengan prototipe: garis biru 2 dp berujung bulat,
 * skala tinggi dari nilai terkecil sampai terbesar (selisih minimal 6). Nilai negatif = paket hilang (garis putus).
 */
final class NetLineView extends View {

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private double[] vals = new double[0];
    private int minN = 30;
    private boolean fixed = false;

    NetLineView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setColor(Dz.PRI);
    }

    /**
     * values: urutan nilai (negatif = hilang). minN: lebar sumbu x minimal dalam jumlah titik (garis yang sedang tumbuh
     * hanya memenuhi sebagian lebar). fixed = lebar sumbu x pas sebanyak titik (grafik hasil).
     */
    void setSeries(double[] values, int minN, boolean fixed) {
        this.vals = values == null ? new double[0] : values;
        this.minN = Math.max(2, minN);
        this.fixed = fixed;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = vals.length;
        int w = getWidth(), h = getHeight();
        if (n < 2 || w <= 0 || h <= 0) return;
        double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
        int valid = 0;
        for (double v : vals) {
            if (v < 0) continue;
            valid++;
            if (v < mn) mn = v;
            if (v > mx) mx = v;
        }
        if (valid < 2) return;
        double sp = Math.max(mx - mn, 6);
        int total = fixed ? n : Math.max(n, minN);
        float pad = line.getStrokeWidth() / 2f;
        float span = w - 2f * pad;
        path.reset();
        boolean pen = false;
        for (int i = 0; i < n; i++) {
            double v = vals[i];
            if (v < 0) {
                pen = false;
                continue;
            }
            float x = pad + (float) i / (total - 1) * span;
            float y = (float) ((70.0 - (v - mn) / sp * 60.0) / 76.0 * h);
            if (!pen) {
                path.moveTo(x, y);
                pen = true;
            } else {
                path.lineTo(x, y);
            }
        }
        c.drawPath(path, line);
    }
}
