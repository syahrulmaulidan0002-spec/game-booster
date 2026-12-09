package com.gameboost.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.view.WindowInsets;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Halaman Pengaturan: izin yang dibutuhkan dan saklar mode game. */
public class SettingsActivity extends Activity {

    private static final int REQ_NOTIF = 21;

    private interface Check { boolean ok(); }

    private static final class Perm {
        final Check check;          // null = tidak bisa dicek (hanya tombol "Buka")
        final Runnable action;
        TextView status;

        Perm(Check check, Runnable action) {
            this.check = check;
            this.action = action;
        }
    }

    private final List<Perm> perms = new ArrayList<>();
    private SharedPreferences prefs;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        buildThemeChooser();
        addPerm((LinearLayout) findViewById(R.id.aboutList), "Tentang GameBoost", R.drawable.ic_sparkle, 0xFF0A84FF,
                null, () -> {
                    startActivity(new Intent(this, AboutActivity.class));
                    overridePendingTransition(R.anim.push_in, R.anim.push_back);
                });
        prefs = Prefs.get(this);

        if (Build.VERSION.SDK_INT >= 35) {
            findViewById(R.id.rootSettings).setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        }

        findViewById(R.id.btnBack).setVisibility(View.GONE);
        ((LinearLayout) findViewById(R.id.rootSettings)).addView(Ui.tabBar(this, Ui.TAB_SET));
        ((TextView) findViewById(R.id.tvVendorHint)).setText(
                VendorHelper.hint() + "\n\nAbu-abu? Info Aplikasi > titik tiga > Izinkan setelan terbatas.");

