package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Insets;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Kit desain baru GameBoost (biru dan putih). Semua halaman memakai ini supaya warna, huruf,
 * kartu, tombol, dan jarak sama dengan prototipe HTML.
 */
final class Dz {

    static final int PRI = 0xFF1E7CF2;
    static final int PRI2 = 0xFF0A4FC4;
    static final int OK = 0xFF12A15F;
    static final int WARN = 0xFFE58A00;
    static final int BAD = 0xFFE5484D;
    static final int AMBER = 0xFFF5B301;

    private Dz() {}

    // ---------------------------------------------------------------- warna (ikut tema)

    static int ink() { return Tone.dark ? 0xFFF2F6FF : 0xFF0E1B33; }
    static int mut() { return Tone.dark ? 0xFF9DB0D3 : 0xFF5B6B86; }
    static int line() { return Tone.dark ? 0x1AFFFFFF : 0xFFD6E4FA; }
    static int track() { return Tone.dark ? 0x1FFFFFFF : 0xFFE1EAF8; }
    static int chip() { return Tone.dark ? 0x14FFFFFF : 0xFFEAF2FF; }
    static int chipInk() { return Tone.dark ? 0xFF8FC4FF : 0xFF0A5FD0; }
    static int cardFill() { return Tone.dark ? 0xD1122448 : 0xEBFFFFFF; }
    static int cardSolid() { return Tone.dark ? 0xFF14264F : 0xFFFFFFFF; }
    static int warnBg() { return Tone.dark ? 0x21F5B301 : 0xFFFFF6DB; }
    static int warnLine() { return Tone.dark ? 0x66F5B301 : 0x61D69600; }
    static int amberInk() { return Tone.dark ? 0xFFFFD25E : 0xFF7A5200; }
    static int amberBg() { return 0x29F5B301; }
    static int okBg() { return Tone.dark ? 0x2434D399 : 0x1F12A15F; }
    /** Warna teks aksen yang tetap terbaca di latar putih maupun gelap. */
    static int tint(int color, float alpha) {
        return (color & 0x00FFFFFF) | (Math.round(alpha * 255f) << 24);
    }

    static int dp(Context c, float v) {
        return Ui.dp(c, v);
    }

    // ---------------------------------------------------------------- huruf

    private static Typeface[] tfCache = new Typeface[10];

    /** Tebal huruf 400, 500, 600, 700, 800. */
    static Typeface tf(int weight) {
        int k = Math.max(0, Math.min(9, weight / 100));
        if (tfCache[k] != null) return tfCache[k];
        Typeface t;
        if (Build.VERSION.SDK_INT >= 28) {
            t = Typeface.create(Typeface.DEFAULT, weight, false);
        } else if (weight >= 700) {
            t = Typeface.DEFAULT_BOLD;
        } else if (weight >= 500) {
            t = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        } else {
            t = Typeface.DEFAULT;
        }
        tfCache[k] = t;
        return t;
    }

