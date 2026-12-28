package com.gameboost.app;

import android.app.Activity;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * Layar Rekam layar: mulai dan berhenti merekam tanpa membuka game, atur FPS, kualitas, dan suara,
 * lalu lihat rekaman terakhir. Perekamnya sama dengan yang dipakai panel di dalam game (RecordService).
 */
public class RekamActivity extends Activity {

    private static final String[] RES_SHORT = {"360p", "480p", "720p", "1080p", "1440p"};
    private static final int MAX_LIST = 6;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private boolean createdDark;

    private TextView timer, status, note, diagView;
    private DzBtn startBtn, stopBtn;
    private LinearLayout listCard;
    private DzSwitch swGame, swMic;

    private RecordService.Listener prev;
    private boolean listening = false;
    private boolean wasActive = false;
    private long startAskedAt = 0;
    private boolean audioWarned = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            h.postDelayed(this, 500);
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Tone.wrap(base));
    }

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        createdDark = Tone.dark;
        prefs = Prefs.get(this);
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
            return;
        }
        wasActive = RecordService.active;
        refresh();
        loadList();
        h.removeCallbacks(tick);
        h.postDelayed(tick, 500);
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(tick);
    }

    // Pendengar dipasang selama layar ini terlihat (dialog izin yang tembus pandang tidak menghentikannya),
    // supaya pesan "gagal" dari layar izin tetap sampai.
    @Override
    protected void onStart() {
        super.onStart();
        if (!listening) {
            prev = RecordService.listener;
            RecordService.listener = ls;
            listening = true;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (listening) {
            if (RecordService.listener == ls) RecordService.listener = prev;
            prev = null;
            listening = false;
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

    // ------------------------------------------------------------------------------ tampilan

    private void build(LinearLayout c) {
        c.addView(Dz.backHeader(this, "Rekam layar", "Rekam game kamu, masuk galeri", null));

        // status dan tombol
        LinearLayout box = SetelanKit.plainCard(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(16), dp(20), dp(16), dp(16));
        status = Dz.chip(this, "SIAP", Dz.chip(), Dz.chipInk(), 11.5f);
        box.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        timer = Dz.t(this, "00:00", 52, Dz.ink(), 800);
        timer.setLetterSpacing(-0.02f);
        timer.setGravity(Gravity.CENTER);
        box.addView(timer, Dz.mw(this, 12));
        note = Dz.body(this, "", 12.5f, Dz.mut());
        note.setGravity(Gravity.CENTER);
        box.addView(note, Dz.mw(this, 6));
        diagView = Dz.body(this, "", 11f, Dz.mut());
        diagView.setGravity(Gravity.CENTER);
        box.addView(diagView, Dz.mw(this, 6));

        startBtn = new DzBtn(this, DzBtn.PRIMARY, "Mulai rekam", R.drawable.dz_record, true);
        startBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startRecord(); }
        });
        box.addView(startBtn, Dz.mw(this, 16));
        stopBtn = new DzBtn(this, DzBtn.DANGER, "Berhenti dan simpan", R.drawable.dz_stop, true);
        stopBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { RecordService.stop(RekamActivity.this); }
        });
        stopBtn.setVisibility(View.GONE);
        box.addView(stopBtn, Dz.mw(this, 16));
        c.addView(box, Dz.mw(this, 0));

        TextView hint = Dz.body(this, "Android akan meminta izin tangkap layar setiap kali mulai. "
                + "Setelah itu buka game; rekaman jalan di latar belakang. Berhenti lewat tombol ini "
                + "atau ketuk notifikasi Merekam layar.", 12, Dz.mut());
        hint.setPadding(dp(8), dp(10), dp(8), 0);
        c.addView(hint);

        c.addView(Dz.groupLabel(this, "PENGATURAN REKAM"));
        c.addView(Dz.warnBanner(this, "Merekam menambah beban HP",
                "Di HP RAM kecil FPS game bisa turun sedikit. Mulai dari 720p dan 30 FPS."), Dz.mw(this, 0));

        LinearLayout set = SetelanKit.plainCard(this);
        set.setPadding(dp(14), dp(14), dp(14), dp(14));
        set.addView(Dz.t(this, "Frame rate", 14.5f, Dz.ink(), 600));
        DzSeg fpsSeg = new DzSeg(this, new String[]{"30 FPS", "60 FPS"},
                prefs.getInt(RecordService.PREF_FPS, 30) >= 60 ? 1 : 0, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) {
                prefs.edit().putInt(RecordService.PREF_FPS, i == 1 ? 60 : 30).apply();
                refresh();
                if (i == 1) Dz.toast(RekamActivity.this, "60 FPS lebih berat. Kalau HP tidak kuat, ukuran dikecilkan dulu supaya tetap 60 FPS.", 0);
            }
        });
        set.addView(fpsSeg, Dz.mw(this, 10));

        set.addView(Dz.t(this, "Kualitas", 14.5f, Dz.ink(), 600), Dz.mw(this, 18));
        int cur = prefs.getInt(RecordService.PREF_RES, RecordService.DEFAULT_RES);
        int idx = 2;
        for (int i = 0; i < RecordService.RES.length; i++) if (RecordService.RES[i] == cur) idx = i;
        DzSeg resSeg = new DzSeg(this, RES_SHORT, idx, 32, new DzSeg.OnPick() {
            @Override public void pick(int i) {
                prefs.edit().putInt(RecordService.PREF_RES, RecordService.RES[i]).apply();
                refresh();
            }
        });
        set.addView(resSeg, Dz.mw(this, 10));
        set.addView(Dz.body(this, "Tinggi layar HP-mu menjadi batas: kualitas tidak diperbesar dari layar asli.",
                12, Dz.mut()), Dz.mw(this, 8));
        c.addView(set, Dz.mw(this, 12));

        LinearLayout snd = SetelanKit.card(this);
        swGame = new DzSwitch(this);
        swGame.setChecked(prefs.getBoolean(RecordService.PREF_GAME, true), false);
        swGame.setContentDescription("Rekam suara game");
        View.OnClickListener tapGame = new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean on = !swGame.isChecked();
                prefs.edit().putBoolean(RecordService.PREF_GAME, on).apply();
                swGame.setChecked(on, true);
                refresh();
            }
        };
        addSwitchRow(snd, R.drawable.dz_play, Dz.PRI, "Suara game",
                "Android 10 ke atas. Sebagian game memblokirnya.", swGame, tapGame);

        swMic = new DzSwitch(this);
        swMic.setChecked(micOn(), false);
        swMic.setContentDescription("Rekam suara mikrofon");
        View.OnClickListener tapMic = new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (micOn()) {
                    prefs.edit().putBoolean(RecordService.PREF_MIC, false).apply();
                    swMic.setChecked(false, true);
                    refresh();
                    return;
                }
                PermKit.ask(RekamActivity.this, PermKit.MIC, new PermKit.Done() {
                    @Override public void run(boolean granted) {
                        if (granted) prefs.edit().putBoolean(RecordService.PREF_MIC, true).apply();
                        swMic.setChecked(micOn(), true);
                        refresh();
                    }
                });
            }
        };
        addSwitchRow(snd, R.drawable.dz_mic, Dz.BAD, "Mikrofon", "Untuk suara kamu saat main.", swMic, tapMic);
        c.addView(snd, Dz.mw(this, 12));

        c.addView(Dz.groupLabel(this, "REKAMAN TERAKHIR"));
        listCard = SetelanKit.card(this);
        c.addView(listCard, Dz.mw(this, 0));
        TextView where = Dz.body(this, "Tersimpan di Movies/GameBoost", 11.5f, Dz.mut());
        where.setGravity(Gravity.CENTER);
        where.setPadding(0, dp(10), 0, 0);
        c.addView(where);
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

    private boolean micOn() {
        return prefs.getBoolean(RecordService.PREF_MIC, false) && PermKit.has(this, PermKit.MIC);
    }

    // ------------------------------------------------------------------------------ aksi

    private void startRecord() {
        if (RecordService.active) return;
        startAskedAt = System.currentTimeMillis();
        audioWarned = false;
        if (RecordService.armed) {
            RecordService.start(this);          // izin sudah dipegang (mis. dari mode game): langsung rekam
            return;
        }
        try {
            startActivity(new Intent(this, RecordPermActivity.class).putExtra(RecordService.EX_ONESHOT, true));
        } catch (Exception e) {
            Dz.toast(this, "Tidak bisa membuka izin rekam", 2);
        }
    }

    private final RecordService.Listener ls = new RecordService.Listener() {
        @Override public void onStarted(boolean withAudio) {
            RecordService.Listener p = prev;
            if (p != null) p.onStarted(withAudio);
            boolean wantAudio = prefs.getBoolean(RecordService.PREF_GAME, true) || prefs.getBoolean(RecordService.PREF_MIC, false);
            if (wantAudio && !withAudio) {
                audioWarned = true;
                Dz.toast(RekamActivity.this, "Direkam tanpa suara (game memblokir atau izin suara belum ada)", 2);
            }
            refresh();
        }

        @Override public void onStopped(boolean saved, String message) {
            RecordService.Listener p = prev;
            if (p != null) p.onStopped(saved, message);
            String m = RecordService.MSG_NEED_PERM.equals(message)
                    ? "Izin rekam belum ada. Ketuk Mulai rekam lagi." : message;
            Dz.toast(RekamActivity.this, m == null ? "Rekaman berhenti" : m, saved ? 1 : 2);
            refresh();
            loadList();
        }
    };

    // ------------------------------------------------------------------------------ segarkan

    private static String clock(long sec) {
        long m = sec / 60, s = sec % 60;
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    private String audioText() {
        boolean g = prefs.getBoolean(RecordService.PREF_GAME, true);
        boolean m = micOn();
        if (g && m) return "suara game + mikrofon";
        if (g) return "suara game";
        if (m) return "mikrofon";
        return "tanpa suara";
    }

    private void refresh() {
        if (timer == null) return;
        boolean act = RecordService.active;
        if (act) {
            long sec = Math.max(0L, (System.currentTimeMillis() - RecordService.startedAt) / 1000L);
            timer.setText(clock(sec));
            status.setText("MEREKAM");
            status.setTextColor(Dz.BAD);
            status.setBackground(Dz.solid(this, Dz.tint(Dz.BAD, 0.14f), 99));
            String n = RecordService.curW + "x" + RecordService.curH + ", " + RecordService.curFps + " FPS";
            if (RecordService.liveFps > 0) n += " (nyata: " + RecordService.liveFps + ")";
            if (RecordService.fpsFellBack) n += ". HP ini tidak kuat 60 FPS, dipakai 30";
            note.setText(n);
            diagView.setText(RecordService.diag);
            startBtn.setVisibility(View.GONE);
            stopBtn.setVisibility(View.VISIBLE);
        } else {
            timer.setText("00:00");
            status.setText("SIAP");
            status.setTextColor(Dz.chipInk());
            status.setBackground(Dz.solid(this, Dz.chip(), 99));
            int res = prefs.getInt(RecordService.PREF_RES, RecordService.DEFAULT_RES);
            int fps = prefs.getInt(RecordService.PREF_FPS, 30) >= 60 ? 60 : 30;
            note.setText(res + "p, " + fps + " FPS, " + audioText());
            String last = RecordService.diag;
            if (last.length() > 0 && RecordService.measuredFps > 0) {
                last = "Rekaman terakhir: rata-rata " + RecordService.measuredFps + " FPS\n" + last;
            }
            diagView.setText(last);
            startBtn.setVisibility(View.VISIBLE);
            stopBtn.setVisibility(View.GONE);
        }
        // Rekaman baru mulai setelah kita yang memintanya: beri tahu, lalu pindah ke belakang supaya
        // halaman ini tidak ikut terekam. Membuka halaman ini saat sedang merekam tidak memicu ini.
        if (act && startAskedAt > 0 && System.currentTimeMillis() - startAskedAt < 30000L) {
            startAskedAt = 0;
            if (!audioWarned) Dz.toast(this, "Mulai merekam. Buka game kamu.", 1);
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && RecordService.active) moveTaskToBack(true);
                }
            }, 1400);
        }
        if (wasActive && !act) loadList();
        wasActive = act;
    }

    // ------------------------------------------------------------------------------ daftar rekaman

    private void loadList() {
        if (listCard == null) return;
        listCard.removeAllViews();
        int n = 0;
        if (Build.VERSION.SDK_INT >= 29) {
            Cursor cur = null;
            try {
                cur = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        new String[]{MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME,
                                MediaStore.Video.Media.DURATION, MediaStore.Video.Media.SIZE},
                        MediaStore.Video.Media.RELATIVE_PATH + " LIKE ? AND "
                                + MediaStore.Video.Media.IS_PENDING + " = 0",
                        new String[]{"Movies/GameBoost%"},
                        MediaStore.Video.Media.DATE_ADDED + " DESC");
                while (cur != null && cur.moveToNext() && n < MAX_LIST) {
                    addItem(cur.getLong(0), cur.getString(1), cur.getLong(2), cur.getLong(3));
                    n++;
                }
            } catch (Throwable ignored) {
            } finally {
                if (cur != null) {
                    try { cur.close(); } catch (Throwable ignored) { }
                }
            }
        }
        if (n == 0) {
            TextView e = Dz.body(this, Build.VERSION.SDK_INT >= 29 ? "Belum ada rekaman"
                    : "Rekaman ada di folder Movies milik GameBoost", 13, Dz.mut());
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(14), dp(20), dp(14), dp(20));
            listCard.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private void addItem(final long id, String name, long durMs, long bytes) {
        StringBuilder d = new StringBuilder();
        if (durMs > 0) d.append(clock(durMs / 1000L)).append(" · ");
        d.append(bytes >= 1_000_000L ? String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
                : Math.max(1L, bytes / 1000L) + " KB");
        FrameLayout tile = Dz.iconTile(this, R.drawable.dz_play, Dz.PRI, true, 38, 11);
        LinearLayout row = SetelanKit.row(this, tile, name == null ? "Rekaman" : name, d.toString(),
                SetelanKit.chev(this));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Uri u = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "video/mp4")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } catch (Exception e) {
                    Dz.toast(RekamActivity.this, "Tidak ada pemutar video", 2);
                }
            }
        });
        SetelanKit.press(row);
        SetelanKit.add(listCard, row);
    }
}
