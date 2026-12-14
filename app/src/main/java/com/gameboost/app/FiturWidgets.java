package com.gameboost.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Komponen kecil halaman Fitur: kartu panggung, baris aplikasi latar, kapsul yang membungkus, dan pemilih paket. */
final class FiturWidgets {

    private FiturWidgets() {}

    private static int mix(int a, int b, float t) {
        int aa = (a >>> 24), ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = (b >>> 24), br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    // ---------------------------------------------------------------- kartu panggung

    /** Kartu dengan cahaya biru lembut di tengah (radial) di belakang isinya. */
    static final class StageCard extends FrameLayout {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF r = new RectF();
        private final float rad;

        StageCard(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
            setBackground(Dz.card(c, 18));
            rad = Dz.dp(c, 18);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            float cx = w * 0.5f, cy = h * 0.4f;
            float far = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy));
            p.setShader(new RadialGradient(cx, cy, Math.max(1f, far * 0.62f), 0x241E7CF2, 0x001E7CF2,
                    Shader.TileMode.CLAMP));
            r.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            c.save();
            c.clipPath(clip);
            c.drawRect(r, p);
            c.restore();
        }
    }

    // ---------------------------------------------------------------- kapsul yang membungkus

    /** Tata letak sederhana: anak disusun ke kanan lalu turun ke baris berikutnya. */
    static final class Flow extends ViewGroup {
        private final int gapX, gapY;

        Flow(Context c, float gapDp) {
            super(c);
            gapX = Dz.dp(c, gapDp);
            gapY = Dz.dp(c, gapDp);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > maxW) {
                    x = 0;
                    y += rowH + gapY;
                    rowH = 0;
                }
                x += w + gapX;
                rowH = Math.max(rowH, h);
            }
            setMeasuredDimension(MeasureSpec.getSize(wSpec), y + rowH + getPaddingTop() + getPaddingBottom());
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxW = r - l - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
                if (x > 0 && x + w > maxW) {
                    x = 0;
                    y += rowH + gapY;
                    rowH = 0;
                }
                int left = getPaddingLeft() + x, top = getPaddingTop() + y;
                v.layout(left, top, left + w, top + h);
                x += w + gapX;
                rowH = Math.max(rowH, h);
            }
        }
    }

    /** Kapsul info kecil (Ping, Hz, Resolusi): terang saat fiturnya menyala, redup saat mati. */
    static TextView chip(Context c, CharSequence s) {
        TextView v = Dz.t(c, s, 10.5f, Dz.chipInk(), 800);
        v.setPadding(Dz.dp(c, 8), Dz.dp(c, 4), Dz.dp(c, 8), Dz.dp(c, 4));
        v.setSingleLine(true);
        v.setBackground(Dz.solid(c, Dz.chip(), 99));
        return v;
    }

    static void setChip(TextView v, CharSequence s, boolean on) {
        Context c = v.getContext();
        v.setText(s);
        v.setTextColor(on ? Dz.chipInk() : Dz.mut());
        v.setBackground(Dz.solid(c, on ? Dz.chip() : Dz.track(), 99));
        float to = on ? 1f : 0.4f;
        if (Math.abs(v.getAlpha() - to) > 0.01f && v.isAttachedToWindow() && Motion.enabled(c)) {
            v.animate().alpha(to).setDuration(500).setInterpolator(Motion.IOS).start();
        } else {
            v.animate().cancel();
            v.setAlpha(to);
        }
    }

    // ---------------------------------------------------------------- baris aplikasi latar

    /** Satu aplikasi di "Di latar belakang": ikon, nama, dan status jalan/beku yang memudar halus. */
    static final class AppRow extends LinearLayout {
        private final GradientDrawable bg;
        private final ImageView icon;
        private final TextView name, status;
        private float t = -1f;       // 0 = jalan, 1 = beku
        private ValueAnimator anim;
        private final int normalBg, frozenBg;

        AppRow(Context c, String label, Drawable ic) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Dz.dp(c, 8), Dz.dp(c, 5), Dz.dp(c, 8), Dz.dp(c, 5));
            normalBg = Dz.cardSolid();
            frozenBg = 0x2E78B4FF;
            bg = new GradientDrawable();
            bg.setCornerRadius(Dz.dp(c, 11));
            bg.setStroke(Math.max(1, Dz.dp(c, 1)), Dz.line());
            setBackground(bg);
            icon = new ImageView(c);
            icon.setImageDrawable(ic);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            final float rad = Dz.dp(c, 5);
            icon.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rad);
                }
            });
            icon.setClipToOutline(true);
            addView(icon, new LayoutParams(Dz.dp(c, 16), Dz.dp(c, 16)));
            name = Dz.t(c, label, 11.5f, Dz.ink(), 700);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LayoutParams nl = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nl.setMarginStart(Dz.dp(c, 7));
            addView(name, nl);
            status = Dz.t(c, "jalan", 9.5f, Dz.OK, 800);
            LayoutParams sl = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sl.setMarginStart(Dz.dp(c, 6));
            addView(status, sl);
            paint(0f);
        }

        void setFrozen(boolean frozen, boolean animate) {
            float to = frozen ? 1f : 0f;
            if (anim != null) anim.cancel();
            if (t < 0f || !animate || !isAttachedToWindow() || !Motion.enabled(getContext())) {
                paint(to);
                return;
            }
            if (Math.abs(t - to) < 0.001f) return;
            anim = ValueAnimator.ofFloat(t, to);
            anim.setDuration(600);
            anim.setInterpolator(Motion.IOS);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    paint((Float) va.getAnimatedValue());
                }
            });
            anim.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            super.onDetachedFromWindow();
        }

        private void paint(float k) {
            t = k;
            bg.setColor(mix(normalBg, frozenBg, k));
            name.setTextColor(mix(Dz.ink(), Dz.mut(), k));
            status.setText(k >= 0.5f ? "beku" : "jalan");
            status.setTextColor(mix(Dz.OK, 0xFF4C8DE0, k));
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(1f - k);
            icon.setColorFilter(new ColorMatrixColorFilter(cm));
            icon.setImageAlpha(Math.round(255f * (1f - 0.5f * k)));
        }
    }

    // ---------------------------------------------------------------- pemilih paket

    /** Hemat / Seimbang / Maksimal dengan kenop putih yang bergeser. index -1 = tidak ada yang cocok (Kustom). */
    static final class PresetBar extends FrameLayout {

        interface OnPick {
            void pick(int index);
        }

        private final View knob;
        private final TextView[] btn;
        private int sel = -1;
        private boolean placed;

        PresetBar(Context c, String[] names, final OnPick cb) {
            super(c);
            setBackground(Dz.solid(c, Dz.track(), 14));
            knob = new View(c);
            knob.setBackground(Dz.solid(c, Dz.cardSolid(), 11));
            knob.setElevation(Dz.dp(c, 2));
            knob.setAlpha(0f);
            addView(knob, new FrameLayout.LayoutParams(Dz.dp(c, 60), Dz.dp(c, 36)));
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(Dz.dp(c, 4), Dz.dp(c, 4), Dz.dp(c, 4), Dz.dp(c, 4));
            btn = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final int idx = i;
                TextView b = Dz.t(c, names[i], 13, Dz.mut(), 700);
                b.setGravity(Gravity.CENTER);
                b.setClickable(true);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (cb != null) cb.pick(idx);
                    }
                });
                Motion.press(b);
                row.addView(b, new LinearLayout.LayoutParams(0, Dz.dp(c, 36), 1f));
                btn[i] = b;
            }
            addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void select(int i, boolean animate) {
            sel = i;
            for (int k = 0; k < btn.length; k++) btn[k].setTextColor(k == sel ? Dz.PRI : Dz.mut());
            place(animate);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (changed) place(false);
        }

        private void place(boolean animate) {
            int w = getWidth();
            if (w <= 0) return;
            Context c = getContext();
            int pad = Dz.dp(c, 4);
            int bw = (w - 2 * pad) / btn.length;
            ViewGroup.LayoutParams lp = knob.getLayoutParams();
            if (lp.width != bw) {
                lp.width = bw;
                knob.setLayoutParams(lp);
            }
            knob.setTranslationY(pad);
            float tx = sel >= 0 ? pad + sel * bw : knob.getTranslationX();
            if (sel < 0 && !placed) tx = pad;
            float a = sel >= 0 ? 1f : 0f;
            if (animate && placed && Motion.enabled(c)) {
                knob.animate().translationX(tx).alpha(a).setDuration(500).setInterpolator(Motion.IOS).start();
            } else {
                knob.animate().cancel();
                knob.setTranslationX(tx);
                knob.setAlpha(a);
            }
            placed = true;
        }
    }
}
