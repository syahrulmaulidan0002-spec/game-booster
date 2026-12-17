package com.gameboost.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tab Jaringan: ping 30 sampel (jitter, paket hilang), lalu unduh dan unggah ke server uji Cloudflare.
 * Tampilan sama dengan prototipe: keadaan awal (kartu penjelasan), sedang berjalan (cincin, tahap, grafik langsung),
 * dan hasil (vonis berwarna, tile, grafik, penilaian). Semua pengukuran di thread sendiri; tampilan hanya diubah lewat ui().
 */
public class NetTestActivity extends android.app.Activity {

    private static final String DOWN_URL = "https://speed.cloudflare.com/__down?bytes=25000000";
    private static final String UP_URL = "https://speed.cloudflare.com/__up";
    private static final String UA = "Mozilla/5.0 (Linux; Android) GameBoost";
    private static final int PING_SAMPLES = 30;
    private static final int PING_GAP_MS = 150;
    private static final long DOWN_MS = 8000, DOWN_SKIP_MS = 2000;
    private static final long UP_MS = 6000, UP_SKIP_MS = 1500;
    private static final long SPEED_STEP_MS = 500;
    private static final int UP_BODY = 4 * 1024 * 1024;

    private static final String[] PH_NAME = {"Ping", "Unduh", "Unggah"};
    private static final String[] PH_UNIT = {"ms", "Mbps", "Mbps"};
    private static final int[] PH_POINTS = {PING_SAMPLES, (int) (DOWN_MS / SPEED_STEP_MS), (int) (UP_MS / SPEED_STEP_MS)};

    private static final int UP_COLOR = 0xFF7C5CFF;

    /** Satu kali jalan tes. Dibatalkan lewat cancel; hasilnya hanya dipakai bila masih menjadi tes aktif. */
    private static final class Run {
        volatile boolean cancel = false;
    }

    private Run cur;                       // tes aktif (thread utama saja), null bila tidak ada
    private volatile boolean destroyed = false;
    private boolean createdDark;

    // tampilan
    private Dz.Page pg;
    private LinearLayout host;             // isi di bawah header, dibangun ulang tiap keadaan
    private LinearLayout subBars;          // batang sinyal di subjudul header
    private TextView subText;

    // panggung ukur (keadaan awal dan berjalan)
    private NetGaugeView gauge;
    private LinearLayout center;
    private TextView tvNum, tvUnit, tvInfo;
    private TextView[] chips = new TextView[3];
    private NetLineView liveLine;

    // keadaan tes (thread utama)
    private int phase = -1;
    private final ArrayList<Double> live = new ArrayList<>();
    private double livePeak = 0;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createdDark = Tone.dark;
        pg = Dz.page(this, Ui.TAB_NET);

