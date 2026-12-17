package com.gameboost.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;

/**
 * Lencana streak berbentuk kapsul: petir, angka hari, dan kata "hari streak".
 * Warna berubah tiap 3 hari. Gerak makin banyak di tingkat atas: petir berkilat, percikan berkelip, kilau menyapu,
 * dan di tingkat pelangi warnanya terus bergeser. Semua digambar sendiri; animasi hanya jalan saat terpasang di layar.
 */
final class StreakBadge extends View {

    /** Ruang kosong di sekeliling kapsul untuk bayangan cahaya. Pemanggil memberi margin negatif sebesar ini. */
    static final float PAD_DP = 14f;

    private final float d;
    private final float pad;
    private int days = 0;
    private int tier = 0;
    private StreakStyle.Pal pal = StreakStyle.pal(0);

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint num = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lbl = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltGlowP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path bolt = StreakStyle.smallBolt();
    private final Path pill = new Path();
    private final RectF rect = new RectF();
    private Bitmap glowBmp, boltGlowBmp;
    private int glowW = -1, glowH = -1, glowKey = Integer.MIN_VALUE;
    private final float pillH;
    private float pillW, numW, lblW;
    private long t0;
    private boolean attached;

    StreakBadge(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        pad = PAD_DP * d;
        pillH = 35f * d;
        num.setTypeface(Dz.tf(800));
        num.setTextSize(16f * d);
        num.setLetterSpacing(-0.02f);
        lbl.setTypeface(Dz.tf(800));
        lbl.setTextSize(13.5f * d);
        boltEdge.setStyle(Paint.Style.STROKE);
        boltEdge.setStrokeWidth(0.6f);
        boltEdge.setStrokeJoin(Paint.Join.ROUND);
        boltEdge.setColor(0x1F000000);
        sp.setColor(0xFFFFFFFF);
        setClickable(true);
        Motion.press(this);
        setDays(0, false);
    }

