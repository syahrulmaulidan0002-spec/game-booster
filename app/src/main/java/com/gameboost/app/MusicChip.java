package com.gameboost.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Bulatan musik kecil di header panel: sampul bulat, cincin progres lagu, dan equalizer mini.
 * Samar saat tidak disentuh. Hanya menggambar ulang saat terlihat (panel terbuka).
 */
public class MusicChip extends View {

    private static final long FRAME_MS = 90;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringFg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint img = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint badge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint note = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rf = new RectF();
    private final Matrix mx = new Matrix();
    private final Path notePath = new Path();
    private final float d;

    private Bitmap cover;
    private BitmapShader shader;
    private int c1 = 0xFF7DE3FF, c2 = 0xFFA99BFF;
    private boolean playing = false, noAccess = false, open = false;
    private float progress = 0f;
    private long phase0 = SystemClock.uptimeMillis();
    private boolean looping = false;

    public MusicChip(Context c) {
        this(c, null);
    }

    public MusicChip(Context c, AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        fill.setStyle(Paint.Style.FILL);
        ringBg.setStyle(Paint.Style.STROKE);
        ringBg.setStrokeWidth(1.8f * d);
        ringBg.setColor(0x26FFFFFF);
        ringFg.setStyle(Paint.Style.STROKE);
        ringFg.setStrokeWidth(1.8f * d);
        ringFg.setStrokeCap(Paint.Cap.ROUND);
        badge.setColor(0xF20A0F1E);
        bar.setStyle(Paint.Style.FILL);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(1.4f * d);
        dash.setColor(0x99C3CDE6);
        dash.setPathEffect(new DashPathEffect(new float[]{3f * d, 3f * d}, 0));
        note.setStyle(Paint.Style.FILL);
        note.setColor(0xFFC3CDE6);
        setClickable(true);
        setAlpha(0.62f);
    }

    /** Perbarui seluruh tampilan sekaligus; murah dipanggil berulang. */
    void set(Bitmap cv, int[] pal, boolean isPlaying, float prog, boolean noPermission) {
        if (cv != cover) {
            cover = cv;
            shader = cv == null ? null : new BitmapShader(cv, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        if (pal != null) {
            c1 = pal[0];
            c2 = pal[1];
        } else {
            c1 = 0xFF7DE3FF;
            c2 = 0xFFA99BFF;
        }
        playing = isPlaying;
        progress = Math.max(0f, Math.min(1f, prog));
        noAccess = noPermission;
        ringFg.setColor(c1);
        invalidate();
        kick();
    }

    /** Menyala penuh saat lembar musik terbuka. */
    void setOpen(boolean o) {
        open = o;
        animate().alpha(o ? 1f : 0.62f).setDuration(220).start();
    }

    @Override
    protected void onMeasure(int w, int h) {
        int s = (int) (34 * d);
        setMeasuredDimension(resolveSize(s, w), resolveSize(s, h));
    }

    private final Runnable frame = new Runnable() {
        @Override public void run() {
            looping = false;
            if (!isShown()) return;
            invalidate();
            if (playing) kick();
        }
    };

    private void kick() {
        if (looping || !playing || !isShown()) return;
        looping = true;
        postDelayed(frame, FRAME_MS);
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) {
            invalidate();
            kick();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(frame);
        looping = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float rr = Math.min(w, h) / 2f - 1.2f * d;           // jari-jari cincin
        float ri = rr - 2.6f * d;                             // jari-jari sampul

        // cincin dasar dan progres
        c.drawCircle(cx, cy, rr, ringBg);
        if (!noAccess && progress > 0.002f) {
            rf.set(cx - rr, cy - rr, cx + rr, cy + rr);
            c.drawArc(rf, -90f, 360f * progress, false, ringFg);
        }

        if (noAccess) {
            c.drawCircle(cx, cy, ri, dash);
            drawNote(c, cx, cy, 6.5f * d);
            return;
        }

        // sampul bulat
        if (shader != null && cover != null) {
            float sc = (2f * ri) / cover.getWidth();
            mx.reset();
            mx.setScale(sc, sc);
            mx.postTranslate(cx - ri, cy - ri);
            shader.setLocalMatrix(mx);
            img.setShader(shader);
            c.drawCircle(cx, cy, ri, img);
            if (!playing) {                                   // jeda: redupkan sampul
                fill.setShader(null);
                fill.setColor(0x66000000);
                c.drawCircle(cx, cy, ri, fill);
            }
        } else {
            fill.setShader(new LinearGradient(cx - ri, cy - ri, cx + ri, cy + ri, c1, c2, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, ri, fill);
            fill.setShader(null);
            drawNote(c, cx, cy, 6f * d);
        }

        // lencana equalizer di pojok kanan bawah
        float br = 7f * d;
        float bx = cx + rr * 0.72f, by = cy + rr * 0.72f;
        c.drawCircle(bx, by, br, badge);
        bar.setColor(c1);
        float t = (SystemClock.uptimeMillis() - phase0) / 1000f;
        float bw = 1.5f * d, gap = 1.3f * d, hmax = 7f * d;
        float x0 = bx - (3 * bw + 2 * gap) / 2f;
        float base = by + hmax / 2f;
        for (int i = 0; i < 3; i++) {
            float k;
            if (playing) {
                float sp = i == 0 ? 7.5f : (i == 1 ? 10.5f : 8.7f);
                k = 0.3f + 0.7f * (0.5f + 0.5f * (float) Math.sin(t * sp + i * 1.9f));
            } else {
                k = 0.22f;
            }
            float bh = hmax * k;
            rf.set(x0 + i * (bw + gap), base - bh, x0 + i * (bw + gap) + bw, base);
            c.drawRoundRect(rf, bw / 2f, bw / 2f, bar);
        }
    }

    private void drawNote(Canvas c, float cx, float cy, float s) {
        // nada: batang tegak + kepala bulat + bendera
        notePath.reset();
        notePath.addCircle(cx - s * 0.35f, cy + s * 0.55f, s * 0.42f, Path.Direction.CW);
        notePath.addRect(cx - s * 0.02f, cy - s * 0.75f, cx + s * 0.2f, cy + s * 0.55f, Path.Direction.CW);
        notePath.moveTo(cx + s * 0.2f, cy - s * 0.75f);
        notePath.lineTo(cx + s * 0.78f, cy - s * 0.45f);
        notePath.lineTo(cx + s * 0.78f, cy - s * 0.05f);
        notePath.lineTo(cx + s * 0.2f, cy - s * 0.3f);
        notePath.close();
        c.drawPath(notePath, note);
    }
}
