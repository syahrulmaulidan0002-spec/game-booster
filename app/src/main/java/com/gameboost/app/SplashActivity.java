package com.gameboost.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;

/** Animasi masuk: cahaya, ikon, busur kecepatan, petir, nama, lalu lingkaran terang membuka Beranda (sekitar 2,5 detik). */
public class SplashActivity extends Activity {

    private static final long TOTAL_MS = 2500;
    private ValueAnimator anim;
    private boolean left = false;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        w.setStatusBarColor(0xFF05070B);
        w.setNavigationBarColor(0xFF05070B);
        final Logo v = new Logo(this, getResources().getColor(R.color.bg));
        setContentView(v);
        if (!Motion.enabled(this)) {
            go();
            return;
        }
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(TOTAL_MS);
        anim.setInterpolator(new LinearInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator a) {
                v.p = (Float) a.getAnimatedValue();
                v.invalidate();
                if (v.p >= 1f) go();
            }
        });
        anim.start();
    }

    private void go() {
        if (left) return;
        left = true;
        Class<?> next = onboarded() ? MainActivity.class : OnboardActivity.class;
        startActivity(new Intent(this, next).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
        overridePendingTransition(0, 0);
        finish();
    }

    /**
     * Pemasangan hanya untuk pemakai baru. Pengguna lama (Prefs sudah berisi data apa pun selain penanda ini,
     * mis. game terpilih atau setelan) dianggap sudah selesai: penandanya ditulis sekali di sini.
     */
    private boolean onboarded() {
        try {
            SharedPreferences p = Prefs.get(this);
            if (p.getBoolean(OnboardActivity.KEY_ONBOARDED, false)) return true;
            for (String k : p.getAll().keySet()) {
                if (!OnboardActivity.KEY_ONBOARDED.equals(k)) {
                    p.edit().putBoolean(OnboardActivity.KEY_ONBOARDED, true).apply();
                    return true;
                }
            }
            return false;
        } catch (Throwable e) {
            return true;
        }
    }

    @Override
    protected void onDestroy() {
        if (anim != null) anim.cancel();
        super.onDestroy();
    }

    private static float seg(float p, float a, float b) {
        return Math.max(0f, Math.min(1f, (p - a) / (b - a)));
    }

    private static float ease(float t) {
        return 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private static final class Logo extends View {
        float p = 0f;
        private final int revealColor;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bolt = new Path();
        private final RectF rect = new RectF();

        Logo(Context c, int revealColor) {
            super(c);
            this.revealColor = revealColor;
            bolt.moveTo(108, 70);
            bolt.lineTo(86, 104);
            bolt.lineTo(99, 104);
            bolt.lineTo(93, 132);
            bolt.lineTo(116, 94);
            bolt.lineTo(102, 94);
            bolt.close();
        }

        private static int a(float alpha, int rgb) {
            return (Math.round(Math.max(0f, Math.min(1f, alpha)) * 255) << 24) | (rgb & 0xFFFFFF);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float W = getWidth(), H = getHeight(), d = getResources().getDisplayMetrics().density;
            cv.drawColor(0xFF05070B);
            float fadeOut = 1f - seg(p, 0.86f, 0.95f);   // semua memudar sebelum lingkaran membuka
            float cx = W / 2f, cy = H * 0.44f;
            float u = 170f * d / 200f;                       // 1 satuan SVG = u piksel

            // cahaya
            float glow = ease(seg(p, 0f, 0.2f)) * fadeOut;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new RadialGradient(cx, cy, 120f * d, new int[]{a(0.38f * glow, 0x0A84FF), 0}, null, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, 120f * d, paint);
            paint.setShader(null);

            cv.save();
            cv.translate(cx - 100f * u, cy - 100f * u);
            cv.scale(u, u);

            // cincin cahaya
            float pt = seg(p, 0.12f, 0.42f);
            if (pt > 0f && pt < 1f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                paint.setColor(a(0.6f * (1f - pt) * fadeOut, 0x4DA3FF));
                cv.drawCircle(100, 100, 74f + 16f * ease(pt), paint);
            }

            // kotak ikon
            float st = ease(seg(p, 0f, 0.22f));
            float sc = 0.8f + 0.2f * st;
            cv.save();
            cv.scale(sc, sc, 100f, 100f);
            rect.set(36, 36, 164, 164);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(36, 36, 164, 164, new int[]{a((0.6f + 0.4f * st) * fadeOut, 0x5CB8FF),
                    a((0.6f + 0.4f * st) * fadeOut, 0x1E7CF2), a((0.6f + 0.4f * st) * fadeOut, 0x0B4FC4)},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRoundRect(rect, 38, 38, paint);
            paint.setShader(new LinearGradient(0, 36, 0, 100, a(0.38f * fadeOut, 0xFFFFFF), 0, Shader.TileMode.CLAMP));
            cv.drawRoundRect(rect, 38, 38, paint);
            paint.setShader(null);
            cv.restore();

            // busur kecepatan
            float at = ease(seg(p, 0.3f, 0.62f));
            if (at > 0f || p > 0.25f) {
                float vis = Math.min(1f, seg(p, 0.25f, 0.3f));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(9f);
                rect.set(59, 59, 141, 141);
                paint.setColor(a(0.28f * vis * fadeOut, 0xFFFFFF));
                cv.drawArc(rect, 133f, 274f, false, paint);
                paint.setColor(a(fadeOut * vis, 0xFFFFFF));
                cv.drawArc(rect, 133f, 274f * 0.75f * at, false, paint);
            }

            // petir
            float bt = seg(p, 0.6f, 0.74f);
            if (bt > 0f) {
                float pop = bt < 0.6f ? 0.6f + (bt / 0.6f) * 0.6f : 1.2f - 0.2f * ((bt - 0.6f) / 0.4f);
                cv.save();
                cv.scale(pop, pop, 100f, 100f);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(a(fadeOut * Math.min(1f, bt * 3f), 0xDDF0FF));
                cv.drawPath(bolt, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(a(fadeOut * Math.min(1f, bt * 3f), 0xFFFFFF));
                cv.drawPath(bolt, paint);
                cv.restore();
            }
            cv.restore();

            // nama, tagline, bar
            float tt = ease(seg(p, 0.64f, 0.8f));
            if (tt > 0f) {
                paint.setStyle(Paint.Style.FILL);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                paint.setTextSize(24f * d);
                paint.setColor(a(tt * fadeOut, 0xFFFFFF));
                cv.drawText("GameBoost", cx, H * 0.62f + (1f - tt) * 10f * d, paint);
                paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                paint.setTextSize(12f * d);
                paint.setColor(a(tt * fadeOut, 0x9FB0C8));
                cv.drawText("Main lebih lancar, HP lebih kencang", cx, H * 0.62f + 26f * d + (1f - tt) * 10f * d, paint);
                float bw = 80f * d, bh = 4f * d, by = H * 0.74f;
                rect.set(cx - bw / 2, by, cx + bw / 2, by + bh);
                paint.setColor(a(tt * fadeOut, 0x16202E));
                cv.drawRoundRect(rect, bh / 2, bh / 2, paint);
                rect.set(cx - bw / 2, by, cx - bw / 2 + bw * seg(p, 0.62f, 0.9f), by + bh);
                paint.setColor(a(tt * fadeOut, 0x4DA3FF));
                cv.drawRoundRect(rect, bh / 2, bh / 2, paint);
            }

            // lingkaran terang membuka Beranda
            float rt = ease(seg(p, 0.86f, 1f));
            if (rt > 0f) {
                float maxR = (float) Math.hypot(Math.max(cx, W - cx), Math.max(cy, H - cy));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(revealColor);
                cv.drawCircle(cx, cy, maxR * rt, paint);
            }
        }
    }
}
