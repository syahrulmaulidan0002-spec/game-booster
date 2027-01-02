package com.gameboost.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Tab Pengaturan: ringkasan dan daftar izin, tema, rekam layar, tampilan panel mengambang, setelan lanjutan,
 * dan bantuan (panduan Shizuku, Autostart merek HP, Tentang).
 */
public class SettingsActivity extends Activity {

    /** Beri true bila halaman perlu langsung menggulir ke bagian Izin saat dibuka. */
    static final String EXTRA_SCROLL_PERM = "scrollPerm";

    private SharedPreferences prefs;
    private boolean createdDark;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private Dz.Page pg;
    private LinearLayout sumCard;
    private LinearLayout permCard;
    private DzSwitch swMic;

    // pratinjau panel
    private FrameLayout previewBox;
    private View previewRoot;
    private SparkView previewFps;
    private TextView[] previewVals;
    private int previewTick = 0;
    private MusicPanel previewMusic;
    private boolean previewMusicOpen = false;

    // warna panel
    private DzSeg colorSeg;
    private LinearLayout colorHolder;
    private View hueBox;
    private SeekBar hueBar;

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
        prefs = Prefs.get(this);
        createdDark = Tone.dark;
        pg = Dz.page(this, Ui.TAB_SET);
        build(pg.content);
        setContentView(pg.root);
        Motion.stagger(pg.content, 0);
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_SCROLL_PERM, false)) {
            pg.scroll.post(new Runnable() {
                @Override public void run() {
                    pg.scroll.smoothScrollTo(0, sumCard.getTop());
                }
            });
        }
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
        refresh();
        GameService.syncWatch(this);
        ui.removeCallbacks(previewStep);
        ui.postDelayed(previewStep, 1300);
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(previewStep);
        closePreviewMusic(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(previewMusicAutoClose);
        if (previewMusic != null) {
            previewMusic.stop();
            previewMusic = null;
        }
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        refresh();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.pop_in, R.anim.pop_out);
    }

    // ---------------------------------------------------------------- susunan

    private void build(LinearLayout c) {
        c.addView(Dz.header(this, null, "Pengaturan", "Izin, tema, rekam layar, tentang", null));

        sumCard = SetelanKit.plainCard(this);
        c.addView(sumCard, Dz.mw(this, 0));

        c.addView(Dz.groupLabel(this, "IZIN"));
        permCard = SetelanKit.card(this);
        c.addView(permCard, Dz.mw(this, 0));

        // tema
        c.addView(Dz.groupLabel(this, "TAMPILAN"));
        LinearLayout theme = SetelanKit.plainCard(this);
        TextView tt = Dz.t(this, "Tema", 14.5f, Dz.ink(), 600);
        tt.setPadding(dp(14), dp(14), dp(14), dp(10));
        theme.addView(tt);
        DzSeg themeSeg = new DzSeg(this, new String[]{"Ikuti sistem", "Terang", "Gelap"}, Tone.mode(this), 32,
                new DzSeg.OnPick() {
                    @Override public void pick(int i) {
                        if (i == Tone.mode(SettingsActivity.this)) return;
                        prefs.edit().putInt(Tone.KEY, i).apply();
                        recreate();
                    }
                });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sl.setMargins(dp(14), 0, dp(14), 0);
        theme.addView(themeSeg, sl);
        TextView th = Dz.body(this, "Panel di dalam game tetap gelap.", 12, Dz.mut());
        th.setPadding(dp(14), dp(10), dp(14), dp(14));
        theme.addView(th);
        c.addView(theme, Dz.mw(this, 0));
        LinearLayout snd = SetelanKit.plainCard(this);
        flagRow(snd, R.drawable.dz_bell, Dz.PRI, "Suara", "Bunyi halus saat mengetuk, mengganti tab, dan notifikasi.", Sfx.PREF);
        c.addView(snd, Dz.mw(this, 10));

        // rekam layar
        c.addView(Dz.groupLabel(this, "REKAM LAYAR"));
        LinearLayout rec = SetelanKit.card(this);
        flagRow(rec, R.drawable.dz_record, Dz.OK, "Izin rekam di awal",
                "Minta izin perekaman sebelum game dibuka.", "rec_arm");
        flagRow(rec, R.drawable.dz_play, Dz.PRI, "Rekam suara game", null, RecordService.PREF_GAME);
        buildMicRow(rec);
        navRow(rec, R.drawable.dz_record, Dz.BAD, "Perekam layar",
                "Mulai dan berhenti merekam tanpa membuka game, lihat hasilnya.", new Runnable() {
            @Override public void run() {
                startActivity(new Intent(SettingsActivity.this, RekamActivity.class));
            }
        });
        c.addView(rec, Dz.mw(this, 0));

        // tampilan panel mengambang
        c.addView(Dz.groupLabel(this, "TAMPILAN PANEL"));
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setGravity(Gravity.CENTER_HORIZONTAL);
        stage.setBackgroundResource(R.drawable.bg_preview_stage);
        stage.setPadding(dp(14), dp(14), dp(14), dp(16));

        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable segBg = new GradientDrawable();
        segBg.setCornerRadius(dp(18));
        segBg.setColor(0x26FFFFFF);
        seg.setBackground(segBg);
        previewTegak = previewSegItem("Tegak", false);
        previewLand = previewSegItem("16:9", true);
        seg.addView(previewTegak);
        seg.addView(previewLand);
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = dp(12);
        stage.addView(seg, segLp);

        previewFrame = new RatioFrame(this);
        previewFrame.setBackgroundResource(R.drawable.bg_preview_bezel);
        previewFrame.setPadding(dp(6), dp(6), dp(6), dp(6));
        previewBox = new FrameLayout(this);
        previewBox.setBackgroundResource(R.drawable.bg_preview_scene);
        previewFrame.addView(previewBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.addView(previewFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(stage, Dz.mw(this, 0));
        applyPreviewMode();
        LinearLayout colors = SetelanKit.plainCard(this);
        buildColors(colors);
        c.addView(colors, Dz.mw(this, 10));

        // musik di panel
        c.addView(Dz.groupLabel(this, "MUSIK DI PANEL"));
        LinearLayout mus = SetelanKit.card(this);
        flagRow(mus, R.drawable.dz_play, 0xFFBF5AF2, "Tampilkan lagu di panel",
                "Bulatan sampul kecil di panel. Ketuk untuk membuka pemutar.", "music_on");
        flagRow(mus, R.drawable.dz_sliders, 0xFF32ADE6, "Tombol kontrol",
                "Sebelumnya, jeda, berikutnya, dan geser progres.", "music_ctl");
        flagRow(mus, R.drawable.dz_palette, 0xFFFF9F0A, "Warna panel ikut sampul",
                "Lampu tepi panel dan aksen mengikuti warna sampul lagu.", "music_tint");
        flagRow(mus, R.drawable.dz_snow, 0xFF0A9CC4, "Lindungi aplikasi musik",
                "Aplikasi musik tidak ikut ditutup atau dibekukan saat main.", "music_keep");
        navRow(mus, R.drawable.dz_bell, Dz.WARN, "Akses notifikasi",
                "Dibutuhkan untuk membaca lagu. Ketuk untuk membuka pengaturannya.", new Runnable() {
                    @Override public void run() {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                });
        c.addView(mus, Dz.mw(this, 0));

        // kucing penemani
        c.addView(Dz.groupLabel(this, "KUCING PENEMANI"));
        LinearLayout catCard = SetelanKit.card(this);
        LinearLayout modeBlk = new LinearLayout(this);
        modeBlk.setOrientation(LinearLayout.VERTICAL);
        modeBlk.setPadding(dp(14), dp(14), dp(14), dp(14));
        modeBlk.addView(Dz.t(this, "Tampilan saat main", 14.5f, Dz.ink(), 600));
        boolean pOn = Prefs.flag(this, "overlay"), cOn = Prefs.flag(this, "cat");
        int curMode = pOn && cOn ? 2 : cOn ? 1 : 0;
        DzSeg modeSeg = new DzSeg(this, new String[]{"Panel saja", "Kucing saja", "Keduanya"}, curMode, 32, new DzSeg.OnPick() {
            @Override public void pick(int m) {
                prefs.edit().putBoolean("overlay", m != 1).putBoolean("cat", m != 0).apply();
            }
        });
        modeBlk.addView(modeSeg, Dz.mw(this, 10));
        modeBlk.addView(Dz.body(this, "Panel: angka CPU, GPU, FPS di tepi layar. Kucing: kucing kecil yang bicara sendiri di atas layar; "
                + "diketuk untuk info Wi-Fi, internet, FPS, patah-patah, lama main, obrolan, dan putar lagu Spotify. "
                + "Berlaku mulai mode game berikutnya.", 12, Dz.mut()), Dz.mw(this, 8));
        catCard.addView(modeBlk);
        flagRow(catCard, R.drawable.dz_play, Dz.PRI, "Lirik sinkron",
                "Lirik lagu tampil dua baris di atas kucing. Diambil dari lrclib.net lewat internet; tidak semua lagu ada.", "lyrics");

        LinearLayout plBlk = new LinearLayout(this);
        plBlk.setOrientation(LinearLayout.VERTICAL);
        plBlk.setPadding(dp(14), dp(14), dp(14), dp(14));
        plBlk.addView(Dz.t(this, "Playlist Spotify saya", 14.5f, Dz.ink(), 600));
        plBlk.addView(Dz.body(this, "Opsional. Satu per baris: nama=link playlist (Spotify, Bagikan, Salin link). "
                + "Lalu ketik ke kucing: putar playlist <nama>. Tanpa daftar ini, kucing mencari playlist berdasarkan namanya di akun Spotify-mu. "
                + "Spotify tidak menjamin mau menurut dari latar; kalau diam, kucing membuka Spotify sebentar lalu kembali ke game.", 12, Dz.mut()), Dz.mw(this, 6));
        final android.widget.EditText plIn = new android.widget.EditText(this);
        plIn.setHint("santai=https://open.spotify.com/playlist/...");
        plIn.setTextSize(12.5f);
        plIn.setTextColor(Dz.ink());
        plIn.setHintTextColor(Dz.mut());
        plIn.setMinLines(3);
        plIn.setGravity(Gravity.TOP);
        plIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        plIn.setText(prefs.getString("playlists", ""));
        plIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c2, int d) { }
            @Override public void onTextChanged(CharSequence a, int b, int c2, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                prefs.edit().putString("playlists", e.toString()).apply();
            }
        });
        plBlk.addView(plIn, Dz.mw(this, 10));
        catCard.addView(plBlk);
        LinearLayout aiBlk = new LinearLayout(this);
        aiBlk.setOrientation(LinearLayout.VERTICAL);
        aiBlk.setPadding(dp(14), dp(14), dp(14), dp(14));
        aiBlk.addView(Dz.t(this, "Kunci AI gratis (Gemini)", 14.5f, Dz.ink(), 600));
        aiBlk.addView(Dz.body(this, "Buat kunci gratis di aistudio.google.com/apikey lalu tempel di sini. "
                + "Kunci hanya tersimpan di HP ini. Yang dikirim ke Google hanya teks obrolan dan ringkasan data HP, tidak ada gambar layar. "
                + "Batas pemakaian gratis ditentukan Google dan bisa berubah. Tanpa kunci, kucing tetap menjawab soal data HP dan memutar lagu.", 12, Dz.mut()), Dz.mw(this, 6));
        final android.widget.EditText keyIn = new android.widget.EditText(this);
        keyIn.setSingleLine(true);
        keyIn.setHint("Tempel kunci AI");
        keyIn.setTextSize(13);
        keyIn.setTextColor(Dz.ink());
        keyIn.setHintTextColor(Dz.mut());
        keyIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyIn.setText(prefs.getString(CatAi.PREF_KEY, ""));
        aiBlk.addView(keyIn, Dz.mw(this, 10));
        final TextView aiMsg = Dz.body(this, "", 12, Dz.mut());
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        TextView save = Dz.chip(this, "Simpan dan uji", Dz.chip(), Dz.chipInk(), 13);
        save.setPadding(dp(16), dp(9), dp(16), dp(9));
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String k = keyIn.getText().toString().trim();
                prefs.edit().putString(CatAi.PREF_KEY, k).remove("ai_models").apply();
                if (k.isEmpty()) {
                    aiMsg.setText("Kunci dihapus.");
                    return;
                }
                aiMsg.setText("Menguji kunci...");
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String err = CatAi.test(SettingsActivity.this);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                aiMsg.setText(err == null ? "Kunci berfungsi." : err);
                            }
                        });
                    }
                }).start();
            }
        });
        btns.addView(save);
        aiBlk.addView(btns, Dz.mw(this, 10));
        aiBlk.addView(aiMsg, Dz.mw(this, 8));
        aiBlk.addView(Dz.body(this, "Catatan: saat kamu mengetik, papan ketik butuh fokus, jadi game sebentar berhenti menerima sentuhan. "
                + "FPS dan patah-patah butuh Shizuku. Memutar lagu butuh Spotify dan akses notifikasi untuk GameBoost.", 12, Dz.mut()), Dz.mw(this, 8));
        catCard.addView(aiBlk);
        c.addView(catCard, Dz.mw(this, 0));

        // lanjutan
        c.addView(Dz.groupLabel(this, "LANJUTAN"));
        LinearLayout adv = SetelanKit.card(this);
        buildRecordQuality(adv);
        flagRow(adv, R.drawable.dz_stop, Dz.WARN, "Tutup aplikasi latar",
                "Aplikasi lain ditutup sebelum game dibuka.", "kill");
        flagRow(adv, R.drawable.dz_snow, 0xFF0A9CC4, "Bekukan sampai tuntas",
                "Pembekuan lebih dalam. Butuh Shizuku dan Bekukan aplikasi latar.", "deep");
        flagRow(adv, R.drawable.dz_panel, 0xFF32ADE6, "Game di jendela kecil",
                "Game dibuka di jendela kecil. Masih eksperimen.", "freeform");
        c.addView(adv, Dz.mw(this, 0));

        // pembaruan
        c.addView(Dz.groupLabel(this, "PEMBARUAN"));
        LinearLayout upd = SetelanKit.card(this);
        navRow(upd, R.drawable.dz_download, Dz.OK, "Cek pembaruan",
                "Terpasang: " + Updater.installedName(this), new Runnable() {
                    @Override public void run() { Updater.manualCheck(SettingsActivity.this); }
                });
        c.addView(upd, Dz.mw(this, 0));

        // bantuan
        c.addView(Dz.groupLabel(this, "BANTUAN"));
        LinearLayout help = SetelanKit.card(this);
        navRow(help, R.drawable.dz_sliders, 0xFFAF52DE, "Panduan Shizuku",
                "Langkah menyalakan Shizuku tanpa root", new Runnable() {
                    @Override public void run() { openPage(GuideActivity.class); }
                });
        navRow(help, R.drawable.dz_vendor, Dz.WARN, VendorHelper.title(),
                "Agar jendela mengambang tidak diblokir", new Runnable() {
                    @Override public void run() { showVendorSheet(); }
                });
        navRow(help, R.drawable.dz_info, Dz.PRI, "Tentang GameBoost",
                "Versi " + SetelanKit.versionName(this), new Runnable() {
                    @Override public void run() { openPage(AboutActivity.class); }
                });
        c.addView(help, Dz.mw(this, 0));

        TextView foot = Dz.t(this, "GameBoost " + SetelanKit.versionName(this), 11.5f, Dz.mut(), 400);
        foot.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams fl = Dz.mw(this, 22);
        fl.bottomMargin = dp(6);
        c.addView(foot, fl);

        refresh();
    }

    private void openPage(Class<?> cls) {
        startActivity(new Intent(this, cls));
        overridePendingTransition(R.anim.push_in, R.anim.push_back);
    }

    // ---------------------------------------------------------------- izin (data nyata)

    /** Baca ulang semua izin dan tampilkan lagi ringkasan, daftar, dan saklar mikrofon. */
    private void refresh() {
        if (permCard == null) return;
        int total = PermKit.ORDER.length;
        int n = PermKit.countGranted(this);
        if (n >= total) {
            SetelanKit.fillSummary(sumCard, true, "Semua izin aktif", n + " dari " + total + " izin aktif");
        } else {
            SetelanKit.fillSummary(sumCard, false, (total - n) + " izin belum diberikan",
                    n + " dari " + total + " izin aktif");
        }
        permCard.removeAllViews();
        for (int i = 0; i < PermKit.ORDER.length; i++) {
            final String id = PermKit.ORDER[i];
            final PermKit.Info p = PermKit.info(id);
            boolean has = PermKit.has(this, id);
            FrameLayout tile = Dz.iconTile(this, p.icon, p.color, true, 38, 11);
            View trail;
            if (has) {
                trail = SetelanKit.okPill(this, "Aktif");
            } else {
                TextView b = SetelanKit.pill(this, p.guide ? "Atur" : "Izinkan", false);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { askPerm(id); }
                });
                trail = b;
            }
            LinearLayout row = SetelanKit.row(this, tile, p.title, p.desc, trail);
            if (!has) {
                row.setClickable(true);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { askPerm(id); }
                });
                SetelanKit.press(row);
            }
            SetelanKit.add(permCard, row);
        }
        if (swMic != null) swMic.setChecked(micOn(), false);
    }

    private void askPerm(String id) {
        PermKit.ask(this, id, new PermKit.Done() {
            @Override public void run(boolean granted) { refresh(); }
        });
    }

    private boolean micOn() {
        return prefs.getBoolean(RecordService.PREF_MIC, false) && PermKit.has(this, PermKit.MIC);
    }

    // ---------------------------------------------------------------- baris saklar

    /** Baris saklar biasa untuk kunci prefs boolean (nyala bawaan lewat Prefs.flag). */
    private void flagRow(LinearLayout card, int icon, int color, String title, String desc, final String key) {
        final DzSwitch sw = new DzSwitch(this);
        sw.setChecked(Prefs.flag(this, key), false);
        sw.setContentDescription(title);
        View.OnClickListener tap = new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !sw.isChecked();
                prefs.edit().putBoolean(key, on).apply();
                sw.setChecked(on, true);
            }
        };
        addSwitchRow(card, icon, color, title, desc, sw, tap);
    }

    private void buildMicRow(LinearLayout card) {
        final DzSwitch sw = new DzSwitch(this);
        swMic = sw;
        sw.setChecked(micOn(), false);
        sw.setContentDescription("Rekam suara mikrofon");
        View.OnClickListener tap = new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (micOn()) {
                    prefs.edit().putBoolean(RecordService.PREF_MIC, false).apply();
                    sw.setChecked(false, true);
                    return;
                }
                PermKit.ask(SettingsActivity.this, PermKit.MIC, new PermKit.Done() {
                    @Override public void run(boolean granted) {
                        if (granted) prefs.edit().putBoolean(RecordService.PREF_MIC, true).apply();
                        sw.setChecked(micOn(), true);
                    }
                });
            }
        };
        addSwitchRow(card, R.drawable.dz_mic, Dz.BAD, "Rekam suara mikrofon", null, sw, tap);
    }

    private void addSwitchRow(LinearLayout card, int icon, int color, String title, String desc, DzSwitch sw,
                              View.OnClickListener tap) {
        FrameLayout tile = Dz.iconTile(this, icon, color, true, 38, 11);
        LinearLayout row = SetelanKit.row(this, tile, title, desc, sw);
        sw.setOnClickListener(tap);
        row.setClickable(true);
        row.setOnClickListener(tap);
        SetelanKit.press(row);
        SetelanKit.add(card, row);
    }

    private void navRow(LinearLayout card, int icon, int color, String title, String desc, final Runnable go) {
        FrameLayout tile = Dz.iconTile(this, icon, color, true, 38, 11);
        LinearLayout row = SetelanKit.row(this, tile, title, desc, SetelanKit.chev(this));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { go.run(); }
        });
        SetelanKit.press(row);
        SetelanKit.add(card, row);
    }

    // ---------------------------------------------------------------- Autostart merek HP

    private void showVendorSheet() {
        final DzSheet s = DzSheet.bottom(this);
        LinearLayout b = s.box();
        DzSheet.head(this, b, R.drawable.dz_vendor, Dz.WARN, VendorHelper.title(),
                VendorHelper.hint() + "\n\nAbu-abu? Info Aplikasi > titik tiga > Izinkan setelan terbatas.");
        DzBtn open = new DzBtn(this, DzBtn.PRIMARY, "Buka Setelan HP", 0);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                s.dismiss();
                VendorHelper.open(SettingsActivity.this);
            }
        });
        b.addView(open, Dz.mw(this, 18));
        DzBtn later = new DzBtn(this, DzBtn.GHOST, "Tutup", 0);
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { s.dismiss(); }
        });
        b.addView(later, Dz.mw(this, 4));
        s.show();
    }

    // ---------------------------------------------------------------- kualitas rekam

    private static final String[] RES_SHORT = {"360p", "480p", "720p", "1080p", "1440p"};

    private void buildRecordQuality(LinearLayout card) {
        LinearLayout blk = new LinearLayout(this);
        blk.setOrientation(LinearLayout.VERTICAL);
        blk.setPadding(dp(14), dp(14), dp(14), dp(14));

        blk.addView(Dz.t(this, "Mode rekam", 14.5f, Dz.ink(), 600));
        int curPreset = Math.max(0, Math.min(2, prefs.getInt(RecordService.PREF_PRESET, 0)));
        final DzSeg[] resSeg = new DzSeg[1];
        final TextView resVal = Dz.t(this, "", 13, Dz.PRI, 700);
        DzSeg presetSeg = new DzSeg(this, RecordService.PRESET_LABEL, curPreset, 32, new DzSeg.OnPick() {
            @Override public void pick(int p) {
                // Preset mengatur resolusi rekam, resolusi game, dan kunci 60 Hz sekaligus.
                int res = p == 2 ? 1080 : 720;
                prefs.edit().putInt(RecordService.PREF_PRESET, p).putInt(RecordService.PREF_RES, res)
                        .putBoolean(RecordService.PREF_FULLSCALE, p >= 1)
                        .putBoolean(RecordService.PREF_LOWHZ, p <= 1).apply();
                for (int i = 0; i < RecordService.RES.length; i++) {
                    if (RecordService.RES[i] == res) {
                        resSeg[0].select(i);
                        resVal.setText(RecordService.RES_LABEL[i]);
                    }
                }
            }
        });
        blk.addView(presetSeg, Dz.mw(this, 10));
        TextView pn = Dz.body(this, "Lancar: 720p, FPS paling terjaga. Seimbang: 720p, game penuh. "
                + "Tajam: 1080p, FPS turun paling banyak.", 12, Dz.mut());
        blk.addView(pn, Dz.mw(this, 8));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Dz.t(this, "Kualitas rekam", 14.5f, Dz.ink(), 600),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(resVal);
        blk.addView(head, Dz.mw(this, 18));

        int cur = prefs.getInt(RecordService.PREF_RES, RecordService.DEFAULT_RES);
        int idx = 2;
        for (int i = 0; i < RecordService.RES.length; i++) if (RecordService.RES[i] == cur) idx = i;
        resVal.setText(RecordService.RES_LABEL[idx]);
        resSeg[0] = new DzSeg(this, RES_SHORT, idx, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) {
                prefs.edit().putInt(RecordService.PREF_RES, RecordService.RES[i]).apply();
                resVal.setText(RecordService.RES_LABEL[i]);
            }
        });
        blk.addView(resSeg[0], Dz.mw(this, 10));
        blk.addView(Dz.body(this, "Makin tinggi makin tajam, tapi lebih berat. HP lemah: 720p ke bawah.", 12,
                Dz.mut()), Dz.mw(this, 8));

        blk.addView(Dz.t(this, "Frame rate rekam", 14.5f, Dz.ink(), 600), Dz.mw(this, 18));
        DzSeg fpsSeg = new DzSeg(this, new String[]{"30 FPS", "60 FPS"},
                prefs.getInt(RecordService.PREF_FPS, 30) >= 60 ? 1 : 0, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) {
                prefs.edit().putInt(RecordService.PREF_FPS, i == 1 ? 60 : 30).apply();
            }
        });
        blk.addView(fpsSeg, Dz.mw(this, 10));
        blk.addView(Dz.body(this, "60 FPS lebih halus tapi lebih berat. Kalau HP tidak kuat, ukuran dikecilkan dulu supaya tetap 60 FPS.",
                12, Dz.mut()), Dz.mw(this, 8));
        SetelanKit.add(card, blk);
    }

    // ---------------------------------------------------------------- simulasi panel

    private final Runnable previewStep = new Runnable() {
        @Override public void run() {
            if (previewRoot == null) return;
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
            if (previewMusic != null) previewMusic.tick();
            ui.postDelayed(this, 1300);
        }
    };

    private TextView previewTegak, previewLand;
    private RatioFrame previewFrame;

    /** Bingkai HP: tegak mengikuti isi, 16:9 berbentuk layar melintang. */
    private static final class RatioFrame extends FrameLayout {
        private float ratio = 0f;

        RatioFrame(android.content.Context c) {
            super(c);
        }

        void setRatio(float r) {
            ratio = r;
            requestLayout();
        }

        @Override
        protected void onMeasure(int w, int h) {
            if (ratio > 0f && View.MeasureSpec.getMode(w) != View.MeasureSpec.UNSPECIFIED) {
                int ww = View.MeasureSpec.getSize(w);
                super.onMeasure(View.MeasureSpec.makeMeasureSpec(ww, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Math.round(ww * ratio), View.MeasureSpec.EXACTLY));
            } else {
                super.onMeasure(w, h);
            }
        }
    }

    private TextView previewSegItem(String label, final boolean land) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12.5f);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setPadding(dp(18), dp(7), dp(18), dp(7));
        t.setClickable(true);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (Prefs.flag(SettingsActivity.this, "pv_land") == land) return;
                Prefs.get(SettingsActivity.this).edit().putBoolean("pv_land", land).apply();
                applyPreviewMode();
            }
        });
        return t;
    }

    /** Pasang bentuk bingkai sesuai pilihan Tegak / 16:9 lalu bangun ulang pratinjau. */
    private void applyPreviewMode() {
        boolean land = Prefs.flag(this, "pv_land");
        closePreviewMusic(false);
        int acc = PanelStyle.accent(this);
        for (int i = 0; i < 2; i++) {
            TextView t = i == 0 ? previewTegak : previewLand;
            boolean on = (i == 1) == land;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(15));
            g.setColor(on ? acc : 0x00000000);
            t.setBackground(g);
            t.setTextColor(on ? 0xFFFFFFFF : 0xFFC3CDE6);
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) previewFrame.getLayoutParams();
        lp.width = land ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        previewFrame.setLayoutParams(lp);
        previewFrame.setRatio(land ? 9f / 16f : 0f);
        previewBox.setPadding(dp(land ? 6 : 8), dp(land ? 6 : 12), dp(land ? 6 : 8), dp(land ? 6 : 12));
        previewBox.removeAllViews();
        buildPreview(land);
        ui.removeCallbacks(previewStep);
        ui.postDelayed(previewStep, 1300);
    }

    private void buildPreview(boolean land) {
        View pr = LayoutInflater.from(this).inflate(R.layout.overlay_panel, previewBox, false);
        previewRoot = pr;
        ((ScaleFrame) pr).setMaxScale(0.78f);   // pratinjau lebih kecil dari panel asli
        ((ScaleFrame) pr).setScrollMode(land, 0.42f);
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

        FrameLayout.LayoutParams lp = land
                ? new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END | Gravity.CENTER_VERTICAL)
                : new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        if (land) lp.setMarginEnd(dp(6));
        previewBox.addView(pr, lp);
        PanelStyle.apply(pr, PanelStyle.DEFAULT);

        if (previewMusic != null) previewMusic.stop();
        previewMusic = new MusicPanel(this, pr, previewMusicHost, true);
        previewMusic.start();
    }

    // ---- musik di pratinjau (lagu contoh, bisa diklik)

    private final Runnable previewMusicAutoClose = new Runnable() {
        @Override public void run() { closePreviewMusic(true); }
    };

    private final MusicPanel.Host previewMusicHost = new MusicPanel.Host() {
        @Override public void openMusic() { openPreviewMusic(); }
        @Override public void closeMusic() { closePreviewMusic(true); }
        @Override public void musicRestyle() {
            if (previewRoot == null) return;
            PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
            if (previewFps != null) previewFps.setColor(PanelStyle.accent(SettingsActivity.this));
        }
        @Override public void musicTouched() {
            ui.removeCallbacks(previewMusicAutoClose);
            if (previewMusicOpen) ui.postDelayed(previewMusicAutoClose, 9000);
        }
        @Override public boolean musicSheetOpen() { return previewMusicOpen; }
        @Override public void openApp(String pkg) { /* pratinjau: tidak membuka aplikasi sungguhan */ }
    };

    private void openPreviewMusic() {
        if (previewRoot == null || previewMusic == null) return;
        View sheet = previewRoot.findViewById(R.id.sheetMusic);
        View scrim = previewRoot.findViewById(R.id.musicScrim);
        previewMusicOpen = true;
        previewMusic.onSheetOpened();
        scrim.setVisibility(View.VISIBLE);
        sheet.animate().cancel();
        sheet.setVisibility(View.VISIBLE);
        sheet.setAlpha(0f);
        sheet.setTranslationY(dp(200));
        sheet.animate().alpha(1f).translationY(0f).setDuration(300).start();
        ui.removeCallbacks(previewMusicAutoClose);
        ui.postDelayed(previewMusicAutoClose, 9000);
    }

    private void closePreviewMusic(boolean animate) {
        ui.removeCallbacks(previewMusicAutoClose);
        if (previewRoot == null || !previewMusicOpen) return;
        previewMusicOpen = false;
        final View sheet = previewRoot.findViewById(R.id.sheetMusic);
        previewRoot.findViewById(R.id.musicScrim).setVisibility(View.GONE);
        sheet.animate().cancel();
        if (animate) {
            sheet.animate().alpha(0f).translationY(dp(200)).setDuration(200)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (!previewMusicOpen) sheet.setVisibility(View.GONE);
                        }
                    }).start();
        } else {
            sheet.setVisibility(View.GONE);
        }
        if (previewMusic != null) previewMusic.onSheetClosed();
    }

    // ---------------------------------------------------------------- warna sisi panel

    /** Warna sisi panel: satu warna (12 warna + geser sendiri), kombinasi gradasi, atau otomatis ikut mode daya. */
    private void buildColors(LinearLayout card) {
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.addView(Dz.t(this, "Warna sisi panel", 14.5f, Dz.ink(), 600));
        TextView d = Dz.t(this, "Warna garis tepi panel di dalam game.", 12, Dz.mut(), 400);
        d.setPadding(0, dp(2), 0, 0);
        card.addView(d);

        colorSeg = new DzSeg(this, new String[]{"Satu warna", "Kombinasi", "Otomatis"},
                prefs.getInt(PanelStyle.K_MODE, 0), 32, new DzSeg.OnPick() {
                    @Override public void pick(int m) {
                        prefs.edit().putInt(PanelStyle.K_MODE, m).apply();
                        PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                        rebuildColors();
                    }
                });
        card.addView(colorSeg, Dz.mw(this, 12));

        colorHolder = new LinearLayout(this);
        colorHolder.setOrientation(LinearLayout.VERTICAL);
        card.addView(colorHolder, Dz.mw(this, 12));

        LinearLayout hb = new LinearLayout(this);
        hb.setOrientation(LinearLayout.VERTICAL);
        hb.addView(Dz.t(this, "Warna sendiri", 12, Dz.mut(), 400));
        hueBar = new SeekBar(this);
        hueBar.setMax(359);
        ColorStateList pri = ColorStateList.valueOf(Dz.PRI);
        hueBar.setProgressTintList(pri);
        hueBar.setThumbTintList(pri);
        hueBar.setProgressBackgroundTintList(ColorStateList.valueOf(Dz.track()));
        float[] hsv = new float[3];
        Color.colorToHSV(prefs.getInt(PanelStyle.K_SINGLE, PanelStyle.SINGLE[0]), hsv);
        hueBar.setProgress(Math.round(hsv[0]) % 360);
        hueBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean user) {
                if (!user) return;
                prefs.edit().putInt(PanelStyle.K_MODE, 0)
                        .putInt(PanelStyle.K_SINGLE, Color.HSVToColor(new float[]{p, 0.78f, 1f})).apply();
                PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) { rebuildColors(); }
        });
        hb.addView(hueBar, Dz.mw(this, 4));
        hueBox = hb;
        card.addView(hb, Dz.mw(this, 12));
        rebuildColors();
    }

    private void rebuildColors() {
        final int mode = prefs.getInt(PanelStyle.K_MODE, 0);
        colorSeg.select(mode);
        colorHolder.removeAllViews();
        hueBox.setVisibility(mode == 0 ? View.VISIBLE : View.GONE);
        if (mode == 0) {
            int cur = prefs.getInt(PanelStyle.K_SINGLE, PanelStyle.SINGLE[0]);
            for (int r = 0; r < 3; r++) {
                LinearLayout row = Ui.hbox(this);
                for (int k = 0; k < 4; k++) {
                    final int col = PanelStyle.SINGLE[r * 4 + k];
                    boolean sel = (cur & 0xFFFFFF) == (col & 0xFFFFFF);
                    FrameLayout cell = new FrameLayout(this);
                    GradientDrawable g = new GradientDrawable();
                    g.setShape(GradientDrawable.OVAL);
                    g.setColor(col);
                    if (sel) g.setStroke(dp(3), Dz.ink());
                    View dot = new View(this);
                    dot.setBackground(g);
                    cell.addView(dot, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
                    cell.setContentDescription(PanelStyle.SINGLE_NAME[r * 4 + k]);
                    cell.setClickable(true);
                    Motion.press(cell);
                    cell.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            prefs.edit().putInt(PanelStyle.K_MODE, 0).putInt(PanelStyle.K_SINGLE, col).apply();
                            float[] h = new float[3];
                            Color.colorToHSV(col, h);
                            hueBar.setProgress(Math.round(h[0]) % 360);
                            PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                            rebuildColors();
                        }
                    });
                    row.addView(cell, Ui.lp(0, dp(48), 1f));
                }
                colorHolder.addView(row);
            }
        } else if (mode == 2) {
            LinearLayout row = Ui.hbox(this);
            for (int i = 0; i < 3; i++) {
                GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, PanelStyle.AUTO[i]);
                g.setCornerRadius(dp(12));
                TextView t = Dz.t(this, PanelStyle.POWER_NAME[i], 13, 0xFFFFFFFF, 700);
                t.setGravity(Gravity.CENTER);
                t.setShadowLayer(3, 0, 1, 0x99000000);
                t.setBackground(g);
                LinearLayout.LayoutParams lp = Ui.lp(0, dp(44), 1f);
                if (i > 0) lp.setMarginStart(dp(8));
                row.addView(t, lp);
            }
            colorHolder.addView(row);
        } else {
            int cur = prefs.getInt(PanelStyle.K_COMBO, 0);
            for (int r = 0; r < (PanelStyle.COMBO.length + 1) / 2; r++) {
                LinearLayout row = Ui.hbox(this);
                for (int k = 0; k < 2; k++) {
                    final int idx = r * 2 + k;
                    if (idx >= PanelStyle.COMBO.length) break;
                    int[] cs = PanelStyle.COMBO[idx];
                    GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                            cs.length == 1 ? new int[]{cs[0], cs[0]} : cs);
                    g.setCornerRadius(dp(12));
                    if (idx == cur) g.setStroke(dp(3), Dz.ink());
                    TextView t = Dz.t(this, PanelStyle.COMBO_NAME[idx], 13, 0xFFFFFFFF, 700);
                    t.setGravity(Gravity.CENTER);
                    t.setShadowLayer(3, 0, 1, 0x99000000);
                    t.setBackground(g);
                    t.setClickable(true);
                    Motion.press(t);
                    t.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            prefs.edit().putInt(PanelStyle.K_MODE, 1).putInt(PanelStyle.K_COMBO, idx).apply();
                            PanelStyle.apply(previewRoot, PanelStyle.DEFAULT);
                            rebuildColors();
                        }
                    });
                    LinearLayout.LayoutParams lp = Ui.lp(0, dp(44), 1f);
                    lp.topMargin = r == 0 ? 0 : dp(8);
                    if (k == 1) lp.setMarginStart(dp(8));
                    row.addView(t, lp);
                }
                colorHolder.addView(row);
            }
        }
    }
}
