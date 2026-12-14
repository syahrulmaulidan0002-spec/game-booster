package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.Random;

/**
 * Panggung simulasi layar HP di halaman Fitur (sama dengan prototipe): game match-3 kecil, panel CPU/GPU/FPS,
 * lencana Hening, notifikasi yang masuk lalu ditahan. Semua digambar sendiri dengan Canvas.
 * Halaman mengatur lewat {@link #setFlags}, {@link #setBases}, dan {@link #setFps}; {@link #start()} dan
 * {@link #stop()} dipanggil dari onResume/onPause supaya tidak berjalan saat halaman tidak tampak.
 */
public class FiturStageView extends View {

    /** Ukuran HP dalam dp (tanpa cincin luar 2 dp). */
    static final float W = 148f, H = 262f;
    private static final float RING = 2f;

    private static final int[] COL = {0xFFFF6B6B, 0xFFFFB020, 0xFF34C759, 0xFF3DA5FF, 0xFF9B6BFF};

    // indeks nilai animasi
    private static final int PANEL = 0, LEFT = 1, DND = 2, HELD = 3, VIVID = 4, TY = 5, TA = 6, TG = 7;

    private final float d;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Random rnd = new Random(7);

    private final float[] val = new float[8];
    private final ValueAnimator[] an = new ValueAnimator[8];

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gamePaint = new Paint();
    private final Paint gameText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF rect2 = new RectF();
    private final Path clip = new Path();
    private final Path spark = new Path();

    // game
    private final int[][] grid = new int[8][8];
    private Bitmap game;
    private Canvas gameCanvas;
    private boolean gameDirty = true;
    private float res = 1f;

    // keadaan dari halaman
    private boolean panelOn = true, leftOn, dndOn, holdOn, freezeOn = true, vividOn;
    private float vividP = 0.4f;
    private int baseCpu = 38, baseGpu = 50, fps = 60;
    private int cpu = 41, gpu = 52, heldCount;
    private final float[] fpsHist = new float[20];
    private int fpsN;

    private boolean running;
    private final Runnable tickRun = new Runnable() {
        @Override public void run() {
            if (!running) return;
            tick();
            h.postDelayed(this, 700);
        }
    };
    private final Runnable toastRun = new Runnable() {
        @Override public void run() {
            if (!running) return;
            toastLoop();
            h.postDelayed(this, 4200);
        }
    };

