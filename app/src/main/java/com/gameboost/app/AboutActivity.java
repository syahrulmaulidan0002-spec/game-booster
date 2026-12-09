package com.gameboost.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Halaman Tentang: tanda tangan nama pembuat, ringkasan aplikasi, dan tautan. */
public class AboutActivity extends Activity {

    // Alamat hanya dipakai untuk membuka halaman; sengaja tidak ditampilkan sebagai teks.
    private static final String SITE = "https://mempercantik-hp-ada-di.s-center.workers.dev/#panduan";
    private static final String MAIL = "syahrulmaulidan0001@gmail.com";

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout rootFrame = new FrameLayout(this);
        LinearLayout col = Ui.vbox(this);
        rootFrame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(rootFrame);
        Ui.applyInsets(this, rootFrame);

        col.addView(Ui.header(this, "Tentang", "GameBoost", null));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = Ui.vbox(this);
        body.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 32));
        sv.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        body.addView(signatureCard());

        LinearLayout about = Ui.card(this, 20, 24);
        about.addView(Ui.tv(this, "Tentang aplikasi", 17, Ui.TEXT, true));
        TextView t = Ui.tv(this, "GameBoost membuat HP yang kurang kencang tetap enak dipakai main. "
                + "Aplikasi latar dihentikan, FPS, suhu, dan RAM dipantau lewat panel mengambang di dalam game, "
                + "dan layar bisa direkam tanpa keluar dari game.", 14.5f, Ui.MUTED, false);
        t.setLineSpacing(0, 1.25f);
        about.addView(t, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 8, 0));
        body.addView(about, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, 0));

        LinearLayout links = Ui.vbox(this);
        links.setBackgroundResource(R.drawable.bg_card);
        addLink(links, "Unduhan dan panduan", R.drawable.ic_download, 0xFF0A84FF,
                () -> open(new Intent(Intent.ACTION_VIEW, Uri.parse(SITE))));
        addLink(links, "Kirim saran lewat Gmail", R.drawable.ic_mail, 0xFFFF453A, () -> {
            Intent in = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + MAIL))
                    .putExtra(Intent.EXTRA_SUBJECT, "Saran untuk GameBoost");
            open(in);
        });
        body.addView(links, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, 0));

        TextView foot = Ui.tv(this, "2026 Syahrul Maulidan", 12, Ui.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        body.addView(foot, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 22, 0));

        Motion.pressAll(col);
    }

    /** Kartu nama: gradasi warna, muncul perlahan seperti tanda tangan. */
    private View signatureCard() {
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout card = Ui.card(this, 24, 28);

        TextView by = Ui.tv(this, "DIBUAT OLEH", 10.5f, Ui.MUTED, true);
        by.setLetterSpacing(0.32f);
        card.addView(by);

        final TextView name = Ui.tv(this, "Syahrul Maulidan", 44, Ui.TEXT, false);
        name.setTypeface(Typeface.create("serif", Typeface.ITALIC));
        name.setIncludeFontPadding(false);
        name.setPadding(0, Math.round(6 * dp), Math.round(6 * dp), Math.round(6 * dp));
        card.addView(name, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 6, 0));
        name.post(() -> {
            float w = Math.max(1f, name.getPaint().measureText(name.getText().toString()));
            name.getPaint().setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0xFF64D2FF, 0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F}, null, Shader.TileMode.CLAMP));
            name.invalidate();
        });

        final View line = new View(this);
        line.setBackground(Ui.gradient(this, 0xFF0A84FF, 0xFFFF375F, 2));
        card.addView(line, Ui.lpMargin(this, Math.round(72 * dp), Math.round(3 * dp), 10, 0));

        TextView role = Ui.tv(this, "Pengembang Android di balik GameBoost dan Control Center. "
                + "Dirancang, ditulis, dan dirilis sendiri.", 14.5f, Ui.MUTED, false);
        role.setLineSpacing(0, 1.25f);
        card.addView(role, Ui.lpMargin(this, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 14, 0));

        LinearLayout chips = Ui.hbox(this);
        chips.addView(chip("Versi " + versionName()));
        chips.addView(chip("Gratis"), Ui.lpMarginW(this, 8));
        chips.addView(chip("Tanpa iklan"), Ui.lpMarginW(this, 8));
        card.addView(chips, Ui.lpMargin(this, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, 0));

        // masuk: nama naik sambil muncul, garis memanjang
        name.setAlpha(0f);
        name.setTranslationY(10 * dp);
        name.animate().alpha(1f).translationY(0f).setStartDelay(150).setDuration(900).start();
        line.setPivotX(0f);
        line.setScaleX(0f);
        line.animate().scaleX(1f).setStartDelay(700).setDuration(700).start();
        return card;
    }

    private View chip(String text) {
        TextView c = Ui.tv(this, text, 12.5f, Ui.TEXT, true);
        c.setBackground(Ui.fill(this, Ui.ov(0x1F), 99));
        int h = Ui.dp(this, 12), v = Ui.dp(this, 6);
        c.setPadding(h, v, h, v);
        return c;
    }

    private String versionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void addLink(LinearLayout parent, String title, int icon, int tint, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.row_perm, parent, false);
        row.findViewById(R.id.permDivider).setVisibility(parent.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.permTile).setBackgroundTintList(ColorStateList.valueOf(tint));
        ((ImageView) row.findViewById(R.id.permIcon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.permTitle)).setText(title);
        TextView st = row.findViewById(R.id.permStatus);
        st.setText("Buka");
        st.setTextColor(0xFF0A84FF);
        row.findViewById(R.id.permRow).setOnClickListener(v -> action.run());
        parent.addView(row);
    }

    private void open(Intent in) {
        try {
            startActivity(in);
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membukanya", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }
}