    /** Teks: ukuran sp, warna ARGB, tebal 400..800. Tanpa jarak huruf ekstra agar rapat seperti desain. */
    static TextView t(Context c, CharSequence s, float sp, int color, int weight) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setTypeface(tf(weight));
        v.setIncludeFontPadding(false);
        return v;
    }

    /** Teks isi beberapa baris dengan jarak baris yang lega. */
    static TextView body(Context c, CharSequence s, float sp, int color) {
        TextView v = t(c, s, sp, color, 400);
        v.setLineSpacing(0f, 1.28f);
        return v;
    }

    // ---------------------------------------------------------------- latar dan jendela

    /** Latar halaman: gradasi biru muda ke putih (gelap: biru tua), dengan cahaya biru di kiri atas. */
    static final class PageBg extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean dark;
        private final float d;

        PageBg(Context c) {
            dark = Tone.dark;
            d = c.getResources().getDisplayMetrics().density;
        }

        @Override protected void onBoundsChange(Rect b) {
            int[] cols = dark ? new int[]{0xFF0F2E6E, 0xFF0A1B3C, 0xFF070F20}
                    : new int[]{0xFFBFD8FF, 0xFFE3EEFF, 0xFFFFFFFF};
            p.setShader(new LinearGradient(0, b.top, 0, b.bottom, cols, new float[]{0f, 0.34f, 1f},
                    Shader.TileMode.CLAMP));
            g.setShader(new RadialGradient(b.left + 90 * d, b.top + 70 * d, 170 * d,
                    0x471E7CF2, 0x001E7CF2, Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            c.drawRect(b, p);
            c.drawRect(b, g);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** Pasang latar desain di belakang seluruh jendela (termasuk di bawah status bar). */
    static void window(Activity a) {
        a.getWindow().setBackgroundDrawable(new PageBg(a));
    }

    /** Padding aman untuk layar penuh (Android 15 ke atas menggambar di bawah bilah sistem). */
    static void insets(View root) {
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }
    }

    /** Satu halaman standar: akar (kolom), isi yang bisa digulir, dan bilah tab bila perlu. */
    static final class Page {
        final LinearLayout root;
        final LinearLayout content;
        final ScrollView scroll;

        Page(LinearLayout root, LinearLayout content, ScrollView scroll) {
            this.root = root;
            this.content = content;
            this.scroll = scroll;
        }
    }

    /** tab: Ui.TAB_*, atau -1 untuk halaman dalam tanpa bilah tab. */
    static Page page(Activity a, int tab) {
        window(a);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        insets(root);
        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setFillViewport(false);
        LinearLayout content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(a, 16), dp(a, 10), dp(a, 16), dp(a, 28));
        sv.addView(content, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (tab >= 0) root.addView(tabBar(a, tab));
        return new Page(root, content, sv);
    }

    // ---------------------------------------------------------------- bentuk dasar

    static GradientDrawable solid(Context c, int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    /** Kartu: putih tipis (gelap: biru tua), tepi 1 dp, sudut 18. */
    static GradientDrawable card(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cardFill());
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), line());
        return g;
    }

    /** Lingkaran/kotak berwarna dengan garis tepi (tombol bulat di header). */
    static GradientDrawable outline(Context c, int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), stroke);
        return g;
    }

    /** Kolom bersudut kartu. */
    static LinearLayout cardBox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(card(c, 18));
        return l;
    }

    static LinearLayout.LayoutParams mw(Context c, float topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        return lp;
    }

    static LinearLayout.LayoutParams wrap(Context c, float topDp, float startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, topDp);
        lp.setMarginStart(dp(c, startDp));
        return lp;
    }

    /** Garis tipis pemisah baris; startDp = jarak dari kiri. */
    static View divider(Context c, float startDp) {
        View v = new View(c);
        v.setBackgroundColor(line());
        return v;
    }

    static LinearLayout.LayoutParams dividerLp(Context c, float startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, dp(c, 1)));
        lp.setMarginStart(dp(c, startDp));
        return lp;
    }

    // ---------------------------------------------------------------- komponen kecil

    /** Kotak ikon berwarna (ikon fitur, izin). on=false memudar menjadi abu-abu. */
    static FrameLayout iconTile(Context c, int iconRes, int color, boolean on, float sizeDp, float radiusDp) {
        FrameLayout f = new FrameLayout(c);
        styleTile(f, color, on, radiusDp);
        ImageView i = new ImageView(c);
        i.setImageResource(iconRes);
        i.setColorFilter(on ? color : mut());
        i.setTag("ico");
        int s = Math.round(dp(c, sizeDp) * 0.55f);
        f.addView(i, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return f;
    }

    /** Ubah tampilan kotak ikon antara nyala dan mati. */
    static void styleTile(FrameLayout f, int color, boolean on, float radiusDp) {
        f.setBackground(solid(f.getContext(), on ? tint(color, 0.13f) : track(), radiusDp));
        View i = f.findViewWithTag("ico");
        if (i instanceof ImageView) ((ImageView) i).setColorFilter(on ? color : mut());
    }

    /** Kapsul kecil berteks. */
    static TextView chip(Context c, CharSequence s, int bg, int fg, float sp) {
        TextView v = t(c, s, sp, fg, 700);
        v.setBackground(solid(c, bg, 99));
        v.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        v.setGravity(Gravity.CENTER);
        return v;
    }

    /** Segitiga kuning ukuran dp. */
    static TriView tri(Context c, float sizeDp) {
        TriView v = new TriView(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return v;
    }

    /** Label kuning "Perlu izin" dengan segitiga kecil. */
    static LinearLayout needChip(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(solid(c, amberBg(), 99));
        l.setPadding(dp(c, 7), dp(c, 2), dp(c, 8), dp(c, 2));
        l.addView(tri(c, 11));
        TextView t = t(c, "Perlu izin", 10.5f, amberInk(), 700);
        t.setPadding(dp(c, 4), 0, 0, 0);
        l.addView(t);
        return l;
    }

    /** Tombol bulat 42 dp di header (tema, hapus, kembali). */
    static FrameLayout roundBtn(Context c, int iconRes, int tint) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(outline(c, cardFill(), line(), 21));
        f.setClickable(true);
        ImageView i = new ImageView(c);
        i.setImageResource(iconRes);
        i.setColorFilter(tint);
        f.addView(i, new FrameLayout.LayoutParams(dp(c, 21), dp(c, 21), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 42), dp(c, 42)));
        Motion.press(f);
        return f;
    }

    /** Judul halaman tab: kecil di atas (opsional), judul besar, subjudul, dan tombol bulat di kanan (opsional). */
    static LinearLayout header(Context c, CharSequence kicker, CharSequence title, CharSequence sub, View right) {
        LinearLayout h = new LinearLayout(c);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(c, 4), 0, dp(c, 4), 0);
        LinearLayout names = new LinearLayout(c);
        names.setOrientation(LinearLayout.VERTICAL);
        if (kicker != null) names.addView(t(c, kicker, 13, mut(), 500));
        TextView ti = t(c, title, 28, ink(), 700);
        ti.setLetterSpacing(-0.02f);
        ti.setSingleLine(true);
        names.addView(ti);
        if (sub != null) {
            TextView s = t(c, sub, 13, mut(), 400);
            s.setPadding(0, dp(c, 3), 0, 0);
            names.addView(s);
        }
        h.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) h.addView(right);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 16);
        h.setLayoutParams(lp);
        return h;
    }

    /** Header halaman dalam: tombol kembali bulat, judul 24sp, subjudul. */
    static LinearLayout backHeader(final Activity a, CharSequence title, CharSequence sub, View right) {
        LinearLayout h = new LinearLayout(a);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(a, 4), 0, dp(a, 4), 0);
        FrameLayout back = roundBtn(a, R.drawable.dz_back, ink());
        back.setContentDescription("Kembali");
        back.setOnClickListener(v -> a.finish());
        h.addView(back);
        LinearLayout names = new LinearLayout(a);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(a, 12), 0, dp(a, 8), 0);
        TextView ti = t(a, title, 24, ink(), 700);
        ti.setLetterSpacing(-0.02f);
        ti.setSingleLine(true);
        ti.setEllipsize(android.text.TextUtils.TruncateAt.END);
        names.addView(ti);
        if (sub != null) {
            TextView s = t(a, sub, 12.5f, mut(), 400);
            s.setPadding(0, dp(a, 2), 0, 0);
            s.setSingleLine(true);
            names.addView(s);
        }
        h.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) h.addView(right);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(a, 16);
        h.setLayoutParams(lp);
        return h;
    }

    /** Judul kelompok huruf besar kecil ("PERFORMA"). */
    static TextView groupLabel(Context c, String s) {
        TextView v = t(c, s, 11.5f, mut(), 700);
        v.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 22);
        lp.bottomMargin = dp(c, 8);
        lp.setMarginStart(dp(c, 8));
        v.setLayoutParams(lp);
        return v;
    }

    /** Baris judul bagian: judul 16sp di kiri, keterangan kecil di kanan. */
    static LinearLayout sectionRow(Context c, CharSequence title, CharSequence right) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.BOTTOM);
        TextView a = t(c, title, 16, ink(), 700);
        r.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (right != null) r.addView(t(c, right, 13, mut(), 600));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 22);
        lp.bottomMargin = dp(c, 10);
        lp.setMarginStart(dp(c, 6));
        lp.setMarginEnd(dp(c, 6));
        r.setLayoutParams(lp);
        return r;
    }

    /**
     * Banner kuning: segitiga, judul, keterangan, panah. Dipakai untuk izin yang belum diberikan.
     * Ketukan dikerjakan oleh pemanggil lewat setOnClickListener.
     */
    static LinearLayout warnBanner(Context c, CharSequence title, CharSequence text) {
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(outline(c, warnBg(), warnLine(), 18));
        b.setPadding(dp(c, 14), dp(c, 13), dp(c, 12), dp(c, 13));
        b.setClickable(true);
        b.addView(tri(c, 36));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(dp(c, 12), 0, dp(c, 8), 0);
        TextView a = t(c, title, 14, ink(), 700);
        a.setTag("title");
        tx.addView(a);
        TextView s = body(c, text, 12, mut());
        s.setTag("text");
        s.setPadding(0, dp(c, 2), 0, 0);
        tx.addView(s);
        b.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView ch = new ImageView(c);
        ch.setImageResource(R.drawable.dz_chev);
        ch.setColorFilter(mut());
        b.addView(ch, new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 12);
        b.setLayoutParams(lp);
        Motion.press(b);
        return b;
    }

    static void setBanner(View banner, CharSequence title, CharSequence text) {
        View a = banner.findViewWithTag("title");
        View s = banner.findViewWithTag("text");
        if (a instanceof TextView) ((TextView) a).setText(title);
        if (s instanceof TextView) ((TextView) s).setText(text);
    }

    /**
     * Baris standar kartu: penanda di kiri (kotak ikon), judul + keterangan, dan kontrol di kanan (saklar, tombol).
     * Judul dan keterangan diberi tag "title" dan "desc" supaya bisa diubah belakangan.
     */
    static LinearLayout row(Context c, View lead, CharSequence title, CharSequence desc, View trail, float padVDp) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(c, 16), dp(c, padVDp), dp(c, 16), dp(c, padVDp));
        if (lead != null) {
            LinearLayout.LayoutParams ll = lead.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) lead.getLayoutParams()
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ll.setMarginEnd(dp(c, 13));
            r.addView(lead, ll);
        }
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = t(c, title, 15, ink(), 600);
        a.setTag("title");
        tx.addView(a);
        if (desc != null) {
            TextView d = body(c, desc, 12, mut());
            d.setTag("desc");
            d.setPadding(0, dp(c, 2), 0, 0);
            tx.addView(d);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trail != null) {
            LinearLayout.LayoutParams tl = trail.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) trail.getLayoutParams()
                    : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.setMarginStart(dp(c, 10));
            r.addView(trail, tl);
        }
        return r;
    }

    /** Teks judul baris yang dibuat oleh {@link #row}. */
    static TextView rowTitle(View row) {
        View v = row.findViewWithTag("title");
        return v instanceof TextView ? (TextView) v : null;
    }

    /** Teks keterangan baris yang dibuat oleh {@link #row}. */
    static TextView rowDesc(View row) {
        View v = row.findViewWithTag("desc");
        return v instanceof TextView ? (TextView) v : null;
    }

    // ---------------------------------------------------------------- bilah tab

    private static final int[] TAB_ICON = {R.drawable.dz_home, R.drawable.dz_chart, R.drawable.dz_wifi,
            R.drawable.dz_sliders, R.drawable.dz_gear};
    private static final String[] TAB_NAME = {"Beranda", "Catatan", "Jaringan", "Fitur", "Pengaturan"};

    /** Bilah tab bawah: lima menu dengan kapsul biru muda pada menu yang aktif. */
    static View tabBar(final Activity a, final int sel) {
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setBackgroundColor(cardFill());
        View line = new View(a);
        line.setBackgroundColor(line());
        wrap.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(a, 1))));
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(a, 6), dp(a, 8), dp(a, 6), dp(a, 8));
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            boolean on = i == sel;
            int col = on ? PRI : mut();
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setClickable(true);
            FrameLayout pill = new FrameLayout(a);
            if (on) pill.setBackground(solid(a, 0x291E7CF2, 15));
            ImageView ic = new ImageView(a);
            ic.setImageResource(TAB_ICON[i]);
            ic.setColorFilter(col);
            pill.addView(ic, new FrameLayout.LayoutParams(dp(a, 24), dp(a, 24), Gravity.CENTER));
            if (on && Motion.enabled(a)) {
                ic.setScaleX(0.7f);
                ic.setScaleY(0.7f);
                pill.setAlpha(0f);
                pill.setScaleX(0.8f);
                pill.animate().alpha(1f).scaleX(1f).setDuration(260).setInterpolator(Motion.IOS).start();
                ic.animate().scaleX(1f).scaleY(1f).setDuration(420).setStartDelay(40)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
            }
            final ImageView icRef = ic;
            item.setOnTouchListener((v, ev) -> {
                if (!Motion.enabled(a)) return false;
                int act = ev.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_DOWN) {
                    icRef.animate().scaleX(0.82f).scaleY(0.82f).setDuration(90).start();
                } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                    icRef.animate().scaleX(1f).scaleY(1f).setDuration(260)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
                }
                return false;
            });
            item.addView(pill, new LinearLayout.LayoutParams(dp(a, 56), dp(a, 30)));
            TextView t = t(a, TAB_NAME[i], 10.5f, col, 600);
            t.setSingleLine(true);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = dp(a, 3);
            item.addView(t, tl);
            item.setOnClickListener(v -> {
                if (idx != sel) Sfx.play(a, Sfx.TAB);
                Ui.goTab(a, idx);
            });
            bar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        wrap.addView(bar);
        return wrap;
    }

    // ---------------------------------------------------------------- toast

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Pesan singkat di bawah layar. kind: 0 biasa, 1 berhasil (hijau), 2 peringatan (segitiga kuning). */
    static void toast(Activity a, CharSequence msg, int kind) {
        if (a == null || a.isFinishing()) return;
        ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null) return;
        View old = content.findViewWithTag("dz_toast");
        if (old != null) content.removeView(old);
        LinearLayout pill = new LinearLayout(a);
        pill.setTag("dz_toast");
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(solid(a, 0xFF0F1B33, 13));
        pill.setPadding(dp(a, 14), dp(a, 10), dp(a, 16), dp(a, 10));
        pill.setElevation(dp(a, 6));
        if (kind == 2) Sfx.play(a, Sfx.WARN);
        else if (kind == 1) Sfx.play(a, Sfx.OK);
        if (kind == 2) {
            pill.addView(tri(a, 18));
        } else if (kind == 1) {
            ImageView ok = new ImageView(a);
            ok.setImageResource(R.drawable.dz_check);
            ok.setColorFilter(0xFF4ADE80);
            pill.addView(ok, new LinearLayout.LayoutParams(dp(a, 17), dp(a, 17)));
        }
        TextView t = t(a, msg, 13, 0xFFFFFFFF, 600);
        t.setPadding(kind == 0 ? 0 : dp(a, 8), 0, 0, 0);
        t.setMaxWidth(dp(a, 280));
        pill.addView(t);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(a, 96);
        content.addView(pill, lp);
        boolean anim = Motion.enabled(a);
        pill.setAlpha(anim ? 0f : 1f);
        pill.setTranslationY(anim ? dp(a, 16) : 0f);
        if (anim) pill.animate().alpha(1f).translationY(0f).setDuration(380).setInterpolator(Motion.IOS).start();
        final View ref = pill;
        final ViewGroup host = content;
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                if (ref.getParent() == null) return;
                ref.animate().alpha(0f).translationY(dp(ref.getContext(), 10)).setDuration(260)
                        .withEndAction(new Runnable() {
                            @Override public void run() { host.removeView(ref); }
                        }).start();
            }
        }, kind == 2 ? 2800 : 2200);
    }
}
