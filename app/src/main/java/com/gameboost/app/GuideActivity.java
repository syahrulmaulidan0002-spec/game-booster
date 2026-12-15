package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Panduan Shizuku (halaman dalam): enam langkah bernomor yang dipantau terus-menerus (tiap detik).
 * Langkah beres bertanda centang hijau, langkah berikutnya bernomor biru dengan tombol aksinya,
 * sisanya redup. Ringkasan di atas: segitiga kuning bila belum siap, centang hijau bila siap.
 */
public class GuideActivity extends Activity {

    private interface Check { boolean ok(); }

    private static final int REQ_SHIZUKU = 100;
    private static final int POLL_MS = 1000;
    private static final int LOCK_RING = 0xFFB7C3D8;

    private static final class Step {
        final String title, desc, okDesc, action;
        final Runnable run;
        final Check check;
        LinearLayout root;
        View divider;
        FrameLayout circle;
        TextView num, tTitle, tDesc, btn;
        ImageView chk;
        LinearLayout tx;
        boolean ok;
        int state = -1;     // 0 = berikutnya, 1 = terkunci (menunggu), 2 = beres
        int btnStyle = -1;  // 0 = utama, 1 = ghost

        Step(String title, String desc, String okDesc, String action, Runnable run, Check check) {
            this.title = title;
            this.desc = desc;
            this.okDesc = okDesc;
            this.action = action;
            this.run = run;
            this.check = check;
        }
    }

    private final Step[] steps = new Step[6];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean testBusy = new AtomicBoolean(false);
    private volatile boolean testOk = false;
    private int ticks = 0;
    private boolean createdDark;
    private boolean firstPaint = true;

