package com.gameboost.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Layar perayaan streak: petir tebal jatuh dan memantul, kilatan cahaya, serpihan, angka naik, judul, lalu tombol
 * Bagikan dan Lanjut. Muncul di tiap kelipatan 3 hari. Tidak ada lingkaran: hanya petir.
 */
final class StreakCelebration {

    private static final Interpolator OUT_CUBIC = new PathInterpolator(0.2f, 0.9f, 0.2f, 1f);

    private final Activity a;
    private final int days;
    private final Runnable onShare;
    private Runnable onClose;
    private Dialog dialog;
    private StreakFx fx;
    private ValueAnimator counter;
    private boolean closed;

    private StreakCelebration(Activity a, int days, Runnable onShare) {
        this.a = a;
        this.days = days;
        this.onShare = onShare;
    }

    /** Tampilkan perayaan. onClose dijalankan saat layar tertutup. Mengembalikan null bila tidak bisa ditampilkan. */
    static StreakCelebration show(Activity a, int days, Runnable onShare, Runnable onClose) {
        if (a == null || a.isFinishing() || a.isDestroyed() || days < 1) return null;
        StreakCelebration c = new StreakCelebration(a, days, onShare);
        c.onClose = onClose;
        c.open();
        return c;
    }

    void dismissNow() {
        safeDismiss();
    }

    private int dp(float v) {
        return Dz.dp(a, v);
    }

    private static void fade(View v, long delay, long dur, float to, boolean still) {
        if (still) {
            v.setAlpha(to);
            return;
        }
        v.animate().alpha(to).setStartDelay(delay).setDuration(dur).start();
    }

    private void open() {
        final boolean still = !Motion.enabled(a);
        final int tier = StreakStyle.tierOf(days);
        final StreakStyle.Pal pal = StreakStyle.pal(tier);

        dialog = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xDB040A18);                 // rgba(4,10,24,.86)
        root.setAlpha(still ? 1f : 0f);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(dp(24), dp(24), dp(24), dp(24));

        View hero = new View(a);
        col.addView(hero, new LinearLayout.LayoutParams(dp(190), dp(230)));

        fx = new StreakFx(a, pal, tier, hero, still);
        root.addView(fx, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // angka besar bergradasi putih ke warna utama tingkat
        final TextView num = Dz.t(a, still ? String.valueOf(days) : "0", 76, 0xFFFFFFFF, 900);
        num.setIncludeFontPadding(false);
        num.setLetterSpacing(-0.04f);
        num.setGravity(Gravity.CENTER);
        num.setSingleLine(true);
        float ts = num.getTextSize();
        num.getPaint().setShader(new LinearGradient(0, 0, 0, ts, 0xFFFFFFFF, pal.g1, Shader.TileMode.CLAMP));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = dp(4);
        col.addView(num, nl);

        TextView ttl = Dz.t(a, StreakStyle.title(tier, days), 22, 0xFFFFFFFF, 800);
        ttl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dp(6);
        col.addView(ttl, tl);

        TextView dsc = Dz.t(a, days + " hari berturut-turut main. Main lagi besok supaya streak tidak putus.", 14,
                0xFFC9D6EE, 400);
        dsc.setGravity(Gravity.CENTER);
        dsc.setLineSpacing(0f, 1.2f);
        dsc.setMaxWidth(dp(260));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = dp(6);
        col.addView(dsc, dl);

        LinearLayout acts = new LinearLayout(a);
        acts.setOrientation(LinearLayout.VERTICAL);
        DzBtn share = new DzBtn(a, DzBtn.GLASS, "Bagikan", R.drawable.dz_share);
        share.setMinimumHeight(dp(46));
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(0x24FFFFFF);
        gb.setCornerRadius(dp(14));
        gb.setStroke(Math.max(1, dp(1)), 0x38FFFFFF);
        share.setBackground(gb);
        share.setOnClickListener(v -> {
            if (onShare != null) onShare.run();
        });
        acts.addView(share, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        DzBtn go = new DzBtn(a, DzBtn.PRIMARY, "Lanjut", 0);
        go.setMinimumHeight(dp(46));
        go.setOnClickListener(v -> close());
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gl.topMargin = dp(10);
        acts.addView(go, gl);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(dp(220), ViewGroup.LayoutParams.WRAP_CONTENT);
        al.topMargin = dp(24);
        col.addView(acts, al);

        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        if (!still) {
            num.setAlpha(0f);
            num.setTranslationY(dp(20));
            ttl.setAlpha(0f);
            dsc.setAlpha(0f);
            acts.setAlpha(0f);
        }

        dialog.setContentView(root);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d -> release());
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setWindowAnimations(0);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    w.setBackgroundBlurRadius(dp(8));
                } catch (Throwable ignored) {
                }
            }
        }
        dialog.show();
        fx.start();

        if (still) {
            ttl.setAlpha(1f);
            dsc.setAlpha(0.9f);
            acts.setAlpha(1f);
            return;
        }
        // garis waktu (sama dengan prototipe): latar 0,35 dtk; angka 0,5 dtk; judul 0,8; keterangan 1,0; tombol 1,3
        root.animate().alpha(1f).setDuration(350).start();
        num.animate().alpha(1f).translationY(0f).setStartDelay(500).setDuration(600).setInterpolator(OUT_CUBIC).start();
        fade(ttl, 800, 500, 1f, false);
        fade(dsc, 1000, 500, 0.9f, false);
        fade(acts, 1300, 500, 1f, false);
        counter = ValueAnimator.ofFloat(0f, 1f);
        counter.setStartDelay(500);
        counter.setDuration(900);
        counter.setInterpolator(new PathInterpolator(0.215f, 0.61f, 0.355f, 1f));       // easeOutCubic
        counter.addUpdateListener(an -> num.setText(String.valueOf(Math.round(days * (float) an.getAnimatedValue()))));
        counter.start();
        root.postDelayed(() -> Sfx.play(a, Sfx.READY, false), 250);
    }

    private void close() {
        if (closed) return;
        closed = true;
        if (dialog == null) return;
        View v = dialog.getWindow() == null ? null : dialog.getWindow().getDecorView();
        if (v == null || !Motion.enabled(a) || a.isFinishing() || a.isDestroyed()) {
            safeDismiss();
            return;
        }
        v.animate().alpha(0f).setDuration(250).withEndAction(this::safeDismiss).start();
    }

    private void safeDismiss() {
        try {
            if (dialog != null) dialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    private void release() {
        closed = true;
        if (counter != null) counter.cancel();
        if (fx != null) fx.stop();
        if (onClose != null) {
            Runnable r = onClose;
            onClose = null;
            r.run();
        }
    }
}
