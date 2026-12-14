package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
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
import java.util.Locale;

/**
 * Tab Fitur: simulasi layar HP yang bereaksi saat fitur dinyalakan, tiga paket (Hemat, Seimbang, Maksimal),
 * dan daftar saklar yang tersambung ke setelan nyata. Fitur yang dipilih tetapi izinnya belum ada diberi label
 * kuning "Perlu izin"; mengetuk saklarnya meminta izin dulu.
 */
public class FiturActivity extends Activity {

    /** Satu fitur di daftar (urutan sama dengan prototipe dan kartu Fitur di Beranda). */
    private static final class F {
        final String key, group, title, desc, tip;
        final int icon, color;
        final boolean slider;

        F(String key, String group, String title, String desc, int icon, int color, String tip, boolean slider) {
            this.key = key;
            this.group = group;
            this.title = title;
            this.desc = desc;
            this.icon = icon;
            this.color = color;
            this.tip = tip;
            this.slider = slider;
        }
    }

    private static final F[] FEAT = {
            new F("freeze", "PERFORMA", "Bekukan aplikasi latar", "Aplikasi lain dijeda, bukan ditutup. Cepat kembali.",
                    R.drawable.dz_snow, 0xFF1E7CF2, "Aplikasi latar dibekukan", false),
            new F("netfocus", "PERFORMA", "Putus internet latar", "Hanya game yang memakai internet, ping lebih stabil.",
                    R.drawable.dz_wifi, 0xFF12A15F, "Ping jadi stabil", false),
            new F("perf", "PERFORMA", "Refresh rate maksimal", "Layar berjalan di kecepatan tertinggi HP.",
                    R.drawable.dz_gauge, 0xFF7C5CFF, "Layar naik ke kecepatan tertinggi", false),
            new F("downscale", "PERFORMA", "Turunkan resolusi 20%", "Gambar sedikit lebih kasar, HP lebih ringan.",
                    R.drawable.dz_cpu, 0xFFE58A00, "Resolusi turun ke 80%", false),
            new F("dnd", "FOKUS", "Hening (Jangan Ganggu)", "Telepon dan pesan tidak mengganggu.",
                    R.drawable.dz_moon, 0xFF5E5CE6, "Mode hening menyala", false),
            new F("notif", "FOKUS", "Tahan notifikasi", "Notifikasi ditahan dan dicatat di Catatan.",
                    R.drawable.dz_bell, 0xFFE5484D, "Notifikasi ditahan", false),
            new F("overlay", "TAMPILAN", "Panel mengambang", "CPU, GPU, dan FPS tampil di atas game.",
                    R.drawable.dz_panel, 0xFF1E7CF2, "Panel tampil di game", false),
            new F("panel_left", "TAMPILAN", "Panel di sisi kiri", "Pindahkan panel ke kiri layar.",
                    R.drawable.dz_left, 0xFF0A9CC4, "Panel pindah ke kiri", false),
            new F("vivid", "TAMPILAN", "Warna lebih pekat", "Warna game lebih hidup. Atur kekuatannya.",
                    R.drawable.dz_palette, 0xFFD946A8, "Warna jadi lebih hidup", true),
            new F("auto", "OTOMATIS", "Nyala otomatis", "Mode game aktif sendiri saat game dibuka.",
                    R.drawable.dz_bolt, 0xFF1E7CF2, "Aktif otomatis saat game dibuka", false),
            new F("anim", "OTOMATIS", "Animasi masuk", "Layar persiapan tampil sebelum main.",
                    R.drawable.dz_play, 0xFF12A15F, "Animasi masuk menyala", false)
    };

    /** Paket: urutan sama dengan FEAT. */
    private static final boolean[][] PRE = {
            {true, false, false, true, true, true, false, false, false, true, false},
            {true, true, false, false, true, true, true, false, false, true, true},
            {true, true, true, false, true, true, true, false, true, true, true}};
    private static final String[] PRE_NAME = {"Hemat", "Seimbang", "Maksimal"};
    private static final String[] PRE_NOTE = {"Hemat: ringan dan irit baterai.",
            "Seimbang: cukup kencang, tetap nyaman.", "Maksimal: tenaga penuh untuk game berat."};

    private static final String K_VIVID_PCT = "fit_vivid_pct";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private boolean createdDark;
    private boolean firstRender = true;
    private int loadToken;