    private LinearLayout sumCard;
    private String sumKey = "";

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            runTestIfNeeded();
            refresh();
            handler.postDelayed(this, POLL_MS);
        }
    };

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---------------------------------------------------------------- siklus hidup

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        createdDark = Tone.dark;
        Dz.Page pg = Dz.page(this, -1);
        build(pg.content);
        pg.root.addView(SetelanKit.tabBarSet(this));
        setContentView(pg.root);
        refresh();
        firstPaint = false;
        Motion.stagger(pg.content, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();
            return;
        }
        ticks = 0;
        handler.removeCallbacks(poll);
        handler.post(poll);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
        super.onPause();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    // ---------------------------------------------------------------- susunan

    private void define() {
        steps[0] = new Step("Shizuku terpasang", "Pasang dari Play Store.", null, "Pasang",
                new Runnable() { @Override public void run() { openPlayStore(); } },
                new Check() { @Override public boolean ok() { return ShizukuHelper.installed(GuideActivity.this); } });

        steps[1] = new Step("Opsi pengembang", "Ketuk \"Nomor build\" 7 kali.\nHyperOS: \"Versi OS\" 7 kali.", null,
                "Buka", new Runnable() {
                    @Override public void run() { open(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)); }
                },
                new Check() {
                    @Override public boolean ok() {
                        return ShizukuHelper.running() || Settings.Global.getInt(getContentResolver(),
                                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1;
                    }
                });

        steps[2] = new Step("Debugging nirkabel", "Nyalakan di Opsi pengembang. Wi-Fi harus tersambung.", null,
                "Buka", new Runnable() {
                    @Override public void run() { open(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)); }
                },
                new Check() {
                    @Override public boolean ok() {
                        return ShizukuHelper.running()
                                || Settings.Global.getInt(getContentResolver(), "adb_wifi_enabled", 0) == 1;
                    }
                });

        steps[3] = new Step("Shizuku menyala",
                "Buka Shizuku, lalu:\n• Tanpa root: Pairing → Start\n• Root: Start (root)", null,
                "Buka Shizuku", new Runnable() { @Override public void run() { openShizuku(); } },
                new Check() { @Override public boolean ok() { return ShizukuHelper.running(); } });

        steps[4] = new Step("Izin GameBoost", "Ketuk Beri izin, pilih \"Izinkan selalu\".", null, "Beri izin",
                new Runnable() {
                    @Override public void run() {
                        if (!ShizukuHelper.running()) {
                            Dz.toast(GuideActivity.this, "Nyalakan Shizuku dulu", 2);
                        } else {
                            ShizukuHelper.requestPermission(REQ_SHIZUKU);
                        }
                    }
                },
                new Check() { @Override public boolean ok() { return ShizukuHelper.granted(); } });

        steps[5] = new Step("Bisa membekukan aplikasi", "Perintah belum bisa dijalankan.",
                "Perintah berhasil dijalankan", "Tes",
                new Runnable() {
                    @Override public void run() {
                        if (!ShizukuHelper.granted()) {
                            Dz.toast(GuideActivity.this, "Beri izin GameBoost di langkah 5 dulu", 2);
                        } else {
                            ticks = 0;
                            runTestIfNeeded();
                            Dz.toast(GuideActivity.this, "Menguji perintah...", 0);
                        }
                    }
                },
                new Check() { @Override public boolean ok() { return testOk; } });
    }

    private void build(LinearLayout c) {
        c.addView(Dz.backHeader(this, "Panduan Shizuku", "Supaya aplikasi latar bisa dibekukan", null));

        sumCard = SetelanKit.plainCard(this);
        c.addView(sumCard, Dz.mw(this, 0));

        define();
        LinearLayout card = SetelanKit.card(this);
        for (int i = 0; i < steps.length; i++) buildStep(card, steps[i], i);
        c.addView(card, Dz.mw(this, 12));

        TextView note = Dz.t(this, "Tanpa root. Shizuku dijalankan lewat debugging nirkabel, jadi Wi-Fi harus "
                + "tersambung saat menyalakannya.", 11.5f, Dz.mut(), 400);
        note.setLineSpacing(0f, 1.38f);
        LinearLayout.LayoutParams nl = Dz.mw(this, 14);
        nl.setMargins(dp(6), dp(14), dp(6), 0);
        c.addView(note, nl);
    }

    private void buildStep(LinearLayout card, final Step s, int index) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        // lingkaran bernomor / centang
        FrameLayout circle = new FrameLayout(this);
        TextView num = Dz.t(this, String.valueOf(index + 1), 12, Dz.mut(), 700);
        num.setGravity(Gravity.CENTER);
        circle.addView(num, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView chk = new ImageView(this);
        chk.setImageResource(R.drawable.dz_check);
        chk.setColorFilter(0xFFFFFFFF);
        chk.setVisibility(View.GONE);
        circle.addView(chk, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(dp(26), dp(26));
        cl.gravity = Gravity.TOP;
        cl.topMargin = dp(1);
        cl.setMarginEnd(dp(12));
        row.addView(circle, cl);

        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView title = Dz.t(this, s.title, 14.5f, Dz.ink(), 600);
        tx.addView(title);
        TextView desc = Dz.t(this, s.desc, 12.5f, Dz.mut(), 400);
        desc.setLineSpacing(0f, 1.3f);
        desc.setPadding(0, dp(3), 0, 0);
        tx.addView(desc);
        row.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (s.action != null) {
            TextView b = SetelanKit.pill(this, s.action, false);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { s.run.run(); }
            });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.setMarginStart(dp(12));
            bl.gravity = Gravity.CENTER_VERTICAL;
            row.addView(b, bl);
            s.btn = b;
            b.setVisibility(View.GONE);
        }

        s.root = row;
        s.circle = circle;
        s.num = num;
        s.chk = chk;
        s.tTitle = title;
        s.tDesc = desc;
        s.tx = tx;
        if (card.getChildCount() > 0) {
            s.divider = Dz.divider(this, 0);
            card.addView(s.divider, Dz.dividerLp(this, 0));
        }
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // ---------------------------------------------------------------- pemantauan

    /** Uji nyata: jalankan perintah "id" lewat Shizuku di thread terpisah. */
    private void runTestIfNeeded() {
        ticks++;
        if (!ShizukuHelper.granted()) {
            testOk = false;
            return;
        }
        // Jika sudah berhasil, cukup cek ulang tiap 5 detik; jika belum, coba tiap detik.
        if (testOk && ticks % 5 != 0) return;
        if (!testBusy.compareAndSet(false, true)) return;
        new Thread(new Runnable() {
            @Override public void run() {
                boolean ok;
                try {
                    String out = ShizukuHelper.exec("id");
                    ok = out != null && out.contains("uid=");
                } catch (Throwable t) {
                    ok = false;
                } finally {
                    testBusy.set(false);
                }
                testOk = ok;
            }
        }).start();
    }

    /** Baca ulang semua status nyata lalu perbarui langkah dan ringkasan (hanya yang berubah). */
    private void refresh() {
        int cur = -1;
        for (int i = 0; i < steps.length; i++) {
            Step s = steps[i];
            boolean ok;
            try {
                ok = s.check.ok();
            } catch (Throwable t) {
                ok = false;
            }
            s.ok = ok;
            if (!ok && cur < 0) cur = i;
        }
        for (int i = 0; i < steps.length; i++) paintStep(steps[i], i == cur);

        if (cur < 0) {
            String sub = ShizukuHelper.isRoot() ? "Shizuku aktif · mode root" : "Shizuku aktif · tanpa root";
            paintSummary(true, "Siap membekukan", sub);
        } else {
            paintSummary(false, "Belum siap", "Selanjutnya: " + steps[cur].title);
        }
    }

    private void paintSummary(boolean ok, String title, String sub) {
        String key = ok + "|" + title + "|" + sub;
        if (key.equals(sumKey)) return;
        sumKey = key;
        SetelanKit.fillSummary(sumCard, ok, title, sub);
    }

    private void paintStep(Step s, boolean isCur) {
        int state = s.ok ? 2 : (isCur ? 0 : 1);
        if (state != s.state) {
            boolean becameOk = state == 2 && s.state >= 0 && s.state != 2;
            s.state = state;
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            if (state == 2) {
                g.setColor(Dz.OK);
                g.setStroke(dp(2), Dz.OK);
            } else {
                g.setColor(0x00000000);
                g.setStroke(dp(2), state == 0 ? Dz.PRI : LOCK_RING);
            }
            s.circle.setBackground(g);
            s.chk.setVisibility(state == 2 ? View.VISIBLE : View.GONE);
            s.num.setVisibility(state == 2 ? View.GONE : View.VISIBLE);
            s.num.setTextColor(state == 0 ? Dz.PRI : Dz.mut());
            float a = state == 1 ? 0.5f : 1f;
            s.circle.setAlpha(a);
            s.tx.setAlpha(a);
            if (becameOk && !firstPaint && Motion.enabled(this)) {
                s.circle.setScaleX(0.7f);
                s.circle.setScaleY(0.7f);
                s.circle.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(Motion.SPRING).start();
            }
        }
        String d = (s.ok && s.okDesc != null) ? s.okDesc : s.desc;
        if (!d.contentEquals(s.tDesc.getText())) s.tDesc.setText(d);

        if (s.btn != null) {
            boolean show = !s.ok;
            s.btn.setVisibility(show ? View.VISIBLE : View.GONE);
            int style = state == 0 ? 0 : 1;
            if (show && style != s.btnStyle) {
                s.btnStyle = style;
                s.btn.setBackground(Dz.solid(this, style == 0 ? Dz.PRI : Dz.chip(), 99));
                s.btn.setTextColor(style == 0 ? 0xFFFFFFFF : Dz.chipInk());
            }
        }
    }

    // ---------------------------------------------------------------- aksi

    private void openPlayStore() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=" + ShizukuHelper.SHIZUKU_PKG)));
        } catch (Exception e) {
            open(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + ShizukuHelper.SHIZUKU_PKG)));
        }
    }

    private void openShizuku() {
        Intent i = getPackageManager().getLaunchIntentForPackage(ShizukuHelper.SHIZUKU_PKG);
        if (i == null) {
            Dz.toast(this, "Shizuku belum terpasang", 2);
        } else {
            open(i);
        }
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            Dz.toast(this, "Tidak bisa membuka halaman ini", 2);
        }
    }
}
