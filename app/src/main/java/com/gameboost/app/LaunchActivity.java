package com.gameboost.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Layar masuk game (muncul saat "Main" ditekan), mengikuti prototipe: latar biru-putih (gelap: hitam kebiruan),
 * ikon game dengan cahaya yang berdenyut, nama game, dan kartu langkah yang tercentang satu per satu
 * sesuai langkah NYATA yang dikerjakan SessionRunner. Setelah siap, layar memudar membesar lalu game terbuka.
 * Ketuk layar untuk mempercepat.
 */
public class LaunchActivity extends Activity {

    static final String EXTRA_PKG = "pkg";
    /** Lama minimal satu langkah tampil berputar, supaya terlihat (prototipe: 450 ms). */
    private static final long MIN_STEP_MS = 450;
    private static final long TIMEOUT_MS = 15000;
    private static final int IDLE_INK = 0xFF8A96AC;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Row> rows = new HashMap<>();
    private volatile boolean fast = false;
    private boolean launched = false;
    private boolean createdDark;
    private long ramBefore = 0;
    private String pkg;

    private FrameLayout root;
    private FrameLayout layer;
    private View glow;
    private View iconView;
    private TextView sub;
    private LinearLayout card;
    private View hint;
    private ValueAnimator glowAnim;

    /** Satu baris langkah di kartu. */
    private static final class Row {
        LaunchStepView mark;
        TextView label, detail;
    }

    /** Latar prototipe: terang = gradasi #CFE3FF, #EAF1FB (55%), #F7F4FB; gelap = hitam. */
    private static final class LaunchBg extends Drawable {
        private final Paint p = new Paint();
        private final boolean dark;

        LaunchBg(boolean dark) {
            this.dark = dark;
        }