    /** Parameter tata letak: margin negatif sebesar ruang bayangan, supaya jejak di tata letak hanya kapsulnya. */
    static LinearLayout.LayoutParams lp(Context c) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        int m = -Math.round(PAD_DP * c.getResources().getDisplayMetrics().density);
        l.setMargins(m, m, m, m);
        return l;
    }

    int days() {
        return days;
    }

    void setDays(int n, boolean pop) {
        days = Math.max(0, n);
        tier = StreakStyle.tierOf(days);
        pal = StreakStyle.pal(tier);
        num.setColor(StreakStyle.textColor(tier));
        lbl.setColor(StreakStyle.textColor(tier));
        numW = num.measureText(String.valueOf(days));
        lblW = lbl.measureText("hari streak");
        pillW = (10f + 17f + 6f + 6f + 13f) * d + numW + lblW;
        glowKey = Integer.MIN_VALUE;
        requestLayout();
        invalidate();
        if (pop && Motion.enabled(getContext())) {
            setScaleX(0.7f);
            setScaleY(0.7f);
            animate().scaleX(1f).scaleY(1f).setDuration(600).setInterpolator(new OvershootInterpolator(1.6f)).start();
        } else {
            setScaleX(1f);
            setScaleY(1f);
        }
        setContentDescription(days + " hari streak. Ketuk untuk membagikan");
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(Math.round(pillW + pad * 2f), Math.round(pillH + pad * 2f));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        t0 = SystemClock.uptimeMillis();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        super.onDetachedFromWindow();
    }

    private boolean moving() {
        return tier >= 1 && Motion.enabled(getContext());
    }

    private void buildGlow() {
        int w = Math.round(pillW + pad * 2f), h = Math.round(pillH + pad * 2f);
        int key = tier * 100003 + days * 31 + w;
        if (key == glowKey && glowBmp != null) return;
        glowKey = key;
        if (glowBmp != null) glowBmp.recycle();
        glowBmp = null;
        if (tier > 0) {
            glowBmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(glowBmp);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(pal.gl);
            p.setMaskFilter(new BlurMaskFilter(12f * d, BlurMaskFilter.Blur.NORMAL));
            // box-shadow: 0 4px 14px -2px
            rect.set(pad + 2f * d, pad + 4f * d + 2f * d, pad + pillW - 2f * d, pad + pillH + 4f * d - 2f * d);
            c.drawRoundRect(rect, pillH / 2f, pillH / 2f, p);
        }
        if (boltGlowBmp != null) boltGlowBmp.recycle();
        int bs = Math.round(17f * d + 16f * d);
        boltGlowBmp = Bitmap.createBitmap(bs, bs, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(boltGlowBmp);
        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        bp.setColor(pal.gl);
        bp.setMaskFilter(new BlurMaskFilter(3.5f * d, BlurMaskFilter.Blur.NORMAL));
        float k = 17f * d / 24f;
        bc.translate(8f * d, 8f * d);
        bc.scale(k, k);
        bc.drawPath(bolt, bp);
    }

    @Override
    protected void onDraw(Canvas c) {
        buildGlow();
        float tm = (SystemClock.uptimeMillis() - t0) / 1000f;
        boolean mv = moving();
        float hueDeg = tier == 5 && mv ? (tm % 5f) / 5f * 360f : 0f;
        ColorMatrixColorFilter hf = tier == 5 && mv ? new ColorMatrixColorFilter(StreakStyle.hue(hueDeg)) : null;

        c.save();
        c.translate(pad, pad);
        float r = pillH / 2f;
        rect.set(0, 0, pillW, pillH);

        // bayangan cahaya (tingkat 1 ke atas)
        if (glowBmp != null) {
            glowP.setColorFilter(hf);
            c.drawBitmap(glowBmp, -pad, -pad, glowP);
        }

        // latar kapsul
        if (tier == 0) {
            bg.setShader(null);
            bg.setColor(0xFFFFF1DB);
        } else if (tier == 5) {
            bg.setColor(0xFFFFFFFF);
            bg.setShader(StreakStyle.css(pillW, pillH, 120.0, new int[]{StreakStyle.HOLO[0], StreakStyle.HOLO[1],
                    StreakStyle.HOLO[2]}, new float[]{0f, 0.55f, 1f}));
        } else {
            bg.setColor(0xFFFFFFFF);
            bg.setShader(StreakStyle.css(pillW, pillH, 120.0, new int[]{pal.g1, pal.g2}, null));
        }
        bg.setColorFilter(hf);
        c.drawRoundRect(rect, r, r, bg);

        // isi yang terpotong bentuk kapsul: percikan dan kilau
        int fx = StreakStyle.fxLevel(tier);
        if (fx >= 3) {
            pill.reset();
            pill.addRoundRect(rect, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(pill);
            if (fx >= 3) drawSparks(c, tm, mv);
            if (fx >= 4) drawShine(c, tm, mv);
            c.restore();
        }

        // petir
        float bs = 17f * d;
        float bx = 10f * d, by = (pillH - bs) / 2f;
        float k = bs / 24f;
        float flick = 1f;
        if (fx >= 1 && mv) {
            float p = (tm % 1.8f) / 1.8f;
            flick = StreakStyle.keys(p, new float[]{0f, 0.08f, 0.16f, 0.24f, 0.40f, 1f},
                    new float[]{1f, 1.18f, 0.96f, 1.08f, 1f, 1f}, StreakStyle.EASE_IN_OUT);
        }
        c.save();
        c.translate(bx + bs / 2f, by + bs / 2f);
        c.scale(flick, flick);
        c.translate(-bs / 2f, -bs / 2f);
        if (boltGlowBmp != null && tier > 0) {
            boltGlowP.setColorFilter(hf);
            c.drawBitmap(boltGlowBmp, -8f * d, -8f * d, boltGlowP);
        }
        c.scale(k, k);
        boltFill.setShader(new LinearGradient(0, 1.8f, 0, 22.2f, pal.b1, pal.b2, Shader.TileMode.CLAMP));
        boltFill.setColorFilter(hf);
        c.drawPath(bolt, boltFill);
        c.drawPath(bolt, boltEdge);
        c.restore();

        // angka dan kata
        float baseY = pillH / 2f + (num.descent() - num.ascent()) / 2f - num.descent();
        float nx = bx + bs + 6f * d;
        c.drawText(String.valueOf(days), nx, baseY, num);
        float baseL = pillH / 2f + (lbl.descent() - lbl.ascent()) / 2f - lbl.descent();
        c.drawText("hari streak", nx + numW + 6f * d, baseL, lbl);
        c.restore();

        if (attached && mv) postInvalidateOnAnimation();
    }

    private void drawSparks(Canvas c, float tm, boolean mv) {
        int n = Math.min(10, 3 + tier);
        for (int i = 0; i < n; i++) {
            float delay = i * 0.37f;
            float op = 0f, sc = 0.4f;
            if (mv && tm >= delay) {
                float p = ((tm - delay) % 2.4f) / 2.4f;
                op = StreakStyle.keys(p, new float[]{0f, 0.5f, 1f}, new float[]{0f, 0.95f, 0f}, StreakStyle.EASE_IN_OUT);
                sc = StreakStyle.keys(p, new float[]{0f, 0.5f, 1f}, new float[]{0.4f, 1.3f, 0.4f}, StreakStyle.EASE_IN_OUT);
            }
            if (op <= 0.01f) continue;
            float left = ((i * 37 + 11) % 92) / 100f * pillW;
            float top = (i % 2 == 1 ? 0.80f : 0.06f) * pillH;
            sp.setAlpha(Math.round(op * 255f));
            float cx = left + 2f * d, cy = top + 2f * d;
            c.drawCircle(cx, cy, 2f * d * sc, sp);
        }
    }

    private void drawShine(Canvas c, float tm, boolean mv) {
        if (!mv) return;
        float p = (tm % 2.8f) / 2.8f;
        float leftPct = StreakStyle.keys(p, new float[]{0f, 0.35f, 0.75f, 1f}, new float[]{-0.6f, -0.6f, 1.3f, 1.3f},
                StreakStyle.EASE_IN_OUT);
        float w = pillW * 0.4f;
        float left = leftPct * pillW;
        c.save();
        c.translate(left, 0);
        c.translate(w / 2f, pillH / 2f);
        c.skew(-(float) Math.tan(Math.toRadians(18)), 0f);
        c.translate(-w / 2f, -pillH / 2f);
        shine.setShader(StreakStyle.css(w, pillH, 100.0, new int[]{0x00FFFFFF, 0xA6FFFFFF, 0x00FFFFFF},
                new float[]{0f, 0.5f, 1f}));
        c.drawRect(0, 0, w, pillH, shine);
        c.restore();
    }
}
