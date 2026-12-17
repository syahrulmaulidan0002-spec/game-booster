package com.gameboost.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Detail satu sesi (desain biru-putih): kartu ringkasan, kartu angka, grafik selama sesi, penilaian, hasil kerja GameBoost,
 * lalu Bagikan (lembar bawah berisi kartu bagikan: Bagikan / Simpan ke Galeri) dan Hapus.
 * Dibuka dari halaman Catatan atau dari notifikasi "Sesi selesai" dengan EXTRA_ID.
 */
public class SessionDetailActivity extends Activity {

    static final String EXTRA_ID = "id";
    private static final int REQ_STORAGE = 77;

    private static final int ACT_SAVE = 1, ACT_SHARE = 2;

    // seri grafik: 0 FPS, 1 Ping, 2 Suhu, 3 CPU
    private static final String[] NAMES = {"FPS", "Ping", "Suhu", "CPU"};
    private static final String[] UNITS = {"fps", "ms", "°C", "%"};
    private static final float[] DIV = {1f, 1f, 10f, 1f};
    private static final int[] COLORS = {Dz.OK, Dz.PRI, Dz.WARN, 0xFF7C5CFF};

    private boolean createdDark;
    private Dz.Page pg;
    private SessionLog.Entry entry;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // grafik
    private SesiChartView chart;
    private TextView chartTitle, chartCount, stMin, stAvg, stMax;
    private DzSeg seg;
    private int[] avail = new int[0];          // seri yang punya data, urut tampil

    // bagikan / simpan
    private Bitmap poster;
    private Uri posterUri;
    private DzSheet shareSheet;
    private DzBtn btnShare, btnSave;
    private boolean busy;
    private int busyAct;
    private int pendingAct;

    private boolean deleting;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createdDark = Tone.dark;
        pg = Dz.page(this, -1);
        pg.content.addView(Dz.backHeader(this, "Catatan", "Memuat…", null));
        setContentView(pg.root);

