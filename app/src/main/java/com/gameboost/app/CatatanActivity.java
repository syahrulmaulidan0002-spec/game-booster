package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Catatan: riwayat bermain. Pilihan 7 atau 30 hari, kartu "hari ini" dengan petir, grafik batang lama main,
 * tiga angka, bukti manfaat, jam main favorit, game yang paling sering dimainkan, dan daftar sesi per hari.
 * Ketuk sesi untuk membuka detailnya, tekan lama untuk menghapusnya. Semua angka dari SessionLog (data nyata).
 */
public class CatatanActivity extends Activity {

    private static final int SHOW_FIRST = 8;
    /** Warna legenda "paling sering dimainkan": biru, hijau kebiruan, kuning, abu-abu (Lainnya). */
    private static final int[] SHARE_COLORS = {0xFF1E7CF2, 0xFF12B5B0, 0xFFF5B301, 0xFF9AA8BF};

    private boolean createdDark;
    private Dz.Page pg;
    private LinearLayout host;            // isi yang dibangun ulang
    private DzSeg seg;
    private FrameLayout trash;
    private TextView binfo1, binfo2;      // keterangan batang terpilih
    private List<SessionLog.Entry> all = new ArrayList<>();
    private int days = 7;
    private int selDay = -1;              // indeks batang terpilih (-1 = hari ini)
    private boolean showAll = false;
    private boolean loaded = false;
    private boolean firstBuild = true;
    private boolean animate = true;       // animasi masuk (hanya saat pertama dibuka dan saat ganti 7/30 hari)
    private long loadToken = 0;
    private float[] perDayMin = new float[0];
    private StreakBadge streakBadge;      // lencana streak di header (tersembunyi bila belum ada rentetan)
    private StreakShare streakShare;
    private int streakNow = 0;
    private boolean celebrating = false;
    private StreakCelebration celebration;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createdDark = Tone.dark;
        pg = Dz.page(this, Ui.TAB_LOG);

