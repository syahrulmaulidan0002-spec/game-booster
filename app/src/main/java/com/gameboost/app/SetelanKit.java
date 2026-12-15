package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pembantu tampilan untuk halaman Pengaturan, Tentang, dan Panduan Shizuku (baris daftar, kapsul tombol, ikon aplikasi). */
final class SetelanKit {

    private SetelanKit() {}

    /** Kartu pembungkus daftar baris: sudut 18 dan isi dipotong mengikuti sudut. */
    static LinearLayout card(Context c) {
        LinearLayout l = Dz.cardBox(c);
        l.setClipToOutline(true);
        return l;
    }

    /** Kartu dengan isi bebas (padding sendiri) tanpa memotong isi. */
    static LinearLayout plainCard(Context c) {
        return Dz.cardBox(c);
    }

    /** Efek tekan halus 0,97 untuk baris di dalam kartu; tidak menghalangi klik. */
    static void press(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, MotionEvent e) {
                if (!Motion.enabled(view.getContext())) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.animate().scaleX(0.97f).scaleY(0.97f).setStartDelay(0).setDuration(90)
                                .setInterpolator(Motion.IOS).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(240)
                                .setInterpolator(Motion.IOS).start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    /** Tambahkan satu baris ke kartu, dengan garis pemisah (mulai 62 dp dari kiri) bila bukan yang pertama. */
    static void add(LinearLayout card, View row) {
        Context c = card.getContext();
        if (card.getChildCount() > 0) card.addView(Dz.divider(c, 62), Dz.dividerLp(c, 62));
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /**
     * Baris daftar: penanda kiri (boleh null), judul 14,5 tebal 600, keterangan 12 (boleh null),
     * dan kontrol kanan (boleh null). Padding 12 x 14 dp, jarak 12 dp seperti prototipe.
     */
    static LinearLayout row(Context c, View lead, CharSequence title, CharSequence desc, View trail) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Dz.dp(c, 14), Dz.dp(c, 12), Dz.dp(c, 14), Dz.dp(c, 12));
        if (lead != null) {
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(Dz.dp(c, 38), Dz.dp(c, 38));
            ll.setMarginEnd(Dz.dp(c, 12));
            ll.gravity = Gravity.CENTER_VERTICAL;
            r.addView(lead, ll);
        }
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        TextView a = Dz.t(c, title, 14.5f, Dz.ink(), 600);
        a.setTag("title");
        tx.addView(a);
        if (desc != null) {
            TextView d = Dz.t(c, desc, 12f, Dz.mut(), 400);
            d.setLineSpacing(0f, 1.3f);
            d.setTag("desc");
            d.setPadding(0, Dz.dp(c, 2), 0, 0);
            tx.addView(d);
        }
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (trail != null) {
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.setMarginStart(Dz.dp(c, 12));
            r.addView(trail, tl);
        }
        return r;
    }

    /** Tanda panah ke kanan untuk baris yang membuka halaman lain. */
    static ImageView chev(Context c) {
        ImageView i = new ImageView(c);
        i.setImageResource(R.drawable.dz_chev);
        i.setColorFilter(Dz.mut());
        i.setLayoutParams(new LinearLayout.LayoutParams(Dz.dp(c, 17), Dz.dp(c, 17)));
        return i;
    }

    /** Kapsul tombol 32 dp: biru (utama) atau biru muda (ghost). */
    static TextView pill(Context c, CharSequence text, boolean ghost) {
        TextView v = Dz.t(c, text, 12.5f, ghost ? Dz.chipInk() : 0xFFFFFFFF, 700);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setBackground(Dz.solid(c, ghost ? Dz.chip() : Dz.PRI, 99));
        v.setPadding(Dz.dp(c, 14), 0, Dz.dp(c, 14), 0);
        v.setMinHeight(Dz.dp(c, 32));
        v.setClickable(true);
        Motion.press(v);
        return v;
    }

