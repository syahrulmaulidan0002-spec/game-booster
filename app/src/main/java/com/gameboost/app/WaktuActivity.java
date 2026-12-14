package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Halaman Peringatan waktu (dibuka dari kartu di tab Fitur): saklar utama, batas main per sesi, pengulangan,
 * jeda, lama istirahat, kartu di dalam game, notifikasi, pratinjau tiga level, dan lama main hari ini.
 */
public class WaktuActivity extends Activity {

    private static final int[] REPEAT_V = {10, 15, 30};
    private static final String[] REPEAT_N = {"10 mnt", "15 mnt", "30 mnt"};
    private static final int[] JEDA_V = {0, 5, 10, 15};
    private static final String[] JEDA_N = {"0", "5 dtk", "10 dtk", "15 dtk"};
    private static final int[] BRK_V = {3, 5, 10};
    private static final String[] BRK_N = {"3 mnt", "5 mnt", "10 mnt"};
    private static final int[] QUICK = {30, 45, 60, 90, 120};
    private static final long SCALE_DAY_MS = 3L * 60L * 60000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean createdDark;
    private boolean firstRender = true;
    private int dayToken;
    private int lvl = 1;

    private Dz.Page pg;
    private DzSwitch swMain, swCard, swNotif;
    private LinearLayout dialCard;
    private TextView limNum, whenT;
    private SeekBar seek;
    private final TextView[] quick = new TextView[QUICK.length];
    private DzSeg segRepeat, segJeda, segBrk;
    private LinearLayout cardTx, notifTx;
    private View cardChip, notifChip;
    private final TextView[] prevTabs = new TextView[3];
    private FrameLayout prevHolder;
    private LinearLayout dayCard;
    private TextView dayRight, dayNote;
    private LinearLayout dayBar;

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    // ---------------------------------------------------------------- siklus hidup