        LinearLayout hd = Dz.header(this, null, "Jaringan", null, null);
        LinearLayout names = (LinearLayout) hd.getChildAt(0);
        LinearLayout sub = new LinearLayout(this);
        sub.setOrientation(LinearLayout.HORIZONTAL);
        sub.setGravity(Gravity.CENTER_VERTICAL);
        subBars = new LinearLayout(this);
        subBars.setOrientation(LinearLayout.HORIZONTAL);
        subBars.setGravity(Gravity.BOTTOM);
        int[] hs = {7, 12, 17};
        for (int i = 0; i < 3; i++) {
            View b = new View(this);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(4), dp(hs[i]));
            if (i > 0) bl.setMarginStart(dp(2.5f));
            subBars.addView(b, bl);
        }
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(17));
        sbl.setMarginEnd(dp(8));
        sub.addView(subBars, sbl);
        subText = Dz.t(this, "", 13, Dz.mut(), 400);
        sub.addView(subText);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(3);
        names.addView(sub, subLp);
        pg.content.addView(hd);

        host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        pg.content.addView(host, Dz.mw(this, 0));

        showLinkNow();
        showIdle(null);
        setContentView(pg.root);
        Motion.rise(hd, 0);
        Motion.stagger(host, 40);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();
            return;
        }
        if (cur == null) showLinkNow();
    }

    @Override
    public void finish() {
        Run r = cur;
        if (r != null) r.cancel = true;
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    @Override
    protected void onDestroy() {
        Run r = cur;
        if (r != null) r.cancel = true;
        cur = null;
        destroyed = true;
        super.onDestroy();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    /** Jalankan di thread utama, hanya bila tes r masih tes aktif dan halaman masih hidup. */
    private void ui(final Run r, final Runnable action) {
        if (destroyed || isFinishing() || isDestroyed()) return;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (destroyed || cur != r) return;
                action.run();
            }
        });
    }

    // ---------------------------------------------------------------- info jaringan (subjudul header)

    private void showLinkNow() {
        try {
            showLink(NetProbe.link(this));
        } catch (Throwable ignored) {
            setBars(-1, Dz.OK);
            subText.setTextColor(Dz.mut());
            subText.setText("Ukur ping, unduh, dan unggah");
        }
    }

    /** level 0..4 (dipetakan ke 3 batang), -1 = sembunyikan batang. */
    private void setBars(int level, int onColor) {
        subBars.setVisibility(level < 0 ? View.GONE : View.VISIBLE);
        for (int i = 0; i < subBars.getChildCount(); i++) {
            subBars.getChildAt(i).setBackground(Dz.solid(this, i < Math.round(level * 3 / 4f) ? onColor : Dz.track(), 1.5f));
        }
    }

    private void showLink(NetProbe.Link l) {
        if (!l.online) {
            setBars(0, Dz.OK);
            subText.setTextColor(Dz.BAD);
            subText.setText("Offline");
            return;
        }
        subText.setTextColor(Dz.mut());
        if (l.wifi) {
            String s = l.band.isEmpty() ? "Wi-Fi" : "Wi-Fi " + l.band;
            if (l.rssi != NetProbe.NO_RSSI) s += " · −" + Math.abs(l.rssi) + " dBm";
            subText.setText(s);
            int level = l.rssi == NetProbe.NO_RSSI ? 0
                    : (l.rssi >= -55 ? 4 : (l.rssi >= -65 ? 3 : (l.rssi >= -75 ? 2 : 1)));
            setBars(level, level >= 3 ? Dz.OK : (level == 2 ? Dz.WARN : Dz.BAD));
        } else {
            subText.setText(l.cellular ? "Data seluler" : "Online");
            setBars(-1, Dz.OK);
        }
    }

    // ---------------------------------------------------------------- bahan tampilan

    private LinearLayout card(float pad) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Dz.card(this, 18));
        c.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        return c;
    }

    private TextView h2(String s) {
        return Dz.t(this, s, 16.5f, Dz.ink(), 700);
    }

    /** Baris "actl" prototipe: ikon 20, teks 14, jarak 11 atas-bawah, garis tipis di atas baris berikutnya. */
    private void actl(LinearLayout parent, View icon, CharSequence text, boolean first) {
        if (!first) parent.addView(hline(), Dz.dividerLp(this, 0));
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(11), 0, dp(11));
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(20), dp(20));
        il.setMarginEnd(dp(12));
        r.addView(icon, il);
        TextView t = Dz.body(this, text, 14, Dz.ink());
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        parent.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View hline() {
        View v = new View(this);
        v.setBackgroundColor(Dz.line());
        return v;
    }

    private ImageView icon(int res, int color) {
        ImageView i = new ImageView(this);
        i.setImageResource(res);
        i.setColorFilter(color);
        return i;
    }

    private TextView note(String s) {
        TextView n = Dz.body(this, s, 11.5f, Dz.mut());
        n.setLineSpacing(0f, 1.3f);
        return n;
    }

    private LinearLayout.LayoutParams noteLp() {
        LinearLayout.LayoutParams lp = Dz.mw(this, 14);
        lp.setMarginStart(dp(6));
        lp.setMarginEnd(dp(6));
        return lp;
    }

    private TextView chip(String s) {
        TextView t = Dz.t(this, s, 12, Dz.mut(), 700);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(5), dp(12), dp(5));
        t.setBackground(Dz.solid(this, Dz.track(), 99));
        return t;
    }

    /** st: 0 menunggu, 1 sedang jalan (biru), 2 selesai (hijau). */
    private void styleChip(TextView t, int st) {
        if (st == 1) {
            t.setBackground(Dz.solid(this, Dz.PRI, 99));
            t.setTextColor(0xFFFFFFFF);
        } else if (st == 2) {
            t.setBackground(Dz.solid(this, Dz.okBg(), 99));
            t.setTextColor(Dz.OK);
        } else {
            t.setBackground(Dz.solid(this, Dz.track(), 99));
            t.setTextColor(Dz.mut());
        }
    }

    private void paintChips(int curPhase) {
        for (int i = 0; i < 3; i++) styleChip(chips[i], i < curPhase ? 2 : (i == curPhase ? 1 : 0));
    }

    /** Cincin 200 dp dengan angka besar di tengah dan satuan di bawahnya, lalu tiga kapsul tahap. Mengisi kolom card. */
    private void buildGauge(LinearLayout card, String num, String unit) {
        FrameLayout gf = new FrameLayout(this);
        gauge = new NetGaugeView(this);
        gf.addView(gauge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        center.setPadding(0, dp(122), 0, 0);
        tvNum = Dz.t(this, num, 36, Dz.ink(), 700);
        tvNum.setLetterSpacing(-0.03f);
        tvNum.setSingleLine(true);
        tvNum.setGravity(Gravity.CENTER);
        center.addView(tvNum, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        tvUnit = Dz.t(this, unit, 13, Dz.mut(), 600);
        tvUnit.setSingleLine(true);
        tvUnit.setGravity(Gravity.CENTER);
        center.addView(tvUnit, Dz.mw(this, 0));
        gf.addView(center, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(220), dp(205));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.topMargin = dp(6);
        card.addView(gf, glp);

        LinearLayout ph = new LinearLayout(this);
        ph.setOrientation(LinearLayout.HORIZONTAL);
        ph.setGravity(Gravity.CENTER);
        for (int i = 0; i < 3; i++) {
            chips[i] = chip(PH_NAME[i]);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cl.setMarginStart(dp(6));
            ph.addView(chips[i], cl);
        }
        LinearLayout.LayoutParams pl = Dz.mw(this, 14);
        pl.bottomMargin = dp(4);
        card.addView(ph, pl);
    }

    // ---------------------------------------------------------------- keadaan awal

    private void showIdle(String msg) {
        phase = -1;
        live.clear();
        livePeak = 0;
        host.removeAllViews();

        LinearLayout c = card(16);
        buildGauge(c, "—", "ms");
        paintChips(-1);
        TextView m = Dz.t(this, msg == null ? "Siap mengukur" : msg, 13, Dz.mut(), 600);
        m.setGravity(Gravity.CENTER);
        if ("Tidak ada internet".equals(msg) || "Tes gagal, coba lagi".equals(msg)) m.setTextColor(Dz.BAD);
        c.addView(m, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        host.addView(c, Dz.mw(this, 0));

        DzBtn go = new DzBtn(this, DzBtn.PRIMARY, "Mulai tes", 0, true);
        go.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startTest(); }
        });
        host.addView(go, Dz.mw(this, 14));

        LinearLayout what = card(16);
        what.addView(h2("Yang diukur"));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        actl(list, icon(R.drawable.dz_wifi, Dz.PRI), "Ping, jitter, dan paket hilang", true);
        actl(list, icon(R.drawable.dz_download, Dz.PRI), "Kecepatan unduh", false);
        actl(list, icon(R.drawable.dz_share, Dz.PRI), "Kecepatan unggah", false);
        what.addView(list, Dz.mw(this, 6));
        host.addView(what, Dz.mw(this, 12));

        host.addView(note("Tes memakai server uji publik dan menghabiskan data, puluhan MB di koneksi cepat. "
                + "Hati-hati bila memakai data seluler."), noteLp());
    }

    // ---------------------------------------------------------------- sedang berjalan

    private void showRun() {
        phase = -1;
        live.clear();
        livePeak = 0;
        host.removeAllViews();

        LinearLayout c = card(16);
        buildGauge(c, "—", "Memulai…");
        paintChips(-1);
        tvInfo = Dz.t(this, "", 13, Dz.mut(), 600);
        tvInfo.setGravity(Gravity.CENTER);
        c.addView(tvInfo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(18)));
        liveLine = new NetLineView(this);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84));
        ll.topMargin = dp(10);
        c.addView(liveLine, ll);
        host.addView(c, Dz.mw(this, 0));

        DzBtn stop = new DzBtn(this, DzBtn.DANGER, "Hentikan tes", R.drawable.dz_stop);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopTest(); }
        });
        host.addView(stop, Dz.mw(this, 14));
        Motion.stagger(host, 0);
    }

    private void startTest() {
        if (cur != null) return;
        Run r = new Run();
        cur = r;
        showRun();
        startWorker(r);
    }

    private void startWorker(final Run r) {
        new Thread(new Runnable() {
            @Override public void run() { runTest(r); }
        }, "gb-nettest").start();
    }

    /** Berhenti di tengah jalan: tes lama dibatalkan dan tampilan langsung kembali ke awal. */
    private void stopTest() {
        Run r = cur;
        if (r == null) return;
        r.cancel = true;
        cur = null;
        showIdle("Tes dihentikan");
        Motion.stagger(host, 0);
    }

    /** Pindah ke tahap p (0 ping, 1 unduh, 2 unggah) dengan transisi angka dan kapsul tahap. */
    private void enterPhase(final int p) {
        final int prev = phase;
        phase = p;
        live.clear();
        livePeak = 0;
        tvInfo.setText("");
        liveLine.setSeries(new double[0], PH_POINTS[p], false);
        if (p == 0) gauge.setZones(fracFor(0, 70), fracFor(0, 130), true);
        else if (p == 1) gauge.setZones(fracFor(1, 8), fracFor(1, 25), false);
        else gauge.setZones(fracFor(1, 2), fracFor(1, 5), false);
        liveLine.setMode(p);
        gauge.setProgress(0f, true);
        paintChips(p);
        final Runnable swap = new Runnable() {
            @Override public void run() {
                tvNum.setText("—");
                tvUnit.setText(PH_NAME[p] + " · " + PH_UNIT[p]);
            }
        };
        if (prev < 0 || !Motion.enabled(this)) {
            swap.run();
            center.setAlpha(1f);
            center.setTranslationY(0f);
            return;
        }
        final float rise = dp(10);
        center.animate().cancel();
        center.animate().alpha(0f).translationY(-rise).setDuration(160).setInterpolator(Motion.IOS)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        swap.run();
                        center.setTranslationY(rise);
                        center.animate().alpha(1f).translationY(0f).setDuration(300)
                                .setInterpolator(Motion.IOS).start();
                    }
                }).start();
    }

    private static double[] toArray(List<Double> l) {
        double[] a = new double[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i);
        return a;
    }

    /** Posisi jarum 0..1: ping 0..300 ms (akar), kecepatan 1..1000 Mbps (skala log). */
    private static float fracFor(int ph, double v) {
        if (v <= 0) return 0f;
        double f = ph == 0 ? Math.sqrt(Math.min(1.0, v / 300.0))
                : Math.log10(1.0 + v) / Math.log10(1001.0);
        return (float) Math.max(0.0, Math.min(1.0, f));
    }

    private void pushLive(double v, float progress) {
        if (phase < 0) return;
        if (phase == 0 && v >= 0) Sfx.play(this, Sfx.TICK);
        live.add(v);
        liveLine.setSeries(toArray(live), PH_POINTS[phase], false);
        if (v >= 0) gauge.setProgress(fracFor(phase, v), true);
        if (phase == 0) {
            double sum = 0;
            int n = 0;
            for (double x : live) if (x >= 0) { sum += x; n++; }
            tvInfo.setText(n > 0 ? "rata-rata " + Math.round(sum / n) + " ms" : "");
        } else {
            if (v > livePeak) livePeak = v;
            tvInfo.setText("puncak " + Math.round(livePeak) + " Mbps");
        }
    }

    // ---------------------------------------------------------------- jalannya tes

    /** Hasil lengkap satu tes, dikirim ke tampilan setelah selesai. */
    private static final class Outcome {
        NetProbe.Link link;
        NetProbe.Stats ps;
        int q;
        double down = -1, up = -1;
        List<Double> samples = new ArrayList<>();
    }

    private void endTest(final Run r, final Outcome out, final String message) {
        ui(r, new Runnable() {
            @Override public void run() {
                cur = null;
                if (out != null) {
                    showDone(out);
                } else {
                    showIdle(message == null ? "Tes dihentikan" : message);
                    Motion.stagger(host, 0);
                }
            }
        });
    }

    private void runTest(final Run r) {
        Outcome result = null;
        String message = null;
        try {
            final NetProbe.Link link = NetProbe.link(this);
            ui(r, new Runnable() {
                @Override public void run() { showLink(link); }
            });
            if (!link.online) {
                message = "Tidak ada internet";
                return;
            }
            final Outcome o = new Outcome();
            o.link = link;

            // 1. Ping + jitter + paket hilang
            ui(r, new Runnable() {
                @Override public void run() { enterPhase(0); }
            });
            String target = "1.1.1.1";
            if (NetProbe.tcpOnce(target, 443, 2000) < 0 && NetProbe.tcpOnce("8.8.8.8", 443, 2000) >= 0) {
                target = "8.8.8.8";
            }
            // Dua sambungan pertama dibuang: radio Wi-Fi baru bangun dan jalur belum hangat, jadi angkanya bisa ribuan ms palsu.
            NetProbe.tcpOnce(target, 443, 2000);
            SystemClock.sleep(120);
            NetProbe.tcpOnce(target, 443, 2000);
            SystemClock.sleep(120);
            NetProbe.Window w = new NetProbe.Window(PING_SAMPLES);
            for (int i = 0; i < PING_SAMPLES; i++) {
                if (r.cancel) return;
                final double ms = NetProbe.tcpOnce(target, 443, 2000);
                w.add(ms);
                o.samples.add(ms);
                final int idx = i + 1;
                ui(r, new Runnable() {
                    @Override public void run() {
                        if (phase != 0) return;
                        if (ms >= 0) tvNum.setText(String.valueOf(Math.round(ms)));
                        pushLive(ms >= 0 ? Math.round(ms) : -1, idx / (float) PING_SAMPLES);
                    }
                });
                SystemClock.sleep(PING_GAP_MS);
            }
            o.ps = w.stats();
            o.q = NetProbe.quality(o.ps);
            final NetProbe.Stats ps0 = o.ps;
            ui(r, new Runnable() {
                @Override public void run() {
                    if (phase == 0 && ps0.ok > 0) {
                        tvNum.setText(String.valueOf(Math.round(ps0.avg)));
                        gauge.setProgress(fracFor(0, ps0.avg), true);
                    }
                }
            });
            SystemClock.sleep(350);

            // 2. Unduh
            if (r.cancel) return;
            ui(r, new Runnable() {
                @Override public void run() { enterPhase(1); }
            });
            o.down = measureDown(r);

            // 3. Unggah
            if (r.cancel) return;
            ui(r, new Runnable() {
                @Override public void run() { enterPhase(2); }
            });
            o.up = measureUp(r);
            if (r.cancel) return;

            result = o;
        } catch (Throwable t) {
            android.util.Log.w("GameBoost", "tes jaringan gagal", t);
            message = "Tes gagal, coba lagi";
        } finally {
            endTest(r, result, message);
        }
    }

    // ---------------------------------------------------------------- hasil

    private static String fmt(double ms) {
        return (ms >= 100 ? String.format(Locale.US, "%.0f", ms) : String.format(Locale.US, "%.1f", ms)).replace('.', ',');
    }

    private static String speedText(double mbps) {
        if (mbps < 0) return "—";
        return String.format(Locale.US, mbps >= 100 ? "%.0f" : "%.1f", mbps).replace('.', ',');
    }

    private static String lossText(double loss) {
        if (loss <= 0) return "0";
        if (loss == Math.rint(loss) || loss >= 10) return String.format(Locale.US, "%.0f", loss);
        return String.format(Locale.US, "%.1f", loss).replace('.', ',');
    }

    private void showDone(Outcome o) {
        phase = -1;
        Sfx.play(this, Sfx.OK);
        host.removeAllViews();
        NetProbe.Stats ps = o.ps;
        double loss = ps.lossPct();
        final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

        // vonis: warna mengikuti kualitas
        int kind = ps.ok == 0 ? NetProbe.Q_BAD : o.q;
        int g1, g2;
        String title;
        switch (kind) {
            case NetProbe.Q_GOOD:
                g1 = 0xFF1F9E67; g2 = 0xFF0F7A4B; title = "Koneksi bagus untuk main";
                break;
            case NetProbe.Q_FAIR:
                g1 = 0xFFE8920C; g2 = 0xFFB86500; title = "Koneksi cukup untuk main";
                break;
            case NetProbe.Q_BAD:
                g1 = 0xFFE5484D; g2 = 0xFFB3282D;
                title = ps.ok == 0 ? "Server uji tidak terjangkau" : "Koneksi kurang bagus untuk main";
                break;
            default:
                g1 = 0xFF6B7C99; g2 = 0xFF4A5A75; title = "Data belum cukup";
                break;
        }
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable vg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{g1, g2});
        vg.setCornerRadius(dp(18));
        v.setBackground(vg);
        v.setElevation(dp(5));
        if (Build.VERSION.SDK_INT >= 28) {
            v.setOutlineSpotShadowColor((g2 & 0x00FFFFFF) | 0x66000000);
            v.setOutlineAmbientShadowColor((g2 & 0x00FFFFFF) | 0x33000000);
        }
        FrameLayout vk = new FrameLayout(this);
        vk.setBackground(Dz.solid(this, 0x33FFFFFF, 99));
        vk.addView(icon(kind == NetProbe.Q_GOOD ? R.drawable.dz_check : R.drawable.dz_info, 0xFFFFFFFF),
                new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        LinearLayout.LayoutParams vkl = new LinearLayout.LayoutParams(dp(40), dp(40));
        vkl.setMarginEnd(dp(14));
        v.addView(vk, vkl);
        LinearLayout vt = new LinearLayout(this);
        vt.setOrientation(LinearLayout.VERTICAL);
        vt.addView(Dz.t(this, title, 17, 0xFFFFFFFF, 700));
        String subText2 = ps.ok > 0
                ? "Ping " + fmt(ps.avg) + " ms, " + (loss <= 0.0 ? "tidak ada paket hilang"
                        : "paket hilang " + lossText(loss) + "%")
                : "Tidak ada balasan dari server uji";
        TextView vs = Dz.t(this, subText2, 13, 0xE0FFFFFF, 400);
        vt.addView(vs, Dz.mw(this, 2));
        v.addView(vt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        host.addView(v, new LinearLayout.LayoutParams(MATCH, WRAP));
        if (Motion.enabled(this)) {
            vk.setScaleX(0f);
            vk.setScaleY(0f);
            vk.animate().scaleX(1f).scaleY(1f).setStartDelay(250).setDuration(480)
                    .setInterpolator(Motion.SPRING).start();
        }

        // ping, jitter, hilang
        int pc = o.q == NetProbe.Q_FAIR ? Dz.WARN : (o.q == NetProbe.Q_BAD ? Dz.BAD : Dz.ink());
        int jc = ps.jitter <= 20 ? Dz.ink() : (ps.jitter <= 40 ? Dz.WARN : Dz.BAD);
        int lc = loss <= 1 ? Dz.ink() : (loss <= 4 ? Dz.WARN : Dz.BAD);
        LinearLayout trio = new LinearLayout(this);
        trio.setOrientation(LinearLayout.HORIZONTAL);
        trio.addView(statTile("PING", ps.ok > 0 ? fmt(ps.avg) : "—", ps.ok > 0 ? "ms" : "", pc, 0, 0),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        trio.addView(statTile("JITTER", ps.ok > 0 ? fmt(ps.jitter) : "—", ps.ok > 0 ? "ms" : "", jc, 0, 0),
                weightLp(10));
        trio.addView(statTile("HILANG", lossText(loss), "%", lc, 0, 0), weightLp(10));
        host.addView(trio, Dz.mw(this, 16));

        // grafik ping selama tes
        LinearLayout gc = card(16);
        LinearLayout gh = new LinearLayout(this);
        gh.setOrientation(LinearLayout.HORIZONTAL);
        gh.setGravity(Gravity.BOTTOM);
        gh.addView(h2("Ping selama tes"), new LinearLayout.LayoutParams(0, WRAP, 1f));
        gh.addView(Dz.t(this, o.samples.size() + " sampel", 11.5f, Dz.mut(), 600));
        gc.addView(gh);
        double[] pv = new double[o.samples.size()];
        for (int i = 0; i < pv.length; i++) {
            double sv = o.samples.get(i);
            pv[i] = sv < 0 ? -1 : sv;
        }
        NetLineView lv = new NetLineView(this);
        lv.setSeries(pv, pv.length, true);
        lv.setMode(0);
        LinearLayout.LayoutParams lvl = new LinearLayout.LayoutParams(MATCH, dp(84));
        lvl.topMargin = dp(10);
        gc.addView(lv, lvl);
        LinearLayout mm = new LinearLayout(this);
        mm.setOrientation(LinearLayout.VERTICAL);
        mm.addView(hline(), Dz.dividerLp(this, 0));
        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        cols.setPadding(0, dp(12), 0, 0);
        cols.addView(miniStat("Terendah", ps.ok > 0 ? fmt(ps.min) + " ms" : "—", Dz.OK),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        cols.addView(miniStat("Rata-rata", ps.ok > 0 ? fmt(ps.avg) + " ms" : "—", Dz.ink()),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        cols.addView(miniStat("Tertinggi", ps.ok > 0 ? Math.round(ps.max) + " ms" : "—", Dz.WARN),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        mm.addView(cols);
        gc.addView(mm, Dz.mw(this, 12));
        host.addView(gc, Dz.mw(this, 12));

        // unduh dan unggah
        LinearLayout sp = new LinearLayout(this);
        sp.setOrientation(LinearLayout.HORIZONTAL);
        sp.addView(statTile("UNDUH", speedText(o.down), o.down < 0 ? "" : "Mbps", Dz.ink(), Dz.WARN, 180),
                new LinearLayout.LayoutParams(0, WRAP, 1f));
        sp.addView(statTile("UNGGAH", speedText(o.up), o.up < 0 ? "" : "Mbps", Dz.ink(), UP_COLOR, 0),
                weightLp(10));
        host.addView(sp, Dz.mw(this, 12));

        // penilaian untuk game
        LinearLayout pcard = card(16);
        pcard.addView(h2("Penilaian"));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        List<Object[]> items = assess(o);
        for (int i = 0; i < items.size(); i++) {
            boolean ok = (Boolean) items.get(i)[0];
            View ic = ok ? icon(R.drawable.dz_check, Dz.OK) : Dz.tri(this, 20);
            actl(list, ic, (String) items.get(i)[1], i == 0);
        }
        pcard.addView(list, Dz.mw(this, 6));
        host.addView(pcard, Dz.mw(this, 12));

        host.addView(note("Ping diukur lewat sambungan TCP ke server uji publik, jadi bisa sedikit berbeda "
                + "dari ping di dalam game. Hasil juga bergantung pada kondisi jaringan saat itu."), noteLp());

        DzBtn again = new DzBtn(this, DzBtn.PRIMARY, "Ulangi tes", 0);
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startTest(); }
        });
        host.addView(again, Dz.mw(this, 14));
        Motion.stagger(host, 0);
    }

    private LinearLayout.LayoutParams weightLp(float startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(startDp));
        return lp;
    }

    /**
     * Kartu angka kecil prototipe: ikon (opsional), label kecil huruf besar, angka 20 sp (26 sp bila ada ikon) dan satuan.
     * iconRes 0 = tanpa ikon; iconColor dipakai untuk ikon; rot = putaran ikon.
     */
    private View statTile(String label, String value, String unit, int valueColor, int iconColor, int rot) {
        boolean big = iconColor != 0;
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Dz.card(this, 18));
        t.setPadding(dp(12), dp(13), dp(12), dp(13));
        if (big) {
            FrameLayout mi = Dz.iconTile(this, R.drawable.dz_arrowup, iconColor, true, 28, 9);
            View ico = mi.findViewWithTag("ico");
            if (ico != null) ico.setRotation(rot);
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(dp(28), dp(28));
            ml.bottomMargin = dp(9);
            t.addView(mi, ml);
        }
        TextView cap = Dz.t(this, label, 10.5f, Dz.mut(), 700);
        cap.setLetterSpacing(0.08f);
        t.addView(cap);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView val = Dz.t(this, value, big ? 26 : 20, valueColor, 700);
        val.setLetterSpacing(-0.02f);
        val.setSingleLine(true);
        row.addView(val);
        if (!unit.isEmpty()) {
            TextView u = Dz.t(this, unit, 12, Dz.mut(), 600);
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            ul.setMarginStart(dp(2));
            row.addView(u, ul);
        }
        t.addView(row, Dz.mw(this, big ? 4 : 6));
        return t;
    }

    private View miniStat(String label, String value, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(Dz.t(this, label, 11.5f, Dz.mut(), 500));
        TextView t = Dz.t(this, value, 15, color, 700);
        t.setSingleLine(true);
        c.addView(t, Dz.wrap(this, 2, 0));
        return c;
    }

    /** Penilaian untuk game: pasangan (baik?, teks), dari data tes yang sebenarnya. */
    private static List<Object[]> assess(Outcome o) {
        NetProbe.Link l = o.link;
        NetProbe.Stats ps = o.ps;
        List<Object[]> out = new ArrayList<>();
        if (ps.ok == 0) {
            out.add(new Object[]{Boolean.FALSE, "Tidak ada balasan dari server uji. Cek koneksi atau coba lagi."});
            return out;
        }
        if (ps.avg < 50) {
            out.add(new Object[]{Boolean.TRUE, "Ping di bawah 50 ms, nyaman untuk game online"});
        } else if (ps.avg <= 70) {
            out.add(new Object[]{Boolean.TRUE, "Ping " + fmt(ps.avg) + " ms, masih nyaman untuk game online"});
        } else if (ps.avg <= 130) {
            out.add(new Object[]{Boolean.FALSE, "Ping cukup tinggi (" + fmt(ps.avg) + " ms), game cepat bisa terasa tertunda"});
        } else {
            out.add(new Object[]{Boolean.FALSE, "Ping tinggi (" + fmt(ps.avg) + " ms), game online akan terasa lag"});
        }
        double loss = ps.lossPct();
        if (loss <= 0) {
            out.add(new Object[]{Boolean.TRUE, "Tidak ada paket hilang"});
        } else if (loss <= 1) {
            out.add(new Object[]{Boolean.TRUE, "Paket hilang sangat sedikit (" + lossText(loss) + "%)"});
        } else {
            out.add(new Object[]{Boolean.FALSE, "Ada paket hilang (" + lossText(loss) + "%), koneksi putus-putus"});
        }
        if (ps.jitter > 20) {
            out.add(new Object[]{Boolean.FALSE, "Ping naik-turun (jitter " + fmt(ps.jitter) + " ms), game bisa terasa patah-patah"});
        }
        if (l != null && l.wifi && NetProbe.weak(l.rssi)) {
            out.add(new Object[]{Boolean.FALSE, "Sinyal Wi-Fi lemah. Dekatkan HP ke router"});
        }
        if (l != null && l.wifi && "2.4 GHz".equals(l.band)) {
            out.add(new Object[]{Boolean.FALSE, "Pita 2.4 GHz lebih padat dan mudah terganggu. Pakai 5 GHz bila router mendukung"});
        }
        if (o.down < 0) {
            out.add(new Object[]{Boolean.FALSE, "Kecepatan unduh tidak berhasil diukur"});
        } else if (o.down < 5) {
            out.add(new Object[]{Boolean.FALSE, "Unduhan lambat (di bawah 5 Mbps)"});
        }
        if (o.up < 0) {
            out.add(new Object[]{Boolean.FALSE, "Kecepatan unggah tidak berhasil diukur"});
        } else if (o.up < 1) {
            out.add(new Object[]{Boolean.FALSE, "Unggahan lambat (di bawah 1 Mbps), voice chat bisa putus-putus"});
        }
        if (o.down >= 5 && o.up >= 1) {
            out.add(new Object[]{Boolean.TRUE, "Unduh dan unggah cukup untuk voice chat"});
        }
        return out;
    }

    // ---------------------------------------------------------------- kecepatan

    /**
     * Unduh dari server uji lewat 4 sambungan sekaligus. Byte dihitung hanya setelah masa
     * pemanasan (supaya kecepatan awal yang lambat tidak menurunkan hasil). Mbps, atau -1 bila gagal.
     */
    private double measureDown(final Run run) {
        final AtomicLong bytes = new AtomicLong();
        final long start = SystemClock.elapsedRealtime();
        final long end = start + DOWN_MS;
        Thread[] ts = new Thread[4];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(new Runnable() {
                @Override public void run() {
                    byte[] buf = new byte[64 * 1024];
                    while (!run.cancel && SystemClock.elapsedRealtime() < end) {
                        HttpURLConnection c = null;
                        try {
                            c = (HttpURLConnection) new URL(DOWN_URL).openConnection();
                            c.setConnectTimeout(4000);
                            c.setReadTimeout(4000);
                            c.setUseCaches(false);
                            c.setRequestProperty("User-Agent", UA);
                            c.setRequestProperty("Accept-Encoding", "identity");
                            InputStream in = c.getInputStream();
                            int n;
                            while (!run.cancel && SystemClock.elapsedRealtime() < end && (n = in.read(buf)) > 0) {
                                bytes.addAndGet(n);
                            }
                        } catch (Exception e) {
                            SystemClock.sleep(300);
                        } finally {
                            if (c != null) c.disconnect();
                        }
                    }
                }
            }, "gb-down");
            ts[i].start();
        }
        double r = windowSpeed(run, bytes, start, DOWN_SKIP_MS, end);
        joinAll(ts);
        return r;
    }

    private double measureUp(final Run run) {
        final AtomicLong bytes = new AtomicLong();
        final long start = SystemClock.elapsedRealtime();
        final long end = start + UP_MS;
        Thread[] ts = new Thread[3];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(new Runnable() {
                @Override public void run() {
                    byte[] chunk = new byte[64 * 1024];
                    while (!run.cancel && SystemClock.elapsedRealtime() < end) {
                        HttpURLConnection c = null;
                        try {
                            c = (HttpURLConnection) new URL(UP_URL).openConnection();
                            c.setConnectTimeout(4000);
                            c.setReadTimeout(4000);
                            c.setUseCaches(false);
                            c.setDoOutput(true);
                            c.setRequestMethod("POST");
                            c.setRequestProperty("User-Agent", UA);
                            c.setRequestProperty("Content-Type", "application/octet-stream");
                            c.setFixedLengthStreamingMode(UP_BODY);
                            OutputStream out = c.getOutputStream();
                            int sent = 0;
                            while (!run.cancel && sent < UP_BODY && SystemClock.elapsedRealtime() < end) {
                                int n = Math.min(chunk.length, UP_BODY - sent);
                                out.write(chunk, 0, n);
                                sent += n;
                                bytes.addAndGet(n);
                            }
                            if (sent == UP_BODY) {
                                c.getResponseCode();
                            }
                        } catch (Exception e) {
                            SystemClock.sleep(300);
                        } finally {
                            if (c != null) c.disconnect();
                        }
                    }
                }
            }, "gb-up");
            ts[i].start();
        }
        double r = windowSpeed(run, bytes, start, UP_SKIP_MS, end);
        joinAll(ts);
        return r;
    }

    /**
     * Menunggu sampai akhir. Hasil = byte setelah masa pemanasan. Selama itu angka, cincin, dan grafik langsung
     * menampilkan kecepatan tiap 500 ms (sejak awal, termasuk masa pemanasan), lalu angka akhir menggantikannya.
     */
    private double windowSpeed(final Run run, AtomicLong bytes, long start, long skipMs, long end) {
        long t0 = -1, b0 = 0, lastShown = start, lastB = 0;
        double last = -1;
        while (!run.cancel) {
            long now = SystemClock.elapsedRealtime();
            if (now >= end) break;
            if (t0 < 0 && now >= start + skipMs) {
                t0 = now;
                b0 = bytes.get();
            }
            if (now - lastShown >= SPEED_STEP_MS) {
                long b = bytes.get();
                final double mbps = (b - lastB) * 8.0 / ((now - lastShown) / 1000.0) / 1e6;
                lastB = b;
                lastShown = now;
                final float frac = Math.min(1f, (now - start) / (float) (end - start));
                if (t0 >= 0 && now - t0 >= SPEED_STEP_MS) last = mbps;
                ui(run, new Runnable() {
                    @Override public void run() {
                        if (phase != 1 && phase != 2) return;
                        tvNum.setText(speedText(mbps));
                        pushLive(mbps, frac);
                    }
                });
            }
            SystemClock.sleep(100);
        }
        if (run.cancel || t0 < 0) return -1;
        long t1 = SystemClock.elapsedRealtime();
        long db = bytes.get() - b0;
        if (db <= 0 || t1 <= t0) return -1;
        final double r = db * 8.0 / ((t1 - t0) / 1000.0) / 1e6;
        final double shownFinal = last < 0 ? -1 : r;
        ui(run, new Runnable() {
            @Override public void run() {
                if (phase != 1 && phase != 2) return;
                tvNum.setText(speedText(shownFinal));
                gauge.setProgress(shownFinal >= 0 ? fracFor(phase, shownFinal) : 0f, true);
            }
        });
        return shownFinal;
    }

    private static void joinAll(Thread[] ts) {
        for (Thread t : ts) {
            try {
                t.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