    public FiturStageView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        for (int r = 0; r < 8; r++) {
            for (int q = 0; q < 8; q++) grid[r][q] = rnd.nextFloat() < 0.55f ? COL[rnd.nextInt(5)] : 0;
        }
        val[PANEL] = 1f;
        val[TY] = -40f;
        gameText.setTypeface(Dz.tf(700));
        gameText.setColor(0xFFFFFFFF);
        gamePaint.setFilterBitmap(false);
        setContentDescription("Simulasi layar HP");
        setClickable(false);
    }

    // ---------------------------------------------------------------- pengaturan dari halaman

    void setBases(int cpuBase, int gpuBase) {
        baseCpu = cpuBase;
        baseGpu = gpuBase;
    }

    void setFps(int f) {
        fps = f;
        invalidate();
    }

    /**
     * panel/left: panel tampil dan sisinya. dnd: lencana Hening. hold: notifikasi ditahan (Hening atau Tahan notifikasi).
     * freeze: aplikasi latar beku (CPU lebih rendah). res: skala resolusi 0,8 atau 1. vivid + vividP (0..1): warna lebih pekat.
     */
    void setFlags(boolean panel, boolean left, boolean dnd, boolean hold, boolean freeze, float resScale,
                  boolean vivid, float vividPct, boolean animate) {
        freezeOn = freeze;
        if (Math.abs(resScale - res) > 0.001f) {
            res = resScale;
            gameDirty = true;
        }
        panelOn = panel;
        leftOn = left;
        dndOn = dnd;
        holdOn = hold;
        vividOn = vivid;
        vividP = Math.max(0f, Math.min(1f, vividPct));
        long dur = animate ? 500 : 0;
        go(PANEL, panel ? 1f : 0f, dur);
        go(LEFT, left ? 1f : 0f, animate ? 600 : 0);
        go(DND, dnd ? 1f : 0f, dur);
        go(VIVID, vivid ? 1f : 0f, dur);
        go(TG, hold ? 1f : 0f, animate ? 400 : 0);
        invalidate();
    }

    void start() {
        if (running) return;
        running = true;
        h.removeCallbacks(tickRun);
        h.removeCallbacks(toastRun);
        h.postDelayed(tickRun, 700);
        h.postDelayed(toastRun, 900);
    }

    void stop() {
        running = false;
        h.removeCallbacks(tickRun);
        h.removeCallbacks(toastRun);
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        for (int i = 0; i < an.length; i++) if (an[i] != null) an[i].cancel();
        super.onDetachedFromWindow();
    }

    // ---------------------------------------------------------------- gerak

    private boolean animOk(long dur) {
        return dur > 0 && isAttachedToWindow() && Motion.enabled(getContext());
    }

    private void go(final int i, float to, long dur) {
        if (an[i] != null) an[i].cancel();
        if (Math.abs(val[i] - to) < 0.0001f) return;
        if (!animOk(dur)) {
            val[i] = to;
            invalidate();
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(val[i], to);
        a.setDuration(dur);
        a.setInterpolator(Motion.IOS);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                val[i] = (Float) va.getAnimatedValue();
                invalidate();
            }
        });
        an[i] = a;
        a.start();
    }

    private void tick() {
        long t = System.currentTimeMillis();
        cpu = clamp((int) Math.round(baseCpu + 10 * Math.sin(t / 900.0) + (freezeOn ? 0 : 14)));
        gpu = clamp((int) Math.round(baseGpu + 9 * Math.sin(t / 700.0) - (res < 0.99f ? 7 : 0)));
        float v = fps > 60 ? fps - 10 + rnd.nextFloat() * 10f : fps - 4 + rnd.nextFloat() * 5f;
        if (fpsN < fpsHist.length) {
            fpsHist[fpsN++] = v;
        } else {
            System.arraycopy(fpsHist, 1, fpsHist, 0, fpsHist.length - 1);
            fpsHist[fpsHist.length - 1] = v;
        }
        int r = rnd.nextInt(8), c = rnd.nextInt(8);
        grid[r][c] = grid[r][c] != 0 ? 0 : COL[rnd.nextInt(5)];
        gameDirty = true;
        invalidate();
    }

    private static int clamp(int v) {
        return Math.max(1, Math.min(99, v));
    }

    private void toastLoop() {
        final boolean hold = holdOn;
        go(TA, 0f, 0);
        val[TY] = -40f;
        val[TA] = 0f;
        go(TY, 8f, 550);
        go(TA, hold ? 0.55f : 1f, 400);
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!running) return;
                if (hold) {
                    heldCount++;
                    go(HELD, 1f, 500);
                    invalidate();
                }
            }
        }, 500);
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (!running) return;
                go(TY, -40f, 550);
                go(TA, 0f, 400);
            }
        }, hold ? 1500 : 2400);
    }

    // ---------------------------------------------------------------- ukuran

    @Override protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(Math.round((W + 2 * RING) * d), Math.round((H + 2 * RING) * d));
    }

    // ---------------------------------------------------------------- gambar

    private void renderGame() {
        int w = Math.max(8, Math.round(130f * res)), hh = Math.max(8, Math.round(236f * res));
        if (game == null || game.getWidth() != w || game.getHeight() != hh) {
            if (game != null) game.recycle();
            game = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            gameCanvas = new Canvas(game);
        }
        Canvas o = gameCanvas;
        fill.setStyle(Paint.Style.FILL);
        fill.setShadowLayer(0, 0, 0, 0);
        fill.setColor(0xFF14213F);
        o.drawRect(0, 0, w, hh, fill);
        float g = Math.min(w - 10, hh * 0.62f), cs = g / 8f, x0 = (w - g) / 2f, y0 = hh * 0.18f;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                fill.setColor(grid[r][c] != 0 ? grid[r][c] : 0xFF1E2D52);
                o.drawRect(x0 + c * cs + 1, y0 + r * cs + 1, x0 + c * cs + cs - 1, y0 + r * cs + cs - 1, fill);
            }
        }
        gameText.setTextSize(hh * 0.07f);
        o.drawText("12.480", w * 0.06f, hh * 0.1f, gameText);
        for (int i = 0; i < 3; i++) {
            fill.setColor(COL[(i * 2) % 5]);
            o.drawRect(w * (0.14f + i * 0.29f), hh * 0.86f, w * (0.14f + i * 0.29f + 0.2f), hh * 0.93f, fill);
        }
        gameDirty = false;
    }

    private static int mulA(int argb, float m) {
        int a = Math.round(((argb >>> 24) & 255) * Math.max(0f, Math.min(1f, m)));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8)
                | (int) (ab + (bb - ab) * t);
    }

    private ColorFilter vividFilter() {
        float k = val[VIVID];
        if (k <= 0.001f) return null;
        float p = vividP * k;
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(1f + 0.9f * p);
        float c = 1f + p / 6f;
        float tr = 0.5f * (1f - c) * 255f;
        ColorMatrix con = new ColorMatrix(new float[]{
                c, 0, 0, 0, tr,
                0, c, 0, 0, tr,
                0, 0, c, 0, tr,
                0, 0, 0, 1, 0});
        sat.postConcat(con);
        return new ColorMatrixColorFilter(sat);
    }

    @Override protected void onDraw(Canvas cv) {
        if (gameDirty || game == null) renderGame();
        cv.save();
        cv.scale(d, d);
        cv.translate(RING, RING);

        // cincin luar dan badan HP
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF1B2740);
        rect.set(-RING, -RING, W + RING, H + RING);
        cv.drawRoundRect(rect, 28f, 28f, fill);
        fill.setColor(0xFF0B1220);
        fill.setShadowLayer(14f, 0f, 6f, 0x4D0A1E50);
        rect.set(0, 0, W, H);
        cv.drawRoundRect(rect, 26f, 26f, fill);
        fill.setShadowLayer(0, 0, 0, 0);

        // layar
        float sx0 = 5f, sy0 = 5f, sx1 = W - 5f, sy1 = H - 5f;
        rect.set(sx0, sy0, sx1, sy1);
        clip.reset();
        clip.addRoundRect(rect, 21f, 21f, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        fill.setColor(0xFF101A33);
        cv.drawRect(rect, fill);
        gamePaint.setColorFilter(vividFilter());
        cv.drawBitmap(game, null, rect, gamePaint);
        gamePaint.setColorFilter(null);

        drawPanel(cv, sx0, sx1, sy0);
        drawToast(cv, sx0, sy0);
        drawDnd(cv, sx1, sy0);
        drawHeld(cv, sy1);
        cv.restore();
        cv.restore();
    }

    private void drawPanel(Canvas cv, float sx0, float sx1, float sy0) {
        float a = val[PANEL];
        if (a <= 0.01f) return;
        float pw = 48f, ph = 57f;
        float xr = sx1 - 5f - pw, xl = sx0 + 5f;
        float px = xr + (xl - xr) * val[LEFT];
        float py = sy0 + 38f;
        float sc = 0.7f + 0.3f * a;
        cv.save();
        cv.translate(px + pw / 2f, py + ph / 2f);
        cv.scale(sc, sc);
        cv.translate(-pw / 2f, -ph / 2f);
        fill.setColor(mulA(0xD1081024, a));
        rect2.set(0, 0, pw, ph);
        cv.drawRoundRect(rect2, 12f, 12f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(mulA(0x1FFFFFFF, a));
        rect2.set(0.5f, 0.5f, pw - 0.5f, ph - 0.5f);
        cv.drawRoundRect(rect2, 11.5f, 11.5f, stroke);

        text.setTypeface(Dz.tf(700));
        text.setTextSize(8.5f);
        text.setColor(mulA(0xFFFFFFFF, a));
        cv.drawText("CPU " + cpu, 4f, 5f + 8.4f, text);
        cv.drawText("GPU " + gpu, 4f, 5f + 10.6f + 8.4f, text);
        text.setTextSize(7f);
        text.setColor(mulA(0xFF8FB6FF, a));
        cv.drawText(fps + " FPS", 4f, 5f + 21.25f + 6.6f, text);

        // garis FPS kecil
        if (fpsN > 1) {
            float lo = fps > 60 ? fps - 20f : fps - 10f;
            spark.reset();
            for (int i = 0; i < fpsN; i++) {
                float x = 4f + i * 2.1f;
                float y = 38f + 14f - ((fpsHist[i] - lo) / 25f) * 12f;
                y = Math.max(38f, Math.min(52f, y));
                if (i == 0) spark.moveTo(x, y);
                else spark.lineTo(x, y);
            }
            stroke.setStrokeWidth(1.3f);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(mulA(0xFF6CB6FF, a));
            cv.drawPath(spark, stroke);
        }
        cv.restore();
    }

    private void drawToast(Canvas cv, float sx0, float sy0) {
        float a = val[TA];
        if (a <= 0.01f) return;
        float tx = sx0 + 6f, ty = sy0 + val[TY], tw = W - 10f - 12f, th = 26f;
        fill.setColor(mulA(0xF2FFFFFF, a));
        rect2.set(tx, ty, tx + tw, ty + th);
        cv.drawRoundRect(rect2, 11f, 11f, fill);
        fill.setColor(mulA(mix(0xFF34C759, 0xFF8F8F8F, val[TG]), a));
        rect2.set(tx + 8f, ty + 6f, tx + 22f, ty + 20f);
        cv.drawRoundRect(rect2, 5f, 5f, fill);
        text.setTypeface(Dz.tf(700));
        text.setTextSize(8.5f);
        text.setColor(mulA(0xFF0E1B33, a));
        cv.drawText("Rani: ayo mabar!", tx + 28f, ty + 16f, text);
    }

    private void drawDnd(Canvas cv, float sx1, float sy0) {
        float a = val[DND];
        if (a <= 0.01f) return;
        text.setTypeface(Dz.tf(800));
        text.setTextSize(8f);
        float tw = text.measureText("Hening");
        float w = tw + 12f, hh = 15.5f;
        float x1 = sx1 - 6f, y0 = sy0 + 6f;
        float sc = 0.6f + 0.4f * a;
        cv.save();
        cv.translate(x1 - w / 2f, y0 + hh / 2f);
        cv.scale(sc, sc);
        fill.setColor(mulA(0xF25E5CE6, a));
        rect2.set(-w / 2f, -hh / 2f, w / 2f, hh / 2f);
        cv.drawRoundRect(rect2, hh / 2f, hh / 2f, fill);
        text.setColor(mulA(0xFFFFFFFF, a));
        cv.drawText("Hening", -tw / 2f, 3f, text);
        cv.restore();
    }

    private void drawHeld(Canvas cv, float sy1) {
        float a = val[HELD];
        if (a <= 0.01f || heldCount <= 0) return;
        String s = "Ditahan: " + heldCount;
        text.setTypeface(Dz.tf(800));
        text.setTextSize(8.5f);
        float tw = text.measureText(s);
        float w = tw + 16f, hh = 18f;
        float cx = W / 2f, bottom = sy1 - 8f + 20f * (1f - a);
        fill.setColor(mulA(0xEB0A4FC4, a));
        rect2.set(cx - w / 2f, bottom - hh, cx + w / 2f, bottom);
        cv.drawRoundRect(rect2, hh / 2f, hh / 2f, fill);
        text.setColor(mulA(0xFFFFFFFF, a));
        cv.drawText(s, cx - tw / 2f, bottom - hh / 2f + 3f, text);
    }
}