    @Override
    protected void attachBaseContext(Context b) {
        super.attachBaseContext(Tone.wrap(b));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        createdDark = Tone.dark;
        pg = Dz.page(this, -1);
        build(pg.content);
        pg.root.addView(tabBarFitur());
        setContentView(pg.root);
        render(false);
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
        PermKit.resume(this);
        render(!firstRender);
        firstRender = false;
        loadDay();
        ui.removeCallbacks(minuteTick);
        ui.postDelayed(minuteTick, 20000);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(minuteTick);
        dayToken++;
        super.onPause();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    private final Runnable minuteTick = new Runnable() {
        @Override public void run() {
            renderWhen();
            ui.postDelayed(this, 20000);
        }
    };

    /** Bilah tab dengan Fitur menyala; ketukan pada Fitur kembali ke halaman Fitur yang ada di bawah. */
    private View tabBarFitur() {
        View tb = Dz.tabBar(this, Ui.TAB_FIT);
        if (tb instanceof ViewGroup) {
            ViewGroup w = (ViewGroup) tb;
            if (w.getChildCount() > 1 && w.getChildAt(1) instanceof ViewGroup) {
                ViewGroup bar = (ViewGroup) w.getChildAt(1);
                if (bar.getChildCount() > 3) {
                    bar.getChildAt(3).setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { finish(); }
                    });
                }
            }
        }
        return tb;
    }

    // ---------------------------------------------------------------- susunan

    private void build(LinearLayout c) {
        c.addView(Dz.backHeader(this, "Peringatan waktu", "Biar tetap sehat saat main", null));

        // saklar utama
        LinearLayout box = Dz.cardBox(this);
        FrameLayout tile = Dz.iconTile(this, R.drawable.dz_bell, Dz.WARN, true, 38, 11);
        swMain = new DzSwitch(this);
        swMain.setContentDescription("Aktifkan peringatan");
        LinearLayout row = Dz.row(this, tile, "Aktifkan peringatan", "Diingatkan saat main terlalu lama", swMain, 14);
        View.OnClickListener tm = new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMain(); }
        };
        swMain.setOnClickListener(tm);
        row.setClickable(true);
        row.setOnClickListener(tm);
        box.addView(row);
        c.addView(box);

        buildDial(c);
        buildOptions(c);
        buildSwitches(c);
        buildPreview(c);
        buildDay(c);
    }

    private LinearLayout padCard() {
        LinearLayout k = Dz.cardBox(this);
        k.setPadding(dp(16), dp(16), dp(16), dp(16));
        return k;
    }

    private void buildDial(LinearLayout c) {
        dialCard = Dz.cardBox(this);
        dialCard.setGravity(Gravity.CENTER_HORIZONTAL);
        dialCard.setPadding(dp(16), dp(18), dp(16), dp(16));

        dialCard.addView(Dz.t(this, "Batas main per sesi", 13, Dz.mut(), 700));

        LinearLayout dial = new LinearLayout(this);
        dial.setOrientation(LinearLayout.HORIZONTAL);
        dial.setGravity(Gravity.CENTER_VERTICAL);
        dial.addView(dialBtn(R.drawable.dz_minus, -5));
        LinearLayout nb = new LinearLayout(this);
        nb.setOrientation(LinearLayout.VERTICAL);
        nb.setGravity(Gravity.CENTER_HORIZONTAL);
        limNum = Dz.t(this, "60", 58, Dz.ink(), 700);
        limNum.setLetterSpacing(-0.04f);
        nb.addView(limNum);
        TextView mn = Dz.t(this, "menit", 14, Dz.mut(), 700);
        mn.setPadding(0, dp(2), 0, 0);
        nb.addView(mn);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.setMarginStart(dp(22));
        nl.setMarginEnd(dp(22));
        dial.addView(nb, nl);
        dial.addView(dialBtn(R.drawable.dz_plus, 5));
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dl.topMargin = dp(6);
        dl.bottomMargin = dp(10);
        dialCard.addView(dial, dl);

        seek = new SeekBar(this);
        seek.setMax((180 - 15) / 5);
        ColorStateList pri = ColorStateList.valueOf(Dz.PRI);
        seek.setProgressTintList(pri);
        seek.setThumbTintList(pri);
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(Dz.track()));
        seek.setPadding(dp(8), 0, dp(8), 0);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                WaktuSet.setLim(WaktuActivity.this, 15 + p * 5);
                renderDial(false);
                renderPreview(false);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        dialCard.addView(seek, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(24)));

        LinearLayout qr = new LinearLayout(this);
        qr.setOrientation(LinearLayout.HORIZONTAL);
        qr.setGravity(Gravity.CENTER);
        for (int i = 0; i < QUICK.length; i++) {
            final int m = QUICK[i];
            TextView q = Dz.t(this, String.valueOf(m), 12.5f, Dz.chipInk(), 700);
            q.setGravity(Gravity.CENTER);
            q.setPadding(dp(12), dp(7), dp(12), dp(7));
            q.setClickable(true);
            q.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setLim(m); }
            });
            Motion.press(q);
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) ql.setMarginStart(dp(7));
            qr.addView(q, ql);
            quick[i] = q;
        }
        dialCard.addView(qr, Dz.mw(this, 10));

        whenT = Dz.t(this, "", 13, Dz.mut(), 600);
        whenT.setGravity(Gravity.CENTER);
        whenT.setLineSpacing(0f, 1.2f);
        dialCard.addView(whenT, Dz.mw(this, 14));

        c.addView(dialCard, Dz.mw(this, 12));
    }

    private View dialBtn(int icon, final int delta) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Dz.solid(this, Dz.chip(), 23));
        f.setClickable(true);
        ImageView i = new ImageView(this);
        i.setImageResource(icon);
        i.setColorFilter(Dz.chipInk());
        f.addView(i, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(46), dp(46)));
        f.setContentDescription(delta < 0 ? "Kurangi 5 menit" : "Tambah 5 menit");
        f.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setLim(WaktuPrefs.lim(WaktuActivity.this) + delta); }
        });
        Motion.press(f);
        return f;
    }

    /** Baris pilihan: judul + keterangan di kiri, kontrol di kanan (tanpa jarak samping; kartunya yang berjarak). */
    private LinearLayout optRow(String title, String desc, View trail, LinearLayout[] txOut) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(Dz.t(this, title, 14.5f, Dz.ink(), 700));
        TextView d = Dz.t(this, desc, 12, Dz.mut(), 500);
        d.setLineSpacing(0f, 1.2f);
        d.setPadding(0, dp(2), 0, 0);
        tx.addView(d);
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(trail instanceof DzSeg ? dp(170)
                : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.setMarginStart(dp(12));
        r.addView(trail, tl);
        if (txOut != null) txOut[0] = tx;
        return r;
    }

    private void buildOptions(LinearLayout c) {
        LinearLayout k = padCard();
        segRepeat = new DzSeg(this, REPEAT_N, 1, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) {
                WaktuSet.setRepeat(WaktuActivity.this, REPEAT_V[i]);
                renderPreview(false);
            }
        });
        k.addView(optRow("Ulangi tiap", "Kalau peringatan dilewati", segRepeat, null));
        k.addView(new DividerView(this), Dz.dividerLp(this, 0));
        segJeda = new DzSeg(this, JEDA_N, 2, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) { WaktuSet.setJeda(WaktuActivity.this, JEDA_V[i]); }
        });
        k.addView(optRow("Jeda sebelum lanjut", "Tombol lanjut menunggu dulu", segJeda, null));
        k.addView(new DividerView(this), Dz.dividerLp(this, 0));
        segBrk = new DzSeg(this, BRK_N, 1, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) { WaktuSet.setBrk(WaktuActivity.this, BRK_V[i]); }
        });
        k.addView(optRow("Lama istirahat", "Hitung mundur dengan napas", segBrk, null));
        c.addView(k, Dz.mw(this, 12));
    }

    private void buildSwitches(LinearLayout c) {
        LinearLayout k = padCard();
        LinearLayout[] tx = new LinearLayout[1];
        swCard = new DzSwitch(this);
        swCard.setContentDescription("Kartu di dalam game");
        LinearLayout r1 = optRow("Kartu di dalam game", "Muncul di atas game", swCard, tx);
        cardTx = tx[0];
        swNotif = new DzSwitch(this);
        swNotif.setContentDescription("Notifikasi");
        LinearLayout r2 = optRow("Notifikasi", "Cadangan jika panel tidak aktif", swNotif, tx);
        notifTx = tx[0];
        View.OnClickListener c1 = new View.OnClickListener() {
            @Override public void onClick(View v) { toggleOpt(true); }
        };
        View.OnClickListener c2 = new View.OnClickListener() {
            @Override public void onClick(View v) { toggleOpt(false); }
        };
        swCard.setOnClickListener(c1);
        r1.setClickable(true);
        r1.setOnClickListener(c1);
        swNotif.setOnClickListener(c2);
        r2.setClickable(true);
        r2.setOnClickListener(c2);
        k.addView(r1);
        k.addView(new DividerView(this), Dz.dividerLp(this, 0));
        k.addView(r2);
        c.addView(k, Dz.mw(this, 12));
    }

    private LinearLayout titleRow(String left, String right, float rightSp) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.BOTTOM);
        r.addView(Dz.t(this, left, 16.5f, Dz.ink(), 700), new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView rt = Dz.t(this, right, rightSp, Dz.mut(), 700);
        rt.setTag("right");
        r.addView(rt);
        return r;
    }

    private void buildPreview(LinearLayout c) {
        LinearLayout k = padCard();
        k.addView(titleRow("Pratinjau", "makin sering dilewati, makin tegas", 11.5f));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int l = i + 1;
            TextView t = Dz.t(this, "Ke-" + l, 12.5f, Dz.chipInk(), 700);
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (lvl == l) return;
                    lvl = l;
                    renderPreview(true);
                }
            });
            Motion.press(t);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) tl.setMarginStart(dp(6));
            tabs.addView(t, tl);
            prevTabs[i] = t;
        }
        LinearLayout.LayoutParams tbl = Dz.mw(this, 10);
        tbl.bottomMargin = dp(12);
        k.addView(tabs, tbl);

        prevHolder = new FrameLayout(this);
        k.addView(prevHolder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        DzBtn tryBtn = new DzBtn(this, DzBtn.PRIMARY, "Coba peringatan di dalam game", 0);
        tryBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tryAlert(); }
        });
        k.addView(tryBtn, Dz.mw(this, 14));
        c.addView(k, Dz.mw(this, 12));
    }

    private void buildDay(LinearLayout c) {
        dayCard = padCard();
        LinearLayout tr = titleRow("Hari ini", "", 13);
        dayRight = (TextView) tr.findViewWithTag("right");
        dayCard.addView(tr);

        FrameLayout track = new FrameLayout(this);
        track.setBackground(Dz.solid(this, Dz.track(), 7));
        track.setClipToOutline(true);
        dayBar = new LinearLayout(this);
        dayBar.setOrientation(LinearLayout.HORIZONTAL);
        dayBar.setPivotX(0f);
        track.addView(dayBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12));
        bl.topMargin = dp(10);
        dayCard.addView(track, bl);

        dayNote = Dz.t(this, "", 11.5f, Dz.mut(), 600);
        dayCard.addView(dayNote, Dz.mw(this, 8));
        dayCard.setVisibility(View.GONE);
        c.addView(dayCard, Dz.mw(this, 12));
    }

    /** Garis pemisah tipis. */
    private static final class DividerView extends View {
        DividerView(Context c) {
            super(c);
            setBackgroundColor(Dz.line());
        }
    }

    // ---------------------------------------------------------------- aksi

    private void toggleMain() {
        WaktuSet.setOn(this, !WaktuPrefs.on(this));
        render(true);
    }

    private void setLim(int v) {
        int before = WaktuPrefs.lim(this);
        int now = WaktuSet.setLim(this, v);
        renderDial(true);
        renderPreview(false);
        if (now != before && Motion.enabled(this)) {
            limNum.setScaleX(1.12f);
            limNum.setScaleY(1.12f);
            limNum.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.IOS).start();
        }
    }

    /** Saklar kartu (card=true) atau notifikasi: mati bila sudah efektif, minta izin bila belum ada, selain itu nyala. */
    private void toggleOpt(final boolean card) {
        final String perm = card ? PermKit.OVERLAY : PermKit.POST_NOTIF;
        boolean pref = card ? WaktuPrefs.card(this) : WaktuPrefs.notif(this);
        boolean has = PermKit.has(this, perm);
        if (pref && has) {
            if (card) WaktuSet.setCard(this, false);
            else WaktuSet.setNotif(this, false);
            render(true);
            return;
        }
        if (!has) {
            PermKit.ask(this, perm, new PermKit.Done() {
                @Override public void run(boolean granted) {
                    if (granted) {
                        if (card) WaktuSet.setCard(WaktuActivity.this, true);
                        else WaktuSet.setNotif(WaktuActivity.this, true);
                    }
                    render(true);
                }
            });
            return;
        }
        if (card) WaktuSet.setCard(this, true);
        else WaktuSet.setNotif(this, true);
        render(true);
    }

    private void tryAlert() {
        final int l = lvl;
        if (AlertOverlay.preview(this, l)) return;
        PermKit.ask(this, PermKit.OVERLAY, new PermKit.Done() {
            @Override public void run(boolean granted) {
                if (granted) AlertOverlay.preview(WaktuActivity.this, l);
                render(true);
            }
        });
    }

    // ---------------------------------------------------------------- tampilan dari data nyata

    private static int indexOf(int[] a, int v) {
        for (int i = 0; i < a.length; i++) if (a[i] == v) return i;
        return -1;
    }

    private void render(boolean animate) {
        boolean on = WaktuPrefs.on(this);
        swMain.setChecked(on, animate);
        dialCard.setAlpha(on ? 1f : 0.45f);
        seek.setEnabled(on);
        for (TextView q : quick) q.setClickable(on);
        renderDial(false);
        segRepeat.select(indexOf(REPEAT_V, WaktuPrefs.repeat(this)));
        segJeda.select(indexOf(JEDA_V, WaktuPrefs.jeda(this)));
        segBrk.select(indexOf(BRK_V, WaktuPrefs.brk(this)));

        boolean cardPref = WaktuPrefs.card(this), notifPref = WaktuPrefs.notif(this);
        boolean cardHas = PermKit.has(this, PermKit.OVERLAY), notifHas = PermKit.has(this, PermKit.POST_NOTIF);
        swCard.setChecked(cardPref && cardHas, animate);
        swNotif.setChecked(notifPref && notifHas, animate);
        cardChip = chipState(cardTx, cardChip, cardPref && !cardHas);
        notifChip = chipState(notifTx, notifChip, notifPref && !notifHas);
        renderPreview(false);
    }

    private View chipState(LinearLayout tx, View chip, boolean show) {
        if (show && chip == null) {
            LinearLayout nc = Dz.needChip(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(1);
            tx.addView(nc, 1, lp);
            return nc;
        }
        if (!show && chip != null) {
            tx.removeView(chip);
            return null;
        }
        return chip;
    }

    private void renderDial(boolean unused) {
        int lim = WaktuPrefs.lim(this);
        limNum.setText(String.valueOf(lim));
        int p = (lim - 15) / 5;
        if (seek.getProgress() != p && !seek.isPressed()) seek.setProgress(p);
        for (int i = 0; i < quick.length; i++) {
            boolean on = QUICK[i] == lim;
            quick[i].setBackground(Dz.solid(this, on ? Dz.PRI : Dz.chip(), 99));
            quick[i].setTextColor(on ? 0xFFFFFFFF : Dz.chipInk());
        }
        renderWhen();
    }

    private void renderWhen() {
        if (whenT == null) return;
        long at = System.currentTimeMillis() + WaktuPrefs.lim(this) * 60000L;
        String hm = SessionLog.clock(at);
        String head = "Kalau mulai main sekarang, diingatkan sekitar ";
        SpannableStringBuilder sb = new SpannableStringBuilder(head);
        int a = sb.length();
        sb.append(hm);
        sb.setSpan(new StyleSpan(Typeface.BOLD), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(Dz.ink()), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        whenT.setText(sb);
    }

    private void renderPreview(boolean animate) {
        if (prevHolder == null) return;
        for (int i = 0; i < 3; i++) {
            boolean on = i + 1 == lvl;
            prevTabs[i].setBackground(Dz.solid(this, on ? Dz.PRI : Dz.chip(), 11));
            prevTabs[i].setTextColor(on ? 0xFFFFFFFF : Dz.chipInk());
        }
        long min = WaktuPrefs.lim(this) + (long) (lvl - 1) * WaktuPrefs.repeat(this);
        AlertOverlay.Parts p = AlertOverlay.buildCard(this, lvl, min, true);
        prevHolder.removeAllViews();
        prevHolder.addView(p.card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (animate && Motion.enabled(this)) {
            p.card.setAlpha(0.4f);
            p.card.setScaleX(0.97f);
            p.card.setScaleY(0.97f);
            p.card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(Motion.IOS).start();
        }
    }

    // ---------------------------------------------------------------- lama main hari ini (dari riwayat sesi)

    private void loadDay() {
        final int token = ++dayToken;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                List<SessionLog.Entry> all;
                try {
                    all = SessionLog.loadAll(app);
                } catch (Throwable t) {
                    all = new ArrayList<>();
                }
                final long today = SessionLog.dayIndex(System.currentTimeMillis());
                final List<Long> durs = new ArrayList<>();
                for (int i = all.size() - 1; i >= 0; i--) {   // yang paling awal di depan
                    SessionLog.Entry e = all.get(i);
                    if (SessionLog.dayIndex(e.id) == today && e.durMs > 0) durs.add(e.durMs);
                }
                final int skips = AlertOverlay.skipsToday(app);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (token != dayToken || isFinishing() || isDestroyed()) return;
                        renderDay(durs, skips);
                    }
                });
            }
        }).start();
    }

    private void renderDay(List<Long> durs, int skips) {
        if (durs.isEmpty()) {
            dayCard.setVisibility(View.GONE);
            return;
        }
        long total = 0;
        for (long d : durs) total += d;
        long min = Math.round(total / 60000.0);
        dayRight.setText(SessionLog.durMin(Math.max(1, min)) + " dari 3 jam");
        dayNote.setText(durs.size() + " sesi · " + (skips > 0 ? skips + " peringatan dilewati"
                : "belum ada peringatan terlewat"));

        dayBar.removeAllViews();
        float scale = Math.max(total, SCALE_DAY_MS);
        dayBar.setWeightSum(scale);
        int from = Math.max(0, durs.size() - 6);
        for (int i = from; i < durs.size(); i++) {
            View seg = new View(this);
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xFF4FA3FF, 0xFF1E7CF2});
            g.setCornerRadius(dp(3));
            seg.setBackground(g);
            seg.setAlpha(i == from ? 1f : 0.7f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                    durs.get(i));
            if (i > from) lp.setMarginStart(dp(2));
            dayBar.addView(seg, lp);
        }
        boolean wasHidden = dayCard.getVisibility() != View.VISIBLE;
        dayCard.setVisibility(View.VISIBLE);
        if (Motion.enabled(this)) {
            dayBar.setScaleX(0f);
            dayBar.animate().scaleX(1f).setStartDelay(wasHidden ? 500 : 300).setDuration(1000)
                    .setInterpolator(Motion.IOS).start();
        } else {
            dayBar.setScaleX(1f);
        }
    }
}