    private Dz.Page pg;
    private LinearLayout banner;
    private FiturStageView stage;
    private LinearLayout appsBox;
    private TextView cPing, cHz, cRes, cRam;
    private TextView tip;
    private FiturWidgets.PresetBar presets;
    private TextView presetNote;
    private TextView timeSub;
    private final List<FiturWidgets.AppRow> appRows = new ArrayList<>();
    private final Row[] rows = new Row[FEAT.length];
    private FiturData data;

    private int baseHz = 60, maxHz = 60;

    /** Tampilan satu baris fitur. */
    private static final class Row {
        LinearLayout row;
        LinearLayout tx;
        FrameLayout tile;
        DzSwitch sw;
        View sliderRow;
        SeekBar seek;
        View needChip;
    }

    // ---------------------------------------------------------------- siklus hidup

    @Override
    protected void attachBaseContext(Context b) {
        super.attachBaseContext(Tone.wrap(b));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        prefs = Prefs.get(this);
        createdDark = Tone.dark;
        readHz();
        pg = Dz.page(this, Ui.TAB_FIT);
        build(pg.content);
        setContentView(pg.root);
        renderAll(false);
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
        renderAll(!firstRender);
        firstRender = false;
        loadData();
        stage.start();
    }

    @Override
    protected void onPause() {
        stage.stop();
        ui.removeCallbacks(hideTip);
        loadToken++;
        super.onPause();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    // ---------------------------------------------------------------- data nyata

    private void readHz() {
        try {
            Display dsp = getWindowManager().getDefaultDisplay();
            float cur = dsp.getRefreshRate();
            float max = cur;
            Display.Mode[] modes = dsp.getSupportedModes();
            if (modes != null) {
                for (Display.Mode m : modes) max = Math.max(max, m.getRefreshRate());
            }
            baseHz = Math.max(30, Math.round(cur));
            maxHz = Math.max(baseHz, Math.round(max));
        } catch (Exception e) {
            baseHz = 60;
            maxHz = 60;
        }
    }

    private void loadData() {
        final int token = ++loadToken;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final FiturData d = FiturData.load(app);
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (token != loadToken || isFinishing() || isDestroyed()) return;
                        data = d;
                        buildApps();
                        renderStage(false);
                    }
                });
            }
        }).start();
    }

    // ---------------------------------------------------------------- setelan nyata

    private int sat() {
        return prefs.getInt(GameBooster.PREF_SAT, 100);
    }

    /** Fitur dipilih pengguna (belum tentu berlaku: izin bisa belum ada). */
    private boolean isSel(String key) {
        if ("vivid".equals(key)) return sat() > 100;
        return Prefs.flag(this, key);
    }

    /** Fitur dipilih dan izinnya ada: efeknya nyata. */
    private boolean isEff(String key) {
        if (!isSel(key)) return false;
        String need = PermKit.need(key);
        return need == null || PermKit.has(this, need);
    }

    private int vividPct() {
        int s = sat();
        if (s > 100) return Math.max(1, Math.min(100, Math.round((s - 100) / 0.4f)));
        return Math.max(1, Math.min(100, prefs.getInt(K_VIVID_PCT, 40)));
    }

    private static int satFor(int pct) {
        return 100 + Math.max(1, Math.round(pct * 0.4f));
    }

    private void setSel(String key, boolean on) {
        if ("vivid".equals(key)) {
            boolean was = sat() > 100;
            if (on) {
                prefs.edit().putInt(GameBooster.PREF_SAT, satFor(vividPct())).apply();
            } else {
                prefs.edit().putInt(GameBooster.PREF_SAT, 100).apply();
                if (was && ShizukuHelper.ready()) {
                    final Context app = getApplicationContext();
                    new Thread(new Runnable() {
                        @Override public void run() {
                            GameBooster.resetSaturation(app);
                        }
                    }).start();
                }
            }
            return;
        }
        if (Prefs.flag(this, key) == on && prefs.contains(key)) return;
        prefs.edit().putBoolean(key, on).apply();
        if ("auto".equals(key)) GameService.syncWatch(this);
    }

    // ---------------------------------------------------------------- membangun tampilan

    private int dp(float v) {
        return Dz.dp(this, v);
    }

    private void build(LinearLayout c) {
        c.addView(Dz.header(this, null, "Fitur", "Lihat efeknya, lalu nyalakan", null));

        banner = Dz.warnBanner(this, "", "");
        banner.setVisibility(View.GONE);
        banner.setOnClickListener(v -> Ui.goTab(this, Ui.TAB_SET));
        c.addView(banner);

        c.addView(buildStageCard(), Dz.mw(this, 4));

        presets = new FiturWidgets.PresetBar(this, PRE_NAME, idx -> applyPreset(idx));
        c.addView(presets, Dz.mw(this, 14));

        presetNote = Dz.t(this, "Pilih paket, atau atur sendiri di bawah.", 11.5f, Dz.mut(), 400);
        presetNote.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nl = Dz.mw(this, 4);
        nl.bottomMargin = dp(2);
        c.addView(presetNote, nl);

        String g = "";
        LinearLayout box = null;
        for (int i = 0; i < FEAT.length; i++) {
            final F f = FEAT[i];
            if (!f.group.equals(g)) {
                g = f.group;
                c.addView(Dz.groupLabel(this, g));
                box = Dz.cardBox(this);
                box.setPadding(0, dp(2), 0, dp(2));
                c.addView(box, Dz.mw(this, 0));
            }
            if (box.getChildCount() > 0) box.addView(new DividerView(this), Dz.dividerLp(this, 68));
            rows[i] = buildRow(f);
            box.addView(rows[i].row);
            if (f.slider) {
                rows[i].sliderRow = buildSlider(rows[i]);
                box.addView(rows[i].sliderRow);
            }
        }

        c.addView(Dz.groupLabel(this, "PENGINGAT"));
        LinearLayout tbox = Dz.cardBox(this);
        FrameLayout tile = Dz.iconTile(this, R.drawable.dz_timer, Dz.WARN, true, 38, 11);
        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.dz_chev);
        chev.setColorFilter(Dz.mut());
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout trow = Dz.row(this, tile, "Peringatan waktu", "", chev, 14);
        timeSub = Dz.rowDesc(trow);
        trow.setClickable(true);
        trow.setOnClickListener(v -> {
            startActivity(new Intent(this, WaktuActivity.class));
            overridePendingTransition(R.anim.push_in, R.anim.push_back);
        });
        Motion.press(trow);
        tbox.addView(trow);
        c.addView(tbox);
    }

    /** Garis pemisah tipis. */
    private static final class DividerView extends View {
        DividerView(Context c) {
            super(c);
            setBackgroundColor(Dz.line());
        }
    }

    private View buildStageCard() {
        FiturWidgets.StageCard card = new FiturWidgets.StageCard(this);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        stage = new FiturStageView(this);
        row.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        TextView h4 = Dz.t(this, "DI LATAR BELAKANG", 11, Dz.mut(), 800);
        h4.setLetterSpacing(0.08f);
        side.addView(h4);
        appsBox = new LinearLayout(this);
        appsBox.setOrientation(LinearLayout.VERTICAL);
        side.addView(appsBox, Dz.mw(this, 7));

        FiturWidgets.Flow chips = new FiturWidgets.Flow(this, 5);
        cPing = FiturWidgets.chip(this, "Ping");
        cHz = FiturWidgets.chip(this, "Hz");
        cRes = FiturWidgets.chip(this, "Resolusi 100%");
        cRam = FiturWidgets.chip(this, "RAM");
        cRam.setVisibility(View.GONE);
        chips.addView(cPing);
        chips.addView(cHz);
        chips.addView(cRes);
        chips.addView(cRam);
        side.addView(chips, Dz.mw(this, 9));

        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sl.setMarginStart(dp(10));
        row.addView(side, sl);
        card.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        tip = Dz.t(this, "", 12, 0xFFFFFFFF, 700);
        tip.setBackground(Dz.solid(this, 0xFF0A4FC4, 99));
        tip.setPadding(dp(14), dp(8), dp(14), dp(8));
        tip.setElevation(dp(5));
        tip.setSingleLine(true);
        tip.setAlpha(0f);
        tip.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tl.bottomMargin = dp(10);
        card.addView(tip, tl);
        return card;
    }

    private Row buildRow(final F f) {
        final Row r = new Row();
        r.tile = Dz.iconTile(this, f.icon, f.color, false, 38, 11);
        r.sw = new DzSwitch(this);
        r.sw.setContentDescription(f.title);
        r.row = Dz.row(this, r.tile, f.title, f.desc, r.sw, 12);
        r.tx = (LinearLayout) Dz.rowTitle(r.row).getParent();
        r.sw.setOnClickListener(v -> toggle(f));
        r.row.setClickable(true);
        r.row.setOnClickListener(v -> toggle(f));
        return r;
    }

    private View buildSlider(final Row r) {
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(61), 0, dp(8), dp(14));
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        ColorStateList pri = ColorStateList.valueOf(Dz.PRI);
        sb.setProgressTintList(pri);
        sb.setThumbTintList(pri);
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(Dz.track()));
        sb.setPadding(dp(8), 0, dp(8), 0);
        sb.setProgress(vividPct());
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                int pct = Math.max(1, p);
                prefs.edit().putInt(K_VIVID_PCT, pct).apply();
                if (sat() > 100) prefs.edit().putInt(GameBooster.PREF_SAT, satFor(pct)).apply();
                renderStage(false);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        r.seek = sb;
        box.addView(sb, new LinearLayout.LayoutParams(0, dp(24), 1f));
        box.setVisibility(View.GONE);
        return box;
    }

    private void buildApps() {
        appsBox.removeAllViews();
        appRows.clear();
        if (data == null || data.apps.isEmpty()) {
            TextView t = Dz.body(this, "Tidak ada aplikasi lain yang perlu dibekukan.", 11.5f, Dz.mut());
            appsBox.addView(t);
            return;
        }
        boolean fz = isEff("freeze");
        for (int i = 0; i < data.apps.size(); i++) {
            FiturData.App a = data.apps.get(i);
            FiturWidgets.AppRow ar = new FiturWidgets.AppRow(this, a.label, a.icon);
            ar.setFrozen(fz, false);
            appRows.add(ar);
            appsBox.addView(ar, Dz.mw(this, i == 0 ? 0 : 5));
        }
    }

    // ---------------------------------------------------------------- aksi

    private void toggle(final F f) {
        if (isEff(f.key)) {
            setSel(f.key, false);
            commit(f);
            return;
        }
        String need = PermKit.need(f.key);
        if (need != null && !PermKit.has(this, need)) {
            PermKit.ask(this, need, granted -> {
                if (granted) {
                    setSel(f.key, true);
                    commit(f);
                } else {
                    renderAll(false);
                }
            });
            return;
        }
        setSel(f.key, true);
        commit(f);
    }

    private int indexOf(F f) {
        for (int i = 0; i < FEAT.length; i++) if (FEAT[i] == f) return i;
        return 0;
    }

    private void commit(F f) {
        boolean on = isEff(f.key);
        renderAll(true);
        Row r = rows[indexOf(f)];
        if (r != null && r.tile != null && Motion.enabled(this)) {
            r.tile.setScaleX(0.8f);
            r.tile.setScaleY(0.8f);
            r.tile.setRotation(-8f);
            r.tile.animate().scaleX(1f).scaleY(1f).rotation(0f).setStartDelay(0).setDuration(500)
                    .setInterpolator(Motion.SPRING).start();
        }
        showTip(on ? f.tip : f.title + ": mati");
    }

    private void applyPreset(int idx) {
        boolean[] p = PRE[idx];
        for (int i = 0; i < FEAT.length; i++) setSel(FEAT[i].key, p[i]);
        renderAll(true);
        showTip("Paket " + PRE_NAME[idx] + " dipasang");
    }

    private final Runnable hideTip = new Runnable() {
        @Override public void run() {
            if (tip == null) return;
            if (Motion.enabled(FiturActivity.this)) {
                tip.animate().alpha(0f).translationY(dp(16)).scaleX(0.9f).scaleY(0.9f).setStartDelay(0)
                        .setDuration(400).setInterpolator(Motion.IOS).start();
            } else {
                tip.setAlpha(0f);
            }
        }
    };

    private void showTip(String s) {
        tip.setText(s);
        tip.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideTip);
        if (Motion.enabled(this)) {
            tip.animate().cancel();
            tip.setAlpha(0f);
            tip.setTranslationY(dp(16));
            tip.setScaleX(0.9f);
            tip.setScaleY(0.9f);
            tip.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(500)
                    .setInterpolator(Motion.IOS).start();
        } else {
            tip.setAlpha(1f);
        }
        ui.postDelayed(hideTip, 1700);
    }

    // ---------------------------------------------------------------- menyegarkan tampilan

    private void renderAll(boolean animate) {
        for (int i = 0; i < FEAT.length; i++) renderRow(i, animate);
        renderStage(animate);
        renderPresets(animate);
        renderBanner();
        if (timeSub != null) {
            timeSub.setText(WaktuPrefs.on(this) ? "Aktif · batas " + WaktuPrefs.lim(this) + " menit" : "Mati");
        }
    }

    private void renderRow(int i, boolean animate) {
        F f = FEAT[i];
        Row r = rows[i];
        if (r == null) return;
        boolean sel = isSel(f.key);
        boolean eff = isEff(f.key);
        r.sw.setChecked(eff, animate);
        Dz.styleTile(r.tile, f.color, eff, 11);
        boolean miss = sel && !eff;
        if (miss && r.needChip == null) {
            LinearLayout chip = Dz.needChip(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(4);
            lp.bottomMargin = dp(1);
            r.tx.addView(chip, 1, lp);
            r.needChip = chip;
        } else if (!miss && r.needChip != null) {
            r.tx.removeView(r.needChip);
            r.needChip = null;
        }
        if (r.sliderRow != null) {
            boolean show = eff;
            if (r.seek != null && r.seek.getProgress() != vividPct() && !r.seek.isPressed()) {
                r.seek.setProgress(vividPct());
            }
            if (show && r.sliderRow.getVisibility() != View.VISIBLE) {
                r.sliderRow.setVisibility(View.VISIBLE);
                if (animate) Motion.rise(r.sliderRow, 0);
            } else if (!show && r.sliderRow.getVisibility() == View.VISIBLE) {
                r.sliderRow.setVisibility(View.GONE);
            }
        }
    }

    private static String gb(long mb) {
        return String.format(Locale.US, "%.1f", mb / 1024.0).replace('.', ',');
    }

    private void renderStage(boolean animate) {
        if (stage == null) return;
        boolean fz = isEff("freeze"), net = isEff("netfocus"), hz = isEff("perf"), rs = isEff("downscale");
        boolean dn = isEff("dnd"), cl = isEff("notif"), pn = isEff("overlay"), lf = isEff("panel_left");
        boolean vv = isEff("vivid");
        stage.setBases(data != null && data.cpuAvg > 0 ? data.cpuAvg : 38,
                data != null && data.gpuAvg > 0 ? data.gpuAvg : 50);
        stage.setFps(hz ? maxHz : baseHz);
        stage.setFlags(pn, lf, dn, dn || cl, fz, rs ? 0.8f : 1f, vv, vividPct() / 100f, animate);

        for (int i = 0; i < appRows.size(); i++) appRows.get(i).setFrozen(fz, animate);

        int ping = data == null ? -1 : data.pingAvg;
        if (ping > 0) {
            FiturWidgets.setChip(cPing, net ? "Ping ~" + Math.round(ping * 0.75f) + " ms" : "Ping " + ping + " ms", net);
        } else {
            FiturWidgets.setChip(cPing, net ? "Ping stabil" : "Ping biasa", net);
        }
        FiturWidgets.setChip(cHz, (hz ? maxHz : baseHz) + " Hz", hz);
        FiturWidgets.setChip(cRes, rs ? "Resolusi 80%" : "Resolusi 100%", rs);
        if (data != null && data.ramMbAvg > 0) {
            cRam.setVisibility(View.VISIBLE);
            FiturWidgets.setChip(cRam, fz ? "RAM ~+" + (data.ramMbAvg >= 1024 ? gb(data.ramMbAvg) + " GB"
                    : data.ramMbAvg + " MB") : "RAM +0", fz);
        } else {
            cRam.setVisibility(View.GONE);
        }
    }

    private void renderPresets(boolean animate) {
        int match = -1;
        for (int k = 0; k < PRE.length; k++) {
            boolean ok = true;
            for (int i = 0; i < FEAT.length; i++) {
                if (isSel(FEAT[i].key) != PRE[k][i]) {
                    ok = false;
                    break;
                }
            }
            if (ok) match = k;
        }
        presets.select(match, animate);
        presetNote.setText(match >= 0 ? PRE_NOTE[match] : "Kustom: kamu atur sendiri.");
    }

    private void renderBanner() {
        List<String> miss = PermKit.missing(this);
        if (miss.isEmpty()) {
            banner.setVisibility(View.GONE);
            return;
        }
        Dz.setBanner(banner, miss.size() + " izin belum diberikan", PermKit.names(miss));
        banner.setVisibility(View.VISIBLE);
    }
}