    /** Kapsul hijau "Aktif" dengan centang. */
    static LinearLayout okPill(Context c, CharSequence text) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBackground(Dz.solid(c, Dz.okBg(), 99));
        l.setPadding(Dz.dp(c, 8), 0, Dz.dp(c, 11), 0);
        l.setMinimumHeight(Dz.dp(c, 32));
        ImageView ck = new ImageView(c);
        ck.setImageResource(R.drawable.dz_check);
        ck.setColorFilter(Dz.OK);
        l.addView(ck, new LinearLayout.LayoutParams(Dz.dp(c, 15), Dz.dp(c, 15)));
        TextView t = Dz.t(c, text, 12.5f, Dz.OK, 700);
        t.setPadding(Dz.dp(c, 5), 0, 0, 0);
        l.addView(t);
        return l;
    }

    /** Kotak hijau berisi centang (penanda "beres" 38 dp). */
    static FrameLayout okTile(Context c) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Dz.solid(c, Dz.okBg(), 11));
        ImageView i = new ImageView(c);
        i.setImageResource(R.drawable.dz_check);
        i.setColorFilter(Dz.OK);
        f.addView(i, new FrameLayout.LayoutParams(Dz.dp(c, 20), Dz.dp(c, 20), Gravity.CENTER));
        return f;
    }

    /**
     * Kartu ringkasan (segitiga kuning atau centang hijau, judul tebal, keterangan). Isi lama diganti.
     * leadSizeDp: 38 dp seperti prototipe.
     */
    static void fillSummary(LinearLayout card, boolean ok, CharSequence title, CharSequence sub) {
        Context c = card.getContext();
        card.removeAllViews();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Dz.dp(c, 16), Dz.dp(c, 14), Dz.dp(c, 16), Dz.dp(c, 14));
        View lead = ok ? okTile(c) : Dz.tri(c, 38);
        card.addView(lead, new LinearLayout.LayoutParams(Dz.dp(c, 38), Dz.dp(c, 38)));
        LinearLayout tx = new LinearLayout(c);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Dz.dp(c, 12), 0, 0, 0);
        tx.addView(Dz.t(c, title, 15f, Dz.ink(), 700));
        TextView s = Dz.t(c, sub, 12.5f, Dz.mut(), 400);
        s.setPadding(0, Dz.dp(c, 2), 0, 0);
        tx.addView(s);
        card.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
    }

    /**
     * Bilah tab bawah untuk halaman dalam yang dibuka dari tab Pengaturan: Pengaturan menyala,
     * ketukan padanya menutup halaman dalam (kembali ke Pengaturan yang ada di bawah).
     */
    static View tabBarSet(final Activity a) {
        View tb = Dz.tabBar(a, Ui.TAB_SET);
        if (tb instanceof ViewGroup) {
            ViewGroup w = (ViewGroup) tb;
            if (w.getChildCount() > 1 && w.getChildAt(1) instanceof ViewGroup) {
                ViewGroup bar = (ViewGroup) w.getChildAt(1);
                if (bar.getChildCount() > Ui.TAB_SET) {
                    bar.getChildAt(Ui.TAB_SET).setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { a.finish(); }
                    });
                }
            }
        }
        return tb;
    }

    static String versionName(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    // ---------------------------------------------------------------- ikon aplikasi

    /** Ikon aplikasi 84 dp: kotak biru bersudut 23 dengan petir putih (sama dengan prototipe). */
    static final class AppIcon extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bolt = new Path();
        private final float d;

        AppIcon(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            fg.setColor(0xFFFFFFFF);
            fg.setStyle(Paint.Style.FILL);
            bolt.moveTo(26f, 4f);
            bolt.lineTo(4f, 38f);
            bolt.lineTo(17f, 38f);
            bolt.lineTo(11f, 66f);
            bolt.lineTo(34f, 28f);
            bolt.lineTo(20f, 28f);
            bolt.close();
            setElevation(14f * d);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 23f * d);
                }
            });
            if (Build.VERSION.SDK_INT >= 28) {
                setOutlineSpotShadowColor(0xFF1A5FCB);
                setOutlineAmbientShadowColor(0x661A5FCB);
            }
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(Math.round(84f * d), Math.round(84f * d));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            bg.setShader(new LinearGradient(0, 0, 0, h, 0xFF2F8BF7, 0xFF1A5FCB, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawRoundRect(0, 0, w, h, 23f * d, 23f * d, bg);
            // kotak petir 34 x 44 dp berisi gambar 38 x 70 (skala "meet"), di tengah
            float s = Math.min(34f * d / 38f, 44f * d / 70f);
            c.save();
            c.translate((w - 38f * s) / 2f, (h - 70f * s) / 2f);
            c.scale(s, s);
            c.drawPath(bolt, fg);
            c.restore();
        }
    }
}
