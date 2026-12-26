package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Halaman dalam Tentang: ikon dan versi, deskripsi, tautan unduhan/panduan, kirim saran, dan nama pembuat. */
public class AboutActivity extends Activity {

    // Alamat hanya dipakai untuk membuka halaman; sengaja tidak ditampilkan sebagai teks.
    private static final String SITE = "https://mempercantik-hp-ada-di.s-center.workers.dev/#panduan";
    private static final String MAIL = "syahrulmaulidan0001@gmail.com";

    private boolean createdDark;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        createdDark = Tone.dark;
        Dz.Page pg = Dz.page(this, -1);
        build(pg.content);
        pg.root.addView(SetelanKit.tabBarSet(this));
        setContentView(pg.root);
        Motion.stagger(pg.content, 0);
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

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void build(LinearLayout c) {
        c.addView(Dz.backHeader(this, "Tentang", "GameBoost", null));

        // ikon, nama, versi
        LinearLayout logo = new LinearLayout(this);
        logo.setOrientation(LinearLayout.VERTICAL);
        logo.setGravity(Gravity.CENTER_HORIZONTAL);
        logo.setPadding(0, dp(22), 0, dp(8));
        logo.addView(new SetelanKit.AppIcon(this), new LinearLayout.LayoutParams(dp(84), dp(84)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView nm = Dz.t(this, "GameBoost", 21, Dz.ink(), 700);
        nm.setGravity(Gravity.CENTER);
        names.addView(nm);
        String ver = SetelanKit.versionName(this);
        if (!ver.isEmpty()) {
            TextView vv = Dz.t(this, "Versi " + ver, 13, Dz.mut(), 400);
            vv.setGravity(Gravity.CENTER);
            vv.setPadding(0, dp(3), 0, 0);
            names.addView(vv);
        }
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nl.topMargin = dp(12);
        logo.addView(names, nl);
        c.addView(logo, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // deskripsi
        LinearLayout about = SetelanKit.plainCard(this);
        about.setPadding(dp(16), dp(16), dp(16), dp(16));
        about.addView(Dz.t(this, "Tentang aplikasi", 16.5f, Dz.ink(), 700));
        TextView p = Dz.t(this, "GameBoost membuat HP yang kurang kencang tetap enak dipakai main. "
                + "Aplikasi lain dibekukan, notifikasi ditahan, internet latar diputus, "
                + "dan layar bisa direkam tanpa keluar dari game.", 14, Dz.mut(), 400);
        p.setLineSpacing(0f, 1.38f);
        about.addView(p, Dz.mw(this, 8));
        c.addView(about, Dz.mw(this, 0));

        // tautan
        LinearLayout links = SetelanKit.card(this);
        linkRow(links, R.drawable.dz_download, Dz.PRI, "Unduhan dan panduan", new Runnable() {
            @Override public void run() {
                open(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE)));
            }
        });
        linkRow(links, R.drawable.dz_mail, Dz.BAD, "Kirim saran lewat Gmail", new Runnable() {
            @Override public void run() {
                open(new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + MAIL))
                        .putExtra(Intent.EXTRA_SUBJECT, "Saran untuk GameBoost"));
            }
        });
        c.addView(links, Dz.mw(this, 12));

        // pengembang
        LinearLayout dev = SetelanKit.plainCard(this);
        dev.setPadding(dp(16), dp(14), dp(16), dp(14));
        dev.addView(Dz.t(this, "Pengembang", 12.5f, Dz.mut(), 600));
        dev.addView(Dz.t(this, "Syahrul Maulidan", 16.5f, Dz.ink(), 700), Dz.mw(this, 4));
        dev.addView(Dz.t(this, "Tim sLan", 13.5f, Dz.mut(), 400), Dz.mw(this, 2));
        c.addView(dev, Dz.mw(this, 12));

        TextView foot = Dz.t(this, "Dibuat oleh Syahrul Maulidan \u00b7 sLan\n2026", 11.5f, Dz.mut(), 400);
        foot.setGravity(Gravity.CENTER);
        foot.setLineSpacing(0f, 1.3f);
        c.addView(foot, Dz.mw(this, 26));
    }

    private void linkRow(LinearLayout card, int icon, int color, String title, final Runnable go) {
        FrameLayout tile = Dz.iconTile(this, icon, color, true, 38, 11);
        LinearLayout row = SetelanKit.row(this, tile, title, null, SetelanKit.chev(this));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { go.run(); }
        });
        SetelanKit.press(row);
        SetelanKit.add(card, row);
    }

    private void open(Intent in) {
        try {
            startActivity(in);
        } catch (Exception e) {
            Dz.toast(this, "Tidak ada aplikasi untuk membukanya", 2);
        }
    }
}