        buildPermRows((LinearLayout) findViewById(R.id.permList));
        buildSwitchRows((LinearLayout) findViewById(R.id.switchList));
        LinearLayout rec = findViewById(R.id.recSwitchList);
        addSwitch(rec, "Izin rekam di awal", R.drawable.ic_record, 0xFF30D158, "rec_arm");
        addSwitch(rec, "Rekam suara game", R.drawable.ic_sparkle, 0xFF0A84FF, RecordService.PREF_GAME);
        addSwitch(rec, "Rekam suara mikrofon", R.drawable.ic_mic, 0xFFFF453A, RecordService.PREF_MIC);
        buildPreview();
        buildSaturation();
        buildRecordQuality();
        buildRecordPreset();
        android.view.ViewGroup content = findViewById(R.id.settingsContent);
        Motion.pressAll(content);
        Motion.pressAll(findViewById(R.id.btnBack));
        Motion.stagger(content, 60);
    }

    // ---------------------------------------------------------------- simulasi panel

    private final Handler ui = new Handler(Looper.getMainLooper());
    private View previewRoot;
    private SparkView previewFps;
    private TextView[] previewVals;
    private int previewTick = 0;
    private final Runnable previewStep = new Runnable() {
        @Override public void run() {
            previewTick++;
            double t = previewTick * 0.5;
            float cpu = (float) (40 + 25 * Math.sin(t) + 8 * Math.sin(t * 2.7));
            float gpu = (float) (50 + 22 * Math.sin(t * 0.8 + 1) + 6 * Math.sin(t * 3.1));
            float[] v = {cpu, gpu};
            int[] bars = {R.id.barCpu, R.id.barGpu};
            for (int i = 0; i < 2; i++) {
                previewVals[i].setText(String.valueOf(Math.max(1, Math.round(v[i]))));
                MiniBar b = previewRoot.findViewById(bars[i]);
                if (b != null) b.setFraction(v[i] / 100f);
            }
            if (previewFps != null) previewFps.push((float) (58 + 3 * Math.sin(t * 1.3) + 1.5 * Math.sin(t * 3.7)));
            ui.postDelayed(this, 1300);
        }
    };

    private void buildRecordPreset() {
        final TextView val = findViewById(R.id.tvRecPreset);
        SeekBar sb = findViewById(R.id.seekPreset);
        int cur = Math.max(0, Math.min(2, prefs.getInt(RecordService.PREF_PRESET, 0)));
        sb.setProgress(cur);
        val.setText(RecordService.PRESET_LABEL[cur]);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(RecordService.PRESET_LABEL[p]);
                if (!user) return;
                // Preset mengatur resolusi rekam, resolusi game, dan kunci 60 Hz sekaligus.
                int res = p == 2 ? 1080 : 720;
                prefs.edit().putInt(RecordService.PREF_PRESET, p).putInt(RecordService.PREF_RES, res)
                        .putBoolean(RecordService.PREF_FULLSCALE, p >= 1)
                        .putBoolean(RecordService.PREF_LOWHZ, p <= 1).apply();
                SeekBar rs = findViewById(R.id.seekRec);
                for (int i = 0; i < RecordService.RES.length; i++) if (RecordService.RES[i] == res) rs.setProgress(i);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void buildRecordQuality() {
        final TextView val = findViewById(R.id.tvRecVal);
        SeekBar sb = findViewById(R.id.seekRec);
        int cur = prefs.getInt(RecordService.PREF_RES, RecordService.DEFAULT_RES);
        int idx = 2;
        for (int i = 0; i < RecordService.RES.length; i++) if (RecordService.RES[i] == cur) idx = i;
        sb.setProgress(idx);
        val.setText(RecordService.RES_LABEL[idx]);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(RecordService.RES_LABEL[p]);
                prefs.edit().putInt(RecordService.PREF_RES, RecordService.RES[p]).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
    }

    private void buildSaturation() {
        final SatPreviewView pv = findViewById(R.id.satPreview);
        final TextView val = findViewById(R.id.tvSatVal);
        SeekBar sb = findViewById(R.id.seekSat);
        int cur = Math.max(100, Math.min(140, prefs.getInt(GameBooster.PREF_SAT, 100)));
        sb.setProgress(cur - 100);
        pv.setSaturation(cur);
        val.setText(cur <= 100 ? "Mati" : "+" + (cur - 100) + "%");
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                pv.setSaturation(100 + p);
                val.setText(p <= 0 ? "Mati" : "+" + p + "%");
                prefs.edit().putInt(GameBooster.PREF_SAT, 100 + p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        findViewById(R.id.btnResetSat).setOnClickListener(v -> new Thread(() -> {
            final boolean ok = GameBooster.resetSaturation(this);
            ui.post(() -> toast(ok ? "Warna layar dikembalikan" : "Shizuku belum siap"));
        }).start());
    }

    private void buildPreview() {
        FrameLayout box = findViewById(R.id.previewBox);
        View pr = LayoutInflater.from(this).inflate(R.layout.overlay_panel, box, false);
        previewRoot = pr;
        ((ScaleFrame) pr).setMaxScale(0.78f);   // pratinjau lebih kecil dari panel asli
        pr.findViewById(R.id.handle).setVisibility(View.GONE);
        pr.findViewById(R.id.card).setVisibility(View.VISIBLE);
        pr.findViewById(R.id.btnCollapse).setVisibility(View.INVISIBLE);
        pr.findViewById(R.id.btnStop).setVisibility(View.INVISIBLE);
        ((TextView) pr.findViewById(R.id.tvGame)).setText("Block Blast");
        ((TextView) pr.findViewById(R.id.tvClock)).setText("20:41");
        ((TextView) pr.findViewById(R.id.tvLow)).setText("52");
        ((TextView) pr.findViewById(R.id.tvFrame)).setText("16,7 ms");
        ((TextView) pr.findViewById(R.id.tvPlay)).setText("00:42:10");
        ((TextView) pr.findViewById(R.id.tvHint)).setText("Stabil");
        ((FpsRing) pr.findViewById(R.id.fpsRing)).setFps(60);
        String[][] tv = {{"tvTemp", "36"}, {"tvRam", "3,1"}, {"tvNetGame", "32 ms"}, {"tvBatt", "78"}, {"tvNetSpeed", "120 KB/s"}};
        float[] fr = {0.45f, 0.5f, 0.78f, 0.78f, 0.4f};
        int[] barIds = {R.id.barTemp, R.id.barRam, R.id.barPing, R.id.barBatt, R.id.barNet};
        for (int i = 0; i < tv.length; i++) {
            ((TextView) pr.findViewById(getResources().getIdentifier(tv[i][0], "id", getPackageName()))).setText(tv[i][1]);
            ((MiniBar) pr.findViewById(barIds[i])).setFraction(fr[i]);
        }
        previewVals = new TextView[]{pr.findViewById(R.id.tvCpu), pr.findViewById(R.id.tvGpu)};
        previewFps = pr.findViewById(R.id.fpsSpark);
        previewFps.setColor(PanelStyle.accent(this));
        previewFps.setFixedMax(70f, 1f);
        for (int i = 0; i < 12; i++) previewStep.run();   // isi awal supaya grafik langsung terlihat
        ui.removeCallbacks(previewStep);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        box.addView(pr, lp);

        PanelStyle.apply(pr, PanelStyle.DEFAULT);
        buildColors();
    }

    /** Pilihan tema aplikasi: ikuti sistem, terang, atau gelap. */
    private void buildThemeChooser() {
        LinearLayout row = findViewById(R.id.themeRow);
        final int cur = Tone.mode(this);
        String[] names = {"Ikuti sistem", "Terang", "Gelap"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextView t = Ui.tv(this, names[i], 13.5f, i == cur ? 0xFFFFFFFF : Ui.TEXT, i == cur);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setBackground(Ui.fill(this, i == cur ? 0xFF0A84FF : Ui.ov(0x1F), 12));
            t.setOnClickListener(v -> {
                if (m == Tone.mode(this)) return;
                prefs.edit().putInt(Tone.KEY, m).apply();
                recreate();
            });
            LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 40), 1f);
            if (i > 0) lp.setMarginStart(Ui.dp(this, 8));
            row.addView(t, lp);
        }
    }

    /** Pilihan warna sisi panel: satu warna (8 warna + geser sendiri) atau kombinasi gradasi. */
    private void buildColors() {
        final LinearLayout modeRow = findViewById(R.id.colorModeRow);
        final LinearLayout holder = findViewById(R.id.colorHolder);
        final View hueBox = findViewById(R.id.hueBox);
        final SeekBar hue = findViewById(R.id.seekHue);
        final Runnable[] refresh = new Runnable[1];
        final boolean[] busy = {false};

        float[] hsv = new float[3];
        Color.colorToHSV(prefs.getInt(PanelStyle.K_SINGLE, PanelStyle.SINGLE[0]), hsv);
        hue.setProgress(Math.round(hsv[0]) % 360);
        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                prefs.edit().putInt(PanelStyle.K_MODE, 0)
                        .putInt(PanelStyle.K_SINGLE, Color.HSVToColor(new float[]{p, 0.78f, 1f})).apply();
                PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) { refresh[0].run(); }
        });

        refresh[0] = () -> {
            final int mode = prefs.getInt(PanelStyle.K_MODE, 0);
            modeRow.removeAllViews();
            String[] names = {"Satu warna", "Kombinasi", "Otomatis"};
            for (int i = 0; i < 3; i++) {
                final int m = i;
                TextView t = Ui.tv(this, names[i], 13.5f, i == mode ? 0xFFFFFFFF : 0xFFB0B0B8, i == mode);
                t.setGravity(Gravity.CENTER);
                t.setBackground(Ui.fill(this, i == mode ? 0xFF0A84FF : Ui.ov(0x1F), 12));
                t.setOnClickListener(v -> {
                    prefs.edit().putInt(PanelStyle.K_MODE, m).apply();
                    PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                    refresh[0].run();
                });
                LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 38), 1f);
                if (i > 0) lp.setMarginStart(Ui.dp(this, 8));
                modeRow.addView(t, lp);
            }
            holder.removeAllViews();
            hueBox.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
            if (mode == 0) {
                int cur = prefs.getInt(PanelStyle.K_SINGLE, PanelStyle.SINGLE[0]);
                for (int r = 0; r < 3; r++) {
                    LinearLayout row = Ui.hbox(this);
                    for (int k = 0; k < 4; k++) {
                        final int col = PanelStyle.SINGLE[r * 4 + k];
                        boolean sel = (cur & 0xFFFFFF) == (col & 0xFFFFFF);
                        FrameLayout cell = new FrameLayout(this);
                        GradientDrawable d = new GradientDrawable();
                        d.setShape(GradientDrawable.OVAL);
                        d.setColor(col);
                        if (sel) d.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);
                        View dot = new View(this);
                        dot.setBackground(d);
                        cell.addView(dot, new FrameLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40), Gravity.CENTER));
                        cell.setContentDescription(PanelStyle.SINGLE_NAME[r * 4 + k]);
                        cell.setOnClickListener(v -> {
                            prefs.edit().putInt(PanelStyle.K_MODE, 0).putInt(PanelStyle.K_SINGLE, col).apply();
                            float[] h = new float[3];
                            Color.colorToHSV(col, h);
                            hue.setProgress(Math.round(h[0]) % 360);
                            PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                            refresh[0].run();
                        });
                        row.addView(cell, Ui.lp(0, Ui.dp(this, 48), 1f));
                    }
                    holder.addView(row);
                }
            } else if (mode == 2) {
                for (int i = 0; i < 3; i++) {
                    int[] cs = PanelStyle.AUTO[i];
                    GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cs);
                    d.setCornerRadius(Ui.dp(this, 12));
                    TextView t = Ui.tv(this, PanelStyle.POWER_NAME[i], 13, 0xFFFFFFFF, true);
                    t.setGravity(Gravity.CENTER);
                    t.setShadowLayer(3, 0, 1, 0x99000000);
                    t.setBackground(d);
                    LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 44), 1f);
                    if (i > 0) lp.setMarginStart(Ui.dp(this, 8));
                    holder.addView(t, lp);
                }
            } else {
                int cur = prefs.getInt(PanelStyle.K_COMBO, 0);
                for (int r = 0; r < (PanelStyle.COMBO.length + 1) / 2; r++) {
                    LinearLayout row = Ui.hbox(this);
                    for (int k = 0; k < 2; k++) {
                        final int idx = r * 2 + k;
                        int[] cs = PanelStyle.COMBO[idx];
                        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cs.length == 1 ? new int[]{cs[0], cs[0]} : cs);
                        d.setCornerRadius(Ui.dp(this, 12));
                        if (idx == cur) d.setStroke(Ui.dp(this, 3), 0xFFFFFFFF);
                        TextView t = Ui.tv(this, PanelStyle.COMBO_NAME[idx], 13, 0xFFFFFFFF, true);
                        t.setGravity(Gravity.CENTER);
                        t.setShadowLayer(3, 0, 1, 0x99000000);
                        t.setBackground(d);
                        t.setOnClickListener(v -> {
                            prefs.edit().putInt(PanelStyle.K_MODE, 1).putInt(PanelStyle.K_COMBO, idx).apply();
                            PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                            refresh[0].run();
                        });
                        LinearLayout.LayoutParams lp = Ui.lp(0, Ui.dp(this, 44), 1f);
                        lp.topMargin = r == 0 ? 0 : Ui.dp(this, 8);
                        if (k == 1) lp.setMarginStart(Ui.dp(this, 8));
                        row.addView(t, lp);
                    }
                    holder.addView(row);
                }
            }
        };
        refresh[0].run();
    }


    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(previewStep);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Tone.sync(this);
        updatePermUi();
        GameService.syncWatch(this);
        ui.removeCallbacks(previewStep);
        ui.postDelayed(previewStep, 1300);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        updatePermUi();
    }

    // ---------------------------------------------------------------- baris izin

    private void buildPermRows(LinearLayout parent) {
        addPerm(parent, "Jendela mengambang", R.drawable.ic_window, 0xFF0A84FF,
                () -> PermHelper.canOverlay(this), () -> PermHelper.openOverlaySettings(this));

        addPerm(parent, "Akses Jangan Ganggu", R.drawable.ic_moon, 0xFF5E5CE6,
                () -> GameBooster.hasDndAccess(this), () -> {
                    if (Build.VERSION.SDK_INT < 23) {
                        toast("Tidak didukung di Android ini");
                    } else {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                    }
                });

        addPerm(parent, "Akses notifikasi", R.drawable.ic_bell, 0xFFFF453A,
                () -> GameNotifService.isEnabled(this), () -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Exception e) {
                        toast("Buka manual: Pengaturan > Akses notifikasi");
                    }
                });

        addPerm(parent, "Akses penggunaan", R.drawable.ic_sparkle, 0xFFBF5AF2,
                () -> PermHelper.hasUsageAccess(this), () -> PermHelper.openUsageAccess(this));

        addPerm(parent, "Notifikasi", R.drawable.ic_bolt, 0xFF30D158,
                () -> PermHelper.hasNotifPerm(this), () -> {
                    if (Build.VERSION.SDK_INT >= 33) {
                        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                    }
                });

        addPerm(parent, "Tanpa batasan baterai", R.drawable.ic_battery, 0xFF34C759,
                () -> PermHelper.ignoresBatteryOpt(this), () -> PermHelper.requestIgnoreBattery(this));

        addPerm(parent, "Shizuku", R.drawable.ic_bolt, 0xFF64D2FF,
                ShizukuHelper::granted, this::openGuide);

        addPerm(parent, "Panduan Shizuku", R.drawable.ic_tune, 0xFFAF52DE,
                null, this::openGuide);

        addPerm(parent, VendorHelper.title(), R.drawable.ic_tune, 0xFFFF9F0A,
                null, () -> VendorHelper.open(this));
    }

    private void addPerm(LinearLayout parent, String title, int icon, int tint, Check check, Runnable action) {
        View row = getLayoutInflater().inflate(R.layout.row_perm, parent, false);
        row.findViewById(R.id.permDivider).setVisibility(parent.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.permTile).setBackgroundTintList(ColorStateList.valueOf(tint));
        ((ImageView) row.findViewById(R.id.permIcon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.permTitle)).setText(title);

        final Perm p = new Perm(check, action);
        p.status = row.findViewById(R.id.permStatus);
        row.findViewById(R.id.permRow).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Baris yang sudah aktif tidak perlu dibuka lagi.
                if (p.check == null || !p.check.ok()) p.action.run();
            }
        });
        perms.add(p);
        parent.addView(row);
    }

    private void updatePermUi() {
        for (Perm p : perms) {
            if (p.check == null) {
                p.status.setText("Buka");
                p.status.setTextColor(SysInfo.color(this, R.color.accent));
            } else if (p.check.ok()) {
                p.status.setText("Aktif");
                p.status.setTextColor(SysInfo.color(this, R.color.ok));
            } else {
                p.status.setText("Atur");
                p.status.setTextColor(SysInfo.color(this, R.color.accent));
            }
        }
    }

    // ---------------------------------------------------------------- baris saklar

    private void buildSwitchRows(LinearLayout parent) {
        addSwitch(parent, "Nyala otomatis", R.drawable.ic_bolt, 0xFFBF5AF2, "auto");
        addSwitch(parent, "Animasi masuk", R.drawable.ic_sparkle, 0xFF0A84FF, "anim");
        addSwitch(parent, "Tutup aplikasi latar", R.drawable.ic_broom, 0xFFFF9F0A, "kill");
        addSwitch(parent, "Bersihkan notifikasi", R.drawable.ic_bell, 0xFFFF453A, "notif");
        addSwitch(parent, "Hening (Jangan Ganggu)", R.drawable.ic_moon, 0xFF5E5CE6, "dnd");
        addSwitch(parent, "Panel mengambang", R.drawable.ic_window, 0xFF0A84FF, "overlay");
        addSwitch(parent, "Panel di sisi kiri", R.drawable.ic_window, 0xFF5E5CE6, "panel_left");
        addSwitch(parent, "Bekukan, bukan tutup", R.drawable.ic_sparkle, 0xFF64D2FF, "freeze");
        addSwitch(parent, "Bekukan sampai tuntas", R.drawable.ic_sparkle, 0xFF64D2FF, "deep");
        addSwitch(parent, "Turunkan resolusi 20%", R.drawable.ic_bolt, 0xFFFF9F0A, "downscale");
        addSwitch(parent, "Putus internet latar", R.drawable.ic_wifi, 0xFF30D158, "netfocus");
        addSwitch(parent, "Refresh rate maksimal", R.drawable.ic_bolt, 0xFF30D158, "perf");
        addSwitch(parent, "Game di jendela kecil", R.drawable.ic_gamepad, 0xFF32ADE6, "freeform");
        addSwitch(parent, "Pengingat istirahat", R.drawable.ic_moon, 0xFF5E5CE6, "breakremind");
        addIntervalRow(parent);
    }

    private void addSwitch(LinearLayout parent, String title, int icon, int tint, final String key) {
        View row = getLayoutInflater().inflate(R.layout.row_switch, parent, false);
        row.findViewById(R.id.swDivider).setVisibility(parent.getChildCount() == 0 ? View.GONE : View.VISIBLE);
        row.findViewById(R.id.swTile).setBackgroundTintList(ColorStateList.valueOf(tint));
        ((ImageView) row.findViewById(R.id.swIcon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.swTitle)).setText(title);

        final Switch sw = row.findViewById(R.id.swSwitch);
        sw.setChecked(Prefs.flag(this, key));
        sw.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(CompoundButton b, boolean checked) {
                prefs.edit().putBoolean(key, checked).apply();
                if ("auto".equals(key)) GameService.syncWatch(SettingsActivity.this);
            }
        });
        row.findViewById(R.id.swRow).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sw.toggle(); }
        });
        parent.addView(row);
    }

    private static final int[] BREAK_STEPS = {30, 45, 60, 90, 120};

    /** Baris "Ingatkan setiap": ketuk untuk berganti 30 / 45 / 60 / 90 / 120 menit. */
    private void addIntervalRow(LinearLayout parent) {
        View row = getLayoutInflater().inflate(R.layout.row_perm, parent, false);
        row.findViewById(R.id.permDivider).setVisibility(View.VISIBLE);
        row.findViewById(R.id.permTile).setBackgroundTintList(ColorStateList.valueOf(0xFF5E5CE6));
        ((ImageView) row.findViewById(R.id.permIcon)).setImageResource(R.drawable.ic_tune);
        ((TextView) row.findViewById(R.id.permTitle)).setText("Ingatkan setiap");
        final TextView status = row.findViewById(R.id.permStatus);
        status.setTextColor(SysInfo.color(this, R.color.accent));
        status.setText(prefs.getInt("break_min", 60) + " menit");
        row.findViewById(R.id.permRow).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int cur = prefs.getInt("break_min", 60);
                int next = BREAK_STEPS[0];
                for (int i = 0; i < BREAK_STEPS.length; i++) {
                    if (BREAK_STEPS[i] == cur) {
                        next = BREAK_STEPS[(i + 1) % BREAK_STEPS.length];
                        break;
                    }
                }
                prefs.edit().putInt("break_min", next).apply();
                status.setText(next + " menit");
            }
        });
        parent.addView(row);
    }

    private void openGuide() {
        startActivity(new Intent(this, GuideActivity.class));
        overridePendingTransition(R.anim.push_in, R.anim.push_back);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
