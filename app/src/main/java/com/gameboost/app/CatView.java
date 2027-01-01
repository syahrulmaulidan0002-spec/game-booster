package com.gameboost.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Kucing chibi animasi frame demi frame dari assets/cat. Keadaan: idle, talk, tease, worried, music. */
final class CatView extends View {

    static final String IDLE = "idle", TALK = "talk", TEASE = "tease", WORRIED = "worried", MUSIC = "music";

    private static final int FRAME_MS = 100;
    private static final Map<String, int[]> SEQ = new HashMap<>();
    static {
        // urutan frame yang dipakai per keadaan (frame 0 dilewati: posturnya miring, beda dengan yang lain)
        SEQ.put(IDLE, new int[]{1, 2, 2, 2, 2, 2, 3, 4, 3, 2, 2, 2});
        SEQ.put(TALK, new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11});
        SEQ.put(TEASE, new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11});
        SEQ.put(WORRIED, new int[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11});
        SEQ.put(MUSIC, new int[]{1, 2, 3, 4, 5, 6});
    }

    private final Map<String, Bitmap> cache = new HashMap<>();
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect(), dst = new Rect();
    private String state = IDLE;
    private int step = 0;
    private boolean running = false;

    CatView(Context c) {
        super(c);
    }

    void setState(String s) {
        if (s == null || !SEQ.containsKey(s) || s.equals(state)) return;
        state = s;
        step = 0;
        trim();
        invalidate();
    }

    String state() { return state; }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            step++;
            invalidate();
            h.postDelayed(this, FRAME_MS);
        }
    };

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        h.postDelayed(tick, FRAME_MS);
    }

    @Override protected void onDetachedFromWindow() {
        running = false;
        h.removeCallbacks(tick);
        cache.clear();
        super.onDetachedFromWindow();
    }

    /** Buang frame keadaan lain supaya memori tetap kecil; idle selalu disimpan. */
    private void trim() {
        java.util.Iterator<Map.Entry<String, Bitmap>> it = cache.entrySet().iterator();
        while (it.hasNext()) {
            String k = it.next().getKey();
            if (!k.startsWith(state + "_") && !k.startsWith(IDLE + "_")) it.remove();
        }
    }

    private Bitmap frame(String st, int n) {
        String key = st + "_" + (n < 10 ? "0" : "") + n;
        Bitmap b = cache.get(key);
        if (b != null) return b;
        InputStream in = null;
        try {
            in = getContext().getAssets().open("cat/" + key + ".webp");
            b = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) {
        } finally {
            try {
                if (in != null) in.close();
            } catch (Exception ignored) {
            }
        }
        if (b != null) cache.put(key, b);
        return b;
    }

    @Override protected void onDraw(Canvas cv) {
        int[] seq = SEQ.get(state);
        Bitmap b = frame(state, seq[step % seq.length]);
        if (b == null) return;
        int w = getWidth(), hh = getHeight();
        int side = Math.min(w, hh);
        int l = (w - side) / 2, t = hh - side;
        src.set(0, 0, b.getWidth(), b.getHeight());
        dst.set(l, t, l + side, t + side);
        cv.drawBitmap(b, src, dst, paint);
    }
}
