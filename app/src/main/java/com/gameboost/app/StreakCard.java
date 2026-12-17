package com.gameboost.app;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Paint.Align;

import java.util.Calendar;
import java.util.Locale;

/** Kartu bagikan streak: gambar 1080 x 1350, latar gelap, petir tebal bercahaya, angka hari, dan nama aplikasi. */
final class StreakCard {

    static final int W = 1080, H = 1350;

    private StreakCard() {}

    static Bitmap render(int days) {
        int t = StreakStyle.tierOf(days);
        StreakStyle.Pal pal = StreakStyle.pal(t);
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // latar gelap
        p.setShader(new LinearGradient(0, 0, 0, H, 0xFF0B1630, 0xFF050A14, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        // cahaya lembut di belakang petir
        p.setShader(new RadialGradient(W / 2f, 520f, 620f,
                new int[]{StreakStyle.withAlpha(pal.gl, 0.55f), StreakStyle.clearOf(pal.gl)}, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);

        // petir: cahaya, isi bergradasi, tepi membulat
        Path bolt = StreakStyle.fatBolt();
        float k = 430f / 100f;
        c.save();
        c.translate(W / 2f - 215f, 150f);
        c.scale(k, k);
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeWidth(14f);
        glow.setStrokeJoin(Paint.Join.ROUND);
        glow.setColor(pal.g1);
        glow.setMaskFilter(new BlurMaskFilter(35f / 0.57735f / k, BlurMaskFilter.Blur.NORMAL));
        c.drawPath(bolt, glow);
        Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        body.setStyle(Paint.Style.FILL_AND_STROKE);
        body.setStrokeWidth(14f);
        body.setStrokeJoin(Paint.Join.ROUND);
        body.setShader(t == 5
                ? new LinearGradient(0, 4f, 0, 128f, new int[]{StreakStyle.HOLO[0], StreakStyle.HOLO[1], StreakStyle.HOLO[2]},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 4f, 0, 128f, pal.g1, pal.g2, Shader.TileMode.CLAMP));
        c.drawPath(bolt, body);
        c.restore();

        // angka dan keterangan
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTextAlign(Align.CENTER);
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(Dz.tf(900));
        tp.setTextSize(250f);
        c.drawText(String.valueOf(days), W / 2f, 1010f, tp);
        tp.setTypeface(Dz.tf(800));
        tp.setTextSize(56f);
        tp.setColor(0xEBFFFFFF);
        c.drawText("hari streak", W / 2f, 1085f, tp);

        // lencana nama aplikasi
        p.setColor(0x1FFFFFFF);
        RectF r = new RectF(W / 2f - 210f, 1160f, W / 2f + 210f, 1244f);
        c.drawRoundRect(r, 42f, 42f, p);
        tp.setColor(0xFFFFFFFF);
        tp.setTextSize(38f);
        c.drawText("GameBoost", W / 2f, 1160f + 55f, tp);
        tp.setTypeface(Dz.tf(600));
        tp.setTextSize(30f);
        tp.setColor(0x99FFFFFF);
        c.drawText("Main tiap hari, tanpa putus", W / 2f, 1290f, tp);
        return bmp;
    }

    /** Nama berkas aman: GameBoost_Streak_12hari_20261217 */
    static String fileName(int days) {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "GameBoost_Streak_%dhari_%04d%02d%02d", days, c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }
}
