package com.gameboost.app;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.LinearInterpolator;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

/**
 * Peringatan waktu main di atas game: kartu peringatan (segitiga kuning, 3 level), layar istirahat dengan
 * cincin napas, lalu layar "Istirahat selesai". Digambar sebagai jendela overlay lewat WindowManager.
 * Kartu yang sama (versi kecil) dipakai sebagai pratinjau di halaman Peringatan waktu.
 */
final class AlertOverlay {

    /** Dipanggil GameService untuk menjadwal ulang. Semua dipanggil di thread utama. */
    interface Listener {
        /** Pengguna menekan "Lanjut main" (peringatan dilewati). */
        void onContinue();

        /** Pengguna memulai istirahat. */
        void onBreakStart();

        /** Hitung mundur istirahat habis (atau diselesaikan lebih awal). */
        void onBreakFinished();

        /** Pengguna menekan "Kembali main" setelah istirahat. */
        void onBreakDone();

        /** Jendela dilepas dari luar (sesi berakhir, peringatan lain menggantikan). */
        void onDismissed();
    }

    private static final String K_SKIP_DAY = "tm_skip_day";
    private static final String K_SKIP_N = "tm_skip_n";

    private static final int[] TIP_ICON = {R.drawable.dz_drop, R.drawable.dz_eye, R.drawable.dz_walk,
            R.drawable.dz_heart};
    private static final String[] TIP_TEXT = {"Minum air putih dulu", "Lihat benda jauh selama 20 detik",
            "Berdiri dan regangkan badan", "Tarik napas dalam tiga kali"};

    private static AlertOverlay cur;

    // ---------------------------------------------------------------- teks per level

    static int clampLevel(int l) {
        return Math.max(1, Math.min(3, l));
    }

    static String title(int l) {
        switch (clampLevel(l)) {
            case 1: return "Waktunya istirahat sejenak";
            case 2: return "Istirahat dulu, ya";
            default: return "Berhenti sebentar sekarang";
        }
    }

    static String message(Context c, int l) {
        switch (clampLevel(l)) {
            case 1:
                return "Kamu sudah melewati batas main " + WaktuPrefs.lim(c)
                        + " menit. Segera minum atau istirahat sejenak.";
            case 2:
                return "Sudah " + WaktuPrefs.repeat(c)
                        + " menit lewat dari batas. Mata dan tangan butuh jeda, istirahat dulu ya.";
            default:
                return "Kamu sudah main jauh melewati batas. Tolong berhenti sebentar: minum, berdiri, dan regangkan badan.";
        }
    }

    /** "Sudah main 1 j 4 mnt". */
    static String playedText(long min) {
        long m = Math.max(0, min);
        return "Sudah main " + (m >= 60 ? (m / 60) + " j " : "") + (m % 60) + " mnt";
    }

    // ---------------------------------------------------------------- catatan peringatan dilewati (untuk kartu "Hari ini")

    static void noteSkip(Context c) {
        android.content.SharedPreferences p = Prefs.get(c);
        long day = SessionLog.dayIndex(System.currentTimeMillis());
        int n = p.getLong(K_SKIP_DAY, -1L) == day ? p.getInt(K_SKIP_N, 0) : 0;
        p.edit().putLong(K_SKIP_DAY, day).putInt(K_SKIP_N, n + 1).apply();
    }

    static int skipsToday(Context c) {
        android.content.SharedPreferences p = Prefs.get(c);
        long day = SessionLog.dayIndex(System.currentTimeMillis());
        return p.getLong(K_SKIP_DAY, -1L) == day ? p.getInt(K_SKIP_N, 0) : 0;
    }

    // ---------------------------------------------------------------- kartu (dipakai overlay dan pratinjau)

    /** Bagian kartu yang perlu diakses pemanggil. */
    static final class Parts {
        LinearLayout card;
        DzBtn brk;
        FrameLayout go;
        View fill;
        TextView goText;
        View tri;
    }

