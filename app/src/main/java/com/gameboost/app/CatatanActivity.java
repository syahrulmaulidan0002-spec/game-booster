package com.gameboost.app;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
 * Catatan: riwayat bermain. Ringkasan lama bermain (7 atau 30 hari) dengan petir "hari ini", grafik batang,
 * kartu bukti manfaat, jam main favorit, game yang paling sering dimainkan, dan daftar sesi per hari.
 * Ketuk sesi untuk membuka detailnya.
 */
public class CatatanActivity extends Activity {

    private static final int SHOW_FIRST = 8;
    private static final String[] DAY_SHORT = {"Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab"};
    /** Warna batang "paling sering dimainkan": biru, hijau kebiruan, kuning, lalu abu-abu untuk "Lainnya". */
    private static final int[] SHARE_COLORS = {0xFF0A6CE0, 0xFF35B6A4, 0xFFF2A33A, 0};
    private static final int[] SHARE_TEXT = {Ui.BLUE, Ui.GREEN, Ui.ORANGE, 0};

    private static int shareColor(int i) {
        return i == 3 ? Ui.ov(0x59) : SHARE_COLORS[i];
    }

    private LinearLayout col;
    private LinearLayout host;            // isi yang dibangun ulang
    private ImageViewHolder trash;
    private LinearLayout streakBox;       // "N hari beruntun" di judul
    private TextView streakTxt;
    private ImageView streakIcon;
    private ObjectAnimator flame;
    private List<SessionLog.Entry> all = new ArrayList<>();
    private int days = 7;
    private boolean showAll = false;
    private boolean loaded = false;
    private boolean firstBuild = true;
    private boolean active = false;
    private long loadToken = 0;

    /** Pembungkus kecil agar tombol hapus bisa ditampilkan atau disembunyikan. */
    private static final class ImageViewHolder {
        FrameLayout view;
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        col = Ui.vbox(this);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        Ui.applyInsets(this, root);

        trash = new ImageViewHolder();
        trash.view = Ui.circleButton(this, R.drawable.ic_trash, Ui.RED, 0);
        trash.view.setOnClickListener(v -> confirmDeleteAll());
        Motion.press(trash.view);
        trash.view.setVisibility(View.INVISIBLE);
        LinearLayout hd = Ui.header(this, "Catatan", "Riwayat main", trash.view);
        Ui.hideBack(hd);

