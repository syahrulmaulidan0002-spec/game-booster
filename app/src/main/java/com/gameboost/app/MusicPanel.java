package com.gameboost.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Locale;

/**
 * Bulatan musik di header panel dan lembar musik (sampul, judul, progres, kontrol).
 * Semua warna mengikuti sampul lagu. GameService hanya menganimasi buka-tutup lembar.
 */
final class MusicPanel implements MusicWatcher.Listener {

    interface Host {
        void openMusic();
        void closeMusic();
        void musicRestyle();
        void musicTouched();
        boolean musicSheetOpen();
    }

    private final Context ctx;
    private final View root;
    private final Host host;
    private final MusicWatcher w;
    private final float d;

    private final MusicChip chip;
    private final View sheet, noAccess, main, ctl, play, prev, next, seg;
    private final ImageView cover, playIc;
    private final TextView title, artist, pos, dur, segClear, segSolid, grant;
    private final MusicSeek seek;
    private boolean started = false;
    private final boolean demo;
    private int[] savedTint;

    MusicPanel(Context c, View rootView, Host h) {
        this(c, rootView, h, false);
    }

    /** demo = true: lagu contoh untuk pratinjau di Pengaturan (tidak menyentuh pemutar sungguhan). */
    MusicPanel(Context c, View rootView, Host h, boolean demoMode) {
        demo = demoMode;
        ctx = c;
        root = rootView;
        host = h;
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
        seg = root.findViewById(R.id.musicSeg);
        cover = root.findViewById(R.id.musicCover);
        playIc = root.findViewById(R.id.musicPlayIc);
        title = root.findViewById(R.id.musicTitle);
        artist = root.findViewById(R.id.musicArtist);
        pos = root.findViewById(R.id.musicPos);
        dur = root.findViewById(R.id.musicDur);
        segClear = root.findViewById(R.id.musicSegClear);
        segSolid = root.findViewById(R.id.musicSegSolid);
        grant = root.findViewById(R.id.musicGrant);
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
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 18 * d);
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
                doToggle();
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                doPrev();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                doNext();
            }
        });
        seek.setListener(new MusicSeek.Seek() {
            @Override public void onSeek(float frac) {
                long total = dur();
                if (total > 0) doSeek((long) (frac * total));
            }

            @Override public void onTouching(boolean touching) {
                host.musicTouched();
            }
        });
        segClear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setClear(true); }
        });
        segSolid.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setClear(false); }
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
        if (demo) {
            savedTint = PanelStyle.coverTint;
            demoInit();
        } else {
            w.start(this);
        }
        update();
    }

    void stop() {
        if (!started) return;
        started = false;
        if (demo) {
            PanelStyle.coverTint = savedTint;
            return;
        }
        w.stop(this);
        PanelStyle.coverTint = null;
    }

    /** Panel baru dibuka: izin bisa saja baru diberikan. */
    void onPanelShown() {
        if (!demo) w.recheck();
        update();
    }

    void onSheetOpened() {
        if (!demo) w.recheck();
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
        update();
    }

    /** Dipanggil tiap detik saat panel terbuka. */
    void tick() {
        if (!started) return;
        if (demo && !host.musicSheetOpen()) {
            update();
            return;
        }
        if (chip.getVisibility() == View.VISIBLE) chip.set(has() ? cover() : null, has() ? pal() : null,
                playing(), frac(), !access());
        if (host.musicSheetOpen()) updateTimes();
    }

    // ---------------------------------------------------------------- sumber data (nyata atau contoh)

    private String title() { return demo ? DEMO_TITLE[dTrack] : w.title(); }
    private String artist() { return demo ? DEMO_ARTIST[dTrack] : w.artist(); }
    private Bitmap cover() { return demo ? dCover[dTrack] : w.cover(); }
    private int[] pal() { return demo ? DEMO_PAL[dTrack] : w.palette(); }
    private boolean playing() { return demo ? dPlaying : w.playing(); }
    private long dur() { return demo ? DEMO_DUR[dTrack] : w.duration(); }
    private boolean canPrev() { return demo || w.canPrev(); }
    private boolean canNext() { return demo || w.canNext(); }
    private boolean canSeek() { return demo || w.canSeek(); }

    private long position() {
        if (!demo) return w.position();
        long p = dPos + (dPlaying ? android.os.SystemClock.elapsedRealtime() - dAt : 0);
        if (p >= DEMO_DUR[dTrack]) {          // lagu contoh habis: lanjut ke berikutnya
            dTrack = (dTrack + 1) % DEMO_TITLE.length;
            dPos = 0;
            dAt = android.os.SystemClock.elapsedRealtime();
            return 0;
        }
        return p;
    }

    private void doToggle() {
        if (!demo) { w.toggle(); return; }
        dPos = position();
        dAt = android.os.SystemClock.elapsedRealtime();
        dPlaying = !dPlaying;
        update();
    }

    private void doNext() { if (!demo) w.next(); else demoGo(1); }
    private void doPrev() { if (!demo) w.prev(); else demoGo(-1); }

    private void doSeek(long ms) {
        if (!demo) { w.seekTo(ms); return; }
        dPos = Math.max(0, Math.min(ms, DEMO_DUR[dTrack] - 1000));
        dAt = android.os.SystemClock.elapsedRealtime();
    }

    private void demoGo(int step) {
        int n = DEMO_TITLE.length;
        dTrack = (dTrack + step + n) % n;
        dPos = 0;
        dAt = android.os.SystemClock.elapsedRealtime();
        dPlaying = true;
        update();
    }

    // lagu contoh untuk pratinjau di Pengaturan
    private static final String[] DEMO_TITLE = {"Malam di Kota", "Langit Biru", "Api Kecil"};
    private static final String[] DEMO_ARTIST = {"Artis Contoh", "Band Contoh", "Penyanyi Contoh"};
    private static final long[] DEMO_DUR = {214000L, 187000L, 241000L};
    private static final int[][] DEMO_PAL = {
            {0xFFB05CFF, 0xFFFF5C9A}, {0xFF2FA8FF, 0xFF2BE3C4}, {0xFFFF8A3D, 0xFFFF4D4D}};
    private final Bitmap[] dCover = new Bitmap[3];
    private int dTrack = 0;
    private boolean dPlaying = true;
    private long dPos = 52000L, dAt = 0L;

    private void demoInit() {
        for (int i = 0; i < dCover.length; i++) dCover[i] = demoCover(DEMO_PAL[i], i);
        dAt = android.os.SystemClock.elapsedRealtime();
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

    // ---------------------------------------------------------------- isi

    private boolean access() {
        return demo || GameNotifService.isEnabled(ctx);
    }

    private boolean has() {
        return demo || (access() && w.has());
    }

    private float frac() {
        long t = dur();
        return t > 0 ? Math.min(1f, position() / (float) t) : 0f;
    }

    private void update() {
        if (!started) return;
        boolean on = Prefs.flag(ctx, "music_on");
        boolean acc = access();
        boolean has = demo || (acc && w.has());
        boolean showChip = on && (has || !acc);
        chip.setVisibility(showChip ? View.VISIBLE : View.GONE);
        int[] pal = has ? pal() : null;
        boolean tint = on && has && Prefs.flag(ctx, "music_tint") && (!demo || host.musicSheetOpen());
        applyTint(tint ? pal : null);
        if (showChip) chip.set(has ? cover() : null, pal, playing(), frac(), !acc);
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
        int[] pal = has() ? pal() : null;
        if (pal != null) return pal;
        int a = PanelStyle.accent(ctx);
        return new int[]{a, a};
    }

    private static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) * t + Color.red(b) * (1 - t)),
                (int) (Color.green(a) * t + Color.green(b) * (1 - t)),
                (int) (Color.blue(a) * t + Color.blue(b) * (1 - t)));
    }

    private static boolean light(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 170;
    }

    private void fillSheet() {
        boolean acc = access();
        noAccess.setVisibility(acc ? View.GONE : View.VISIBLE);
        main.setVisibility(acc ? View.VISIBLE : View.GONE);
        theme();
        if (!acc) return;
        title.setText(title().isEmpty() ? "Tidak ada lagu" : title());
        title.setSelected(true);
        artist.setText(artist().isEmpty() ? "Artis tidak diketahui" : artist());
        if (cover() != null) {
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(cover());
        } else {
            cover.setPadding(dp(22), dp(22), dp(22), dp(22));
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.setImageResource(R.drawable.ic_m_note);
        }
        boolean pl = playing();
        playIc.setImageResource(pl ? R.drawable.ic_m_pause : R.drawable.ic_m_play);
        prev.setAlpha(canPrev() ? 1f : 0.4f);
        next.setAlpha(canNext() ? 1f : 0.4f);
        cover.setAlpha(pl ? 1f : 0.78f);
        ctl.setVisibility(Prefs.flag(ctx, "music_ctl") ? View.VISIBLE : View.GONE);
        seek.setSeekable(Prefs.flag(ctx, "music_ctl") && canSeek());
        updateTimes();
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

    /** Warna latar lembar, tombol, dan batang progres, semua dari sampul. */
    private void theme() {
        int[] c = colors();
        boolean clear = Prefs.flag(ctx, "music_clear");
        int base = 0xFF080B12;
        int a = clear ? 0xB8 : 0xF6;
        int top = mix(c[0], base, 0.24f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{(a << 24) | (top & 0xFFFFFF), (a << 24) | (base & 0xFFFFFF)});
        g.setCornerRadius(24 * d);
        g.setStroke(Math.max(1, dp(1)), 0x77000000 | (c[0] & 0xFFFFFF));
        sheet.setBackground(g);

        GradientDrawable pb = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]});
        pb.setShape(GradientDrawable.OVAL);
        play.setBackground(pb);
        playIc.setImageTintList(android.content.res.ColorStateList.valueOf(
                light(mix(c[0], c[1], 0.5f)) ? 0xFF10131C : 0xFFFFFFFF));
        View pv = prev, nx = next;
        pv.setBackground(PanelStyle.box(ctx, 0x14FFFFFF, 0x1FFFFFFF, 23));
        nx.setBackground(PanelStyle.box(ctx, 0x14FFFFFF, 0x1FFFFFFF, 23));
        seek.setColors(c[0], c[1]);

        seg.setBackground(PanelStyle.box(ctx, 0x12FFFFFF, 0x1AFFFFFF, 12));
        TextView on = clear ? segClear : segSolid, off = clear ? segSolid : segClear;
        on.setBackground(PanelStyle.box(ctx, 0x30FFFFFF, 0x00000000, 9));
        on.setTextColor(0xFFFFFFFF);
        off.setBackground(null);
        off.setTextColor(0xFF9AA8C7);

        GradientDrawable gb = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]});
        gb.setCornerRadius(16 * d);
        grant.setBackground(gb);
        grant.setTextColor(light(mix(c[0], c[1], 0.5f)) ? 0xFF10131C : 0xFFFFFFFF);
        ((ImageView) root.findViewById(R.id.musicNoIcon)).setBackground(PanelStyle.box(ctx, 0x22FFFFFF, 0x33FFFFFF, 18));
        cover.setBackground(cover() == null
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]}) : null);
    }
}
