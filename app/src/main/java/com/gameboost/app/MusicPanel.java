package com.gameboost.app;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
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

    MusicPanel(Context c, View rootView, Host h) {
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
                w.toggle();
            }
        });
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                w.prev();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.musicTouched();
                w.next();
            }
        });
        seek.setListener(new MusicSeek.Seek() {
            @Override public void onSeek(float frac) {
                long total = w.duration();
                if (total > 0) w.seekTo((long) (frac * total));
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
        w.start(this);
        update();
    }

    void stop() {
        if (!started) return;
        started = false;
        w.stop(this);
        PanelStyle.coverTint = null;
    }

    /** Panel baru dibuka: izin bisa saja baru diberikan. */
    void onPanelShown() {
        w.recheck();
        update();
    }

    void onSheetOpened() {
        w.recheck();
        fillSheet();
        chip.setOpen(true);
    }

    void onSheetClosed() {
        chip.setOpen(false);
    }

    @Override
    public void onMusicChanged() {
        update();
    }

    /** Dipanggil tiap detik saat panel terbuka. */
    void tick() {
        if (!started) return;
        if (chip.getVisibility() == View.VISIBLE) chip.set(has() ? w.cover() : null, has() ? w.palette() : null,
                w.playing(), frac(), !access());
        if (host.musicSheetOpen()) updateTimes();
    }

    // ---------------------------------------------------------------- isi

    private boolean access() {
        return GameNotifService.isEnabled(ctx);
    }

    private boolean has() {
        return access() && w.has();
    }

    private float frac() {
        long t = w.duration();
        return t > 0 ? Math.min(1f, w.position() / (float) t) : 0f;
    }

    private void update() {
        if (!started) return;
        boolean on = Prefs.flag(ctx, "music_on");
        boolean acc = access();
        boolean has = acc && w.has();
        boolean showChip = on && (has || !acc);
        chip.setVisibility(showChip ? View.VISIBLE : View.GONE);
        int[] pal = has ? w.palette() : null;
        applyTint(on && has && Prefs.flag(ctx, "music_tint") ? pal : null);
        if (showChip) chip.set(has ? w.cover() : null, pal, w.playing(), frac(), !acc);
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
        int[] pal = has() ? w.palette() : null;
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
        title.setText(w.title().isEmpty() ? "Tidak ada lagu" : w.title());
        title.setSelected(true);
        artist.setText(w.artist().isEmpty() ? "Artis tidak diketahui" : w.artist());
        if (w.cover() != null) {
            cover.setPadding(0, 0, 0, 0);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(w.cover());
        } else {
            cover.setPadding(dp(22), dp(22), dp(22), dp(22));
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cover.setImageResource(R.drawable.ic_m_note);
        }
        boolean pl = w.playing();
        playIc.setImageResource(pl ? R.drawable.ic_m_pause : R.drawable.ic_m_play);
        prev.setAlpha(w.canPrev() ? 1f : 0.4f);
        next.setAlpha(w.canNext() ? 1f : 0.4f);
        cover.setAlpha(pl ? 1f : 0.78f);
        ctl.setVisibility(Prefs.flag(ctx, "music_ctl") ? View.VISIBLE : View.GONE);
        seek.setSeekable(Prefs.flag(ctx, "music_ctl") && w.canSeek());
        updateTimes();
    }

    private void updateTimes() {
        pos.setText(fmt(w.position()));
        dur.setText(w.duration() > 0 ? fmt(w.duration()) : "");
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
        cover.setBackground(w.cover() == null
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c[0], c[1]}) : null);
    }
}