        // Lencana rentetan hari: tersembunyi sampai data terbaca dan rentetannya minimal 2 hari.
        streakBox = Ui.hbox(this);
        streakBox.setGravity(Gravity.CENTER);
        streakBox.setBackground(Ui.fill(this, 0x29FF9F0A, 100));
        streakBox.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 12), 0);
        streakIcon = new ImageView(this);
        streakIcon.setImageResource(R.drawable.ic_bolt);
        streakIcon.setColorFilter(Ui.ink(Ui.ORANGE));
        streakBox.addView(streakIcon, Ui.lp(Ui.dp(this, 15), Ui.dp(this, 15)));
        streakTxt = Ui.tv(this, "", 12.5f, Ui.ORANGE, true);
        streakTxt.setSingleLine(true);
        streakTxt.setPadding(Ui.dp(this, 5), 0, 0, 0);
        streakBox.addView(streakTxt);
        streakBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams sl = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32));
        sl.setMarginEnd(Ui.dp(this, 8));
        hd.addView(streakBox, 2, sl);   // sebelum tombol hapus (indeks 0 kembali, 1 judul, 2 sisanya)
        col.addView(hd);

        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalScrollBarEnabled(false);
        host = Ui.vbox(this);
        int side = Ui.dp(this, 16);
        host.setPadding(side, Ui.dp(this, 8), side, Ui.dp(this, 40));
        sv.addView(host, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        col.addView(Ui.tabBar(this, Ui.TAB_LOG));
    }

    @Override
    protected void onResume() {
        super.onResume();
        active = true;
        Tone.sync(this);
        reload();
    }

    @Override
    protected void onPause() {
        active = false;
        stopFlame();
        super.onPause();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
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
                        build();
                    }
                });
            }
        }, "gb-load-catatan").start();
    }

    // ---------------------------------------------------------------- lencana rentetan

    private void updateStreak() {
        int n = loaded ? SessionLog.streakDays(all) : 0;
        if (n >= 2) {
            streakTxt.setText(n + " hari beruntun");
            streakBox.setVisibility(View.VISIBLE);
            startFlame();
        } else {
            streakBox.setVisibility(View.GONE);
            stopFlame();
        }
    }

    private void startFlame() {
        stopFlame();
        if (!active || !Motion.enabled(this)) return;
        flame = ObjectAnimator.ofPropertyValuesHolder(streakIcon,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.16f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.16f));
        flame.setDuration(900);
        flame.setRepeatCount(ObjectAnimator.INFINITE);
        flame.setRepeatMode(ObjectAnimator.REVERSE);
        flame.start();
    }

    private void stopFlame() {
        if (flame != null) {
            flame.cancel();
            flame = null;
        }
        if (streakIcon != null) {
            streakIcon.setScaleX(1f);
            streakIcon.setScaleY(1f);
        }
    }

    // ---------------------------------------------------------------- susunan

    private LinearLayout.LayoutParams block(float topDp) {
        return Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, topDp, 0);
    }

    private void build() {
        host.removeAllViews();
        trash.view.setVisibility(all.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        updateStreak();
        if (!loaded) return;
        if (all.isEmpty()) {
            host.addView(emptyState());
            return;
        }

        host.addView(segmented());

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

        host.addView(summaryCard(perDay, totalMs, prevMs, todayMs), block(12));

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
            host.addView(shareCard(byGame, sessionsOf, pkgOf, totalMs), block(12));
        }
        host.addView(sessionsBlock(inRange), block(16));

        if (firstBuild) {
            firstBuild = false;
            Motion.stagger(host, 0);
        }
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

    private View emptyState() {
        LinearLayout c = Ui.card(this, 22, 24);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        BoltView bolt = new BoltView(this).decoration(0xFF1E7CF2, 0xFF0A4FC4, 230, true);
        c.addView(bolt, Ui.lp(Ui.dp(this, 52), Ui.dp(this, 96)));
        bolt.animateIn(100);
        TextView t = Ui.tv(this, "Belum ada catatan", 17, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 10, 0));
        TextView s = Ui.tv(this, "Mainkan game dengan Mode Game aktif. Begitu kamu keluar dari game, "
                + "catatan lama bermain, ping, suhu, dan baterai muncul di sini.", 13, Ui.MUTED, false);
        s.setGravity(Gravity.CENTER);
        s.setLineSpacing(Ui.dp(this, 3), 1f);
        c.addView(s, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0));
        return c;
    }

    private View segmented() {
        LinearLayout seg = Ui.hbox(this);
        seg.setBackground(Ui.fill(this, Ui.ov(0x1A), 14));
        int p = Ui.dp(this, 4);
        seg.setPadding(p, p, p, p);
        int[] opts = {7, 30};
        for (int i = 0; i < opts.length; i++) {
            final int n = opts[i];
            TextView t = Ui.tv(this, n + " hari", 14, n == days ? Ui.WHITE : Ui.MUTED, true);
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            if (n == days) t.setBackground(Ui.fill(this, 0xFF0A6CE0, 11));
            t.setOnClickListener(v -> {
                if (days == n) return;
                days = n;
                showAll = false;
                build();
            });
            seg.addView(t, Ui.lp(0, Ui.dp(this, 36), 1f));
        }
        return seg;
    }

    // ---------------------------------------------------------------- ringkasan + petir

    private View summaryCard(float[] perDay, long totalMs, long prevMs, long todayMs) {
        LinearLayout card = Ui.card(this, 18, 24);

        LinearLayout top = Ui.hbox(this);
        top.setGravity(Gravity.TOP);

        LinearLayout left = Ui.vbox(this);
        TextView cap = Ui.tv(this, days == 7 ? "LAMA BERMAIN MINGGU INI" : "LAMA BERMAIN 30 HARI", 11,
                Ui.MUTED, true);
        cap.setLetterSpacing(0.08f);
        left.addView(cap);

        final TextView big = Ui.tv(this, "", 36, Ui.TEXT, true);
        big.setLetterSpacing(-0.03f);
        big.setSingleLine(true);
        int totalMin = Math.round(totalMs / 60000f);
        if (totalMin >= 1) {
            Motion.countUp(big, totalMin, 250, new Motion.Fmt() {
                @Override public CharSequence format(int v) {
                    return SessionLog.bigMinutes(v);
                }
            });
        } else {
            big.setText(SessionLog.bigDuration(totalMs));
        }
        left.addView(big, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0));

        if (prevMs > 0) {
            int pct = Math.round((totalMs - prevMs) * 100f / prevMs);
            boolean up = pct >= 0;
            TextView chip = Ui.tv(this, (up ? "↑ " : "↓ ") + Math.abs(pct) + "% dari "
                    + (days == 7 ? "minggu lalu" : "30 hari lalu"), 12, up ? Ui.GREEN : Ui.ORANGE, true);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
            chip.setBackground(Ui.fill(this, up ? 0x2930D158 : 0x29FF9F0A, 100));
            left.addView(chip, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 12, 0));
        } else {
            left.addView(Ui.tv(this, "dalam " + days + " hari terakhir", 12, Ui.MUTED, false),
                    Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 10, 0));
        }
        top.addView(left, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Petir "hari ini": terisi dari bawah menurut menit hari ini (penuh di 60 menit), angka tepat di tengah.
        int todayMin = Math.round(todayMs / 60000f);
        LinearLayout gcol = Ui.vbox(this);
        gcol.setGravity(Gravity.CENTER_HORIZONTAL);
        BoltView bolt = new BoltView(this).gauge(Math.min(1f, todayMin / 60f));
        bolt.setCount(todayMin, "mnt", 20f, 9.5f);
        gcol.addView(bolt, Ui.lp(Ui.dp(this, 68), Ui.dp(this, 125)));
        TextView gcap = Ui.tv(this, "hari ini", 10.5f, Ui.MUTED, true);
        gcap.setGravity(Gravity.CENTER);
        gcol.addView(gcap, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 4, 0));
        top.addView(gcol, Ui.lp(Ui.dp(this, 70), ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(top);
        bolt.animateIn(450);

        String[] labels = new String[days];
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < days; i++) {
            c.setTimeInMillis(System.currentTimeMillis());
            c.add(Calendar.DAY_OF_MONTH, -(days - 1 - i));
            labels[i] = days == 7 ? DAY_SHORT[c.get(Calendar.DAY_OF_WEEK) - 1]
                    : String.valueOf(c.get(Calendar.DAY_OF_MONTH));
        }
        BarChartView bars = new BarChartView(this);
        bars.setData(perDay, labels, days - 1, days == 7 ? 1 : 5);
        card.addView(bars, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 170), 12, 0));
        bars.animateIn();
        return card;
    }

    // ---------------------------------------------------------------- tiga kartu angka

    private View statsRow(int sessions, int pingAvg, float peakTemp) {
        LinearLayout row = Ui.hbox(this);
        row.setGravity(Gravity.TOP);

        row.addView(miniStat(R.drawable.ic_gamepad, Ui.BLUE, sessions, "", "Sesi main", Ui.MUTED, 300),
                tileLp(0));

        String pingLabel = "Ping rata-rata";
        int pingColor = Ui.MUTED;
        if (pingAvg >= 0) {
            if (pingAvg <= 70) {
                pingLabel = "Ping bagus";
                pingColor = Ui.GREEN;
            } else if (pingAvg <= 130) {
                pingLabel = "Ping sedang";
                pingColor = Ui.ORANGE;
            } else {
                pingLabel = "Ping tinggi";
                pingColor = Ui.RED;
            }
        }
        row.addView(miniStat(R.drawable.ic_wifi, Ui.GREEN, pingAvg, " ms", pingLabel, pingColor, 360), tileLp(10));

        int temp = peakTemp > 0f ? Math.round(peakTemp) : -1;
        row.addView(miniStat(R.drawable.ic_temp, Ui.ORANGE, temp, " °C", "Suhu puncak",
                temp >= 0 ? Ui.ORANGE : Ui.MUTED, 420), tileLp(10));
        return row;
    }

    private LinearLayout.LayoutParams tileLp(float startDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        l.setMarginStart(Ui.dp(this, startDp));
        return l;
    }

    /** Kartu angka kecil. value < 0 = tidak ada data (ditulis "—"). */
    private View miniStat(int iconRes, int color, int value, String unit, String label, int labelColor, long delay) {
        LinearLayout t = Ui.card(this, 14, 22);
        FrameLayout chip = new FrameLayout(this);
        chip.setBackground(Ui.fill(this, (color & 0x00FFFFFF) | 0x26000000, 100));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(Ui.ink(color));
        chip.addView(iv, new FrameLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18), Gravity.CENTER));
        t.addView(chip, Ui.lp(Ui.dp(this, 32), Ui.dp(this, 32)));

        LinearLayout vr = new LinearLayout(this);
        vr.setOrientation(LinearLayout.HORIZONTAL);
        TextView v = Ui.tv(this, "", 24, value >= 0 ? Ui.TEXT : Ui.MUTED, true);
        v.setSingleLine(true);
        v.setLetterSpacing(-0.02f);
        if (value >= 0) {
            Motion.countUp(v, value, delay, new Motion.Fmt() {
                @Override public CharSequence format(int x) {
                    return String.valueOf(x);
                }
            });
        } else {
            v.setText("—");
        }
        vr.addView(v);
        if (value >= 0 && !unit.isEmpty()) {
            TextView un = Ui.tv(this, unit, 12, Ui.MUTED, false);
            un.setSingleLine(true);
            vr.addView(un);
        }
        t.addView(vr, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 10, 0));
        TextView l = Ui.tv(this, label, 12, labelColor, true);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(l, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1, 0));
        return t;
    }

    // ---------------------------------------------------------------- bukti manfaat

    private View proofCard(long ramMb, int frozenAvg, int missed) {
        final int radius = Ui.dp(this, 24);
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.gradient(this, 0xFF0A4FC4, 0xFF1E6FE8, 24));
        f.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        f.setClipToOutline(true);

        // Petir utuh di dalam kartu (tinggi mengikuti kartu, jarak 12 dp atas dan bawah, 14 dp dari kanan), di belakang isi.
        BoltView deco = new BoltView(this).decoration(0xFFFFFFFF, 0xFFFFFFFF, 46, true);
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(Ui.dp(this, 76), ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.TOP | Gravity.END);
        dl.topMargin = Ui.dp(this, 12);
        dl.bottomMargin = Ui.dp(this, 12);
        dl.setMarginEnd(Ui.dp(this, 14));
        f.addView(deco, dl);

        LinearLayout in = Ui.vbox(this);
        int pad = Ui.dp(this, 20);
        in.setPadding(pad, pad, pad, pad);
        TextView cap = Ui.tv(this, days == 7 ? "BUKTI MANFAAT MINGGU INI" : "BUKTI MANFAAT 30 HARI TERAKHIR", 11,
                0xEBFFFFFF, true);
        cap.setLetterSpacing(0.08f);
        in.addView(cap);
        TextView title = Ui.tv(this, "HP kamu lebih lega tiap kali main", 20, Ui.WHITE, true);
        in.addView(title, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0));

        LinearLayout tiles = Ui.hbox(this);
        tiles.setGravity(Gravity.TOP);
        int tenths = (int) Math.min(Integer.MAX_VALUE, Math.round(ramMb * 10.0 / 1024.0));
        tiles.addView(proofTile(tenths, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return SessionLog.dec1(v / 10.0);
            }
        }, " GB", "RAM dilegakan", 500), tileLp(0));
        tiles.addView(proofTile(frozenAvg, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return String.valueOf(v);
            }
        }, " app", "Dibekukan per sesi", 560), tileLp(10));
        tiles.addView(proofTile(missed, new Motion.Fmt() {
            @Override public CharSequence format(int v) {
                return String.valueOf(v);
            }
        }, "", "Notifikasi ditahan", 620), tileLp(10));
        in.addView(tiles, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, 0));
        f.addView(in, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        f.addView(new ShineView(this, 24), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        deco.animateIn(300);
        return f;
    }

    private View proofTile(int value, Motion.Fmt fmt, String unit, String label, long delay) {
        LinearLayout t = Ui.vbox(this);
        t.setBackground(Ui.fill(this, 0x2BFFFFFF, 16));
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12));
        LinearLayout vr = new LinearLayout(this);
        vr.setOrientation(LinearLayout.HORIZONTAL);
        TextView v = Ui.tv(this, "", 22, Ui.WHITE, true);
        v.setSingleLine(true);
        v.setLetterSpacing(-0.02f);
        Motion.countUp(v, value, delay, fmt);
        vr.addView(v);
        if (!unit.isEmpty()) {
            TextView un = Ui.tv(this, unit, 11, Ui.WHITE, true);
            un.setSingleLine(true);
            vr.addView(un);
        }
        t.addView(vr);
        TextView l = Ui.tv(this, label, 11.5f, Ui.WHITE, false);
        l.setLineSpacing(0f, 1.05f);
        t.addView(l, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 3, 0));
        return t;
    }

    // ---------------------------------------------------------------- jam main favorit

    private View hoursCard(long[] perHourSec) {
        LinearLayout card = Ui.card(this, 18, 24);
        LinearLayout head = Ui.hbox(this);
        head.addView(Ui.tv(this, "Jam main favorit", 16, Ui.TEXT, true),
                Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
            TextView peak = Ui.tv(this, partOfDay(bestStart + 1) + ", "
                    + String.format(Locale.US, "%02d.00–%02d.00", bestStart, (bestStart + 3) % 24), 12.5f,
                    Ui.BLUE, true);
            peak.setSingleLine(true);
            head.addView(peak);
        }
        card.addView(head);
        HourBarsView hv = new HourBarsView(this);
        hv.setData(perHourSec);
        card.addView(hv, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 86), 14, 0));
        hv.animateIn(400);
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

    private View shareCard(Map<String, Long> byGame, Map<String, Integer> sessionsOf, Map<String, String> pkgOf,
                           long totalMs) {
        LinearLayout card = Ui.card(this, 18, 24);
        card.addView(Ui.tv(this, "Paling sering dimainkan", 16, Ui.TEXT, true));

        List<Map.Entry<String, Long>> list = new ArrayList<>(byGame.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Long>>() {
            @Override public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) {
                return Long.compare(b.getValue(), a.getValue());
            }
        });
        String[] names = new String[4];
        String[] pkgs = new String[4];
        long[] vals = new long[4];
        int[] cnts = new int[4];
        int n = 0;
        for (int i = 0; i < list.size(); i++) {
            String key = list.get(i).getKey();
            Integer c = sessionsOf.get(key);
            int sc = c == null ? 0 : c;
            if (i < 3) {
                names[n] = key;
                pkgs[n] = pkgOf.get(key);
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

        LinearLayout bar = Ui.hbox(this);
        bar.setBackground(Ui.fill(this, Ui.ov(0x14), 6));
        boolean animate = Motion.enabled(this);
        for (int i = 0; i < n; i++) {
            View seg = new View(this);
            seg.setBackground(Ui.fill(this, shareColor(i), 6));
            float w = Math.max(0.01f, vals[i] / (float) totalMs);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 2));
            bar.addView(seg, lp);
            if (animate) {
                seg.setPivotX(0f);
                seg.setScaleX(0f);
                seg.animate().scaleX(1f).setStartDelay(500 + i * 100L).setDuration(900)
                        .setInterpolator(Motion.IOS).start();
            }
        }
        card.addView(bar, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 10), 12, 0));

        for (int i = 0; i < n; i++) {
            LinearLayout r = Ui.hbox(this);
            r.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));

            View icon;
            if (i < 3) {
                icon = Ui.appIcon(this, pkgs[i] == null ? "" : pkgs[i], names[i], 44, 13);
            } else {
                FrameLayout fl = new FrameLayout(this);
                fl.setBackground(Ui.fill(this, Ui.ov(0x1A), 13));
                ImageView g = new ImageView(this);
                g.setImageResource(R.drawable.ic_gamepad);
                g.setColorFilter(Ui.MUTED);
                fl.addView(g, new FrameLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER));
                icon = fl;
            }
            r.addView(icon, Ui.lp(Ui.dp(this, 44), Ui.dp(this, 44)));

            LinearLayout mid = Ui.vbox(this);
            mid.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
            TextView nm = Ui.tv(this, names[i], 14.5f, Ui.TEXT, true);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            mid.addView(nm);
            mid.addView(Ui.tv(this, cnts[i] + " sesi", 12, Ui.MUTED, false));
            r.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout right = Ui.vbox(this);
            right.setGravity(Gravity.END);
            TextView du = Ui.tv(this, SessionLog.dur(vals[i]), 14, Ui.TEXT, true);
            du.setSingleLine(true);
            right.addView(du);
            int pct = Math.round(vals[i] * 100f / totalMs);
            right.addView(Ui.tv(this, pct + "%", 12, i == 3 ? Ui.MUTED : SHARE_TEXT[i], true));
            r.addView(right);
            card.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            if (i < n - 1) {
                View line = new View(this);
                line.setBackgroundColor(Ui.ov(0x1A));
                card.addView(line, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.5f))));
            }
        }
        return card;
    }

    // ---------------------------------------------------------------- daftar sesi

    private View sessionsBlock(List<SessionLog.Entry> list) {
        LinearLayout block = Ui.vbox(this);
        LinearLayout head = Ui.hbox(this);
        head.addView(Ui.tv(this, "Sesi", 22, Ui.TEXT, true), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Ui.tv(this, "Terbaru di atas", 13, Ui.BLUE, true));
        block.addView(head);
        if (list.isEmpty()) {
            TextView t = Ui.tv(this, "Tidak ada sesi dalam " + days + " hari terakhir.", 13, Ui.MUTED, false);
            block.addView(t, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0));
            return block;
        }
        long today = SessionLog.dayIndex(System.currentTimeMillis());
        int limit = showAll ? list.size() : Math.min(SHOW_FIRST, list.size());
        long lastDay = Long.MIN_VALUE;
        for (int i = 0; i < limit; i++) {
            SessionLog.Entry e = list.get(i);
            long d = SessionLog.dayIndex(e.id);
            if (d != lastDay) {
                lastDay = d;
                TextView dh = Ui.tv(this, dayName(d, today, e.id), 11, Ui.MUTED, true);
                dh.setLetterSpacing(0.1f);
                block.addView(dh, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 14, 4));
            }
            block.addView(sessionRow(e, i < SHOW_FIRST ? 500 + i * 70L : -1), Ui.lpMargin(this,
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0));
        }
        if (!showAll && list.size() > limit) {
            TextView more = Ui.tv(this, "Lihat semua (" + list.size() + ")", 15, Ui.BLUE, true);
            more.setGravity(Gravity.CENTER);
            more.setClickable(true);
            more.setOnClickListener(v -> {
                showAll = true;
                build();
            });
            Motion.press(more);
            block.addView(more, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48), 8, 0));
        }
        return block;
    }

    private static String dayName(long d, long today, long ms) {
        if (d == today) return "HARI INI";
        if (d == today - 1) return "KEMARIN";
        String s = SessionLog.dateLong(ms);          // "Minggu, 29 Nov 2026"
        int comma = s.indexOf(',');
        String day = comma > 0 ? s.substring(0, comma) : s;
        if (d > today - 7) return day.toUpperCase(java.util.Locale.ROOT);
        return s.toUpperCase(java.util.Locale.ROOT);
    }

    /** Seri kecil untuk garis di baris sesi: ping dulu, lalu fps, suhu, CPU. Kosong bila tidak ada. */
    private static int[] sparkSeries(SessionLog.Entry e) {
        if (SessionLog.count(e.ping) >= 2) return e.ping;
        if (SessionLog.count(e.fps) >= 2) return e.fps;
        if (SessionLog.count(e.temp10) >= 2) return e.temp10;
        if (SessionLog.count(e.cpu) >= 2) return e.cpu;
        return new int[0];
    }

    private View sessionRow(final SessionLog.Entry e, long sparkDelay) {
        LinearLayout row = Ui.hbox(this);
        row.setBackground(Ui.glass(this, 22));
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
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

        View icon = Ui.appIcon(this, e.pkg, e.label, 48, 14);
        row.addView(icon, Ui.lp(Ui.dp(this, 48), Ui.dp(this, 48)));

        int ping = SessionLog.avg(e.ping);
        int tier = ping <= 70 ? Ui.GREEN : (ping <= 130 ? Ui.ORANGE : Ui.RED);

        LinearLayout mid = Ui.vbox(this);
        mid.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        TextView nm = Ui.tv(this, e.label.isEmpty() ? "Game" : e.label, 14.5f, Ui.TEXT, true);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mid.addView(nm);
        TextView tm = Ui.tv(this, SessionLog.clock(e.id) + " – " + SessionLog.clock(e.endMs()), 12, Ui.MUTED, false);
        tm.setSingleLine(true);
        mid.addView(tm);
        int[] series = sparkSeries(e);
        if (series.length > 0) {
            MiniSpark sp = new MiniSpark(this);
            sp.setSeries(series, ping >= 0 ? tier : Ui.BLUE);
            if (sp.hasData()) {
                mid.addView(sp, Ui.lpMargin(this, Ui.dp(this, 104), Ui.dp(this, 20), 4, 0));
                if (sparkDelay >= 0) sp.animateIn(sparkDelay);
            }
        }
        row.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout right = Ui.vbox(this);
        right.setGravity(Gravity.END);
        TextView du = Ui.tv(this, SessionLog.dur(e.durMs), 15, Ui.TEXT, true);
        du.setSingleLine(true);
        right.addView(du);
        if (ping >= 0) {
            TextView pb = Ui.tv(this, ping + " ms", 12, tier, true);
            pb.setPadding(Ui.dp(this, 9), Ui.dp(this, 4), Ui.dp(this, 9), Ui.dp(this, 4));
            pb.setBackground(Ui.fill(this, (tier & 0x00FFFFFF) | 0x29000000, 100));
            right.addView(pb, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 5, 0));
        }
        row.addView(right);
        return row;
    }

    // ---------------------------------------------------------------- hapus

    private void confirmDeleteOne(final SessionLog.Entry e) {
        new AlertDialog.Builder(this)
                .setTitle("Hapus catatan ini?")
                .setMessage((e.label.isEmpty() ? "Game" : e.label) + ", " + SessionLog.dateLong(e.id)
                        + " pukul " + SessionLog.clock(e.id) + ". Tidak bisa dikembalikan.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (d, w) -> runDelete(e.id, false))
                .show();
    }

    private void confirmDeleteAll() {
        new AlertDialog.Builder(this)
                .setTitle("Hapus semua catatan?")
                .setMessage("Semua riwayat bermain (" + all.size() + " sesi) dihapus dari HP dan tidak bisa "
                        + "dikembalikan. Gambar yang sudah disimpan ke Galeri tidak ikut terhapus.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus semua", (d, w) -> runDelete(0L, true))
                .show();
    }

    private void runDelete(final long id, final boolean everything) {
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                if (everything) SessionLog.deleteAll(app);
                else SessionLog.delete(app, id);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!isFinishing() && !isDestroyed()) reload();
                    }
                });
            }
        }, "gb-delete-catatan").start();
    }
}