    private static int dp(Context c, float v) {
        return Ui.dp(c, v);
    }

    /** Warna ikut Tone.dark saat kartu dibuat. mini = pratinjau kecil tanpa tips dan tombol. */
    static Parts buildCard(Context c, int level, long playedMin, boolean mini) {
        int l = clampLevel(level);
        Parts p = new Parts();
        LinearLayout k = new LinearLayout(c);
        k.setOrientation(LinearLayout.VERTICAL);
        k.setGravity(Gravity.CENTER_HORIZONTAL);
        k.setBackground(Dz.outline(c, Dz.cardSolid(), Dz.line(), mini ? 22 : 24));
        k.setPadding(dp(c, mini ? 14 : 20), dp(c, mini ? 16 : 22), dp(c, mini ? 14 : 20), dp(c, mini ? 14 : 18));
        p.card = k;

        TriView tri = new TriView(c);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(c, mini ? 40 : 64), dp(c, mini ? 40 : 64));
        tl.bottomMargin = dp(c, mini ? 6 : 10);
        k.addView(tri, tl);
        p.tri = tri;

        LinearLayout lv = new LinearLayout(c);
        lv.setOrientation(LinearLayout.HORIZONTAL);
        lv.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout dots = new LinearLayout(c);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 1; i <= 3; i++) {
            View d = new View(c);
            d.setBackground(Dz.solid(c, i <= l ? Dz.AMBER : Dz.track(), 3));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(c, 16), dp(c, 4));
            if (i > 1) dl.setMarginStart(dp(c, 4));
            dots.addView(d, dl);
        }
        lv.addView(dots);
        TextView lt = Dz.t(c, ("Peringatan " + l + " dari 3").toUpperCase(Locale.US), 11.5f, Dz.amberInk(), 700);
        lt.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams ltl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ltl.setMarginStart(dp(c, 8));
        lv.addView(lt, ltl);
        k.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView h3 = Dz.t(c, title(l), mini ? 16 : 20, Dz.ink(), 700);
        h3.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.topMargin = dp(c, mini ? 3 : 6);
        hl.bottomMargin = dp(c, mini ? 5 : 8);
        k.addView(h3, hl);

        TextView msg = Dz.t(c, message(c, l), mini ? 12 : 14, Dz.mut(), 500);
        msg.setLineSpacing(0f, 1.4f);
        msg.setGravity(Gravity.CENTER);
        k.addView(msg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Dz.solid(c, Dz.track(), 99));
        pill.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        ImageView pi = new ImageView(c);
        pi.setImageResource(R.drawable.dz_timer);
        pi.setColorFilter(Dz.mut());
        pill.addView(pi, new LinearLayout.LayoutParams(dp(c, 14), dp(c, 14)));
        TextView pt = Dz.t(c, playedText(playedMin), 12.5f, Dz.mut(), 600);
        LinearLayout.LayoutParams ptl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ptl.setMarginStart(dp(c, 6));
        pill.addView(pt, ptl);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        pl.topMargin = dp(c, 13);
        k.addView(pill, pl);

        if (mini) return p;

        LinearLayout tip = new LinearLayout(c);
        tip.setOrientation(LinearLayout.HORIZONTAL);
        tip.setGravity(Gravity.CENTER_VERTICAL);
        tip.setBackground(Dz.solid(c, Dz.chip(), 15));
        tip.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        ImageView ti = new ImageView(c);
        ti.setImageResource(TIP_ICON[(l - 1) % TIP_ICON.length]);
        ti.setColorFilter(Dz.PRI);
        tip.addView(ti, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        TextView tt = Dz.t(c, TIP_TEXT[(l - 1) % TIP_TEXT.length], 13, Dz.ink(), 700);
        LinearLayout.LayoutParams ttl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ttl.setMarginStart(dp(c, 9));
        tip.addView(tt, ttl);
        k.addView(tip, Dz.mw(c, 12));

        p.brk = new DzBtn(c, DzBtn.PRIMARY, "Istirahat " + WaktuPrefs.brk(c) + " menit", 0);
        k.addView(p.brk, Dz.mw(c, 14));

        FrameLayout go = new FrameLayout(c);
        go.setBackground(Dz.solid(c, Dz.chip(), 15));
        go.setClipToOutline(true);
        go.setMinimumHeight(dp(c, 46));
        go.setClickable(true);
        View fill = new View(c);
        fill.setBackgroundColor(0x2E1E7CF2);
        fill.setPivotX(0f);
        fill.setScaleX(0f);
        go.addView(fill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        TextView gt = Dz.t(c, "Lanjut main", 14, Dz.chipInk(), 800);
        gt.setGravity(Gravity.CENTER);
        gt.setPadding(dp(c, 10), dp(c, 13), dp(c, 10), dp(c, 13));
        go.addView(gt, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        k.addView(go, Dz.mw(c, 9));
        Motion.press(go);
        p.go = go;
        p.fill = fill;
        p.goText = gt;
        return p;
    }

    // ---------------------------------------------------------------- gambar kecil layar istirahat

    /** Cincin hitung mundur: lintasan pudar dan busur biru yang menyusut searah jarum jam. */
    private static final class BreakRing extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float frac = 1f;

        BreakRing(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setFrac(float f) {
            float v = Math.max(0f, Math.min(1f, f));
            if (Math.abs(v - frac) < 0.0005f) return;
            frac = v;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = Math.min(getWidth(), getHeight());
            float sw = 7f / 210f * w;
            float rad = 98f / 210f * w;
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            paint.setStrokeWidth(sw);
            paint.setColor(0x29FFFFFF);
            c.drawCircle(cx, cy, rad, paint);
            if (frac > 0f) {
                box.set(cx - rad, cy - rad, cx + rad, cy + rad);
                paint.setColor(0xFF6CB6FF);
                c.drawArc(box, -90f, 360f * frac, false, paint);
            }
        }
    }

    // ---------------------------------------------------------------- jendela

    private final Context app;
    private final WindowManager wm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final boolean dark;
    private final boolean real;
    private final int level;
    private final long playedMin;
    private final Listener lis;

    private FrameLayout root, holder;
    private Parts parts;
    private boolean added, closing, notified, breakDone;
    private boolean prevDark;
    private ObjectAnimator goAnim;
    private ValueAnimator breathAnim;
    private int goLeft;
    private long breakEnd, breakTotal;
    private BreakRing ring;
    private TextView brTime;

    private AlertOverlay(Context ctx, int level, long playedMin, boolean real, Listener l) {
        this.app = ctx.getApplicationContext();
        this.wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        this.dark = Tone.wantDark(app);
        this.real = real;
        this.level = clampLevel(level);
        this.playedMin = playedMin;
        this.lis = l;
    }

    /** Tampilkan peringatan sungguhan. false bila izin jendela mengambang belum ada atau gagal digambar. */
    static boolean show(Context ctx, int level, long playedMs, Listener l) {
        return open(ctx, level, Math.max(0, playedMs / 60000L), true, l);
    }

    /** Pratinjau dari halaman Peringatan waktu. false bila izin jendela mengambang belum ada. */
    static boolean preview(Context ctx, int level) {
        int lv = clampLevel(level);
        long min = WaktuPrefs.lim(ctx) + (long) (lv - 1) * WaktuPrefs.repeat(ctx);
        return open(ctx, lv, min, false, null);
    }

    static boolean isShowing() {
        return cur != null;
    }

    /** Lepas jendela peringatan yang sedang tampil (sesi berakhir, dsb). */
    static void dismiss() {
        AlertOverlay o = cur;
        if (o != null) o.kill(true);
    }

    private static boolean open(Context ctx, int level, long playedMin, boolean real, Listener l) {
        Context app = ctx.getApplicationContext();
        if (!PermHelper.canOverlay(app)) return false;
        dismiss();
        AlertOverlay o = new AlertOverlay(app, level, playedMin, real, l);
        if (!o.attach()) return false;
        cur = o;
        return true;
    }

    private void toneOn() {
        prevDark = Tone.dark;
        Tone.dark = dark;
    }

    private void toneOff() {
        Tone.dark = prevDark;
    }

    @SuppressWarnings("deprecation")
    private boolean attach() {
        try {
            root = new FrameLayout(app);
            root.setBackgroundColor(0x8C060E22);
            ScrollView sv = new ScrollView(app);
            sv.setFillViewport(true);
            sv.setVerticalScrollBarEnabled(false);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            LinearLayout col = new LinearLayout(app);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            col.setPadding(dp(app, 20), dp(app, 28), dp(app, 20), dp(app, 28));
            int sw = app.getResources().getDisplayMetrics().widthPixels;
            int w = Math.min(sw - dp(app, 40), dp(app, 420));
            holder = new FrameLayout(app);
            col.addView(holder, new LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT));
            sv.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            showAsk();

            int type = Build.VERSION.SDK_INT >= 26
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT);
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                    lp.setBlurBehindRadius(dp(app, 12));
                } catch (Throwable ignored) {
                }
            }
            boolean anim = Motion.enabled(app);
            if (anim) root.setAlpha(0f);
            wm.addView(root, lp);
            added = true;
            Sfx.play(app, Sfx.WARN);
            if (anim) {
                root.animate().alpha(1f).setDuration(400).setInterpolator(Motion.IOS).start();
                float d = app.getResources().getDisplayMetrics().density;
                holder.setAlpha(0f);
                holder.setTranslationY(40f * d);
                holder.setScaleX(0.92f);
                holder.setScaleY(0.92f);
                holder.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(120)
                        .setDuration(650).setInterpolator(Motion.IOS).start();
                if (parts != null && parts.tri != null) {
                    parts.tri.setAlpha(0f);
                    parts.tri.setScaleX(0.5f);
                    parts.tri.setScaleY(0.5f);
                    parts.tri.setRotation(-10f);
                    parts.tri.animate().alpha(1f).scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(270)
                            .setDuration(650).setInterpolator(new OvershootInterpolator(2f)).start();
                }
            }
            return true;
        } catch (Throwable t) {
            android.util.Log.e("GameBoost", "peringatan gagal", t);
            kill(false);
            return false;
        }
    }

    // ---------------------------------------------------------------- layar 1: kartu peringatan

    private void showAsk() {
        toneOn();
        try {
            parts = buildCard(app, level, playedMin, false);
        } finally {
            toneOff();
        }
        holder.removeAllViews();
        parts.card.setElevation(dp(app, 12));
        holder.addView(parts.card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        parts.brk.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startBreak(); }
        });
        parts.go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (real) noteSkip(app);
                if (lis != null) lis.onContinue();
                close();
            }
        });
        startGo();
    }

    private String goLabel(int left) {
        return "Lanjut main, ingatkan " + WaktuPrefs.repeat(app) + " mnt lagi" + (left > 0 ? " (" + left + ")" : "");
    }

    private void startGo() {
        float jd = WaktuPrefs.jeda(app) * (1f + 0.5f * (level - 1));
        if (jd <= 0f) {
            enableGo();
            return;
        }
        parts.go.setClickable(false);
        parts.go.setAlpha(0.75f);
        goLeft = (int) Math.ceil(jd);
        parts.goText.setText(goLabel(goLeft));
        goAnim = ObjectAnimator.ofFloat(parts.fill, "scaleX", 0f, 1f);
        goAnim.setDuration((long) (jd * 1000f));
        goAnim.setInterpolator(new LinearInterpolator());
        goAnim.start();
        h.postDelayed(goTick, 1000);
    }

    private final Runnable goTick = new Runnable() {
        @Override public void run() {
            goLeft--;
            if (goLeft <= 0) {
                enableGo();
            } else {
                parts.goText.setText(goLabel(goLeft));
                h.postDelayed(this, 1000);
            }
        }
    };

    private void enableGo() {
        if (goAnim != null) goAnim.cancel();
        goAnim = null;
        parts.fill.setScaleX(1f);
        parts.goText.setText(goLabel(0));
        parts.go.setAlpha(1f);
        parts.go.setClickable(true);
    }

    // ---------------------------------------------------------------- layar 2: istirahat

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(app);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        return c;
    }

    private void swap(View v) {
        holder.removeAllViews();
        holder.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (Motion.enabled(app)) {
            v.setAlpha(0f);
            v.setScaleX(0.94f);
            v.setScaleY(0.94f);
            v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(600).setInterpolator(Motion.IOS).start();
        }
    }

    private void startBreak() {
        h.removeCallbacks(goTick);
        if (goAnim != null) goAnim.cancel();
        goAnim = null;
        if (lis != null) lis.onBreakStart();
        Sfx.play(app, Sfx.REST, true);

        toneOn();
        LinearLayout c;
        try {
            c = column();
            FrameLayout rf = new FrameLayout(app);
            ring = new BreakRing(app);
            rf.addView(ring, new FrameLayout.LayoutParams(dp(app, 210), dp(app, 210)));
            View breath = new View(app);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            g.setGradientCenter(0.35f, 0.30f);
            g.setGradientRadius(dp(app, 113));
            g.setColors(new int[]{0xFF8FD0FF, 0xFF1E7CF2});
            breath.setBackground(g);
            if (Build.VERSION.SDK_INT >= 28) {
                breath.setElevation(dp(app, 22));
                breath.setOutlineSpotShadowColor(0xFF4FA3FF);
                breath.setOutlineAmbientShadowColor(0xFF4FA3FF);
            }
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(app, 118), dp(app, 118), Gravity.CENTER);
            rf.addView(breath, bl);
            brTime = Dz.t(app, "", 36, 0xFFFFFFFF, 800);
            brTime.setGravity(Gravity.CENTER);
            brTime.setShadowLayer(dp(app, 10), 0f, dp(app, 2), 0x99001E5A);
            brTime.setElevation(dp(app, 30));
            rf.addView(brTime, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(app, 210), dp(app, 210));
            rl.bottomMargin = dp(app, 18);
            c.addView(rf, rl);

            TextView t = Dz.t(app, "Istirahat dulu", 24, 0xFFFFFFFF, 800);
            t.setGravity(Gravity.CENTER);
            c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView p = Dz.t(app, "Tarik napas pelan saat lingkaran membesar, hembuskan saat mengecil.", 14,
                    0xFFC9DCFF, 400);
            p.setLineSpacing(0f, 1.4f);
            p.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(app, 280),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.topMargin = dp(app, 6);
            c.addView(p, pl);

            DzBtn skip = new DzBtn(app, DzBtn.GLASS, "Selesai lebih awal", 0);
            skip.setMinimumHeight(dp(app, 46));
            skip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finishBreak(); }
            });
            c.addView(skip, Dz.mw(app, 16));

            breath.setScaleX(0.72f);
            breath.setScaleY(0.72f);
            final View bv = breath;
            if (Motion.enabled(app)) {
                breathAnim = ValueAnimator.ofFloat(0.72f, 1.12f);
                breathAnim.setDuration(4000);
                breathAnim.setRepeatMode(ValueAnimator.REVERSE);
                breathAnim.setRepeatCount(ValueAnimator.INFINITE);
                breathAnim.setInterpolator(new AccelerateDecelerateInterpolator());
                breathAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(ValueAnimator a) {
                        float s = (Float) a.getAnimatedValue();
                        bv.setScaleX(s);
                        bv.setScaleY(s);
                    }
                });
                breathAnim.start();
            } else {
                breath.setScaleX(0.92f);
                breath.setScaleY(0.92f);
            }
        } finally {
            toneOff();
        }
        swap(c);

        breakTotal = Math.max(1, WaktuPrefs.brk(app)) * 60000L;
        breakEnd = SystemClock.elapsedRealtime() + breakTotal;
        breakDone = false;
        breakStep.run();
    }

    private final Runnable breakStep = new Runnable() {
        @Override public void run() {
            if (breakDone || closing) return;
            long left = breakEnd - SystemClock.elapsedRealtime();
            if (left <= 0) {
                finishBreak();
                return;
            }
            long s = (left + 999L) / 1000L;
            brTime.setText(String.format(Locale.US, "%d:%02d", s / 60, s % 60));
            ring.setFrac(left / (float) breakTotal);
            h.postDelayed(this, 250);
        }
    };

    // ---------------------------------------------------------------- layar 3: istirahat selesai

    private void finishBreak() {
        if (breakDone) return;
        breakDone = true;
        h.removeCallbacks(breakStep);
        if (breathAnim != null) breathAnim.cancel();
        breathAnim = null;
        if (lis != null) lis.onBreakFinished();

        toneOn();
        LinearLayout c;
        try {
            c = column();
            FrameLayout big = new FrameLayout(app);
            big.setBackground(Dz.solid(app, Dz.OK, 48));
            big.setElevation(dp(app, 8));
            ImageView ck = new ImageView(app);
            ck.setImageResource(R.drawable.dz_check);
            ck.setColorFilter(0xFFFFFFFF);
            big.addView(ck, new FrameLayout.LayoutParams(dp(app, 50), dp(app, 50), Gravity.CENTER));
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(app, 96), dp(app, 96));
            bl.bottomMargin = dp(app, 18);
            c.addView(big, bl);
            if (Motion.enabled(app)) {
                big.setScaleX(0.5f);
                big.setScaleY(0.5f);
                big.animate().scaleX(1f).scaleY(1f).setDuration(700).setInterpolator(new OvershootInterpolator(2f))
                        .start();
            }

            TextView t = Dz.t(app, "Istirahat selesai", 24, 0xFFFFFFFF, 800);
            t.setGravity(Gravity.CENTER);
            c.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView p = Dz.t(app, "Terima kasih sudah beristirahat. Kamu bisa lanjut main.", 14, 0xFFC9DCFF, 400);
            p.setLineSpacing(0f, 1.4f);
            p.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(app, 280),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.topMargin = dp(app, 6);
            c.addView(p, pl);

            DzBtn back = new DzBtn(app, DzBtn.PRIMARY, "Kembali main", 0);
            back.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (lis != null) lis.onBreakDone();
                    close();
                }
            });
            c.addView(back, Dz.mw(app, 20));
        } finally {
            toneOff();
        }
        swap(c);
    }

    // ---------------------------------------------------------------- tutup

    private void close() {
        if (closing) return;
        closing = true;
        stopTimers();
        if (!Motion.enabled(app) || root == null || !added) {
            kill(false);
            return;
        }
        holder.animate().alpha(0f).translationY(dp(app, 30)).scaleX(0.94f).scaleY(0.94f).setStartDelay(0)
                .setDuration(320).setInterpolator(Motion.IOS).start();
        root.animate().alpha(0f).setStartDelay(60).setDuration(320).withEndAction(new Runnable() {
            @Override public void run() { kill(false); }
        }).start();
    }

    private void stopTimers() {
        h.removeCallbacksAndMessages(null);
        if (goAnim != null) goAnim.cancel();
        goAnim = null;
        if (breathAnim != null) breathAnim.cancel();
        breathAnim = null;
    }

    private void kill(boolean notify) {
        stopTimers();
        closing = true;
        if (root != null) {
            root.animate().cancel();
            if (holder != null) holder.animate().cancel();
        }
        if (added) {
            added = false;
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        if (cur == this) cur = null;
        if (notify && !notified) {
            notified = true;
            if (lis != null) lis.onDismissed();
        }
    }
}