        trash = Dz.roundBtn(this, R.drawable.dz_trash, Dz.ink());
        trash.setContentDescription("Hapus catatan");
        trash.setOnClickListener(v -> confirmDeleteAll());
        trash.setVisibility(View.INVISIBLE);
        streakShare = new StreakShare(this);
        streakBadge = new StreakBadge(this);
        streakBadge.setVisibility(View.GONE);
        streakBadge.setOnClickListener(v -> {
            if (streakNow > 0) streakShare.open(streakNow);
        });
        streakBadge.setOnLongClickListener(v -> {
            if (streakNow >= 3) celebrateStreak(streakNow / 3 * 3);
            return streakNow >= 3;
        });
        LinearLayout hdRight = new LinearLayout(this);
        hdRight.setOrientation(LinearLayout.HORIZONTAL);
        hdRight.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bl = StreakBadge.lp(this);
        bl.setMarginEnd(dp(8) - Math.round(StreakBadge.PAD_DP * getResources().getDisplayMetrics().density));
        hdRight.addView(streakBadge, bl);
        hdRight.addView(trash, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout hd = Dz.header(this, null, "Catatan", "Riwayat main", hdRight);
        pg.content.addView(hd);

        seg = new DzSeg(this, new String[]{"7 hari", "30 hari"}, 0, 34, new DzSeg.OnPick() {
            @Override public void pick(int index) {
                days = index == 0 ? 7 : 30;
                selDay = -1;
                showAll = false;
                animate = true;
                build();
            }
        });
        seg.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = Dz.mw(this, 0);
        sl.bottomMargin = dp(14);
        pg.content.addView(seg, sl);

        host = new LinearLayout(this);
        host.setOrientation(LinearLayout.VERTICAL);
        pg.content.addView(host, Dz.mw(this, 0));

        setContentView(pg.root);
        Motion.rise(hd, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        if (Tone.wantDark(getApplicationContext()) != createdDark) {
            recreate();
            return;
        }
        reload();
    }

    @Override
    protected void onDestroy() {
        if (celebration != null) celebration.dismissNow();
        if (streakShare != null) streakShare.dismiss();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (streakShare != null) streakShare.onPermission(requestCode, grantResults);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void reload() {
        final long token = ++loadToken;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<SessionLog.Entry> list = new ArrayList<>(SessionLog.loadAll(app));
                Collections.sort(list, new Comparator<SessionLog.Entry>() {
                    @Override public int compare(SessionLog.Entry a, SessionLog.Entry b) {
                        return Long.compare(b.id, a.id);      // terbaru di atas
                    }
                });
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed() || token != loadToken) return;
                        all = list;
                        loaded = true;
                        animate = firstBuild;
                        build();
                    }
                });
            }
        }, "gb-load-catatan").start();
    }

    // ---------------------------------------------------------------- susunan

    private LinearLayout.LayoutParams block(float topDp) {
        return Dz.mw(this, topDp);
    }

    private void build() {
        host.removeAllViews();
        boolean has = loaded && !all.isEmpty();
        trash.setVisibility(has ? View.VISIBLE : View.INVISIBLE);
        seg.setVisibility(has ? View.VISIBLE : View.GONE);
        seg.select(days == 7 ? 0 : 1);
        if (!loaded) return;
        if (!has) {
            updateStreak(0);
            host.addView(emptyState(), block(0));
            if (animate) Motion.stagger(host, 60);
            firstBuild = false;
            return;
        }

        long now = System.currentTimeMillis();
        long today = SessionLog.dayIndex(now);
        long from = today - days + 1;
        long prevFrom = from - days;

        float[] perDay = new float[days];
        long totalMs = 0, prevMs = 0, todayMs = 0;
        Map<String, Long> byGame = new LinkedHashMap<>();
        Map<String, Integer> sessionsOf = new HashMap<>();
        Map<String, String> pkgOf = new HashMap<>();
        long[] perHourSec = new long[24];
        long pingSum = 0, pingN = 0, ramMb = 0, missed = 0, frozenSum = 0;
        float peakTemp = 0f;
        List<SessionLog.Entry> inRange = new ArrayList<>();
        for (SessionLog.Entry e : all) {
            long d = SessionLog.dayIndex(e.id);
            if (d >= from && d <= today) {
                perDay[(int) (d - from)] += e.durMs / 60000f;
                totalMs += e.durMs;
                if (d == today) todayMs += e.durMs;
                inRange.add(e);
                String key = e.label.isEmpty() ? "Game" : e.label;
                Long old = byGame.get(key);
                byGame.put(key, (old == null ? 0L : old) + e.durMs);
                Integer cnt = sessionsOf.get(key);
                sessionsOf.put(key, cnt == null ? 1 : cnt + 1);
                if (!pkgOf.containsKey(key) && !e.pkg.isEmpty()) pkgOf.put(key, e.pkg);
                addHours(perHourSec, e);
                for (int p : e.ping) {
                    if (p >= 0) {
                        pingSum += p;
                        pingN++;
                    }
                }
                ramMb += Math.max(0, e.ramMb);
                missed += Math.max(0, e.missed);
                frozenSum += e.frozen > 0 ? e.frozen : Math.max(0, e.requested);
                if (e.peakTemp > peakTemp) peakTemp = e.peakTemp;
            } else if (d >= prevFrom && d < from) {
                prevMs += e.durMs;
            }
        }
        perDayMin = perDay;

        int streak = SessionLog.streakDays(all);
        updateStreak(streak);
        host.addView(heroCard(totalMs, prevMs, todayMs), block(0));
        host.addView(chartCard(perDay), block(12));

        int sessions = inRange.size();
        if (sessions > 0) {
            host.addView(statsRow(sessions, pingN > 0 ? (int) Math.round((double) pingSum / pingN) : -1, peakTemp),
                    block(12));
            int frozenAvg = (int) Math.round((double) frozenSum / sessions);
            if (ramMb > 0 || frozenAvg > 0 || missed > 0) {
                host.addView(proofCard(ramMb, frozenAvg, (int) Math.min(Integer.MAX_VALUE, missed)), block(12));
            }
        }
        if (totalMs > 0) {
            host.addView(hoursCard(perHourSec), block(12));
            host.addView(shareCard(byGame, sessionsOf, totalMs), block(12));
        }
        addSessions(inRange);

        if (animate) Motion.stagger(host, 60);
        firstBuild = false;
    }

    // ---------------------------------------------------------------- streak

    /** Perbarui lencana di header, lalu rayakan bila rentetan baru mencapai kelipatan 3 hari yang belum dirayakan. */
    private void updateStreak(int streak) {
        boolean changed = streak != streakNow;
        streakNow = streak;
        if (streak <= 0) {
            streakBadge.setVisibility(View.GONE);
            return;
        }
        streakBadge.setVisibility(View.VISIBLE);
        if (changed || streakBadge.days() != streak) streakBadge.setDays(streak, animate);
        int m = streak / 3 * 3;
        android.content.SharedPreferences pr = Prefs.get(this);
        int last = pr.getInt("streak_done", 0);
        if (streak < last) {                         // rentetan putus lalu mulai lagi
            last = 0;
            pr.edit().putInt("streak_done", 0).apply();
        }
        if (m >= 3 && m > last && !celebrating) {
            pr.edit().putInt("streak_done", m).apply();
            final int mm = m;
            host.postDelayed(new Runnable() {
                @Override public void run() {
                    celebrateStreak(mm);
                }
            }, 450);
        }
    }

    private void celebrateStreak(final int d) {
        if (celebrating || isFinishing() || isDestroyed()) return;
        celebrating = true;
        celebration = StreakCelebration.show(this, d, new Runnable() {
            @Override public void run() {
                streakShare.open(d);
            }
        }, new Runnable() {
            @Override public void run() {
                celebrating = false;
                celebration = null;
            }
        });
        if (celebration == null) celebrating = false;
    }

    /** Bagi lama sesi ke jam-jam yang dilewatinya (detik per jam, 0..23, menurut jam di HP). */
    private static void addHours(long[] perHourSec, SessionLog.Entry e) {
        long s = e.id;
        long end = e.id + Math.max(0, e.durMs);
        Calendar c = Calendar.getInstance();
        int guard = 0;
        while (s < end && guard++ < 48) {
            c.setTimeInMillis(s);
            int h = c.get(Calendar.HOUR_OF_DAY);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            c.add(Calendar.HOUR_OF_DAY, 1);
            long to = Math.min(end, c.getTimeInMillis());
            if (to <= s) break;
            perHourSec[h] += (to - s) / 1000L;
            s = to;
        }
    }

    // ---------------------------------------------------------------- pembantu teks

    /** Kartu isi 16 dp seperti ".card.pad" di prototipe. */
    private LinearLayout padCard() {
        LinearLayout c = Dz.cardBox(this);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        return c;
    }

    /** "angka" lalu satuan kecil berwarna (mis. 41 ms, 1,8 GB). */
    private static CharSequence numUnit(String num, String unit, float ratio, int unitColor) {
        if (unit == null || unit.isEmpty()) return num;
        SpannableStringBuilder sb = new SpannableStringBuilder(num);
        int s = sb.length();
        sb.append(' ').append(unit);
        sb.setSpan(new RelativeSizeSpan(ratio), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(unitColor), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private static void smallUnit(SpannableStringBuilder sb, String u, boolean gap) {
        int s = sb.length();
        sb.append(' ').append(u);
        if (gap) sb.append("  ");
        sb.setSpan(new RelativeSizeSpan(17f / 40f), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Dz.mut()), s, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** "8 j 22 m" dengan huruf satuan dikecilkan, dari jumlah menit. */
    private static CharSequence bigDur(long min) {
        min = Math.max(0, min);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        long h = min / 60, r = min % 60;
        if (h > 0) {
            sb.append(String.valueOf(h));
            smallUnit(sb, "j", true);
        }
        sb.append(String.valueOf(r));
        smallUnit(sb, "m", false);
        return sb;
    }

    /** "22 m" atau "1 j 5 m". */
    private static String durShort(long min) {
        min = Math.max(0, min);
        long h = min / 60, r = min % 60;
        return h > 0 ? h + " j " + r + " m" : r + " m";
    }

    private void count(TextView tv, int to, long delay, Motion.Fmt fmt) {
        if (animate) Motion.countUp(tv, to, delay, fmt);
        else tv.setText(fmt.format(to));
    }

    private TextView capt(String s, int color) {
        TextView t = Dz.t(this, s, 11.5f, color, 700);
        t.setLetterSpacing(0.08f);
        return t;
    }

    // ---------------------------------------------------------------- kondisi kosong

    private View emptyState() {
        LinearLayout c = Dz.cardBox(this);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(24), dp(28), dp(24), dp(24));
        BoltView bolt = new BoltView(this).decoration(0xFF3C93FA, 0xFF1A6BDB, 230, true);
        c.addView(bolt, new LinearLayout.LayoutParams(dp(52), dp(96)));
        if (animate) bolt.animateIn(100);
        TextView t = Dz.t(this, "Belum ada catatan", 17, Dz.ink(), 700);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Dz.mw(this, 12));
        TextView s = Dz.body(this, "Mainkan game dengan Mode Game aktif. Begitu kamu keluar dari game, "
                + "catatan lama bermain, ping, suhu, dan baterai muncul di sini.", 13, Dz.mut());
        s.setGravity(Gravity.CENTER);
        c.addView(s, Dz.mw(this, 8));
        DzBtn go = new DzBtn(this, DzBtn.SOFT, "Ke Beranda", 0);
        go.setOnClickListener(v -> Ui.goTab(this, Ui.TAB_HOME));
        Motion.press(go);
        c.addView(go, Dz.mw(this, 18));
        return c;
    }

    // ---------------------------------------------------------------- hero "hari ini"

    private View heroCard(long totalMs, long prevMs, long todayMs) {
        LinearLayout card = padCard();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(capt(days == 7 ? "LAMA BERMAIN MINGGU INI" : "LAMA BERMAIN 30 HARI", Dz.mut()));

        TextView big = Dz.t(this, "", 40, Dz.ink(), 700);
        big.setLetterSpacing(-0.03f);
        big.setSingleLine(true);
        count(big, Math.round(totalMs / 60000f), 250, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return bigDur(v);
            }
        });
        left.addView(big, Dz.mw(this, 8));

        if (prevMs > 0) {
            int pct = Math.round((totalMs - prevMs) * 100f / prevMs);
            boolean up = pct >= 0;
            TextView chip = Dz.chip(this, (up ? "↑ " : "↓ ") + Math.abs(pct) + "% dari "
                            + (days == 7 ? "minggu lalu" : "30 hari lalu"),
                    up ? Dz.okBg() : Dz.track(), up ? Dz.OK : Dz.mut(), 12);
            LinearLayout.LayoutParams cl = Dz.wrap(this, 12, 0);
            left.addView(chip, cl);
        }
        String sub = days + " hari terakhir";
        left.addView(Dz.t(this, sub, 11.5f, Dz.mut(), 600), Dz.wrap(this, prevMs > 0 ? 8 : 12, 0));
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Petir "hari ini": terisi dari bawah menurut menit hari ini (penuh di 60 menit), angka di tengah.
        int todayMin = Math.round(todayMs / 60000f);
        LinearLayout gcol = new LinearLayout(this);
        gcol.setOrientation(LinearLayout.VERTICAL);
        gcol.setGravity(Gravity.CENTER_HORIZONTAL);
        BoltView bolt = new BoltView(this).decoration(0xFF5CB8FF, 0xFF1A6BDB, 255, false)
                .gauge(Math.min(1f, todayMin / 60f));
        bolt.setCount(todayMin, "", 17f, 9f);
        gcol.addView(bolt, new LinearLayout.LayoutParams(dp(54), dp(100)));
        if (animate) bolt.animateIn(300);
        gcol.addView(Dz.t(this, "hari ini", 11.5f, Dz.mut(), 600), Dz.wrap(this, 6, 0));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gl.setMarginStart(dp(14));
        row.addView(gcol, gl);
        card.addView(row);
        return card;
    }

    // ---------------------------------------------------------------- grafik batang

    private String dayLabel(int idx) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, -(days - 1 - idx));
        return SessionLog.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " "
                + SessionLog.MONTH[c.get(Calendar.MONTH)];
    }

    private View chartCard(float[] perDay) {
        LinearLayout card = padCard();
        final int last = perDay.length - 1;
        int sel = selDay < 0 || selDay > last ? last : selDay;

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        binfo1 = Dz.t(this, dayLabel(sel), 13.5f, Dz.ink(), 700);
        info.addView(binfo1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        binfo2 = Dz.t(this, durShort(Math.round(perDay[sel])), 13.5f, Dz.PRI, 700);
        info.addView(binfo2);
        View inf = Patokan.infoButton(this);
        ((LinearLayout.LayoutParams) inf.getLayoutParams()).leftMargin = dp(10);
        info.addView(inf);
        card.addView(info, Dz.mw(this, 2));

        String[] labels = new String[days];
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < days; i++) {
            c.setTimeInMillis(System.currentTimeMillis());
            c.add(Calendar.DAY_OF_MONTH, -(days - 1 - i));
            labels[i] = days == 7 ? SessionLog.DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1] : "";
        }
        CatatanBarChart chart = new CatatanBarChart(this);
        chart.setData(perDay, labels, days == 30);
        chart.setSelected(sel);
        chart.setOnPick(new CatatanBarChart.OnPick() {
            @Override public void pick(int index) {
                selDay = index;
                binfo1.setText(dayLabel(index));
                binfo2.setText(durShort(Math.round(perDayMin[index])));
                if (Motion.enabled(CatatanActivity.this)) {
                    binfo2.setAlpha(0.3f);
                    binfo2.setTranslationY(dp(4));
                    binfo2.animate().alpha(1f).translationY(0f).setDuration(300).setInterpolator(Motion.IOS).start();
                }
            }
        });
        LinearLayout.LayoutParams chl = Dz.mw(this, 14);
        chl.height = dp(172);
        card.addView(chart, chl);
        if (animate) chart.animateIn();

        if (days == 30) {
            LinearLayout ax = new LinearLayout(this);
            ax.setOrientation(LinearLayout.HORIZONTAL);
            Calendar f = Calendar.getInstance();
            f.add(Calendar.DAY_OF_MONTH, -29);
            ax.addView(Dz.t(this, f.get(Calendar.DAY_OF_MONTH) + " " + SessionLog.MONTH[f.get(Calendar.MONTH)],
                    10.5f, Dz.mut(), 600), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ax.addView(Dz.t(this, "Hari ini", 10.5f, Dz.mut(), 600));
            card.addView(ax, Dz.mw(this, 6));
        }
        return card;
    }

    // ---------------------------------------------------------------- tiga kartu angka

    private View statsRow(int sessions, int pingAvg, float peakTemp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        row.addView(miniStat(R.drawable.dz_game, Dz.PRI, sessions, "", "Sesi main", 300), tileLp(0));

        String pingLabel = "Ping rata-rata";
        if (pingAvg >= 0) {
            pingLabel = pingAvg <= 70 ? "Ping bagus" : (pingAvg <= 130 ? "Ping sedang" : "Ping tinggi");
        }
        row.addView(miniStat(R.drawable.dz_wifi, Dz.OK, pingAvg, "ms", pingLabel, 360), tileLp(10));

        int temp = peakTemp > 0f ? Math.round(peakTemp) : -1;
        row.addView(miniStat(R.drawable.dz_temp, Dz.WARN, temp, "°C", "Suhu puncak", 420), tileLp(10));
        return row;
    }

    private LinearLayout.LayoutParams tileLp(float startDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        l.setMarginStart(dp(startDp));
        return l;
    }

    /** Kartu angka kecil. value < 0 = tidak ada data (ditulis "—"). */
    private View miniStat(int iconRes, int color, int value, final String unit, String label, long delay) {
        LinearLayout t = Dz.cardBox(this);
        t.setPadding(dp(12), dp(13), dp(12), dp(13));
        FrameLayout tile = Dz.iconTile(this, iconRes, color, true, 28, 9);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(28), dp(28));
        tl.bottomMargin = dp(9);
        t.addView(tile, tl);

        TextView v = Dz.t(this, "", 20, value >= 0 ? Dz.ink() : Dz.mut(), 700);
        v.setSingleLine(true);
        v.setLetterSpacing(-0.02f);
        if (value >= 0) {
            count(v, value, delay, new Motion.Fmt() {
                @Override public CharSequence format(int x) {
                    return numUnit(String.valueOf(x), unit, 0.6f, Dz.mut());
                }
            });
        } else {
            v.setText("—");
        }
        t.addView(v);
        TextView l = Dz.t(this, label, 11.5f, Dz.mut(), 500);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(l, Dz.mw(this, 2));
        return t;
    }

    // ---------------------------------------------------------------- bukti manfaat

    private View proofCard(long ramMb, int frozenAvg, int missed) {
        final int radius = dp(18);
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                Tone.dark ? new int[]{0xFF1B58B8, 0xFF0A2A6B} : new int[]{0xFF2A7FEA, 0xFF0E3F9F});
        g.setCornerRadius(radius);
        f.setBackground(g);
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        f.setClipToOutline(true);

        // Petir utuh di pojok kanan atas (62 x 112 dp, 14 dp dari tepi), di belakang isi.
        BoltView deco = new BoltView(this).decoration(0xFFFFFFFF, 0xFFFFFFFF, 43, true);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(62), dp(112), Gravity.TOP | Gravity.END);
        dl.topMargin = dp(14);
        dl.setMarginEnd(dp(14));
        f.addView(deco, dl);

        LinearLayout in = new LinearLayout(this);
        in.setOrientation(LinearLayout.VERTICAL);
        in.setPadding(dp(16), dp(18), dp(16), dp(16));
        in.addView(capt(days == 7 ? "BUKTI MANFAAT MINGGU INI" : "BUKTI MANFAAT 30 HARI", 0xB8FFFFFF));
        TextView title = Dz.t(this, "HP kamu lebih lega tiap kali main", 19, 0xFFFFFFFF, 700);
        title.setLetterSpacing(-0.015f);
        title.setMaxWidth(dp(200));
        title.setLineSpacing(0f, 1.05f);
        LinearLayout.LayoutParams tl = Dz.mw(this, 6);
        tl.bottomMargin = dp(14);
        in.addView(title, tl);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        int tenths = (int) Math.min(Integer.MAX_VALUE, Math.round(ramMb * 10.0 / 1024.0));
        tiles.addView(proofTile(tenths, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return numUnit(SessionLog.dec1(v / 10.0), "GB", 11f / 19f, 0xCCFFFFFF);
            }
        }, "RAM dilegakan", 500), tileLp(0));
        tiles.addView(proofTile(frozenAvg, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return numUnit(String.valueOf(v), "app", 11f / 19f, 0xCCFFFFFF);
            }
        }, "Dibekukan per sesi", 560), tileLp(8));
        tiles.addView(proofTile(missed, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return String.valueOf(v);
            }
        }, "Notifikasi ditahan", 620), tileLp(8));
        in.addView(tiles, Dz.mw(this, 0));
        f.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        f.setElevation(dp(6));
        if (Build.VERSION.SDK_INT >= 28) f.setOutlineSpotShadowColor(0xFF0E3F9F);
        if (animate) deco.animateIn(300);
        return f;
    }

    private View proofTile(int value, Motion.Fmt fmt, String label, long delay) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(Dz.solid(this, 0x21FFFFFF, 13));
        t.setPadding(dp(10), dp(10), dp(10), dp(9));
        TextView v = Dz.t(this, "", 19, 0xFFFFFFFF, 700);
        v.setSingleLine(true);
        v.setLetterSpacing(-0.02f);
        count(v, value, delay, fmt);
        t.addView(v);
        TextView l = Dz.t(this, label, 10.5f, 0xCCFFFFFF, 500);
        l.setLineSpacing(0f, 1.1f);
        t.addView(l, Dz.mw(this, 2));
        return t;
    }

    // ---------------------------------------------------------------- jam main favorit

    private View hoursCard(long[] perHourSec) {
        LinearLayout card = padCard();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        head.addView(Dz.t(this, "Jam main favorit", 16.5f, Dz.ink(), 700),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // Jendela 3 jam berurutan dengan waktu main terbanyak.
        int bestStart = 0;
        long best = -1;
        for (int h = 0; h <= 21; h++) {
            long s = perHourSec[h] + perHourSec[h + 1] + perHourSec[h + 2];
            if (s > best) {
                best = s;
                bestStart = h;
            }
        }
        if (best > 0) {
            TextView peak = Dz.t(this, String.format(Locale.US, "%02d.00–%02d.00", bestStart, (bestStart + 3) % 24)
                    + " · " + partOfDay(bestStart + 1), 11.5f, Dz.PRI, 700);
            peak.setSingleLine(true);
            head.addView(peak);
        }
        card.addView(head);

        CatatanHourBars hv = new CatatanHourBars(this);
        hv.setData(perHourSec, best > 0 ? bestStart : -1);
        LinearLayout.LayoutParams hvl = Dz.mw(this, 14);
        hvl.height = dp(78);
        card.addView(hv, hvl);
        if (animate) hv.animateIn();

        LinearLayout ax = new LinearLayout(this);
        ax.setOrientation(LinearLayout.HORIZONTAL);
        String[] hs = {"00", "06", "12", "18", "23"};
        for (int i = 0; i < hs.length; i++) {
            if (i > 0) ax.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
            ax.addView(Dz.t(this, hs[i], 10.5f, Dz.mut(), 600));
        }
        card.addView(ax, Dz.mw(this, 6));
        return card;
    }

    private static String partOfDay(int hour) {
        if (hour >= 4 && hour <= 10) return "Pagi";
        if (hour >= 11 && hour <= 14) return "Siang";
        if (hour >= 15 && hour <= 17) return "Sore";
        if (hour >= 18 && hour <= 23) return "Malam";
        return "Dini hari";
    }

    // ---------------------------------------------------------------- paling sering dimainkan

    private View shareCard(Map<String, Long> byGame, Map<String, Integer> sessionsOf, long totalMs) {
        LinearLayout card = padCard();
        card.addView(Dz.t(this, "Paling sering dimainkan", 16.5f, Dz.ink(), 700));

        List<Map.Entry<String, Long>> list = new ArrayList<>(byGame.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            @Override public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return Long.compare(b.getValue(), a.getValue());
            }
        });
        String[] names = new String[4];
        long[] vals = new long[4];
        int[] cnts = new int[4];
        int n = 0;
        for (int i = 0; i < list.size(); i++) {
            String key = list.get(i).getKey();
            Integer c = sessionsOf.get(key);
            int sc = c == null ? 0 : c;
            if (i < 3) {
                names[n] = key;
                vals[n] = list.get(i).getValue();
                cnts[n] = sc;
                n++;
            } else {
                if (n == 3) {
                    names[3] = "Lainnya";
                    n = 4;
                }
                vals[3] += list.get(i).getValue();
                cnts[3] += sc;
            }
        }

        final int sr = dp(7);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), sr);
            }
        });
        bar.setClipToOutline(true);
        boolean anim = animate && Motion.enabled(this);
        for (int i = 0; i < n; i++) {
            View s = new View(this);
            s.setBackgroundColor(SHARE_COLORS[i]);
            float w = Math.max(0.01f, vals[i] / (float) totalMs);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
            if (i > 0) lp.setMarginStart(dp(2));
            bar.addView(s, lp);
            if (anim) {
                s.setPivotX(0f);
                s.setScaleX(0f);
                s.animate().scaleX(1f).setStartDelay(400 + i * 80L).setDuration(1000)
                        .setInterpolator(Motion.IOS).start();
            }
        }
        LinearLayout.LayoutParams bl = Dz.mw(this, 14);
        bl.height = dp(12);
        bl.bottomMargin = dp(6);
        card.addView(bar, bl);

        for (int i = 0; i < n; i++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, dp(10), 0, dp(10));
            View dot = new View(this);
            dot.setBackground(Dz.solid(this, SHARE_COLORS[i], 3));
            r.addView(dot, new LinearLayout.LayoutParams(dp(10), dp(10)));
            TextView nm = Dz.t(this, names[i], 14, Dz.ink(), 600);
            nm.setSingleLine(true);
            nm.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            nl.setMarginStart(dp(10));
            r.addView(nm, nl);
            TextView cn = Dz.t(this, cnts[i] + " sesi", 12.5f, Dz.mut(), 500);
            cn.setSingleLine(true);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cl.setMarginStart(dp(10));
            r.addView(cn, cl);
            TextView pc = Dz.t(this, Math.round(vals[i] * 100f / totalMs) + "%", 14, Dz.ink(), 700);
            pc.setGravity(Gravity.END);
            pc.setSingleLine(true);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(38), ViewGroup.LayoutParams.WRAP_CONTENT);
            pl.setMarginStart(dp(10));
            r.addView(pc, pl);
            if (i > 0) card.addView(Dz.divider(this, 0), Dz.dividerLp(this, 0));
            card.addView(r, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    // ---------------------------------------------------------------- daftar sesi

    private void addSessions(List<SessionLog.Entry> list) {
        LinearLayout head = Dz.sectionRow(this, "Sesi", "Terbaru di atas");
        ((TextView) head.getChildAt(1)).setTextColor(Dz.PRI);
        ((TextView) head.getChildAt(1)).setTypeface(Dz.tf(700));
        ((LinearLayout.LayoutParams) head.getLayoutParams()).topMargin = dp(24);
        host.addView(head);

        if (list.isEmpty()) {
            TextView t = Dz.t(this, "Tidak ada sesi dalam " + days + " hari terakhir.", 13, Dz.mut(), 400);
            LinearLayout.LayoutParams lp = Dz.mw(this, 0);
            lp.setMarginStart(dp(6));
            host.addView(t, lp);
            return;
        }
        long today = SessionLog.dayIndex(System.currentTimeMillis());
        int limit = showAll ? list.size() : Math.min(SHOW_FIRST, list.size());
        long lastDay = Long.MIN_VALUE;
        LinearLayout group = null;
        for (int i = 0; i < limit; i++) {
            SessionLog.Entry e = list.get(i);
            long d = SessionLog.dayIndex(e.id);
            if (d != lastDay) {
                lastDay = d;
                TextView dh = capt(dayHead(d, today, e.id), Dz.mut());
                LinearLayout.LayoutParams dl = Dz.mw(this, 14);
                dl.setMarginStart(dp(6));
                dl.bottomMargin = dp(8);
                host.addView(dh, dl);
                group = Dz.cardBox(this);
                group.setClipToOutline(true);
                host.addView(group, Dz.mw(this, 0));
            } else if (group != null) {
                group.addView(Dz.divider(this, 66), Dz.dividerLp(this, 66));
            }
            if (group != null) group.addView(sessionRow(e));
        }
        if (!showAll && list.size() > limit) {
            TextView more = Dz.t(this, "Lihat semua (" + list.size() + ")", 14.5f, Dz.PRI, 700);
            more.setGravity(Gravity.CENTER);
            more.setBackground(Dz.card(this, 18));
            more.setClickable(true);
            more.setOnClickListener(v -> {
                showAll = true;
                animate = false;
                build();
            });
            Motion.press(more);
            LinearLayout.LayoutParams ml = Dz.mw(this, 12);
            ml.height = dp(48);
            host.addView(more, ml);
        }
    }

    private static String dayHead(long d, long today, long ms) {
        if (d == today) return "HARI INI";
        if (d == today - 1) return "KEMARIN";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return (SessionLog.DAY_LONG[c.get(Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(Calendar.DAY_OF_MONTH) + " "
                + SessionLog.MONTH[c.get(Calendar.MONTH)]).toUpperCase(Locale.ROOT);
    }

    private View sessionRow(final SessionLog.Entry e) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setClickable(true);
        row.setOnClickListener(v -> {
            Intent i = new Intent(this, SessionDetailActivity.class);
            i.putExtra(SessionDetailActivity.EXTRA_ID, e.id);
            startActivity(i);
            overridePendingTransition(R.anim.push_in, R.anim.push_back);
        });
        row.setOnLongClickListener(v -> {
            confirmDeleteOne(e);
            return true;
        });
        Motion.press(row);

        View icon = Ui.appIcon(this, e.pkg, e.label, 42, 13);
        row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView nm = Dz.t(this, e.label.isEmpty() ? "Game" : e.label, 14.5f, Dz.ink(), 600);
        nm.setSingleLine(true);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(nm);
        TextView tm = Dz.t(this, SessionLog.clock(e.id) + " – " + SessionLog.clock(e.endMs()), 12, Dz.mut(), 400);
        tm.setSingleLine(true);
        mid.addView(tm, Dz.mw(this, 2));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ml.setMarginStart(dp(12));
        row.addView(mid, ml);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView du = Dz.t(this, SessionLog.dur(e.durMs), 14, Dz.ink(), 700);
        du.setSingleLine(true);
        right.addView(du);
        int ping = SessionLog.avg(e.ping);
        if (ping >= 0) {
            TextView pb = Dz.t(this, ping + " ms", 11, Dz.mut(), 500);
            pb.setSingleLine(true);
            right.addView(pb, Dz.wrap(this, 2, 0));
        }
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rl.setMarginStart(dp(8));
        row.addView(right, rl);

        ImageView ch = new ImageView(this);
        ch.setImageResource(R.drawable.dz_chev);
        ch.setColorFilter(Dz.mut());
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(dp(16), dp(16));
        cl.setMarginStart(dp(12));
        row.addView(ch, cl);
        return row;
    }

    // ---------------------------------------------------------------- hapus

    private void confirmDeleteOne(final SessionLog.Entry e) {
        DzSheet.confirm(this, R.drawable.dz_trash, Dz.BAD, "Hapus catatan ini?",
                (e.label.isEmpty() ? "Game" : e.label) + ", " + SessionLog.dateLong(e.id)
                        + " pukul " + SessionLog.clock(e.id) + ". Tidak bisa dikembalikan.",
                "Hapus", "Batal", true, new DzSheet.Yes() {
                    @Override public void run() {
                        runDelete(e.id, false);
                    }
                });
    }

    private void confirmDeleteAll() {
        DzSheet.confirm(this, R.drawable.dz_trash, Dz.BAD, "Hapus semua catatan?",
                "Semua riwayat bermain (" + all.size() + " sesi) dihapus dari HP dan tidak bisa "
                        + "dikembalikan. Gambar yang sudah disimpan ke Galeri tidak ikut terhapus.",
                "Hapus semua", "Batal", true, new DzSheet.Yes() {
                    @Override public void run() {
                        runDelete(0L, true);
                    }
                });
    }

    private void runDelete(final long id, final boolean everything) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                if (everything) SessionLog.deleteAll(app);
                else SessionLog.delete(app, id);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        Dz.toast(CatatanActivity.this, "Catatan dihapus", 1);
                        reload();
                    }
                });
            }
        }, "gb-delete-catatan").start();
    }
}
