package com.gameboost.app;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Lembar bawah (bottom sheet) dan dialog tengah bergaya desain baru.
 * Pakai {@link #bottom(Activity)} lalu isi {@link #box()} dan panggil {@link #show()}.
 */
final class DzSheet {

    private final Activity act;
    private final Dialog dialog;
    private final LinearLayout box;
    private final boolean center;
    private boolean closing;
    private Runnable onClose;

    private DzSheet(Activity a, boolean center) {
        this.act = a;
        this.center = center;
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        if (center) {
            box.setBackground(Dz.solid(a, Tone.dark ? 0xFF1B2D57 : 0xFFFFFFFF, 24));
            box.setPadding(Dz.dp(a, 22), Dz.dp(a, 24), Dz.dp(a, 22), Dz.dp(a, 12));
        } else {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Dz.cardSolid());
            float r = Dz.dp(a, 26);
            g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            box.setBackground(g);
            box.setPadding(Dz.dp(a, 20), Dz.dp(a, 10), Dz.dp(a, 20), Dz.dp(a, 30));
            View grab = new View(a);
            grab.setBackground(Dz.solid(a, 0xFFC5D0E2, 3));
            LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Dz.dp(a, 38), Dz.dp(a, 4));
            gl.gravity = Gravity.CENTER_HORIZONTAL;
            gl.bottomMargin = Dz.dp(a, 16);
            box.addView(grab, gl);
        }
    }

    /** Lembar dari bawah dengan pegangan kecil di atasnya. */
    static DzSheet bottom(Activity a) {
        return new DzSheet(a, false);
    }

    /** Dialog di tengah layar. */
    static DzSheet center(Activity a) {
        return new DzSheet(a, true);
    }

    LinearLayout box() {
        return box;
    }

    DzSheet onClose(Runnable r) {
        onClose = r;
        return this;
    }

    void show() {
        if (act.isFinishing() || act.isDestroyed()) return;
        Window w = dialog.getWindow();
        dialog.setContentView(box);
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(center ? 0.5f : 0.42f);
            w.setWindowAnimations(0);
            if (center) {
                w.setGravity(Gravity.CENTER);
                w.setLayout(act.getResources().getDisplayMetrics().widthPixels - Dz.dp(act, 56),
                        ViewGroup.LayoutParams.WRAP_CONTENT);
            } else {
                w.setGravity(Gravity.BOTTOM);
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            if (onClose != null) {
                Runnable r = onClose;
                onClose = null;
                r.run();
            }
        });
        dialog.show();
        if (!Motion.enabled(act)) return;
        if (center) {
            box.setAlpha(0f);
            box.setScaleX(0.92f);
            box.setScaleY(0.92f);
            box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Motion.IOS).start();
        } else {
            box.setTranslationY(Dz.dp(act, 420));
            box.animate().translationY(0f).setDuration(420).setInterpolator(Motion.IOS).start();
        }
    }

    /** Tutup dengan gerak singkat; aman dipanggil dua kali. */
    void dismiss() {
        if (closing) return;
        closing = true;
        if (act.isFinishing() || act.isDestroyed() || !dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (Exception ignored) {
            }
            return;
        }
        if (!Motion.enabled(act)) {
            dialog.dismiss();
            return;
        }
        if (center) {
            box.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(180).withEndAction(this::safeDismiss).start();
        } else {
            box.animate().translationY(Dz.dp(act, 420)).setDuration(260).setInterpolator(Motion.IOS)
                    .withEndAction(this::safeDismiss).start();
        }
    }

    private void safeDismiss() {
        try {
            dialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    boolean isShowing() {
        return dialog.isShowing();
    }

    // ---------------------------------------------------------------- isi siap pakai

    interface Yes {
        void run();
    }

    /**
     * Dialog konfirmasi (hapus sesi, dll.). danger = tombol merah. no boleh null (hanya satu tombol).
     */
    static void confirm(Activity a, int iconRes, int iconColor, String title, String body, String yes, String no,
                        boolean danger, final Yes onYes) {
        final DzSheet s = center(a);
        LinearLayout b = s.box();
        if (iconRes != 0) {
            FrameLayout tile = Dz.iconTile(a, iconRes, iconColor, true, 44, 14);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Dz.dp(a, 44), Dz.dp(a, 44));
            tl.gravity = Gravity.CENTER_HORIZONTAL;
            tl.bottomMargin = Dz.dp(a, 14);
            b.addView(tile, tl);
        }
        TextView t = Dz.t(a, title, 19, Dz.ink(), 700);
        t.setGravity(Gravity.CENTER);
        b.addView(t, Dz.mw(a, 0));
        if (body != null) {
            TextView m = Dz.body(a, body, 14, Dz.mut());
            m.setGravity(Gravity.CENTER);
            b.addView(m, Dz.mw(a, 10));
        }
        DzBtn y = new DzBtn(a, danger ? DzBtn.DANGER : DzBtn.PRIMARY, yes, 0);
        y.setOnClickListener(v -> {
            s.dismiss();
            if (onYes != null) onYes.run();
        });
        b.addView(y, Dz.mw(a, 18));
        if (no != null) {
            DzBtn n = new DzBtn(a, DzBtn.GHOST, no, 0);
            n.setOnClickListener(v -> s.dismiss());
            b.addView(n, Dz.mw(a, 4));
        }
        s.show();
    }

    /** Kepala lembar: kotak ikon besar, judul, dan keterangan. */
    static void head(Activity a, LinearLayout b, int iconRes, int color, String title, String desc) {
        FrameLayout tile = Dz.iconTile(a, iconRes, color, true, 52, 15);
        b.addView(tile, new LinearLayout.LayoutParams(Dz.dp(a, 52), Dz.dp(a, 52)));
        TextView t = Dz.t(a, title, 19, Dz.ink(), 700);
        b.addView(t, Dz.mw(a, 14));
        if (desc != null && !desc.isEmpty()) {
            TextView d = Dz.body(a, desc, 14, Dz.mut());
            b.addView(d, Dz.mw(a, 6));
        }
    }

    /** Daftar langkah bernomor di dalam kotak abu muda (cara memberi izin). */
    static View steps(Activity a, String[] items) {
        LinearLayout how = new LinearLayout(a);
        how.setOrientation(LinearLayout.VERTICAL);
        how.setBackground(Dz.solid(a, Dz.track(), 14));
        how.setPadding(0, Dz.dp(a, 4), 0, Dz.dp(a, 4));
        for (int i = 0; i < items.length; i++) {
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Dz.dp(a, 14), Dz.dp(a, 10), Dz.dp(a, 14), Dz.dp(a, 10));
            TextView n = Dz.t(a, String.valueOf(i + 1), 12, 0xFFFFFFFF, 700);
            n.setGravity(Gravity.CENTER);
            n.setBackground(Dz.solid(a, Dz.PRI, 11));
            row.addView(n, new LinearLayout.LayoutParams(Dz.dp(a, 22), Dz.dp(a, 22)));
            TextView t = Dz.t(a, items[i], 13.5f, Dz.ink(), 600);
            t.setPadding(Dz.dp(a, 12), 0, 0, 0);
            row.addView(t);
            if (i > 0) how.addView(Dz.divider(a, 0), Dz.dividerLp(a, 0));
            how.addView(row);
        }
        return how;
    }
}