        final long id = getIntent().getLongExtra(EXTRA_ID, 0L);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final SessionLog.Entry e = id > 0 ? SessionLog.load(app, id) : null;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        if (e == null) {
                            Dz.toast(SessionDetailActivity.this, "Catatan tidak ditemukan", 2);
                            ui.postDelayed(new Runnable() {
                                @Override public void run() {
                                    if (!isFinishing() && !isDestroyed()) finish();
                                }
                            }, 700);
                            return;
                        }
                        entry = e;
                        build();
                    }
                });
            }
        }, "gb-load-session").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();
        }
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (shareSheet != null && shareSheet.isShowing()) shareSheet.dismiss();
        super.onDestroy();
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---------------------------------------------------------------- susunan halaman

    private void build() {
        final SessionLog.Entry e = entry;
        LinearLayout c = pg.content;
        c.removeAllViews();
        chart = null;
        seg = null;

        c.addView(Dz.backHeader(this, gameName(e), SessionLog.dateLong(e.id), null));
        c.addView(heroCard(e), Dz.mw(this, 0));

        View tiles = statTiles(e);
        if (tiles != null) c.addView(tiles, Dz.mw(this, 12));

        c.addView(chartCard(e), Dz.mw(this, 12));

        View rating = ratingCard(e);
        if (rating != null) c.addView(rating, Dz.mw(this, 12));

        View done = doneCard(e);
        if (done != null) c.addView(done, Dz.mw(this, 12));

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.VERTICAL);
        DzBtn share = new DzBtn(this, DzBtn.PRIMARY, "Bagikan sebagai gambar", 0);
        share.setOnClickListener(v -> openShare());
        acts.addView(share, Dz.mw(this, 0));
        DzBtn del = new DzBtn(this, DzBtn.DANGER, "Hapus catatan ini", 0);
        del.setOnClickListener(v -> confirmDelete());
        acts.addView(del, Dz.mw(this, 8));
        c.addView(acts, Dz.mw(this, 14));

        Motion.stagger(c, 0);
        pg.scroll.scrollTo(0, 0);
    }

    private static String gameName(SessionLog.Entry e) {
        return e.label == null || e.label.isEmpty() ? "Game" : e.label;
    }

    // ---------------------------------------------------------------- kartu ringkasan

    private View heroCard(SessionLog.Entry e) {
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackground(Dz.card(this, 18));

        // petir samar di kanan atas, di belakang isi
        BoltView deco = new BoltView(this).decoration(Dz.PRI, Dz.PRI, 36, true);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(56), dp(100), Gravity.TOP | Gravity.END);
        bl.topMargin = dp(14);
        bl.setMarginEnd(dp(14));
        wrap.addView(deco, bl);
        deco.animateIn(200);

        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.appIcon(this, e.pkg, e.label, 50, 14));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(12), 0, dp(72), 0);
        TextView nm = Dz.t(this, gameName(e), 15, Dz.ink(), 700);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(nm);
        TextView rg = Dz.t(this, SessionLog.clock(e.id) + " – " + SessionLog.clock(e.endMs()), 13, Dz.mut(), 400);
        rg.setPadding(0, dp(2), 0, 0);
        names.addView(rg);
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        in.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cap = Dz.t(this, "LAMA BERMAIN", 11.5f, Dz.mut(), 700);
        cap.setLetterSpacing(0.08f);
        in.addView(cap, Dz.wrap(this, 20, 0));

        final TextView big = Dz.t(this, "", 40, Dz.ink(), 700);
        big.setLetterSpacing(-0.03f);
        big.setSingleLine(true);
        in.addView(big, Dz.wrap(this, 8, 0));
        int min = (int) Math.round(e.durMs / 60000.0);
        if (min >= 1) {
            Motion.countUp(big, min, 200, new Motion.Fmt() {
                @Override public CharSequence format(int m) {
                    return durBig(m);
                }
            });
        } else {
            big.setText(durSeconds(e.durMs));
        }

        wrap.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /** "1 j 5 m": angka besar, huruf satuan kecil dan abu-abu (prototipe durBig). */
    private CharSequence durBig(int totalMin) {
        int h = totalMin / 60, r = totalMin % 60;
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (h > 0) {
            sb.append(String.valueOf(h));
            unit(sb, " j ");
        }
        sb.append(String.valueOf(r));
        unit(sb, " m");
        return sb;
    }

    private CharSequence durSeconds(long ms) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(String.valueOf(Math.max(1, ms / 1000L)));
        unit(sb, " dtk");
        return sb;
    }

    private void unit(SpannableStringBuilder sb, String s) {
        int a = sb.length();
        sb.append(s);
        sb.setSpan(new RelativeSizeSpan(0.425f), a, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Dz.mut()), a, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    // ---------------------------------------------------------------- kartu angka

    private static final class Tile {
        final int icon, color;
        final String value, unit, label;

        Tile(int icon, int color, String value, String unit, String label) {
            this.icon = icon;
            this.color = color;
            this.value = value;
            this.unit = unit;
            this.label = label;
        }
    }

    /** Hanya angka yang benar-benar tercatat; yang tidak ada disembunyikan. Null bila tidak ada satu pun. */
    private View statTiles(SessionLog.Entry e) {
        List<Tile> list = new ArrayList<>();
        int ping = SessionLog.avg(e.ping);
        if (ping >= 0) list.add(new Tile(R.drawable.dz_wifi, Dz.OK, String.valueOf(ping), "ms", "Ping rata-rata"));
        if (e.peakTemp > 0f) {
            list.add(new Tile(R.drawable.dz_temp, Dz.WARN, String.valueOf(Math.round(e.peakTemp)), "°C", "Suhu puncak"));
        }
        if (e.battStart > 0 || e.battEnd > 0) {
            int drop = e.battStart - e.battEnd;
            String v = drop > 0 ? "−" + drop : (drop < 0 ? "+" + (-drop) : "0");
            list.add(new Tile(R.drawable.dz_battery, Dz.PRI, v, "%", drop < 0 ? "Baterai terisi" : "Baterai terpakai"));
        }
        if (e.cpuAvg >= 0 || e.gpuAvg >= 0) {
            String v = (e.cpuAvg >= 0 ? String.valueOf(e.cpuAvg) : "—") + " / " + (e.gpuAvg >= 0 ? String.valueOf(e.gpuAvg) : "—");
            list.add(new Tile(R.drawable.dz_cpu, 0xFF7C5CFF, v, "%", "CPU / GPU"));
        }
        int n = list.size();
        if (n == 0) return null;
        int cols = (n == 2 || n == 4) ? 2 : 3;
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < n; i += cols) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = 0; j < cols; j++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (j > 0) lp.setMarginStart(dp(10));
                if (i + j < n) {
                    row.addView(miniStat(list.get(i + j)), lp);
                } else {
                    row.addView(new View(this), lp);
                }
            }
            all.addView(row, Dz.mw(this, i == 0 ? 0 : 10));
        }
        return all;
    }

    private View miniStat(Tile t) {
        LinearLayout box = Dz.cardBox(this);
        box.setPadding(dp(12), dp(13), dp(12), dp(13));
        FrameLayout tile = Dz.iconTile(this, t.icon, t.color, true, 28, 9);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(28), dp(28));
        tl.bottomMargin = dp(9);
        box.addView(tile, tl);

        SpannableStringBuilder sb = new SpannableStringBuilder(t.value);
        int a = sb.length();
        sb.append(' ').append(t.unit);
        sb.setSpan(new RelativeSizeSpan(0.6f), a, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Dz.mut()), a, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView v = Dz.t(this, sb, 20, Dz.ink(), 700);
        v.setSingleLine(true);
        v.setLetterSpacing(-0.02f);
        box.addView(v);

        TextView l = Dz.t(this, t.label, 11.5f, Dz.mut(), 500);
        l.setMaxLines(2);
        l.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(l, Dz.mw(this, 2));
        return box;
    }

    // ---------------------------------------------------------------- grafik

    private int[] dataOf(SessionLog.Entry e, int i) {
        switch (i) {
            case 0: return e.fps;
            case 1: return e.ping;
            case 2: return e.temp10;
            default: return e.cpu;
        }
    }

    private View chartCard(final SessionLog.Entry e) {
        LinearLayout card = Dz.cardBox(this);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        // seri yang bisa ditampilkan: Ping dulu, lalu FPS, Suhu, CPU; sesi di bawah 1 menit tanpa grafik
        List<Integer> av = new ArrayList<>();
        if (e.durMs >= 60000L) {
            int[] order = {1, 0, 2, 3};
            for (int i : order) {
                if (SessionLog.count(dataOf(e, i)) >= 2) av.add(i);
            }
        }
        avail = new int[av.size()];
        for (int i = 0; i < avail.length; i++) avail[i] = av.get(i);

        if (avail.length == 0) {
            card.addView(Dz.t(this, "Grafik sesi", 16.5f, Dz.ink(), 700));
            String msg = e.durMs < 60000L
                    ? "Sesi ini terlalu singkat untuk grafik. Grafik muncul untuk sesi di atas 1 menit, angka ringkasannya tetap tersimpan di halaman ini."
                    : "Belum ada data grafik yang tercatat untuk sesi ini.";
            card.addView(Dz.body(this, msg, 13, Dz.mut()), Dz.mw(this, 8));
            return card;
        }

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        chartTitle = Dz.t(this, "", 16.5f, Dz.ink(), 700);
        head.addView(chartTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chartCount = Dz.t(this, "", 11.5f, Dz.mut(), 600);
        head.addView(chartCount);
        View inf = Patokan.infoButton(this);
        ((LinearLayout.LayoutParams) inf.getLayoutParams()).leftMargin = dp(8);
        head.addView(inf);
        card.addView(head);

        if (avail.length > 1) {
            String[] names = new String[avail.length];
            for (int i = 0; i < avail.length; i++) names[i] = NAMES[avail[i]];
            seg = new DzSeg(this, names, 0, 30, new DzSeg.OnPick() {
                @Override public void pick(int index) {
                    selectSeries(index);
                }
            });
            card.addView(seg, Dz.mw(this, 12));
        }

        chart = new SesiChartView(this);
        card.addView(chart, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
        ((LinearLayout.LayoutParams) chart.getLayoutParams()).topMargin = dp(8);

        // terendah, rata-rata, tertinggi
        View line = new View(this);
        line.setBackgroundColor(Dz.line());
        card.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        ((LinearLayout.LayoutParams) line.getLayoutParams()).topMargin = dp(12);
        LinearLayout mm = new LinearLayout(this);
        mm.setOrientation(LinearLayout.HORIZONTAL);
        mm.setPadding(0, dp(12), 0, 0);
        stMin = mmCol(mm, "Terendah");
        stAvg = mmCol(mm, "Rata-rata");
        stMax = mmCol(mm, "Tertinggi");
        card.addView(mm, Dz.mw(this, 0));

        TextView note = Dz.body(this, "Dicatat tiap " + SessionLog.STEP_S + " detik selama mode game. "
                + "Ping diukur ke server game bila terbaca, bila tidak ke server publik.", 11.5f, Dz.mut());
        card.addView(note, Dz.mw(this, 12));

        selectSeries(0);
        return card;
    }

    private TextView mmCol(LinearLayout parent, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.addView(Dz.t(this, label, 11.5f, Dz.mut(), 500));
        TextView v = Dz.t(this, "—", 15, Dz.ink(), 700);
        v.setSingleLine(true);
        col.addView(v, Dz.wrap(this, 2, 0));
        parent.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return v;
    }

    private void selectSeries(int pos) {
        if (entry == null || chart == null || pos < 0 || pos >= avail.length) return;
        int i = avail[pos];
        int[] d = dataOf(entry, i);
        if (seg != null) seg.select(pos);
        chartTitle.setText(NAMES[i] + " selama sesi");
        chartCount.setText(SessionLog.count(d) + " sampel");
        chart.setSeries(d, COLORS[i], i, (int) DIV[i]);
        chart.animateIn();
        int avg = SessionLog.avg(d), mn = SessionLog.min(d), mx = SessionLog.max(d);
        stAvg.setText(fmt(i, avg));
        stMin.setText(fmt(i, mn));
        stMax.setText(fmt(i, mx));
        stMin.setTextColor(zoneInk(i, mn, (int) DIV[i]));
        stAvg.setTextColor(zoneInk(i, avg, (int) DIV[i]));
        stMax.setTextColor(zoneInk(i, mx, (int) DIV[i]));
    }

    private static int zoneInk(int series, int v, int div) {
        if (v < 0) return Dz.ink();
        return Patokan.color(Patokan.series(series, v / (float) div));
    }

    private static String fmt(int series, int v) {
        if (v < 0) return "—";
        switch (series) {
            case 0: return v + " fps";
            case 1: return v + " ms";
            case 2: return SessionLog.dec1(v / (double) DIV[2]) + "°C";
            default: return v + "%";
        }
    }

    // ---------------------------------------------------------------- penilaian sesi

    /** Penilaian dari data FPS: persen waktu lancar (55 fps ke atas), turun (30 sampai 54), berat (di bawah 30). */
    private View ratingCard(SessionLog.Entry e) {
        int n = SessionLog.count(e.fps);
        if (n < 2) return null;
        int smooth = 0, drop = 0;
        for (int x : e.fps) {
            if (x < 0) continue;
            if (x >= 55) smooth++;
            else if (x >= 30) drop++;
        }
        int ps = Math.round(smooth * 100f / n);
        int pd = Math.round(drop * 100f / n);
        if (ps + pd > 100) pd = 100 - ps;
        int ph = 100 - ps - pd;

        String verdict;
        int vcol;
        if (ps >= 85) {
            verdict = "Mulus";
            vcol = Dz.OK;
        } else if (ps >= 60) {
            verdict = "Cukup lancar";
            vcol = Dz.WARN;
        } else {
            verdict = "Kurang lancar";
            vcol = Dz.BAD;
        }
        LinearLayout card = Dz.cardBox(this);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Dz.t(this, "Penilaian sesi", 16.5f, Dz.ink(), 700),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Dz.chip(this, verdict, Dz.tint(vcol, 0.14f), vcol, 12));
        card.addView(head);

        StringBuilder sb = new StringBuilder("FPS tetap di atas 55 selama " + ps + "% waktu bermain.");
        int ping = SessionLog.avg(e.ping);
        if (ping >= 0) sb.append(" Ping rata-rata ").append(ping).append(" ms, ").append(pingWord(ping)).append('.');
        card.addView(Dz.body(this, sb.toString(), 13.5f, Dz.mut()), Dz.mw(this, 8));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        int[] w = {ps, pd, ph};
        int[] colr = {Dz.OK, Dz.WARN, Dz.BAD};
        boolean first = true;
        for (int i = 0; i < 3; i++) {
            if (w[i] <= 0) continue;
            View sg = new View(this);
            sg.setBackground(Dz.solid(this, colr[i], 5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w[i]);
            if (!first) lp.setMarginStart(dp(2));
            first = false;
            bar.addView(sg, lp);
            if (Motion.enabled(this)) {
                sg.setPivotX(0f);
                sg.setScaleX(0f);
                sg.animate().scaleX(1f).setStartDelay(300 + i * 100L).setDuration(900)
                        .setInterpolator(Motion.IOS).start();
            }
        }
        card.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));
        ((LinearLayout.LayoutParams) bar.getLayoutParams()).topMargin = dp(14);

        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.HORIZONTAL);
        legend.addView(Dz.t(this, ps + "% lancar", 11.5f, Dz.mut(), 600));
        legend.addView(Dz.t(this, pd + "% turun", 11.5f, Dz.mut(), 600), Dz.wrap(this, 0, 14));
        legend.addView(Dz.t(this, ph + "% berat", 11.5f, Dz.mut(), 600), Dz.wrap(this, 0, 14));
        card.addView(legend, Dz.mw(this, 10));
        return card;
    }

    private static String pingWord(int ping) {
        return ping <= 70 ? "bagus untuk game online" : (ping <= 130 ? "masih cukup untuk game online" : "agak tinggi");
    }

    // ---------------------------------------------------------------- yang dikerjakan GameBoost

    private View doneCard(SessionLog.Entry e) {
        boolean hasRam = e.ramMb > 0;
        boolean hasFrozen = e.frozen > 0 || e.requested > 0;
        boolean hasMissed = e.missed > 0;
        if (!hasRam && !hasFrozen && !hasMissed) return null;

        LinearLayout card = Dz.cardBox(this);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.addView(Dz.t(this, "Yang dilakukan GameBoost", 16.5f, Dz.ink(), 700));
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        card.addView(rows, Dz.mw(this, 6));

        boolean first = true;
        if (hasFrozen) {
            String frozen;
            if (e.frozen > 0) frozen = e.requested >= e.frozen ? e.frozen + " dari " + e.requested : String.valueOf(e.frozen);
            else frozen = e.requested + " dihentikan";
            rows.addView(actRow(R.drawable.dz_snow, "Aplikasi dibekukan", "", frozen, first));
            first = false;
        }
        rows.addView(actRow(R.drawable.dz_bell, "Notifikasi ditahan", hasMissed ? e.missedTop : "",
                String.valueOf(Math.max(0, e.missed)), first));
        first = false;
        if (hasRam) {
            String ram = e.ramMb >= 1024 ? SessionLog.dec1(e.ramMb / 1024.0) + " GB" : e.ramMb + " MB";
            rows.addView(actRow(R.drawable.dz_ram, "RAM dilegakan", "", ram, first));
        }
        return card;
    }

    private View actRow(int iconRes, String label, String sub, String value, boolean first) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        if (!first) {
            View ln = new View(this);
            ln.setBackgroundColor(Dz.line());
            wrap.addView(ln, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        }
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(11), 0, dp(11));
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(Dz.PRI);
        r.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setPadding(dp(12), 0, dp(8), 0);
        mid.addView(Dz.t(this, label, 14, Dz.ink(), 400));
        if (sub != null && !sub.isEmpty()) {
            TextView st = Dz.t(this, sub, 11.5f, Dz.mut(), 400);
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            st.setPadding(0, dp(1), 0, 0);
            mid.addView(st);
        }
        r.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = Dz.t(this, value, 14, Dz.ink(), 700);
        v.setSingleLine(true);
        r.addView(v);
        wrap.addView(r);
        return wrap;
    }

    // ---------------------------------------------------------------- bagikan

    /** Lembar bawah berisi kartu bagikan (gambar yang sama dengan yang dikirim dan disimpan) lalu tombolnya. */
    private void openShare() {
        if (entry == null || isFinishing() || isDestroyed()) return;
        if (shareSheet != null && shareSheet.isShowing()) return;
        if (poster == null) {
            try {
                poster = SessionPoster.render(this, entry);
            } catch (Throwable t) {
                Dz.toast(this, "Gambar gagal dibuat", 2);
                return;
            }
        }
        final DzSheet sh = DzSheet.bottom(this);
        shareSheet = sh;
        LinearLayout b = sh.box();

        final int radius = dp(22);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(poster);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setContentDescription("Pratinjau kartu bagikan");
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        iv.setClipToOutline(true);
        b.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        btnShare = new DzBtn(this, DzBtn.PRIMARY, "Bagikan", R.drawable.dz_share);
        btnShare.setOnClickListener(v -> startOut(ACT_SHARE));
        b.addView(btnShare, Dz.mw(this, 16));
        btnSave = new DzBtn(this, DzBtn.SOFT, "Simpan ke Galeri", R.drawable.dz_download);
        btnSave.setOnClickListener(v -> startOut(ACT_SAVE));
        b.addView(btnSave, Dz.mw(this, 8));
        DzBtn close = new DzBtn(this, DzBtn.GHOST, "Tutup", 0);
        close.setOnClickListener(v -> sh.dismiss());
        b.addView(close, Dz.mw(this, 2));

        sh.onClose(new Runnable() {
            @Override public void run() {
                if (shareSheet == sh) shareSheet = null;
                btnShare = null;
                btnSave = null;
            }
        });
        sh.show();
    }

    private void setBusy(boolean on, int act) {
        busy = on;
        busyAct = act;
        if (btnShare != null) {
            btnShare.setActive(!on);
            btnShare.setLabel(on && act == ACT_SHARE ? "Menyiapkan…" : "Bagikan");
        }
        if (btnSave != null) {
            btnSave.setActive(!on);
            btnSave.setLabel(on && act == ACT_SAVE ? "Menyimpan…" : "Simpan ke Galeri");
        }
    }

    /** Simpan ke album GameBoost di Galeri (sekali saja), lalu dibagikan atau cukup diberi tahu. */
    private void startOut(final int act) {
        if (entry == null || poster == null || busy) return;
        if (posterUri != null) {
            finishOut(act, posterUri);
            return;
        }
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingAct = act;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        setBusy(true, act);
        final Bitmap bmp = poster;
        final String name = SessionPoster.fileName(entry);
        final Context app = getApplicationContext();
        final Uri[] out = new Uri[1];
        final String[] err = new String[1];
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    out[0] = SessionPoster.saveToGallery(app, bmp, name);
                } catch (Throwable t) {
                    err[0] = t.getMessage() == null ? "Gagal menyimpan" : t.getMessage();
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        setBusy(false, 0);
                        if (err[0] != null) {
                            closeSheet();
                            Dz.toast(SessionDetailActivity.this, "Gagal menyimpan: " + err[0], 2);
                            return;
                        }
                        posterUri = out[0];
                        if (act == ACT_SHARE && out[0] == null) {
                            closeSheet();
                            Dz.toast(SessionDetailActivity.this, "Gambar tersimpan di Galeri, buka dari sana untuk dibagikan", 2);
                            return;
                        }
                        finishOut(act, out[0]);
                    }
                });
            }
        }, "gb-save-gallery").start();
    }

    private void finishOut(int act, Uri uri) {
        if (act == ACT_SHARE) {
            launchShare(uri);
        } else {
            closeSheet();
            Dz.toast(this, "Gambar disimpan ke Galeri", 1);
        }
    }

    private void closeSheet() {
        if (shareSheet != null) shareSheet.dismiss();
    }

    /** Intent.ACTION_SEND dengan gambar PNG dari Galeri (Uri MediaStore, izin baca diberikan ke aplikasi tujuan). */
    private void launchShare(Uri uri) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.setClipData(ClipData.newRawUri("GameBoost", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Bagikan gambar"));
            closeSheet();
        } catch (ActivityNotFoundException ex) {
            closeSheet();
            Dz.toast(this, "Tidak ada aplikasi untuk membagikan gambar", 2);
        } catch (Exception ex) {
            closeSheet();
            Dz.toast(this, "Gagal membuka menu bagikan", 2);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_STORAGE) return;
        int act = pendingAct;
        pendingAct = 0;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (act != 0) startOut(act);
        } else {
            closeSheet();
            Dz.toast(this, "Izin penyimpanan dibutuhkan untuk menyimpan ke Galeri", 2);
        }
    }

    // ---------------------------------------------------------------- hapus

    private void confirmDelete() {
        if (entry == null || deleting) return;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(entry.id);
        String when = SessionLog.DAY_LONG[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " "
                + SessionLog.MONTH[c.get(Calendar.MONTH)] + " pukul " + SessionLog.clock(entry.id);
        DzSheet.confirm(this, R.drawable.dz_trash, Dz.BAD, "Hapus catatan ini?",
                gameName(entry) + ", " + when + ". Tidak bisa dikembalikan.", "Hapus", "Batal", true,
                new DzSheet.Yes() {
                    @Override public void run() {
                        deleteNow();
                    }
                });
    }

    private void deleteNow() {
        if (entry == null || deleting) return;
        deleting = true;
        final long id = entry.id;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                SessionLog.delete(app, id);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        Dz.toast(SessionDetailActivity.this, "Catatan dihapus", 1);
                        ui.postDelayed(new Runnable() {
                            @Override public void run() {
                                if (!isFinishing() && !isDestroyed()) finish();
                            }
                        }, 450);
                    }
                });
            }
        }, "gb-delete-session").start();
    }
}
