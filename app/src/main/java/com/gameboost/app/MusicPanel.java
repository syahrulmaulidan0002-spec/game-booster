package com.gameboost.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Bulatan musik di header panel dan lembar musik: sampul, judul, gelombang progres, kontrol, dan
 * deretan aplikasi musik (satu ketukan langsung memutar). Warna mengikuti sampul lagu.
 * Saat tidak ada lagu yang diputar, lagu terakhir aplikasi pilihan tetap tampil dan tinggal diputar.
 * GameService hanya menganimasi buka-tutup lembar.
 */
final class MusicPanel implements MusicWatcher.Listener {

    interface Host {
        void openMusic();
        void closeMusic();
        void musicRestyle();
        void musicTouched();
        boolean musicSheetOpen();
        /** Buka aplikasi musik di depan lalu kembali ke game (aplikasi tidak mau diputar dari sini). */
        void openApp(String pkg);
    }

    private enum Mode { NOACC, LIVE, IDLE, LOAD, FAIL, NONE }

    private static final long START_TIMEOUT_MS = 3500;

    private final Context ctx;
    private final View root;
    private final Host host;
    private final MusicWatcher w;
    private final float d;
    private final boolean demo;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final MusicChip chip;
    private final View sheet, noAccess, main, ctl, play, prev, next, glass, openBtn, fail, glow;
    private final LinearLayout appsRow, srcRow;
    private final ImageView cover, playIc, srcIc;
    private final TextView title, artist, status, pos, dur, grant, srcTx, failTx, failBtn;
    private final MusicSeek seek;

    private boolean started = false;
    private int[] savedTint;
    private boolean demoTinted = false;     // pratinjau sedang memegang warna global
    private List<MusicApps.App> apps = new ArrayList<>();
    private String sel = "";            // aplikasi pilihan
    private String starting = null;     // aplikasi yang sedang diminta memutar
    private String failed = null;       // aplikasi yang menolak diputar dari sini
    private String appsKey = "";

    MusicPanel(Context c, View rootView, Host hst) {
        this(c, rootView, hst, false);
    }