        @Override protected void onBoundsChange(Rect b) {
            if (dark) {
                p.setShader(null);
                p.setColor(0xFF000000);
            } else {
                p.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                        new int[]{0xFFCFE3FF, 0xFFEAF1FB, 0xFFF7F4FB}, new float[]{0f, 0.55f, 1f},
                        Shader.TileMode.CLAMP));
            }
        }

        @Override public void draw(Canvas c) {
            c.drawRect(getBounds(), p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createdDark = Tone.dark;
        pkg = getIntent().getStringExtra(EXTRA_PKG);
        if (pkg == null) {
            finish();
            return;
        }
        String missing = PermHelper.missing(this);
        if (missing != null) {
            Toast.makeText(this, "Atur dulu: " + missing, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, SettingsActivity.class));
            finish();
            return;
        }
        if (GameService.running) {                       // sudah aktif: langsung buka game saja
            GameLauncher.launch(this, pkg);
            finish();
            return;
        }

        ramBefore = GameBooster.availMbNow(this);
        buildUi();
        playIntro();
        Sfx.play(this, Sfx.BOOST);
        ui.postDelayed(new Runnable() {
            @Override public void run() { startWork(); }
        }, d(450));
        ui.postDelayed(new Runnable() {
            @Override public void run() { launchGame(); }
        }, TIMEOUT_MS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (root == null) return;
        Tone.sync(this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Selama persiapan berjalan, tombol kembali diabaikan supaya proses tidak setengah jalan.
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (glowAnim != null) glowAnim.cancel();
        super.onDestroy();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private long d(long ms) {
        return Motion.enabled(this) ? ms : 0;
    }

    // ---------------------------------------------------------------- tampilan

    private void buildUi() {
        final boolean dark = Tone.dark;
        root = new FrameLayout(this);
        root.setBackground(new LaunchBg(dark));
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { fast = true; }
        });

        layer = new FrameLayout(this);
        root.addView(layer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        // cahaya biru lembut di belakang ikon (300 dp, mulai 70 dp dari atas)
        glow = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(dp(140));
        g.setGradientCenter(0.5f, 0.5f);
        g.setColors(new int[]{0x571E7CF2, 0x001E7CF2});
        glow.setBackground(g);
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(dp(300), dp(300),
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        gl.topMargin = dp(70);
        layer.addView(glow, gl);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, dp(132), 0, 0);
        layer.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        String name;
        try {
            name = String.valueOf(getPackageManager().getApplicationLabel(
                    getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            name = pkg;
        }

        // ikon game 116 dp, sudut 30, bayangan biru
        iconView = Ui.appIcon(this, pkg, name, 116, 30);
        iconView.setElevation(dp(14));
        if (Build.VERSION.SDK_INT >= 28) {
            iconView.setOutlineSpotShadowColor(0x590A3CA0);
            iconView.setOutlineAmbientShadowColor(0x330A3CA0);
        }
        col.addView(iconView);

        TextView title = Dz.t(this, name, 25, Dz.ink(), 800);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(32), 0, dp(32), 0);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dp(26);
        col.addView(title, tl);

        sub = Dz.t(this, "Menyiapkan game…", 14, Dz.mut(), 600);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.topMargin = dp(4);
        col.addView(sub, sl);

        // kartu langkah: lebar 300 dp, jarak atas 34 dp
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Dz.card(this, 24));
        card.setPadding(dp(18), dp(8), dp(18), dp(8));
        int maxW = getResources().getDisplayMetrics().widthPixels - dp(32);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Math.min(dp(300), maxW),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cl.topMargin = dp(34);
        col.addView(card, cl);
        buildRows();

        TextView h = Dz.t(this, "Ketuk untuk lewati", 12, Dz.mut(), 600);
        hint = h;
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = dp(44);
        layer.addView(h, hl);

        setContentView(root);
        Ui.applyInsets(this, root);
    }

    /** Langkah yang tampil = langkah yang benar-benar dijalankan SessionRunner.run (urutan dan syarat sama). */
    private void buildRows() {
        List<String> keys = new ArrayList<>();
        boolean shz = ShizukuHelper.ready();
        if (Prefs.flag(this, "kill")) keys.add("kill");
        if (Prefs.flag(this, "perf") && shz) keys.add("perf");
        if (Prefs.flag(this, "netfocus") && shz) keys.add("net");
        if (Prefs.flag(this, "dnd") || Prefs.flag(this, "notif")) keys.add("quiet");
        if (keys.isEmpty()) {
            card.setVisibility(View.GONE);
            return;
        }
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(Dz.line());
                card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, dp(1))));
            }
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(13), 0, dp(13));

            LaunchStepView mark = new LaunchStepView(this);
            r.addView(mark, new LinearLayout.LayoutParams(dp(24), dp(24)));

            TextView label = Dz.t(this, labelFor(key), 14.5f, IDLE_INK, 600);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ll.leftMargin = dp(12);
            r.addView(label, ll);

            // hasil nyata langkah (mis. "12 dibekukan"), muncul setelah langkah selesai
            TextView detail = Dz.t(this, "", 12, Dz.mut(), 600);
            detail.setSingleLine(true);
            detail.setAlpha(0f);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dl.leftMargin = dp(8);
            r.addView(detail, dl);

            card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));

            Row row = new Row();
            row.mark = mark;
            row.label = label;
            row.detail = detail;
            rows.put(key, row);
        }
    }

    private String labelFor(String key) {
        switch (key) {
            case "kill":
                return freezing() ? "Bekukan aplikasi latar" : "Tutup aplikasi latar";
            case "perf": return "Nyalakan mode performa";
            case "net": return "Fokuskan jaringan ke game";
            default: return "Nyalakan mode hening";
        }
    }

    private boolean freezing() {
        return Prefs.flag(this, "freeze") && ShizukuHelper.ready();
    }

    private void fadeColor(final TextView tv, int from, int to) {
        if (!Motion.enabled(this)) {
            tv.setTextColor(to);
            return;
        }
        ValueAnimator a = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
        a.setDuration(400);
        a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(ValueAnimator va) {
                tv.setTextColor((Integer) va.getAnimatedValue());
            }
        });
        a.start();
    }

    // ---------------------------------------------------------------- masuk

    private void playIntro() {
        float k = getResources().getDisplayMetrics().density;
        // seluruh layar: memudar masuk dari skala 1,04 (500 ms)
        layer.setAlpha(0f);
        layer.setScaleX(1.04f);
        layer.setScaleY(1.04f);
        layer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(d(500))
                .setInterpolator(Motion.IOS).start();
        // ikon: dari skala 0,7 (700 ms, tunda 100 ms)
        iconView.setScaleX(0.7f);
        iconView.setScaleY(0.7f);
        iconView.animate().scaleX(1f).scaleY(1f).setStartDelay(d(100)).setDuration(d(700))
                .setInterpolator(Motion.IOS).start();
        // kartu langkah: naik 18 dp (600 ms, tunda 250 ms)
        card.setAlpha(0f);
        card.setTranslationY(18 * k);
        card.animate().alpha(1f).translationY(0f).setStartDelay(d(250)).setDuration(d(600))
                .setInterpolator(Motion.IOS).start();

        if (Motion.enabled(this)) {
            // cahaya berdenyut: skala 0,9 ke 1,08 dan kecerahan 0,7 ke 1 (2,4 detik, bolak-balik)
            glowAnim = ValueAnimator.ofFloat(0f, 1f);
            glowAnim.setDuration(2400);
            glowAnim.setRepeatCount(ValueAnimator.INFINITE);
            glowAnim.setRepeatMode(ValueAnimator.REVERSE);
            glowAnim.setInterpolator(new AccelerateDecelerateInterpolator());
            glowAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) {
                    float f = (Float) a.getAnimatedValue();
                    glow.setAlpha(0.7f + 0.3f * f);
                    float s = 0.9f + 0.18f * f;
                    glow.setScaleX(s);
                    glow.setScaleY(s);
                }
            });
            glowAnim.start();
        }
    }

    // ---------------------------------------------------------------- pekerjaan nyata

    /** Jeda langkah supaya putarannya terlihat; berhenti lebih awal bila layar diketuk. */
    private void stepPause(long ms) {
        long end = SessionRunner.now() + ms;
        while (!fast) {
            long left = end - SessionRunner.now();
            if (left <= 0) break;
            SessionRunner.sleepQuiet(Math.min(40, left));
        }
    }

    private void startWork() {
        if (launched || isFinishing()) return;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    SessionRunner.run(app, pkg, new SessionRunner.Listener() {
                        private long beganAt = 0;

                        @Override public void begin(final String key) {
                            beganAt = SessionRunner.now();
                            ui.post(new Runnable() {
                                @Override public void run() { beginRow(key); }
                            });
                        }

                        @Override public void done(final String key, final String detail) {
                            stepPause(MIN_STEP_MS - (SessionRunner.now() - beganAt));
                            ui.post(new Runnable() {
                                @Override public void run() {
                                    finishRow(key, detail);
                                    if ("kill".equals(key)) onKillDone();
                                }
                            });
                        }
                    }, true);
                } catch (Throwable ignored) {
                    // Jika persiapan gagal, game tetap dibuka.
                }
                ui.post(new Runnable() {
                    @Override public void run() { finishUp(); }
                });
            }
        }).start();
    }

    private void beginRow(String key) {
        Row r = rows.get(key);
        if (r == null) return;
        r.mark.setState(LaunchStepView.RUN);
        fadeColor(r.label, IDLE_INK, Dz.ink());
    }

    private void finishRow(String key, String detail) {
        Row r = rows.get(key);
        if (r == null) return;
        if (r.mark.state() == LaunchStepView.IDLE) r.label.setTextColor(Dz.ink());
        r.mark.setState(LaunchStepView.OK);
        r.detail.setText(detail);
        r.detail.setTranslationX(dp(8));
        r.detail.animate().alpha(1f).translationX(0f).setDuration(d(300)).setInterpolator(Motion.IOS).start();
        root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    /** Aplikasi latar selesai ditangani: tulis RAM yang bebas di bawah nama game. */
    private void onKillDone() {
        long gained = GameBooster.lastAfterMb - ramBefore;
        if (gained > 0 && !launched) {
            sub.setText("RAM bebas +" + (gained >= 1000
                    ? String.format(java.util.Locale.US, "%.1f GB", gained / 1024f) : gained + " MB"));
        }
    }

    private void finishUp() {
        if (launched) return;
        sub.setText("Siap main!");
        Sfx.play(this, Sfx.READY);
        fadeColor(sub, sub.getCurrentTextColor(), Dz.OK);
        // ikon berdenyut sekali: 1 ke 1,08 ke 1 (600 ms)
        iconView.animate().scaleX(1.08f).scaleY(1.08f).setStartDelay(0).setDuration(d(300))
                .setInterpolator(Motion.IOS).withEndAction(new Runnable() {
            @Override public void run() {
                if (iconView != null) iconView.animate().scaleX(1f).scaleY(1f).setDuration(d(300))
                        .setInterpolator(new OvershootInterpolator(1.6f)).start();
            }
        }).start();
        root.performHapticFeedback(Build.VERSION.SDK_INT >= 30
                ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
        ui.postDelayed(new Runnable() {
            @Override public void run() { launchGame(); }
        }, fast ? 80 : 800);
    }

    /** Layar memudar sambil membesar 1,08 kali (450 ms) seperti prototipe, lalu game terbuka. */
    private void launchGame() {
        if (launched) return;
        launched = true;
        if (glowAnim != null) glowAnim.cancel();
        if (layer != null) {
            layer.animate().alpha(0f).scaleX(1.08f).scaleY(1.08f).setStartDelay(0).setDuration(d(450))
                    .setInterpolator(Motion.IOS).start();
        }
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (!GameLauncher.launch(LaunchActivity.this, pkg)) {
                    Toast.makeText(LaunchActivity.this, "Game tidak bisa dibuka", Toast.LENGTH_LONG).show();
                }
            }
        }, 150);
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                finish();
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
            }
        }, 450);
    }
}
