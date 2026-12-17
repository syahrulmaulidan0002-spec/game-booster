package com.gameboost.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.util.TypedValue;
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
    private int mode = -1;     // 0 ping, 1 unduh, 2 unggah, -1 tanpa zona
    private final Paint aux = new Paint(Paint.ANTI_ALIAS_FLAG);

    NetLineView(Context c) {
        super(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(Ui.dp(c, 2));
        line.setColor(Dz.PRI);
    }

    /** Mode zona: 0 ping (pita bagus sampai 70 ms), 1 unduh, 2 unggah; titik terakhir diberi warna zona dan angka. */
    void setMode(int m) {
        mode = m;
        invalidate();
    }

    private int zoneOf(double v) {
        return mode == 0 ? Patokan.ping((float) v) : mode == 1 ? Patokan.down((float) v) : Patokan.up((float) v);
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
        if (mode == 0) {
            float y70 = (float) ((70.0 - (70.0 - mn) / sp * 60.0) / 76.0 * h);
            if (y70 > 4f && y70 < h - 2f) {
                aux.setStyle(Paint.Style.STROKE);
                aux.setStrokeWidth(Math.max(1f, Ui.dp(getContext(), 1)));
                aux.setColor(Dz.tint(Dz.OK, 0.7f));
                aux.setPathEffect(new DashPathEffect(new float[]{Ui.dp(getContext(), 4), Ui.dp(getContext(), 3)}, 0f));
                c.drawLine(0f, y70, w, y70, aux);
                aux.setPathEffect(null);
            }
        }
        c.drawPath(path, line);
        if (mode >= 0) {
            int li = -1;
            for (int i = n - 1; i >= 0; i--) {
                if (vals[i] >= 0) { li = i; break; }
            }
            if (li >= 0) {
                float x = pad + (float) li / (total - 1) * span;
                float y = (float) ((70.0 - (vals[li] - mn) / sp * 60.0) / 76.0 * h);
                int zc = Patokan.color(zoneOf(vals[li]));
                aux.setStyle(Paint.Style.FILL);
                aux.setColor(0xFFFFFFFF);
                c.drawCircle(x, y, Ui.dp(getContext(), 5), aux);
                aux.setColor(zc);
                c.drawCircle(x, y, Ui.dp(getContext(), 3.6f), aux);
                aux.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, getResources().getDisplayMetrics()));
                aux.setTypeface(Dz.tf(800));
                aux.setTextAlign(Paint.Align.RIGHT);
                String tx = mode == 0 ? Math.round(vals[li]) + " ms" : SessionLog.dec1(vals[li]) + " Mbps";
                float ty = y < h * 0.5f ? y + Ui.dp(getContext(), 17) : y - Ui.dp(getContext(), 9);
                c.drawText(tx, Math.min(w - 2f, x + Ui.dp(getContext(), 2)), ty, aux);
            }
        }
    }
}