    /** demo = true: lagu contoh untuk pratinjau di Pengaturan (tidak menyentuh pemutar sungguhan). */
    MusicPanel(Context c, View rootView, Host hst, boolean demoMode) {
        demo = demoMode;
        ctx = c;
        root = rootView;
        host = hst;
        w = MusicWatcher.get(c);
        d = c.getResources().getDisplayMetrics().density;
        chip = root.findViewById(R.id.musicChip);
        sheet = root.findViewById(R.id.sheetMusic);
        noAccess = root.findViewById(R.id.musicNoAccess);
        main = root.findViewById(R.id.musicMain);
        ctl = root.findViewById(R.id.musicCtl);
        play = root.findViewById(R.id.musicPlay);
        prev = root.findViewById(R.id.musicPrev);
        next = root.findViewById(R.id.musicNext);
        glass = root.findViewById(R.id.musicGlass);
        openBtn = root.findViewById(R.id.musicOpen);
        fail = root.findViewById(R.id.musicFail);
        glow = root.findViewById(R.id.musicGlow);
        appsRow = root.findViewById(R.id.musicApps);
        srcRow = root.findViewById(R.id.musicSrcRow);
        cover = root.findViewById(R.id.musicCover);
        playIc = root.findViewById(R.id.musicPlayIc);
        srcIc = root.findViewById(R.id.musicSrcIc);
        title = root.findViewById(R.id.musicTitle);
        artist = root.findViewById(R.id.musicArtist);
        status = root.findViewById(R.id.musicStatus);
        pos = root.findViewById(R.id.musicPos);
        dur = root.findViewById(R.id.musicDur);
        grant = root.findViewById(R.id.musicGrant);
        srcTx = root.findViewById(R.id.musicSrcTx);
        failTx = root.findViewById(R.id.musicFailTx);
        failBtn = root.findViewById(R.id.musicFailBtn);
        seek = root.findViewById(R.id.musicSeek);
        wire();
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private void wire() {
        title.setSelected(true);                       // teks panjang berjalan tanpa perlu fokus
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 22 * d);
            }
        });
        cover.setClipToOutline(true);

        chip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (host.musicSheetOpen()) host.closeMusic();
                else host.openMusic();
            }
        });
        View.OnClickListener close = new View.OnClickListener() {
            @Override public void onClick(View v) { host.closeMusic(); }
        };
        root.findViewById(R.id.musicClose).setOnClickListener(close);
        root.findViewById(R.id.musicScrim).setOnClickListener(close);
        root.findViewById(R.id.musicNoClose).setOnClickListener(close);
        grant.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Exception ignored) {
                }
                host.closeMusic();
            }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                Mode m = mode();
                if (m == Mode.LIVE) doToggle();
                else if (m == Mode.IDLE || m == Mode.FAIL) startApp(curPkg());
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                if (mode() == Mode.LIVE) doPrev();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                if (mode() == Mode.LIVE) doNext();
            }
        });
        glass.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                setClear(!Prefs.flag(ctx, "music_clear"));
            }
        });
        View.OnClickListener open = new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                String p = curPkg();
                if (!p.isEmpty()) host.openApp(p);
            }
        };
        openBtn.setOnClickListener(open);
        failBtn.setOnClickListener(open);
        seek.setListener(new MusicSeek.Seek() {
            @Override public void onSeek(float frac) {
                long total = dur();
                if (total > 0 && mode() == Mode.LIVE) doSeek((long) (frac * total));
            }

            @Override public void onTouching(boolean touching) {
                host.musicTouched();
            }
        });
    }

    private void setClear(boolean clear) {
        Prefs.get(ctx).edit().putBoolean("music_clear", clear).apply();
        host.musicTouched();
        theme();
    }

    // ---------------------------------------------------------------- hidup-mati

    void start() {
        if (started) return;
        started = true;
        refreshApps();
        if (demo) {
            demoInit();
        } else {
            w.start(this);
        }
        update();
    }

    void stop() {
        if (!started) return;
        started = false;
        h.removeCallbacksAndMessages(null);
        starting = null;
        failed = null;
        if (demo) {
            if (demoTinted) {
                PanelStyle.coverTint = savedTint;       // kembalikan warna milik panel game bila ada
                demoTinted = false;
            }
            return;
        }
        w.stop(this);
        PanelStyle.coverTint = null;
    }

    private void refreshApps() {
        if (demo) {
            List<MusicApps.App> real = MusicApps.installed(ctx);
            if (real.isEmpty()) {
                MusicApps.App a = new MusicApps.App();
                a.pkg = "demo.musik";
                a.name = "Musik";
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                        new int[]{0xFF7DB6FF, 0xFF4B5BE6});
                g.setCornerRadius(10 * d);
                a.icon = g;
                real = new ArrayList<>();
                real.add(a);
            }
            apps = real;
            if (sel.isEmpty() || !hasApp(sel)) sel = apps.get(0).pkg;
            return;
        }
        apps = MusicApps.installed(ctx);
        sel = MusicApps.selected(ctx);
    }

    private boolean hasApp(String pkg) {
        for (MusicApps.App a : apps) if (a.pkg.equals(pkg)) return true;
        return false;
    }

    private MusicApps.App appOf(String pkg) {
        for (MusicApps.App a : apps) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    /** Panel baru dibuka: izin bisa saja baru diberikan, aplikasi baru bisa saja terpasang. */
    void onPanelShown() {
        if (!demo) w.recheck();
        refreshApps();
        update();
    }

    void onSheetOpened() {
        if (!demo) w.recheck();
        refreshApps();
        fillSheet();
        chip.setOpen(true);
        if (demo) update();
    }

    void onSheetClosed() {
        chip.setOpen(false);
        if (demo) update();
    }

    @Override
    public void onMusicChanged() {
        if (starting != null && w.playing() && starting.equals(w.pkg())) {
            starting = null;
            h.removeCallbacks(startTimeout);
        }
        if (failed != null && w.playing()) failed = null;
        update();
    }

    /** Dipanggil tiap detik saat panel terbuka. */
    void tick() {
        if (!started) return;
        if (demo && !host.musicSheetOpen()) {
            update();
            return;
        }
        int t0 = dTrack;
        if (chip.getVisibility() == View.VISIBLE) chipSet();
        if (host.musicSheetOpen()) updateTimes();
        if (demo && t0 != dTrack) update();      // lagu contoh habis dan pindah sendiri
    }

    // ---------------------------------------------------------------- model: apa yang ditampilkan

    private boolean access() {
        return demo || GameNotifService.isEnabled(ctx);
    }

    private boolean live() {
        return demo || (access() && w.has());
    }

    private boolean liveAndPlaying() {
        return live() && (demo ? dPlaying : w.playing());
    }

    private Mode mode() {
        if (!access()) return Mode.NOACC;
        if (starting != null) return Mode.LOAD;
        if (failed != null && !liveAndPlaying()) return Mode.FAIL;
        if (live()) return Mode.LIVE;
        return apps.isEmpty() ? Mode.NONE : Mode.IDLE;
    }

    /** Paket aplikasi yang sedang ditampilkan. */
    private String curPkg() {
        if (starting != null) return starting;
        if (failed != null && !liveAndPlaying()) return failed;
        if (live()) return demo ? DEMO_PKG() : w.pkg();
        return sel;
    }

    private MusicLast.Last last() {
        if (live() && starting == null) return null;
        return demo ? null : MusicLast.get(ctx, curPkg());
    }

    private boolean showLive() {
        return mode() == Mode.LIVE;
    }

    private String title() {
        if (showLive()) return demo ? DEMO_TITLE[dTrack] : w.title();
        if (demo && starting != null) return DEMO_TITLE[demoFirst(starting)];
        MusicLast.Last l = last();
        if (l != null) return l.title;
        MusicApps.App a = appOf(curPkg());
        return a == null ? "" : a.name;
    }

    private String artist() {
        if (showLive()) return demo ? DEMO_ARTIST[dTrack] : w.artist();
        if (demo && starting != null) return DEMO_ARTIST[demoFirst(starting)];
        MusicLast.Last l = last();
        return l != null ? l.artist : "Ketuk putar untuk memulai";
    }

    private Bitmap cover() {
        if (showLive()) return demo ? dCover[dTrack] : w.cover();
        if (demo && starting != null) return dCover[demoFirst(starting)];
        MusicLast.Last l = last();
        return l != null ? l.cover : null;
    }

    private int[] pal() {
        if (showLive()) return demo ? DEMO_PAL[dTrack] : w.palette();
        if (demo && starting != null) return DEMO_PAL[demoFirst(starting)];
        MusicLast.Last l = last();
        return l != null ? l.pal : null;
    }

    private boolean playing() {
        return showLive() && (demo ? dPlaying : w.playing());
    }

    private long dur() {
        if (showLive()) return demo ? DEMO_DUR[dTrack] : w.duration();
        MusicLast.Last l = last();
        return l != null ? l.dur : 0;
    }

    private long position() {
        if (!showLive()) return 0;
        if (!demo) return w.position();
        long p = dPos + (dPlaying ? SystemClock.elapsedRealtime() - dAt : 0);
        if (p >= DEMO_DUR[dTrack]) {          // lagu contoh habis: lanjut ke berikutnya
            dTrack = (dTrack + 1) % DEMO_TITLE.length;
            demoApp = apps.isEmpty() ? 0 : dTrack % apps.size();
            dPos = 0;
            dAt = SystemClock.elapsedRealtime();
            return 0;
        }
        return p;
    }

    private boolean canPrev() { return showLive() && (demo || w.canPrev()); }
    private boolean canNext() { return showLive() && (demo || w.canNext()); }
    private boolean canSeek() { return showLive() && (demo || w.canSeek()); }

    private float frac() {
        long t = dur();
        return t > 0 ? Math.min(1f, position() / (float) t) : 0f;
    }

    // ---------------------------------------------------------------- perintah

    private void doToggle() {
        if (!demo) {
            w.toggle();
            return;
        }
        dPos = position();
        dAt = SystemClock.elapsedRealtime();
        dPlaying = !dPlaying;
        update();
    }

    private void doNext() {
        if (!demo) w.next();
        else demoGo(1);
    }

    private void doPrev() {
        if (!demo) w.prev();
        else demoGo(-1);
    }

    private void doSeek(long ms) {
        if (!demo) {
            w.seekTo(ms);
            return;
        }
        dPos = Math.max(0, Math.min(ms, DEMO_DUR[dTrack] - 1000));
        dAt = SystemClock.elapsedRealtime();
    }

    /** Minta aplikasi memutar; bila dalam beberapa detik belum berbunyi, tampilkan "Buka aplikasinya". */
    private void startApp(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        host.musicTouched();
        failed = null;
        starting = pkg;
        sel = pkg;
        h.removeCallbacks(startTimeout);
        if (demo) {
            h.postDelayed(demoDone, 1100);
        } else {
            MusicApps.select(ctx, pkg);
            w.playApp(pkg);
            h.postDelayed(startTimeout, START_TIMEOUT_MS);
            h.postDelayed(poll, 500);
        }
        update();
    }

    /** Selama menunggu aplikasi berbunyi, periksa sesinya tiap setengah detik. */
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (starting == null || !started) return;
            w.repick();
            if (starting != null) h.postDelayed(this, 500);
        }
    };

    private final Runnable startTimeout = new Runnable() {
        @Override public void run() {
            if (starting == null) return;
            failed = starting;
            starting = null;
            update();
        }
    };

    private void onAppClick(String pkg) {
        host.musicTouched();
        if (starting != null) return;
        if (live() && pkg.equals(curPkg())) {
            if (!playing()) doToggle();
            return;
        }
        startApp(pkg);
    }

    // ---------------------------------------------------------------- isi

    private void chipSet() {
        Mode m = mode();
        boolean acc = m != Mode.NOACC;
        Bitmap cv = cover();
        if (cv == null && acc) {
            MusicApps.App a = appOf(curPkg());
            if (a != null && !showLive()) cv = a.bitmap();
        }
        chip.set(cv, pal(), playing(), frac(), !acc);
    }

    private void update() {
        if (!started) return;
        boolean on = Prefs.flag(ctx, "music_on");
        Mode m = mode();
        boolean showChip = on && m != Mode.NONE;
        chip.setVisibility(showChip ? View.VISIBLE : View.GONE);
        boolean tint = on && m == Mode.LIVE && Prefs.flag(ctx, "music_tint") && (!demo || host.musicSheetOpen());
        if (!demo) {
            applyTint(tint ? pal() : null);
        } else if (tint || demoTinted) {
            if (tint && !demoTinted) savedTint = PanelStyle.coverTint;
            demoTinted = tint;
            applyTint(tint ? pal() : savedTint);
        }
        if (showChip) chipSet();
        if (host.musicSheetOpen()) {
            if (!showChip) host.closeMusic();
            else fillSheet();
        }
    }

    /** Warna seluruh panel mengikuti sampul; hanya digambar ulang bila warnanya benar-benar berubah. */
    private void applyTint(int[] pal) {
        int[] cur = PanelStyle.coverTint;
        if (cur == null && pal == null) return;
        if (cur != null && pal != null && Arrays.equals(cur, pal)) return;
        PanelStyle.coverTint = pal == null ? null : new int[]{pal[0], pal[1]};
        host.musicRestyle();
    }

    private int[] colors() {
        int[] pal = pal();
        if (pal != null) return pal;
        int a = PanelStyle.accent(ctx);
        return new int[]{a, a};
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) * t + Color.red(b) * (1 - t)),
                (int) (Color.green(a) * t + Color.green(b) * (1 - t)),
                (int) (Color.blue(a) * t + Color.blue(b) * (1 - t)));
    }

    private static Drawable copyOf(Drawable dr) {
        if (dr == null) return null;
        Drawable.ConstantState cs = dr.getConstantState();
        return cs == null ? dr : cs.newDrawable().mutate();
    }

    private void fillSheet() {
        Mode m = mode();
        boolean acc = m != Mode.NOACC;
        noAccess.setVisibility(acc ? View.GONE : View.VISIBLE);
        main.setVisibility(acc ? View.VISIBLE : View.GONE);
        theme();
        if (!acc) return;

        String cur = curPkg();
        MusicApps.App app = appOf(cur);
        String appName = app == null ? "" : app.name;
        boolean pl = playing();

        title.setText(title().isEmpty() ? "Tidak ada lagu" : title());
        title.setSelected(true);
        artist.setText(artist().isEmpty() ? "Artis tidak diketahui" : artist());

        // lencana sumber
        if (app != null) {
            srcIc.setImageDrawable(copyOf(app.icon));
            srcIc.setVisibility(View.VISIBLE);
        } else {
            srcIc.setVisibility(View.GONE);
        }
        String src = appName.isEmpty() ? "MUSIK" : appName.toUpperCase(Locale.getDefault());
        srcTx.setText(m == Mode.LIVE && pl ? src + " · LIVE" : src);

        // baris keterangan
        if (m == Mode.LOAD) {
            status.setText("Memulai di " + appName + "…");
            status.setVisibility(View.VISIBLE);
        } else if (m == Mode.IDLE) {
            status.setText(last() != null ? "TERAKHIR · " + appName : "SIAP DIPUTAR");
            status.setVisibility(View.VISIBLE);
        } else {
            status.setVisibility(View.GONE);
        }

        // sampul, atau ikon aplikasi bila belum ada
        Bitmap cv = cover();
        if (cv != null) {
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(cv);
        } else if (app != null && !showLive()) {
            cover.setPadding(dp(18), dp(18), dp(18), dp(18));
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.setImageDrawable(copyOf(app.icon));
        } else {
            cover.setPadding(dp(26), dp(26), dp(26), dp(26));
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.setImageResource(R.drawable.ic_m_note);
        }
        cover.setAlpha(pl ? 1f : 0.78f);

        playIc.setImageResource(pl ? R.drawable.ic_m_pause : R.drawable.ic_m_play);
        play.setAlpha(m == Mode.LOAD ? 0.45f : 1f);
        prev.setAlpha(canPrev() ? 1f : 0.35f);
        next.setAlpha(canNext() ? 1f : 0.35f);
        boolean ctlOn = Prefs.flag(ctx, "music_ctl");
        ctl.setVisibility(ctlOn ? View.VISIBLE : View.GONE);
        openBtn.setVisibility(cur.isEmpty() ? View.INVISIBLE : View.VISIBLE);

        seek.setSeed(title());
        seek.setSeekable(ctlOn && canSeek());
        updateTimes();

        if (m == Mode.FAIL) {
            failTx.setText(appName + " belum mau diputar dari sini. Buka sebentar, lalu kembali ke game.");
            failBtn.setText("Buka " + appName);
            fail.setVisibility(View.VISIBLE);
        } else {
            fail.setVisibility(View.GONE);
        }
        buildApps(cur);
    }

    private void updateTimes() {
        pos.setText(fmt(position()));
        dur.setText(dur() > 0 ? fmt(dur()) : "");
        seek.setFraction(frac());
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** Deretan aplikasi: yang dipilih melebar dan menampilkan namanya. Dibangun ulang hanya bila isinya berubah. */
    private void buildApps(String cur) {
        if (apps.size() < 2) {
            appsRow.setVisibility(View.GONE);
            appsKey = "";
            return;
        }
        int[] c = colors();
        StringBuilder k = new StringBuilder(cur).append('|').append(c[0]);
        for (MusicApps.App a : apps) k.append('|').append(a.pkg);
        if (k.toString().equals(appsKey) && appsRow.getChildCount() == apps.size()) {
            appsRow.setVisibility(View.VISIBLE);
            return;
        }
        appsKey = k.toString();
        appsRow.removeAllViews();
        appsRow.setVisibility(View.VISIBLE);
        for (int i = 0; i < apps.size(); i++) {
            final MusicApps.App a = apps.get(i);
            boolean on = a.pkg.equals(cur);
            LinearLayout cell = new LinearLayout(ctx);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(6), 0, dp(6), 0);
            cell.setClickable(true);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(14 * d);
            bg.setColor(on ? 0x24FFFFFF : 0x12FFFFFF);
            bg.setStroke(on ? Math.max(2, dp(1.5f)) : Math.max(1, dp(1)), on ? c[0] : 0x1FFFFFFF);
            cell.setBackground(bg);
            cell.setContentDescription(a.name);
            ImageView ic = new ImageView(ctx);
            ic.setImageDrawable(copyOf(a.icon));
            cell.addView(ic, new LinearLayout.LayoutParams(dp(26), dp(26)));
            if (on) {
                TextView t = new TextView(ctx);
                t.setText(a.name);
                t.setTextColor(0xFFFFFFFF);
                t.setTextSize(11.5f);
                t.setSingleLine(true);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                tp.setMarginStart(dp(6));
                cell.addView(t, tp);
            }
            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onAppClick(a.pkg); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT,
                    on ? 2.4f : 1f);
            if (i > 0) lp.setMarginStart(dp(8));
            appsRow.addView(cell, lp);
        }
    }

    /** Warna latar lembar, ikon, gelombang, dan cahaya sampul, semua dari sampul lagu. */
    private void theme() {
        int[] c = colors();
        boolean clear = Prefs.flag(ctx, "music_clear");
        int base = 0xFF080B12;
        int a = clear ? 0xB8 : 0xF6;
        int top = mix(c[0], base, 0.26f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(a << 24) | (top & 0xFFFFFF), (a << 24) | (base & 0xFFFFFF)});
        g.setCornerRadius(26 * d);
        g.setStroke(Math.max(1, dp(1)), 0x77000000 | (c[0] & 0xFFFFFF));
        sheet.setBackground(g);

        playIc.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        play.setBackground(null);                       // tombol putar/jeda tanpa latar
        prev.setBackground(null);
        next.setBackground(null);
        glass.setBackground(PanelStyle.box(ctx, clear ? 0x30FFFFFF : 0x14FFFFFF, 0x1FFFFFFF, 13));
        openBtn.setBackground(PanelStyle.box(ctx, 0x14FFFFFF, 0x1FFFFFFF, 13));
        seek.setColors(c[0], c[1]);

        // lencana sumber
        srcRow.setBackground(PanelStyle.box(ctx, 0x1AFFFFFF, 0x24FFFFFF, 12));

        // kotak "tidak mau diputar"
        fail.setBackground(PanelStyle.box(ctx, 0x1AFFAA3C, 0x59FFAA3C, 14));
        GradientDrawable fb = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFFFB547, 0xFFFF7A3D});
        fb.setCornerRadius(11 * d);
        failBtn.setBackground(fb);

        GradientDrawable gb = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]});
        gb.setCornerRadius(16 * d);
        grant.setBackground(gb);
        grant.setTextColor((0.299 * Color.red(mix(c[0], c[1], 0.5f)) + 0.587 * Color.green(mix(c[0], c[1], 0.5f))
                + 0.114 * Color.blue(mix(c[0], c[1], 0.5f))) > 170 ? 0xFF10131C : 0xFFFFFFFF);
        ((ImageView) root.findViewById(R.id.musicNoIcon)).setBackground(PanelStyle.box(ctx, 0x22FFFFFF, 0x33FFFFFF, 18));

        cover.setBackground(cover() == null && !(appOf(curPkg()) != null && !showLive())
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]}) : null);

        // cahaya berwarna sampul di belakang sampul (Android 12+; sebelumnya dilewati)
        if (Build.VERSION.SDK_INT >= 31) {
            GradientDrawable gl = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{(0xCC << 24) | (c[0] & 0xFFFFFF), (0xCC << 24) | (c[1] & 0xFFFFFF)});
            gl.setCornerRadius(24 * d);
            glow.setBackground(gl);
            glow.setRenderEffect(RenderEffect.createBlurEffect(14 * d, 14 * d, Shader.TileMode.DECAL));
            glow.setAlpha(playing() ? 0.8f : 0.3f);
            glow.setVisibility(View.VISIBLE);
        } else {
            glow.setVisibility(View.GONE);
        }
    }

    // ---------------------------------------------------------------- lagu contoh (pratinjau di Pengaturan)

    private static final String[] DEMO_TITLE = {"Malam di Kota", "Langit Biru", "Api Kecil"};
    private static final String[] DEMO_ARTIST = {"Artis Contoh", "Band Contoh", "Penyanyi Contoh"};
    private static final long[] DEMO_DUR = {214000L, 187000L, 241000L};
    private static final int[][] DEMO_PAL = {
            {0xFFB05CFF, 0xFFFF5C9A}, {0xFF2FA8FF, 0xFF2BE3C4}, {0xFFFF8A3D, 0xFFFF4D4D}};
    private final Bitmap[] dCover = new Bitmap[3];
    private int dTrack = 0;
    private boolean dPlaying = true;
    private long dPos = 52000L, dAt = 0L;

    private int demoApp = 0;                    // indeks aplikasi yang "memutar" lagu contoh

    private String DEMO_PKG() {
        return apps.isEmpty() ? "" : apps.get(Math.min(demoApp, apps.size() - 1)).pkg;
    }

    private int appIndex(String pkg) {
        for (int i = 0; i < apps.size(); i++) if (apps.get(i).pkg.equals(pkg)) return i;
        return 0;
    }

    /** Lagu contoh yang dipasangkan dengan aplikasi ini. */
    private int demoFirst(String pkg) {
        return appIndex(pkg) % DEMO_TITLE.length;
    }

    private final Runnable demoDone = new Runnable() {
        @Override public void run() {
            if (starting == null) return;
            dTrack = demoFirst(starting);
            demoApp = appIndex(starting);
            dPos = 0;
            dAt = SystemClock.elapsedRealtime();
            dPlaying = true;
            starting = null;
            update();
        }
    };

    private void demoGo(int step) {
        int n = DEMO_TITLE.length;
        dTrack = (dTrack + step + n) % n;
        demoApp = apps.isEmpty() ? 0 : dTrack % apps.size();
        dPos = 0;
        dAt = SystemClock.elapsedRealtime();
        dPlaying = true;
        update();
    }

    private void demoInit() {
        for (int i = 0; i < dCover.length; i++) dCover[i] = demoCover(DEMO_PAL[i], i);
        dAt = SystemClock.elapsedRealtime();
    }

    private static Bitmap demoCover(int[] c, int seed) {
        int n = 256;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, n, n, c[0], c[1], Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, n, n, p);
        p.setShader(null);
        p.setColor(0x33FFFFFF);
        cv.drawCircle(n * (0.28f + 0.2f * seed), n * 0.32f, n * 0.30f, p);
        p.setColor(0x26000000);
        cv.drawCircle(n * (0.78f - 0.15f * seed), n * 0.82f, n * 0.36f, p);
        p.setColor(0x55FFFFFF);
        cv.drawCircle(n * 0.5f, n * 0.5f, n * 0.13f, p);
        return b;
    }
}
