package com.gameboost.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.widget.Toast;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Layanan mode game. Di tepi layar ada gagang tipis; geser ke dalam dan panel bergaya iOS
 * meluncur keluar dengan grafik CPU, GPU, RAM, internet, serta ikon baterai. Geser panel ke arah
 * tepi (atau ketuk di luar panel) untuk menyimpannya lagi. Saat berhenti, Jangan Ganggu dikembalikan.
 */
public class GameService extends Service {

    /** true selama mode game aktif. */
    public static volatile boolean running = false;
    /** true selama layanan siaga (aktif otomatis) berjalan. */
    public static volatile boolean watching = false;
    /** true jika semua notifikasi yang masuk harus dihapus (dibaca oleh GameNotifService). */
    public static volatile boolean blockNotifs = false;

    static final String ACTION_STOP = "com.gameboost.app.action.STOP";
    static final String ACTION_WATCH = "com.gameboost.app.action.WATCH";
    static final String ACTION_UNWATCH = "com.gameboost.app.action.UNWATCH";
    private static final String CHANNEL = "gameboost_mode";
    private static final String CHANNEL_WATCH = "gameboost_watch";
    private static final String CHANNEL_SUMMARY = "gameboost_summary";
    private static final String CHANNEL_CAPTURE = "gameboost_capture";
    private static final int NOTIF_ID = 7;
    private static final int NOTIF_SUMMARY_ID = 8;
    private static final int NOTIF_BREAK_ID = 9;
    private static final int NOTIF_SHOT_ID = 10;   // 10 = screenshot, 11 = rekaman
    private static final int CARD_W_PORTRAIT_DP = 352, CARD_W_LAND_DP = 352;
    private static final float PORTRAIT_SCALE = 0.62f;
    private int cardWDp = CARD_W_PORTRAIT_DP;
    private static final long AUTO_HIDE_MS = 12000;
    private static final long FIRST_HIDE_MS = 6000;
    private static final long SAMPLE_MS = 2000;
    private static final long WATCH_MS = 2000;
    private static final long AWAY_END_MS = 8000;       // game ditinggalkan selama ini = sesi otomatis selesai
    private static final long KILL_INTERVAL_MS = 20000;

    /** Satu kotak grafik di panel. */
    private static final class Metric {
        TextView value;
        SparkView spark;      // penyimpan riwayat (tidak digambar di panel); lembar detail menyalinnya
        MiniBar bar;
    }

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private View root, handle, card, btnClean;
    private ImageView icCollapse;
    private FpsRing ringFps;
    private SparkView fpsSpark;
    private TextView tvNetGame, tvNetLabel, tvRecStop;
    private NetProbe.Monitor netMon;
    private TextView tvGame;
    private String shownPkg = "";
    private View handleBar, handleCapsule;
    private android.animation.ObjectAnimator handlePulse, recPulse;
    private boolean battReceiverOn = false;
    private boolean netFocus = false;
    private WifiManager.WifiLock wifiLock;
    private ImageView icNetFocus;
    private TextView tvNetFocus;
    private TextView tvTemp, tvHint, tvBatt, tvBattLbl, tvToast, tvClean, tvFps;
    private boolean battCharging = false;
    private volatile int lastFps = -1;
    private final Metric[] metrics = new Metric[7];
    private static final int M_TEMP = 0, M_RAM = 1, M_PING = 2, M_BATT = 3, M_CPU = 4, M_GPU = 5, M_NET = 6;
    private final float[] curVal = {Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private TextView tvClock, tvLow, tvFrame, tvPlay, tvBreakBadge, tvPlayBig, tvNextBreak, tvRemindText;
    private TextView sheetTitle, sheetVal, sheetUnit, sheetChip, sheetMin, sheetAvg, sheetMax, sheetTip;
    private ImageView sheetIcon;
    private SparkView sheetSpark;
    private MiniBar barPlay;
    private View sheet, sheetPlay, sheetScrim, remind, remindCard, cardBody, liveRow, segs;
    private final TextView[] segViews = new TextView[3];
    private int sheetKey = -1;
    private boolean sheetOpen = false, playOpen = false, remindOn = false;
    private View sheetMusic, musicScrim;
    private boolean musicOpen = false;
    private MusicPanel music;
    private long breakAt = 0;
    // Peringatan waktu: lama main nyata (tanpa waktu di luar game, layar mati, atau saat istirahat).
    private static final long BREAK_TICK_MS = 5000;
    private long playedMs = 0, playTickAt = 0, alertBase = 0;
    private int alertLevel = 1;
    private boolean alertShowing = false, waktuWasOff = false;

    private boolean expanded = false;
    private boolean onRight = true;
    private boolean cleaning = false;
    private boolean recording = false, shooting = false, recBusy = false;
    private long recStart;
    private TextView tvRec;
    private ImageView icRec;
    private View btnRec;
    private final Runnable recTick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long sec = (System.currentTimeMillis() - recStart) / 1000;
            if (tvRec != null) tvRec.setText(String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60));
            handler.postDelayed(this, 1000);
        }
    };
    private int slop;
    private String gamePkg = "";
    private String netType = "";

    private HandlerThread sampleThread;
    private Handler sampleHandler;
    private SysStats stats;
    private volatile boolean sampling = false;

    // Catatan sesi (untuk ringkasan)
    private long sessionStart = 0;
    private Companion cat;
    private int startBatt = 0;
    private float peakTemp = 0f;
    private int cpuSum, cpuN, gpuSum, gpuN;
    private int sReq, sFrozen;
    private long sFreed;
    private boolean sBlocked;
    // Riwayat sesi: titik grafik tiap 15 detik (10 siklus tick x 1,5 detik).
    private static final int TRACE_EVERY_TICKS = 10;
    private long sessionWall = 0;
    private long lastEntryId = 0;
    private int traceTicks = 0;
    private volatile int lastCpu = -1;
    private final ArrayList<Integer> trPing = new ArrayList<>();
    private final ArrayList<Integer> trFps = new ArrayList<>();
    private final ArrayList<Integer> trTemp = new ArrayList<>();
    private final ArrayList<Integer> trCpu = new ArrayList<>();

    // Aktif otomatis
    private boolean autoStarted = false;
    private volatile boolean starting = false;
    private String suppressPkg = null;
    private String curFg = null;
    private long lastEventTs = 0;
    private int awayMs = 0;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            trackStats();
            refresh();
            handler.postDelayed(this, 1500);
        }
    };
    /** Baterai berubah (turun/naik): ikon di gagang dan di panel ikut berubah saat itu juga. */
    private final BroadcastReceiver battReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            updateBattery();
        }
    };
    private final Runnable hideToast = new Runnable() {
        @Override public void run() {
            if (tvToast != null) tvToast.setVisibility(View.GONE);
        }
    };
    private final Runnable autoHide = new Runnable() {
        @Override public void run() {
            if (sheetOpen || playOpen || remindOn || musicOpen) {
                handler.postDelayed(this, AUTO_HIDE_MS);
                return;
            }
            closePanel();
        }
    };
    private final Runnable sampleTask = new Runnable() {
        @Override public void run() {
            SysStats st = stats;
            if (!sampling || st == null) return;
            final SysStats.Snap snap = st.sample(getApplicationContext());
            if (expanded && !RecordService.active) lastFps = FpsMeter.read(gamePkg);   // berat: hanya saat panel terbuka
            handler.post(new Runnable() {
                @Override public void run() { applyStats(snap); }
            });
            Handler h = sampleHandler;
            if (sampling && h != null) h.postDelayed(this, SAMPLE_MS);
        }
    };
    /** Detak tiap 5 detik: menambah lama main nyata, lalu memunculkan peringatan bila batas terlewati. */
    private final Runnable breakTask = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = SystemClock.elapsedRealtime();
            boolean count = playTickAt > 0 && !alertShowing && !awayFromGame();
            if (count) playedMs += now - playTickAt;
            playTickAt = now;
            if (!WaktuPrefs.on(GameService.this)) {
                waktuWasOff = true;
                breakAt = 0;
                handler.postDelayed(this, BREAK_TICK_MS);
                return;
            }
            if (waktuWasOff) {   // dinyalakan lagi di tengah sesi: hitung dari sekarang
                waktuWasOff = false;
                alertBase = playedMs;
                alertLevel = 1;
            }
            long interval = (alertLevel == 1 ? WaktuPrefs.lim(GameService.this) : WaktuPrefs.repeat(GameService.this))
                    * 60000L;
            long left = alertBase + interval - playedMs;
            breakAt = now + Math.max(0, left);
            if (left <= 0 && !alertShowing) fireAlert();
            handler.postDelayed(this, BREAK_TICK_MS);
        }
    };

    private final Runnable watchTask = new Runnable() {
        @Override public void run() {
            try {
                watchTick();
            } catch (Exception ignored) {
            }
            if (watching) handler.postDelayed(this, WATCH_MS);
        }
    };

    // Penjaga: aplikasi latar belakang sering hidup lagi sendiri, jadi ditutup ulang berkala.
    private boolean killLoop = true;
    private boolean freezeMode = false;
    private volatile boolean killing = false;
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (killLoop && !killing) {
                killing = true;
                final Context app = getApplicationContext();
                final String game = gamePkg;
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            GameBooster.quickKill(app, game, freezeMode);
                            GameNotifService.clearAll();
                        } finally {
                            killing = false;
                        }
                    }
                }).start();
            }
            handler.postDelayed(this, KILL_INTERVAL_MS);
        }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    /** Nyalakan atau matikan layanan siaga sesuai setelan dan izin. Aman dipanggil berulang. */
    static void syncWatch(Context c) {
        boolean want = Prefs.flag(c, "auto") && PermHelper.hasUsageAccess(c);
        try {
            if (want && !watching) {
                Intent i = new Intent(c, GameService.class).setAction(ACTION_WATCH);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
                else c.startService(i);
            } else if (!want && watching) {
                c.startService(new Intent(c, GameService.class).setAction(ACTION_UNWATCH));
            }
        } catch (Exception ignored) {
        }
    }

    private boolean watchWanted() {
        return Prefs.flag(this, "auto") && PermHelper.hasUsageAccess(this);
    }

    private void goForeground(Notification n) {
        // Android 14+ mewajibkan tipe layanan foreground.
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;

        if (ACTION_STOP.equals(action)) {
            if (running) {
                suppressPkg = gamePkg;
                endGame(false);
            } else if (!watching) {
                stopSelf();
            }
            return watching ? START_STICKY : START_NOT_STICKY;
        }

        if (ACTION_UNWATCH.equals(action)) {
            stopWatching();
            if (!running) {
                goForeground(buildWatchNotification());
                stopForeground(true);
                stopSelf();
            }
            return START_NOT_STICKY;
        }

        if (ACTION_WATCH.equals(action) || intent == null || intent.getStringExtra(MainActivity.EXTRA_GAME) == null) {
            if (!running) goForeground(buildWatchNotification());
            if (!watchWanted()) {
                stopWatching();
                if (!running) {
                    stopForeground(true);
                    stopSelf();
                }
                return START_NOT_STICKY;
            }
            startWatching();
            return START_STICKY;
        }

        beginGame(SessionRunner.Result.fromIntent(intent), false);
        return watching ? START_STICKY : START_NOT_STICKY;
    }

    // ---------------------------------------------------------------- mulai / selesai mode game

    private void beginGame(SessionRunner.Result p, boolean auto) {
        if (running) return;
        gamePkg = p.pkg == null ? "" : p.pkg;
        killLoop = p.kill;
        blockNotifs = p.notif;
        freezeMode = p.freezeOn;
        netFocus = p.netOk;
        autoStarted = auto;
        awayMs = 0;
        Prefs.get(this).edit().remove(PanelStyle.K_POWER).apply();   // mode daya mulai dari setelan Mode performa

        goForeground(buildNotification());
        running = true;

        sessionStart = SystemClock.elapsedRealtime();
        startCat();
        sessionWall = System.currentTimeMillis();
        lastEntryId = 0;
        traceTicks = 0;
        lastCpu = -1;
        trPing.clear();
        trFps.clear();
        trTemp.clear();
        trCpu.clear();
        startBatt = SysInfo.battery(this).level;
        peakTemp = 0f;
        cpuSum = cpuN = gpuSum = gpuN = 0;
        sReq = p.requested;
        sFrozen = p.frozen;
        sFreed = p.freedMb;
        sBlocked = p.notif;
        GameNotifService.resetMissed();

        if (Prefs.flag(this, "netfocus") && wifiLock == null) acquireWifiLock();
        if (blockNotifs) GameNotifService.clearAll();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, KILL_INTERVAL_MS);
        playedMs = 0;
        playTickAt = 0;
        waktuWasOff = false;
        alertShowing = false;
        scheduleBreak();

        if (p.overlay && canDraw() && root == null) {
            try {
                showPanel();
                if (root != null) openPanel(FIRST_HIDE_MS);   // tampil sebentar lalu masuk ke tepi
            } catch (Throwable e) {
                // Panel tidak boleh membuat layanan (dan game) ikut terganggu.
                android.util.Log.e("GameBoost", "panel gagal", e);
                try {
                    if (root != null && wm != null) wm.removeView(root);
                } catch (Throwable ignored) {
                }
                releaseMusic();
                root = null;
                expanded = false;
                android.widget.Toast.makeText(this, "Panel gagal dibuat: " + e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : " - " + e.getMessage()), android.widget.Toast.LENGTH_LONG).show();
            }
        }
        // Data grafik terus dicatat selama mode game, walau panel sedang tersimpan di tepi layar.
        if (root != null && !sampling) startSampling();
        if (root != null || cat != null) startNetMon();
        handler.removeCallbacks(tick);
        handler.post(tick);
        if (root != null && p.requested > 0) {
            toastIcon(String.format(Locale.US, "%d aplikasi dihentikan  •  RAM +%d MB",
                    p.requested, p.freedMb), R.drawable.ic_check, R.color.ok);
        }
    }

    /** Akhiri mode game: pulihkan semuanya, simpan ringkasan, lalu kembali siaga atau berhenti. */
    private void endGame(boolean fromDestroy) {
        if (!running) return;
        running = false;
        blockNotifs = false;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(hideToast);
        handler.removeCallbacks(autoHide);
        handler.removeCallbacks(watchdog);
        handler.removeCallbacks(breakTask);
        handler.removeCallbacks(clockTask);
        AlertOverlay.dismiss();
        alertShowing = false;
        stopCat();
        stopSampling();
        stopNetMon();
        RecordService.disarm(this);
        if (wifiLock != null) {
            try {
                if (wifiLock.isHeld()) wifiLock.release();
            } catch (Exception ignored) {
            }
            wifiLock = null;
        }
        if (battReceiverOn) {
            try {
                unregisterReceiver(battReceiver);
            } catch (Exception ignored) {
            }
            battReceiverOn = false;
        }
        if (sampleThread != null) {
            sampleThread.quitSafely();
            sampleThread = null;
            sampleHandler = null;
        }
        stopHandleAnim();
        if (recPulse != null) {
            recPulse.cancel();
            recPulse = null;
        }
        if (root != null && wm != null) {
            try {
                wm.removeView(root);
            } catch (Exception ignored) {
            }
        }
        releaseMusic();
        root = null;
        expanded = false;

        GameBooster.restoreDnd(this);
        // Pulihkan aplikasi yang dibekukan dan setelan performa (butuh Shizuku, jadi di thread lain).
        final Context appCtx = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() { GameBooster.restoreSession(appCtx); }
        }).start();

        long ms = SystemClock.elapsedRealtime() - sessionStart;
        Map<String, Integer> missed = GameNotifService.takeMissed();
        try {
            saveSummary(ms, missed);
        } catch (Exception ignored) {
        }
        autoStarted = false;

        if (fromDestroy) return;
        if (watchWanted()) {
            goForeground(buildWatchNotification());
        } else {
            stopForeground(true);
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        stopWatching();
        if (running) endGame(true);
        handler.removeCallbacksAndMessages(null);
        stopSampling();
        if (sampleThread != null) {
            sampleThread.quitSafely();
            sampleThread = null;
        }
        RecordService.disarm(this);
        if (RecordService.listener == recListener) RecordService.listener = null;
        stopForeground(true);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- aktif otomatis

    private void startWatching() {
        if (watching) return;
        watching = true;
        lastEventTs = System.currentTimeMillis() - 60000;
        handler.removeCallbacks(watchTask);
        handler.post(watchTask);
    }

    private void stopWatching() {
        watching = false;
        handler.removeCallbacks(watchTask);
    }

    /** Aplikasi yang sedang di layar, dibaca dari peristiwa penggunaan (butuh Akses penggunaan). */
    private String pollForeground() {
        UsageStatsManager u = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        if (u == null) return curFg;
        long now = System.currentTimeMillis();
        UsageEvents ev = u.queryEvents(Math.max(lastEventTs, now - 60000), now);
        UsageEvents.Event e = new UsageEvents.Event();
        while (ev != null && ev.hasNextEvent()) {
            ev.getNextEvent(e);
            int t = e.getEventType();
            if (t == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                curFg = e.getPackageName();
            } else if (t == UsageEvents.Event.MOVE_TO_BACKGROUND && e.getPackageName().equals(curFg)) {
                curFg = null;
            }
        }
        lastEventTs = now;
        return curFg;
    }

    private boolean isTransientFg(String pkg) {
        return pkg.equals(getPackageName()) || pkg.equals("com.android.systemui");
    }

    private void watchTick() {
        if (!watchWanted()) {
            stopWatching();
            if (!running) {
                stopForeground(true);
                stopSelf();
            }
            return;
        }
        String fg = pollForeground();
        if (suppressPkg != null && fg != null && !fg.equals(suppressPkg)) suppressPkg = null;

        if (!running) {
            if (!starting && fg != null && !fg.equals(suppressPkg) && GameDetect.isMine(this, fg)) {
                startAuto(fg);
            }
        } else if (autoStarted) {
            if (fg == null || fg.equals(gamePkg) || isTransientFg(fg)
                    || SystemClock.elapsedRealtime() < musicAwayUntil) {
                awayMs = 0;
            } else {
                awayMs += WATCH_MS;
                if (awayMs >= AWAY_END_MS) endGame(false);
            }
        }
    }

    private void startAuto(final String pkg) {
        starting = true;
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                SessionRunner.Result r = null;
                try {
                    r = SessionRunner.run(app, pkg, null, false);
                } catch (Throwable ignored) {
                }
                final SessionRunner.Result done = r;
                handler.post(new Runnable() {
                    @Override public void run() {
                        starting = false;
                        if (done == null) suppressPkg = pkg;      // gagal: jangan dicoba terus tiap 2 detik
                        else if (!running && watching) beginGame(done, true);
                    }
                });
            }
        }).start();
    }

    // ---------------------------------------------------------------- ringkasan sesi

    private String labelOf(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    private void saveSummary(long ms, Map<String, Integer> missed) {
        if (ms < 15000) return;                       // sesi sangat singkat tidak perlu dirangkum
        List<String> lines = new ArrayList<>();

        int battNow = SysInfo.battery(this).level;
        String l1 = "Main " + SessionStats.duration(ms);
        if (startBatt - battNow > 0) l1 += "  •  baterai −" + (startBatt - battNow) + "%";
        lines.add(l1);

        String l2 = "";
        if (sFreed > 0) l2 += "RAM +" + sFreed + " MB";
        if (sFrozen > 0 || sReq > 0) {
            if (!l2.isEmpty()) l2 += "  •  ";
            l2 += sFrozen > 0 ? sFrozen + " aplikasi dibekukan" : sReq + " aplikasi dihentikan";
        }
        if (!l2.isEmpty()) lines.add(l2);

        String l3 = String.format(Locale.US, "Suhu tertinggi %.1f°C", peakTemp);
        if (cpuN > 0) l3 += "  •  CPU rata-rata " + (cpuSum / cpuN) + "%";
        if (gpuN > 0) l3 += "  •  GPU rata-rata " + (gpuSum / gpuN) + "%";
        if (peakTemp > 0f || cpuN > 0) lines.add(l3);

        if (sBlocked) {
            int total = 0;
            for (int v : missed.values()) total += v;
            if (total == 0) {
                lines.add("Tidak ada notifikasi yang terlewat");
            } else {
                List<Map.Entry<String, Integer>> es = new ArrayList<>(missed.entrySet());
                Collections.sort(es, new Comparator<Map.Entry<String, Integer>>() {
                    @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                        return b.getValue() - a.getValue();
                    }
                });
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < es.size() && i < 3; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(labelOf(es.get(i).getKey())).append(' ').append(es.get(i).getValue());
                }
                if (es.size() > 3) sb.append(", dll.");
                lines.add("Kamu melewatkan " + total + " notifikasi: " + sb);
            }
        }

        StringBuilder body = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) body.append('\n');
            body.append(lines.get(i));
        }
        String title = "Sesi terakhir  •  " + labelOf(gamePkg);
        SessionStats.save(this, title, body.toString(), System.currentTimeMillis());
        saveHistory(ms, battNow, missed);
        postSimpleNotification(NOTIF_SUMMARY_ID, "Sesi selesai  •  " + labelOf(gamePkg), body.toString());
    }

    /** Simpan sesi ke riwayat (halaman Catatan). Gagal menyimpan tidak boleh mengganggu apa pun. */
    private void saveHistory(long ms, int battNow, Map<String, Integer> missed) {
        try {
            SessionLog.Entry e = new SessionLog.Entry();
            e.id = sessionWall;
            e.pkg = gamePkg == null ? "" : gamePkg;
            e.label = labelOf(gamePkg);
            e.durMs = ms;
            e.battStart = startBatt;
            e.battEnd = battNow;
            e.peakTemp = peakTemp;
            e.cpuAvg = cpuN > 0 ? cpuSum / cpuN : -1;
            e.gpuAvg = gpuN > 0 ? gpuSum / gpuN : -1;
            e.ramMb = sFreed;
            e.frozen = sFrozen;
            e.requested = sReq;
            int total = 0;
            for (int v : missed.values()) total += v;
            e.missed = total;
            e.missedTop = topMissed(missed, 2);
            addTracePoint(SysInfo.battery(this).tempC);       // titik terakhir saat sesi berakhir
            e.ping = SessionLog.copy(trPing);
            e.fps = SessionLog.copy(trFps);
            e.temp10 = SessionLog.copy(trTemp);
            e.cpu = SessionLog.copy(trCpu);
            if (SessionLog.save(this, e)) lastEntryId = e.id;
        } catch (Throwable t) {
            android.util.Log.w("GameBoost", "riwayat sesi gagal disimpan", t);
        }
    }

    /** "WhatsApp 7, Instagram 3" untuk n aplikasi terbanyak. */
    private String topMissed(Map<String, Integer> missed, int n) {
        List<Map.Entry<String, Integer>> es = new ArrayList<>(missed.entrySet());
        Collections.sort(es, new Comparator<Map.Entry<String, Integer>>() {
            @Override public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                return b.getValue() - a.getValue();
            }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < es.size() && i < n; i++) {
            if (i > 0) sb.append(", ");
            sb.append(labelOf(es.get(i).getKey())).append(' ').append(es.get(i).getValue());
        }
        return sb.toString();
    }

    private void trackStats() {
        float t = SysInfo.battery(this).tempC;
        if (t > peakTemp) peakTemp = t;
        // Satu titik grafik riwayat tiap 15 detik, plus satu titik di awal (tick ke-2) dan satu di akhir sesi.
        traceTicks++;
        if (traceTicks % TRACE_EVERY_TICKS == 0 || traceTicks == 2) addTracePoint(t);
    }

    /** Tambah satu titik riwayat: ping, FPS, suhu, CPU (-1 = tidak terbaca). */
    private void addTracePoint(float t) {
        if (trPing.size() >= SessionLog.MAX_POINTS) return;
        int ping = -1;
        NetProbe.Monitor m = netMon;
        if (m != null) {
            NetProbe.Snapshot ns = m.snapshot();
            if (ns.online && ns.ok >= 1 && ns.avg >= 0) ping = (int) Math.round(ns.avg);
        }
        trPing.add(ping);
        trFps.add(expanded && lastFps >= 0 ? lastFps : -1);
        trTemp.add(t > 0f ? Math.round(t * 10f) : -1);
        trCpu.add(lastCpu);
    }

    // ---------------------------------------------------------------- pengingat istirahat

    /** Mulai hitungan baru dari sekarang: peringatan ke-1 setelah batas main (WaktuPrefs.lim) menit main nyata. */
    private void scheduleBreak() {
        handler.removeCallbacks(breakTask);
        if (!WaktuPrefs.on(this)) {
            waktuWasOff = true;
            breakAt = 0;
        } else {
            waktuWasOff = false;
            long now = SystemClock.elapsedRealtime();
            alertBase = playedMs;
            alertLevel = 1;
            breakAt = now + WaktuPrefs.lim(this) * 60000L;
        }
        playTickAt = SystemClock.elapsedRealtime();
        handler.postDelayed(breakTask, BREAK_TICK_MS);
    }

    /** Game tidak sedang di layar (aplikasi lain di depan) atau layar mati: lama main tidak bertambah. */
    private boolean awayFromGame() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return true;
            if (!PermHelper.hasUsageAccess(this) || gamePkg == null || gamePkg.isEmpty()) return false;
            String fg = pollForeground();
            return fg != null && !fg.equals(gamePkg) && !isTransientFg(fg);
        } catch (Throwable e) {
            return false;
        }
    }

    /** Waktunya peringatan: kartu di atas game bila boleh, kalau tidak notifikasi (bila boleh). */
    private void fireAlert() {
        final int lv = alertLevel;
        final long minPlayed = playedMs / 60000L;
        vibrate(250);
        boolean shown = false;
        if (WaktuPrefs.card(this) && PermHelper.canOverlay(this)) {
            shown = AlertOverlay.show(this, lv, playedMs, new AlertOverlay.Listener() {
                @Override public void onContinue() {
                    alertShowing = false;
                    alertBase = playedMs;
                    alertLevel = Math.min(3, lv + 1);
                    playTickAt = SystemClock.elapsedRealtime();
                }
                @Override public void onBreakStart() {
                    alertShowing = true;
                }
                @Override public void onBreakFinished() {
                    vibrate(400);
                }
                @Override public void onBreakDone() {
                    alertShowing = false;
                    alertBase = playedMs;
                    alertLevel = 1;
                    playTickAt = SystemClock.elapsedRealtime();
                }
                @Override public void onDismissed() {
                    alertShowing = false;
                    playTickAt = SystemClock.elapsedRealtime();
                }
            });
            if (shown) alertShowing = true;
        }
        if (!shown) {
            if (WaktuPrefs.notif(this) && PermHelper.hasNotifPerm(this)) {
                postSimpleNotification(NOTIF_BREAK_ID, AlertOverlay.title(lv),
                        AlertOverlay.message(this, lv) + " " + AlertOverlay.playedText(minPlayed) + ".");
            }
            // Tanpa kartu: dianggap dilewati, naik ke level berikutnya.
            alertBase = playedMs;
            alertLevel = Math.min(3, lv + 1);
        }
    }

    @SuppressWarnings("deprecation")
    private void vibrate(long ms) {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- notifikasi

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Mode game",
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), piFlags);
        Intent stop = new Intent(this, GameService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stop, piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Mode game aktif")
                .setContentText("Ketuk untuk membuka GameBoost")
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(0, "Hentikan", stopPi);
        return b.build();
    }

    /** Notifikasi saat siaga: menunggu game dibuka. */
    @SuppressWarnings("deprecation")
    private Notification buildWatchNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_WATCH, "Siaga otomatis",
                    NotificationManager.IMPORTANCE_MIN);
            nm.createNotificationChannel(ch);
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), piFlags);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_WATCH)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("GameBoost siaga")
                .setContentText("Mode game nyala otomatis saat game dibuka")
                .setContentIntent(open)
                .setOngoing(true);
        return b.build();
    }

    /** Notifikasi biasa (ringkasan sesi, pengingat istirahat). */
    @SuppressWarnings("deprecation")
    private void postSimpleNotification(int id, String title, String text) {
        postNotification(id, title, text, false);
    }

    /** Notifikasi tanpa suara dan tanpa pop-up (hasil foto/rekam saat sedang main). */
    private void postQuietNotification(int id, String title, String text) {
        postNotification(id, title, text, true);
    }

    @SuppressWarnings("deprecation")
    private void postNotification(int id, String title, String text, boolean quiet) {
        try {
            String channel = quiet ? CHANNEL_CAPTURE : CHANNEL_SUMMARY;
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = quiet
                        ? new NotificationChannel(CHANNEL_CAPTURE, "Hasil foto dan rekam",
                                NotificationManager.IMPORTANCE_LOW)
                        : new NotificationChannel(CHANNEL_SUMMARY, "Ringkasan sesi",
                                NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
            }
            if (Build.VERSION.SDK_INT >= 33 && !PermHelper.hasNotifPerm(this)) return;
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent openIntent = new Intent(this, MainActivity.class);
            if (id == NOTIF_SUMMARY_ID && lastEntryId > 0) {
                openIntent = new Intent(this, SessionDetailActivity.class)
                        .putExtra(SessionDetailActivity.EXTRA_ID, lastEntryId)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            }
            PendingIntent open = PendingIntent.getActivity(this, 2, openIntent, piFlags);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, channel)
                    : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_stat)
                    .setContentTitle(title)
                    .setContentText(text.split("\n")[0])
                    .setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .setAutoCancel(true);
            nm.notify(id, b.build());
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- jendela mengambang

    private boolean canDraw() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @SuppressWarnings("deprecation")
    private int[] screen() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    private void applyLayout() {
        if (root == null) return;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Exception ignored) {
        }
    }

    private Metric addMetric(int valueId, int barId, float fixedMax, float autoFloor) {
        Metric m = new Metric();
        m.value = root.findViewById(valueId);
        m.bar = root.findViewById(barId);
        m.spark = new SparkView(this);
        m.spark.setFixedMax(fixedMax, autoFloor);
        return m;
    }

    private void showPanel() {
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        ContextWrapper themed = new ContextThemeWrapper(this, R.style.Theme_GameBoost);
        root = LayoutInflater.from(themed).inflate(R.layout.overlay_panel, null);

        handle = root.findViewById(R.id.handle);
        card = root.findViewById(R.id.card);
        icCollapse = root.findViewById(R.id.icCollapse);
        ringFps = root.findViewById(R.id.fpsRing);
        fpsSpark = root.findViewById(R.id.fpsSpark);
        if (fpsSpark != null) { fpsSpark.setColor(PanelStyle.accent(this)); fpsSpark.setFixedMax(70f, 1f); }
        tvNetGame = root.findViewById(R.id.tvNetGame);
        tvNetLabel = root.findViewById(R.id.tvNetLabel);
        tvRecStop = root.findViewById(R.id.tvRecStop);
        tvGame = root.findViewById(R.id.tvGame);
        handleBar = root.findViewById(R.id.handleBar);
        handleCapsule = root.findViewById(R.id.handleCapsule);
        icNetFocus = root.findViewById(R.id.icNetFocus);
        tvNetFocus = root.findViewById(R.id.tvNetFocus);
        tvTemp = root.findViewById(R.id.tvTemp);
        tvHint = root.findViewById(R.id.tvHint);
        tvBatt = root.findViewById(R.id.tvBatt);
        tvBattLbl = root.findViewById(R.id.tvBattLbl);
        tvFps = root.findViewById(R.id.tvFps);
        cardBody = root.findViewById(R.id.cardBody);
        tvToast = root.findViewById(R.id.tvToast);
        tvClean = root.findViewById(R.id.tvClean);
        btnClean = root.findViewById(R.id.btnClean);
        btnRec = root.findViewById(R.id.btnRec);
        tvRec = root.findViewById(R.id.tvRec);
        icRec = root.findViewById(R.id.icRec);
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        onRight = !Prefs.flag(this, "panel_left");

        metrics[M_TEMP] = addMetric(R.id.tvTemp, R.id.barTemp, 0f, 20f);
        metrics[M_RAM] = addMetric(R.id.tvRam, R.id.barRam, 100f, 1f);
        metrics[M_PING] = addMetric(R.id.tvNetGame, R.id.barPing, 0f, 20f);
        metrics[M_BATT] = addMetric(R.id.tvBatt, R.id.barBatt, 100f, 1f);
        metrics[M_CPU] = addMetric(R.id.tvCpu, R.id.barCpu, 100f, 1f);
        metrics[M_GPU] = addMetric(R.id.tvGpu, R.id.barGpu, 100f, 1f);
        metrics[M_NET] = addMetric(R.id.tvNetSpeed, R.id.barNet, 0f, 64f);   // skala otomatis (KB/s)
        bindExtras();

        // Panah tutup menunjuk ke arah tepi tempat panel menempel.
        icCollapse.setRotation(onRight ? 0f : 180f);
        if (!onRight) {
            ((LinearLayout.LayoutParams) handleCapsule.getLayoutParams()).gravity = Gravity.START;
            handleCapsule.setScaleX(-1f);
        }

        int type = Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,   // layar tidak redup saat main
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | (onRight ? Gravity.END : Gravity.START);
        lp.x = 0;
        lp.y = Prefs.get(this).getInt("panel_y", dp(96));

        handle.setOnTouchListener(new HandleTouch());
        card.setOnTouchListener(new CardTouch());
        PanelScroll ps = root.findViewById(R.id.cardScroll);
        if (ps != null) ps.side = new CardTouch();
        // Ketukan di luar panel (masuk ke game) menyimpan panel kembali.
        root.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE && expanded) closePanel();
                return false;
            }
        });

        root.findViewById(R.id.btnCollapse).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closePanel(); }
        });
        root.findViewById(R.id.btnStop).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                // Akhiri sesi saja; layanan siaga (aktif otomatis) tetap hidup.
                handler.post(new Runnable() {
                    @Override public void run() {
                        suppressPkg = gamePkg;
                        endGame(false);
                    }
                });
            }
        });
        btnClean.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cleanNow(); }
        });
        root.findViewById(R.id.btnShot).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { takeShot(); }
        });
        btnRec.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleRecord(); }
        });
        wireExtras();
        applyAdapt();
        PanelStyle.apply(root, PanelStyle.opacity(this));
        music = new MusicPanel(this, root, musicHost);
        music.start();
        Motion.pressAll(card);
        RecordService.listener = recListener;
        recording = RecordService.active;
        recStart = RecordService.startedAt;
        if (recording) handler.post(recTick);
        updateRecUi();

        card.setVisibility(View.GONE);
        handle.setVisibility(View.VISIBLE);
        handle.setAlpha(0.8f);
        try {
            wm.addView(root, lp);
        } catch (Exception e) {
            releaseMusic();
            root = null;
            return;
        }

        if (!battReceiverOn) {
            registerReceiver(battReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            battReceiverOn = true;
        }
        updateBattery();
        updateNetChip();
        startHandleAnim();

        // Gagang di tepi layar tidak boleh dikalahkan oleh gestur "kembali" sistem (Android 10+).
        if (Build.VERSION.SDK_INT >= 29) {
            root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                     int ol, int ot, int orr, int ob) {
                    v.setSystemGestureExclusionRects(
                            Collections.singletonList(new Rect(0, 0, r - l, b - t)));
                }
            });
        }
    }

    /** Geser gagang ke dalam untuk membuka panel; geser naik/turun untuk memindahkan posisinya. */
    private final class HandleTouch implements View.OnTouchListener {
        private float downX, downY;
        private int startY;
        private boolean vertical, opened;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startY = lp.y;
                    vertical = false;
                    opened = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    float inward = onRight ? -dx : dx;
                    if (!vertical && !opened) {
                        if (inward > slop * 1.5f && inward > Math.abs(dy)) {
                            opened = true;
                            openPanel(AUTO_HIDE_MS);
                        } else if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(inward)) {
                            vertical = true;
                        }
                    }
                    if (vertical) {
                        lp.y = startY + Math.round(dy);
                        clampY();
                        applyLayout();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (vertical) {
                        Prefs.get(GameService.this).edit().putInt("panel_y", lp.y).apply();
                    } else if (!opened) {
                        openPanel(AUTO_HIDE_MS);          // ketukan biasa juga membuka
                    }
                    return true;
                default:
                    return true;
            }
        }
    }

    /** Geser panel ke arah tepi untuk menyimpannya; berhenti di tengah akan kembali terbuka. */
    private final class CardTouch implements View.OnTouchListener {
        private float downX;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            float w = dp(cardWDp);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    handler.removeCallbacks(autoHide);
                    card.animate().cancel();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float out = onRight ? e.getRawX() - downX : downX - e.getRawX();
                    card.setTranslationX((onRight ? 1 : -1) * Math.max(0f, Math.min(out, w)));
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float out = onRight ? e.getRawX() - downX : downX - e.getRawX();
                    if (out > w * 0.3f) {
                        closePanel();
                    } else {
                        card.animate().translationX(0f).setDuration(180)
                                .setInterpolator(new DecelerateInterpolator()).start();
                        scheduleAutoHide(AUTO_HIDE_MS);
                    }
                    return true;
                }
                default:
                    return true;
            }
        }
    }

    private void clampY() {
        if (root == null) return;
        int[] s = screen();
        int h = root.getHeight();
        lp.y = Math.max(0, Math.min(lp.y, Math.max(0, s[1] - h)));
    }

    /** Panel meluncur dari tepi layar ke dalam. */
    private void openPanel(long hideAfterMs) {
        if (root == null) return;
        if (expanded) {
            scheduleAutoHide(hideAfterMs);
            return;
        }
        expanded = true;
        float w = dp(cardWDp);
        handle.setVisibility(View.GONE);
        card.setVisibility(View.VISIBLE);
        card.setTranslationX(onRight ? w : -w);
        card.setAlpha(0.4f);
        boolean anim = Motion.enabled(this);
        card.animate().translationX(0f).alpha(1f).setDuration(anim ? 340 : 0)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.7f)).start();
        stopHandleAnim();
        LedBorder led = PanelStyle.led(card);
        if (led != null) led.start();
        handler.removeCallbacks(clockTask);
        handler.post(clockTask);
        if (anim) {
            ViewGroup cg = (ViewGroup) cardBody;
            int k = 0;
            for (int i = 0; i < cg.getChildCount(); i++) {
                View ch = cg.getChildAt(i);
                if (ch.getVisibility() != View.VISIBLE) continue;
                Motion.rise(ch, 60L + 70L * k++);
            }
            if (ringFps != null) ringFps.replay();
        }
        root.post(new Runnable() {
            @Override public void run() {
                fitScale();
                clampY();
                applyLayout();
            }
        });
        refresh();
        if (music != null) music.onPanelShown();
        scheduleAutoHide(hideAfterMs);
    }

    /** Panel meluncur kembali ke tepi layar dan tinggal gagang tipisnya. */
    private void closePanel() {
        if (root == null || !expanded) return;
        expanded = false;
        handler.removeCallbacks(autoHide);
        float w = dp(cardWDp);
        card.animate().cancel();
        card.animate().translationX(onRight ? w : -w).alpha(0f).setDuration(Motion.enabled(this) ? 220 : 0)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.3f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (root == null || expanded) return;
                        card.setVisibility(View.GONE);
                        card.setTranslationX(0f);
                        LedBorder led = PanelStyle.led(card);
                        if (led != null) led.stop();
                        handler.removeCallbacks(clockTask);
                        hideOverlaysNow();
                        handle.setVisibility(View.VISIBLE);
                        handle.setAlpha(0f);
                        handle.animate().alpha(0.8f).setDuration(220).start();
                        startHandleAnim();
                    }
                }).start();
    }

    private void scheduleAutoHide(long ms) {
        handler.removeCallbacks(autoHide);
        handler.postDelayed(autoHide, ms);
    }

    // ---------------------------------------------------------------- tampilan baru: kotak, detail, mode daya, pengingat

    private static final String[] M_TITLE = {"Suhu perangkat", "Memori RAM", "Latensi jaringan", "Baterai",
            "Beban CPU", "Beban GPU", "Kecepatan unduh"};
    private static final int[] M_ICON = {R.drawable.ic_thermo, R.drawable.ic_ram, R.drawable.ic_wifi,
            R.drawable.ic_battery, R.drawable.ic_cpu, R.drawable.ic_sparkle, R.drawable.ic_arrow_down};
    private static final String[] M_UNIT = {"°C", "% terpakai", "ms", "%", "%", "%", ""};
    private static final float[] M_FIXED = {0f, 100f, 0f, 100f, 100f, 100f, 0f};
    private static final float[] M_FLOOR = {20f, 1f, 20f, 1f, 1f, 1f, 64f};
    private static final String[][] M_LABEL = {
            {"Normal", "Hangat", "Panas"},
            {"Lega", "Sedang", "Hampir penuh"},
            {"Sangat baik", "Cukup baik", "Lag"},
            {"Aman", "Sedang", "Rendah"},
            {"Ringan", "Sibuk", "Penuh"},
            {"Ringan", "Sibuk", "Penuh"},
            {"Aktif", "Diam", "Diam"}};
    private static final String[][] M_TIP = {
            {"Suhu aman untuk bermain lama.", "Mulai hangat. Lepas casing atau turunkan kecerahan layar.",
                    "Terlalu panas. Istirahatkan HP sebentar agar tidak lemot."},
            {"Memori masih lega, game berjalan lancar.", "Pemakaian sedang. Ketuk Bersihkan RAM agar lebih lega.",
                    "Hampir penuh. Bersihkan RAM sekarang."},
            {"Koneksi stabil, aman untuk bermain online.", "Cukup baik, sesekali terasa delay.",
                    "Lag terasa. Dekati router atau hentikan unduhan."},
            {"Baterai cukup untuk sesi bermain yang panjang.", "Mulai berkurang. Siapkan charger.",
                    "Baterai rendah. Segera isi daya."},
            {"Beban prosesor ringan.", "Prosesor cukup sibuk.", "Prosesor penuh. Tutup aplikasi lain bila terasa berat."},
            {"Beban grafis ringan.", "GPU cukup sibuk.", "GPU penuh. Turunkan grafis game bila patah-patah."},
            {"Internet sedang mengalir.", "Tidak ada lalu lintas data saat ini.", "Tidak ada lalu lintas data saat ini."}};
    private static final int[] LV_COLOR = {0xFF5CF2B0, 0xFFFFC470, 0xFFFF7A93};

    private void bindExtras() {
        tvClock = root.findViewById(R.id.tvClock);
        tvLow = root.findViewById(R.id.tvLow);
        tvFrame = root.findViewById(R.id.tvFrame);
        tvPlay = root.findViewById(R.id.tvPlay);
        tvBreakBadge = root.findViewById(R.id.tvBreakBadge);
        barPlay = root.findViewById(R.id.barPlay);
        tvPlayBig = root.findViewById(R.id.tvPlayBig);
        tvNextBreak = root.findViewById(R.id.tvNextBreak);
        tvRemindText = root.findViewById(R.id.tvRemindText);
        sheet = root.findViewById(R.id.sheet);
        sheetPlay = root.findViewById(R.id.sheetPlay);
        sheetMusic = root.findViewById(R.id.sheetMusic);
        musicScrim = root.findViewById(R.id.musicScrim);
        sheetScrim = root.findViewById(R.id.sheetScrim);
        remind = root.findViewById(R.id.remind);
        remindCard = root.findViewById(R.id.remindCard);
        sheetTitle = root.findViewById(R.id.sheetTitle);
        sheetVal = root.findViewById(R.id.sheetVal);
        sheetUnit = root.findViewById(R.id.sheetUnit);
        sheetChip = root.findViewById(R.id.sheetChip);
        sheetMin = root.findViewById(R.id.sheetMin);
        sheetAvg = root.findViewById(R.id.sheetAvg);
        sheetMax = root.findViewById(R.id.sheetMax);
        sheetTip = root.findViewById(R.id.sheetTip);
        sheetIcon = root.findViewById(R.id.sheetIcon);
        sheetSpark = root.findViewById(R.id.sheetSpark);
        segs = root.findViewById(R.id.segs);
        segViews[0] = root.findViewById(R.id.segHemat);
        segViews[1] = root.findViewById(R.id.segSeimbang);
        segViews[2] = root.findViewById(R.id.segPerforma);
        if (sheetIcon != null) sheetIcon.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
    }

    private void wireExtras() {
        int[] tileIds = {R.id.tileTemp, R.id.tileRam, R.id.tilePing, R.id.tileBatt, R.id.tileCpu, R.id.tileGpu, R.id.tileNet};
        int[] keys = {M_TEMP, M_RAM, M_PING, M_BATT, M_CPU, M_GPU, M_NET};
        for (int i = 0; i < tileIds.length; i++) {
            final int k = keys[i];
            root.findViewById(tileIds[i]).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openSheet(k); }
            });
        }
        root.findViewById(R.id.playCard).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openPlay(); }
        });
        View.OnClickListener close = new View.OnClickListener() {
            @Override public void onClick(View v) { closeSheets(); }
        };
        sheetScrim.setOnClickListener(close);
        root.findViewById(R.id.sheetClose).setOnClickListener(close);
        root.findViewById(R.id.playClose).setOnClickListener(close);
        root.findViewById(R.id.btnTestBreak).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeSheets();
                if (!AlertOverlay.preview(GameService.this, 1)) {
                    showRemind("Kamu sudah bermain " + playDuration() + ". Minum air putih dan rehatkan mata biar tetap sehat.");
                }
            }
        });
        root.findViewById(R.id.btnRemindOk).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hideRemind(); }
        });
        root.findViewById(R.id.btnRemindLater).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                handler.removeCallbacks(breakTask);
                breakAt = SystemClock.elapsedRealtime() + 5 * 60000L;
                handler.postDelayed(breakTask, 5 * 60000L);
                hideRemind();
            }
        });
        for (int i = 0; i < 3; i++) {
            final int lvl = i;
            segViews[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setPower(lvl); }
            });
        }
        buildBreakSegs();
    }

    // ---- nilai kotak metrik

    private static float frac(int k, float v) {
        switch (k) {
            case M_TEMP: return (v - 25f) / 25f;
            case M_PING: return 1f - v / 150f;
            case M_NET: return (float) (Math.log10(1.0 + Math.max(0f, v)) / Math.log10(1.0 + 8192.0));
            default: return v / 100f;
        }
    }

    /** Tampilkan nilai di kotak (teks + batang) tanpa mencatat riwayat. */
    private void showTile(int k, float v, String text) {
        Metric m = metrics[k];
        if (m == null) return;
        curVal[k] = v;
        if (!text.contentEquals(m.value.getText())) m.value.setText(text);
        m.bar.setFraction(frac(k, v));
        if (sheetOpen && sheetKey == k) updateSheet();
    }

    /** Catat satu titik riwayat; lembar detail yang sedang terbuka ikut menerimanya. */
    private void pushHist(int k, float v) {
        Metric m = metrics[k];
        if (m == null) return;
        curVal[k] = v;
        m.spark.push(v);
        if (sheetOpen && sheetKey == k && sheetSpark != null) {
            sheetSpark.push(v);
            updateSheet();
        }
    }

    private void setTile(int k, float v, String text) {
        showTile(k, v, text);
        pushHist(k, v);
    }

    private float pingNow() {
        NetProbe.Monitor m = netMon;
        if (m == null) return Float.NaN;
        NetProbe.Snapshot s = m.snapshot();
        if (s.quality == NetProbe.Q_OFFLINE || s.quality == NetProbe.Q_NONE || s.ok < 1 || s.avg < 0) return Float.NaN;
        return (float) s.avg;
    }

    private void updateFpsExtras(int fps) {
        if (tvFrame != null) {
            tvFrame.setText(fps > 0 ? String.format(Locale.US, "%.1f ms", 1000f / fps) : "--");
        }
        if (tvLow != null && fpsSpark != null) {
            int n = fpsSpark.size();
            if (fps >= 0 && n > 0) {
                float lo = Float.MAX_VALUE;
                for (int i = Math.max(0, n - 30); i < n; i++) lo = Math.min(lo, fpsSpark.get(i));
                tvLow.setText(String.valueOf(Math.round(lo)));
            } else {
                tvLow.setText("--");
            }
        }
        updateHint(fps);
    }

    /** Status singkat di bawah gauge: panas lebih penting daripada FPS. */
    private void updateHint(int fps) {
        if (tvHint == null) return;
        SysInfo.Batt b = SysInfo.battery(this);
        String h;
        if (b.tempC >= 43f) h = "Panas";
        else if (b.tempC >= 40f) h = "Hangat";
        else if (fps < 0) h = "Stabil";
        else if (fps >= 50) h = "Stabil";
        else if (fps >= 35) h = "Cukup lancar";
        else h = "Berat";
        if (!h.contentEquals(tvHint.getText())) tvHint.setText(h);
    }

    // ---- lembar detail

    private static int level(int k, float v) {
        if (Float.isNaN(v)) return -1;
        switch (k) {
            case M_TEMP: return v < 41f ? 0 : (v < 44f ? 1 : 2);
            case M_RAM: return v < 65f ? 0 : (v < 80f ? 1 : 2);
            case M_PING: return v < 35f ? 0 : (v < 70f ? 1 : 2);
            case M_BATT: return v > 60f ? 0 : (v > 30f ? 1 : 2);
            case M_NET: return v >= 1f ? 0 : 1;
            default: return v < 65f ? 0 : (v < 88f ? 1 : 2);
        }
    }

    private String shortVal(int k, float x) {
        if (Float.isNaN(x) || x == Float.MAX_VALUE) return "--";
        switch (k) {
            case M_TEMP: return Math.round(x) + "°";
            case M_PING: return Math.round(x) + " ms";
            case M_NET: return SysStats.speed((long) (x * 1024f));
            default: return Math.round(x) + "%";
        }
    }

    private String bigVal(int k, float x) {
        if (Float.isNaN(x)) return "--";
        if (k == M_NET) return SysStats.speed((long) (x * 1024f));
        return String.valueOf(Math.round(x));
    }

    private void openSheet(int k) {
        if (sheet == null) return;
        closeMusicNow();
        hideRemindNow();
        playOpen = false;
        sheetPlay.setVisibility(View.GONE);
        sheetKey = k;
        sheetOpen = true;
        sheetIcon.setImageResource(M_ICON[k]);
        sheetTitle.setText(M_TITLE[k]);
        sheetUnit.setText(M_UNIT[k]);
        sheetSpark.clear();
        sheetSpark.setColor(PanelStyle.accent(this));
        sheetSpark.setFixedMax(M_FIXED[k], M_FLOOR[k]);
        SparkView h = metrics[k].spark;
        for (int i = 0; i < h.size(); i++) sheetSpark.push(h.get(i));
        updateSheet();
        slideIn(sheet);
    }

    private void updateSheet() {
        if (!sheetOpen || sheetKey < 0) return;
        int k = sheetKey;
        float v = curVal[k];
        sheetVal.setText(bigVal(k, v));
        int lv = level(k, v);
        String label = lv < 0 ? "Menunggu" : M_LABEL[k][lv];
        int col = lv < 0 ? 0xFF9AA8C7 : LV_COLOR[lv];
        if (k == M_BATT && battCharging) {
            label = v >= 100f ? "Penuh, charger terhubung" : "Sedang mengisi daya";
            col = PanelStyle.accent(this);
        }
        sheetChip.setText(label);
        sheetChip.setTextColor(col);
        sheetChip.setBackground(PanelStyle.box(this, 0x24000000 | (col & 0xFFFFFF), 0x77000000 | (col & 0xFFFFFF), 99));
        SparkView h = metrics[k].spark;
        int n = h.size();
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE, sum = 0f;
        for (int i = 0; i < n; i++) {
            float x = h.get(i);
            mn = Math.min(mn, x);
            mx = Math.max(mx, x);
            sum += x;
        }
        sheetMin.setText(n > 0 ? shortVal(k, mn) : "--");
        sheetAvg.setText(n > 0 ? shortVal(k, sum / n) : "--");
        sheetMax.setText(n > 0 ? shortVal(k, mx) : "--");
        if (k == M_BATT && battCharging) {
            sheetTip.setText("Sedang mengecas. Main sambil mengecas bisa membuat HP lebih hangat; pakai charger asli.");
        } else {
            sheetTip.setText(lv < 0 ? "Data belum masuk, tunggu beberapa detik." : M_TIP[k][lv]);
        }
    }

    // ---- lembar waktu bermain

    private String playDuration() {
        long sec = Math.max(0, (SystemClock.elapsedRealtime() - sessionStart) / 1000);
        long h = sec / 3600, m = (sec / 60) % 60;
        if (h > 0) return h + " jam" + (m > 0 ? " " + m + " menit" : "");
        return Math.max(1, m) + " menit";
    }

    private void openPlay() {
        if (sheetPlay == null) return;
        closeMusicNow();
        hideRemindNow();
        sheetOpen = false;
        sheet.setVisibility(View.GONE);
        playOpen = true;
        buildBreakSegs();
        updateClock();
        slideIn(sheetPlay);
    }

    private void buildBreakSegs() {
        final LinearLayout c = root == null ? null : (LinearLayout) root.findViewById(R.id.breakSegs);
        if (c == null) return;
        int[] ec = PanelStyle.edgeColors(this);
        c.setBackground(PanelStyle.box(this, 0xFF0C1016, 0xFF202A38, 15));
        c.removeAllViews();
        final int[] steps = {30, 45, 60, 0};
        String[] names = {"30 mnt", "45 mnt", "60 mnt", "Mati"};
        boolean on = Prefs.flag(this, "breakremind");
        int cur = Prefs.get(this).getInt("break_min", 60);
        for (int i = 0; i < 4; i++) {
            final int step = steps[i];
            boolean sel = on ? step == cur : step == 0;
            TextView t = new TextView(this);
            t.setText(names[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(12.5f);
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            t.setTextColor(sel ? 0xFFFFFFFF : 0xFF9AA8C7);
            if (sel) t.setBackground(PanelStyle.grad(this, ec, 11));
            t.setClickable(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    android.content.SharedPreferences.Editor ed = Prefs.get(GameService.this).edit();
                    if (step == 0) {
                        ed.putBoolean("breakremind", false).apply();
                        handler.removeCallbacks(breakTask);
                        breakAt = 0;
                    } else {
                        ed.putBoolean("breakremind", true).putInt("break_min", step).apply();
                        scheduleBreak();
                    }
                    buildBreakSegs();
                    updateClock();
                }
            });
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
            if (i > 0) lp2.setMarginStart(dp(4));
            c.addView(t, lp2);
        }
    }

    private final Runnable clockTask = new Runnable() {
        @Override public void run() {
            if (root == null || !expanded) return;
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };

    private void updateClock() {
        if (root == null || tvPlay == null) return;
        String hm = new java.text.SimpleDateFormat("HH:mm", Locale.US).format(new java.util.Date());
        if (tvClock != null && !hm.contentEquals(tvClock.getText())) tvClock.setText(hm);
        long sec = Math.max(0, (SystemClock.elapsedRealtime() - sessionStart) / 1000);
        String t = String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
        tvPlay.setText(t);
        if (music != null) music.tick();
        boolean on = Prefs.flag(this, "breakremind");
        int min = Prefs.get(this).getInt("break_min", 60);
        tvBreakBadge.setText(on ? "Istirahat tiap " + min + " mnt" : "Pengingat mati");
        float f = 0f;
        long left = 0;
        if (on && breakAt > 0) {
            left = Math.max(0, breakAt - SystemClock.elapsedRealtime());
            f = 1f - left / (min * 60000f);
        }
        barPlay.setFraction(f);
        if (playOpen) {
            tvPlayBig.setText(t);
            tvNextBreak.setText(on && breakAt > 0
                    ? String.format(Locale.US, "Istirahat berikutnya %02d:%02d", left / 60000, (left / 1000) % 60)
                    : "Pengingat istirahat dimatikan");
        }
    }

    // ---- animasi lembar

    private void slideIn(View sh) {
        sheetScrim.setVisibility(View.VISIBLE);
        sh.setVisibility(View.VISIBLE);
        boolean anim = Motion.enabled(this);
        sheetScrim.setAlpha(anim ? 0f : 1f);
        sh.setTranslationY(anim ? dp(320) : 0f);
        sheetScrim.animate().alpha(1f).setDuration(anim ? 240 : 0).start();
        sh.animate().translationY(0f).setDuration(anim ? 420 : 0)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.6f)).start();
        handler.removeCallbacks(autoHide);
    }

    private void closeSheets() {
        if (sheet == null) return;
        if (musicOpen) closeMusicSheet();
        final View open = playOpen ? sheetPlay : (sheetOpen ? sheet : null);
        sheetOpen = false;
        playOpen = false;
        sheetKey = -1;
        boolean anim = Motion.enabled(this);
        if (open == null) {
            sheetScrim.setVisibility(View.GONE);
            return;
        }
        sheetScrim.animate().alpha(0f).setDuration(anim ? 200 : 0).start();
        open.animate().translationY(dp(320)).setDuration(anim ? 240 : 0)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.2f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (sheetOpen || playOpen) return;
                        open.setVisibility(View.GONE);
                        sheetScrim.setVisibility(View.GONE);
                    }
                }).start();
        scheduleAutoHide(AUTO_HIDE_MS);
    }

    /** Sembunyikan semua lembar dan pengingat tanpa animasi (panel ditutup). */
    private void hideOverlaysNow() {
        closeMusicNow();
        sheetOpen = false;
        playOpen = false;
        remindOn = false;
        sheetKey = -1;
        if (sheet != null) {
            sheet.animate().cancel();
            sheet.setVisibility(View.GONE);
            sheetPlay.animate().cancel();
            sheetPlay.setVisibility(View.GONE);
            sheetScrim.animate().cancel();
            sheetScrim.setVisibility(View.GONE);
            remind.animate().cancel();
            remind.setVisibility(View.GONE);
        }
    }

    // ---- musik di panel

    private static final long MUSIC_CLOSE_MS = 9000;

    private final MusicPanel.Host musicHost = new MusicPanel.Host() {
        @Override public void openMusic() { openMusicSheet(); }
        @Override public void closeMusic() { closeMusicSheet(); }
        @Override public void musicRestyle() { restyleNow(); }
        @Override public void musicTouched() { scheduleMusicClose(); }
        @Override public boolean musicSheetOpen() { return musicOpen; }
        @Override public void openApp(String pkg) { openMusicApp(pkg); }
    };

    private long musicAwayUntil = 0;

    /**
     * Aplikasi musik tidak mau diputar dari panel: buka di depan, tunggu sampai berbunyi (paling lama 9 detik),
     * lalu kembalikan game ke depan. Selama itu sesi game otomatis tidak dianggap selesai.
     */
    private void openMusicApp(final String pkg) {
        openMusicIntent(pkg, null);
    }

    private void startCat() {
        if (cat != null || !Prefs.flag(this, "cat")) return;
        if (!android.provider.Settings.canDrawOverlays(this)) return;
        cat = new Companion(this, catHost);
        cat.show();
        if (root == null) MusicWatcher.get(this).start(catMusicListener);   // tanpa panel, tetap pantau sesi musik
    }

    private final MusicWatcher.Listener catMusicListener = new MusicWatcher.Listener() {
        @Override public void onMusicChanged() { }
    };

    private void stopCat() {
        if (cat == null) return;
        cat.destroy();
        cat = null;
        MusicWatcher.get(this).stop(catMusicListener);
    }

    private final Companion.Host catHost = new Companion.Host() {
        @Override public int fps() { return expanded ? lastFps : -1; }
        @Override public NetProbe.Snapshot net() {
            NetProbe.Monitor m = netMon;
            return m == null ? null : m.snapshot();
        }
        @Override public long sessionSec() { return Math.max(0, (SystemClock.elapsedRealtime() - sessionStart) / 1000); }
        @Override public String gamePkg() { return gamePkg; }
        @Override public void openMusicIntent(String pkg, Intent launch) { GameService.this.openMusicIntent(pkg, launch); }
        @Override public void screenshot() { takeShot(); }
        @Override public void toggleRecord() { GameService.this.toggleRecord(); }
        @Override public boolean recording() { return RecordService.active; }
    };

    /** launch == null: buka aplikasi musik biasa; selain itu jalankan intent itu (mis. cari-lalu-putar). */
    private void openMusicIntent(final String pkg, Intent launch) {
        if (pkg == null || pkg.isEmpty()) return;
        // sudah berbunyi: pengguna sengaja membuka aplikasinya, jadi jangan dikembalikan ke game otomatis
        final boolean wasPlaying = launch == null && MusicWatcher.get(this).playingNow(pkg);
        boolean opened;
        if (launch == null) {
            opened = MusicApps.open(this, pkg);
        } else {
            try {
                startActivity(launch);
                opened = true;
            } catch (Throwable t) {
                opened = MusicApps.open(this, pkg);
            }
        }
        if (!opened) {
            Toast.makeText(this, "Aplikasi musik tidak bisa dibuka", Toast.LENGTH_SHORT).show();
            return;
        }
        closeMusicNow();
        if (wasPlaying) return;
        musicAwayUntil = SystemClock.elapsedRealtime() + 25000;
        final long t0 = SystemClock.elapsedRealtime();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                boolean ok = MusicWatcher.get(GameService.this).playingNow(pkg);
                if (ok || SystemClock.elapsedRealtime() - t0 > 9000) {
                    returnToGame();
                } else {
                    handler.postDelayed(this, 600);
                }
            }
        }, 1500);
    }

    private void returnToGame() {
        musicAwayUntil = 0;
        try {
            if (gamePkg == null || gamePkg.isEmpty()) return;
            Intent i = getPackageManager().getLaunchIntentForPackage(gamePkg);
            if (i == null) return;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private final Runnable musicAutoClose = new Runnable() {
        @Override public void run() { closeMusicSheet(); }
    };

    private void scheduleMusicClose() {
        handler.removeCallbacks(musicAutoClose);
        if (musicOpen) handler.postDelayed(musicAutoClose, MUSIC_CLOSE_MS);
    }

    /** Gambar ulang warna panel (misalnya ikut sampul lagu). */
    private void restyleNow() {
        if (root == null) return;
        PanelStyle.apply(root, PanelStyle.opacity(this));
        buildBreakSegs();
        if (fpsSpark != null) fpsSpark.setColor(PanelStyle.accent(this));
    }

    private void openMusicSheet() {
        if (sheetMusic == null || music == null || !expanded) return;
        hideRemindNow();
        if (sheetOpen || playOpen) {
            sheetOpen = false;
            playOpen = false;
            sheetKey = -1;
            sheet.animate().cancel();
            sheetPlay.animate().cancel();
            sheet.setVisibility(View.GONE);
            sheetPlay.setVisibility(View.GONE);
            sheetScrim.animate().cancel();
            sheetScrim.setVisibility(View.GONE);
        }
        musicOpen = true;
        music.onSheetOpened();
        musicScrim.setVisibility(View.VISIBLE);
        sheetMusic.animate().cancel();
        sheetMusic.setVisibility(View.VISIBLE);
        boolean anim = Motion.enabled(this);
        sheetMusic.setAlpha(anim ? 0f : 1f);
        sheetMusic.setTranslationY(anim ? dp(260) : 0f);
        sheetMusic.animate().alpha(1f).translationY(0f).setDuration(anim ? 380 : 0)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.5f)).start();
        handler.removeCallbacks(autoHide);
        scheduleMusicClose();
    }

    private void closeMusicSheet() {
        if (!musicOpen || sheetMusic == null) return;
        musicOpen = false;
        handler.removeCallbacks(musicAutoClose);
        if (music != null) music.onSheetClosed();
        musicScrim.setVisibility(View.GONE);
        boolean anim = Motion.enabled(this);
        final View v = sheetMusic;
        v.animate().cancel();
        v.animate().alpha(0f).translationY(dp(260)).setDuration(anim ? 220 : 0)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.2f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (!musicOpen) v.setVisibility(View.GONE);
                    }
                }).start();
        scheduleAutoHide(AUTO_HIDE_MS);
    }

    /** Tutup lembar musik seketika, tanpa animasi (dipakai saat lembar lain dibuka). */
    private void closeMusicNow() {
        handler.removeCallbacks(musicAutoClose);
        if (sheetMusic == null) return;
        boolean was = musicOpen;
        musicOpen = false;
        sheetMusic.animate().cancel();
        sheetMusic.setVisibility(View.GONE);
        musicScrim.setVisibility(View.GONE);
        if (was && music != null) music.onSheetClosed();
    }

    private void releaseMusic() {
        handler.removeCallbacks(musicAutoClose);
        musicOpen = false;
        if (music != null) {
            music.stop();
            music = null;
        }
        PanelStyle.coverTint = null;
    }

    // ---- pengingat istirahat

    private void showRemind(String msg) {
        if (root == null || remind == null) return;
        closeMusicNow();
        sheetOpen = false;
        playOpen = false;
        sheet.setVisibility(View.GONE);
        sheetPlay.setVisibility(View.GONE);
        sheetScrim.setVisibility(View.GONE);
        tvRemindText.setText(msg);
        remindOn = true;
        remind.setVisibility(View.VISIBLE);
        boolean anim = Motion.enabled(this);
        remind.setAlpha(anim ? 0f : 1f);
        remind.animate().alpha(1f).setDuration(anim ? 300 : 0).start();
        remindCard.setTranslationY(anim ? dp(24) : 0f);
        remindCard.setScaleX(anim ? 0.94f : 1f);
        remindCard.setScaleY(anim ? 0.94f : 1f);
        remindCard.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(anim ? 480 : 0)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.8f)).start();
        handler.removeCallbacks(autoHide);
    }

    private void hideRemind() {
        if (!remindOn) return;
        remindOn = false;
        remind.animate().alpha(0f).setDuration(Motion.enabled(this) ? 240 : 0)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        if (!remindOn) remind.setVisibility(View.GONE);
                    }
                }).start();
        scheduleAutoHide(AUTO_HIDE_MS);
    }

    private void hideRemindNow() {
        remindOn = false;
        if (remind != null) {
            remind.animate().cancel();
            remind.setVisibility(View.GONE);
        }
    }

    // ---- mode daya (Hemat / Seimbang / Performa)

    private void setPower(final int lvl) {
        if (root == null || lvl == PanelStyle.power(this)) return;
        if (!ShizukuHelper.ready()) {
            flashToast("Mode daya butuh Shizuku aktif");
            return;
        }
        if (gamePkg == null || gamePkg.isEmpty()) {
            flashToast("Game belum dikenali");
            return;
        }
        Prefs.get(this).edit().putInt(PanelStyle.K_POWER, lvl).apply();
        PanelStyle.apply(root, PanelStyle.opacity(this));
        buildBreakSegs();
        if (fpsSpark != null) fpsSpark.setColor(PanelStyle.accent(this));
        toastIcon("Mode " + PanelStyle.POWER_NAME[lvl] + " diterapkan", R.drawable.ic_check, R.color.ok);
        final Context app = getApplicationContext();
        final String pkg = gamePkg;
        new Thread(new Runnable() {
            @Override public void run() {
                GameBooster.setPowerProfile(app, pkg, lvl);
            }
        }).start();
        scheduleAutoHide(AUTO_HIDE_MS);
    }

    // ---------------------------------------------------------------- data langsung

    private void startSampling() {
        if (sampleThread == null) {
            sampleThread = new HandlerThread("gb-sampler");
            sampleThread.start();
            sampleHandler = new Handler(sampleThread.getLooper());
        }
        stats = new SysStats();                 // sampel baru: CPU dan internet dihitung dari selisih
        for (Metric m : metrics) {
            if (m != null) m.spark.clear();
        }
        sampling = true;
        sampleHandler.removeCallbacks(sampleTask);
        sampleHandler.post(sampleTask);
    }

    private void stopSampling() {
        sampling = false;
        if (sampleHandler != null) sampleHandler.removeCallbacks(sampleTask);
    }

    /** Dipanggil di thread utama dengan hasil pembacaan terbaru. */
    private void applyStats(SysStats.Snap s) {
        if (root == null) return;

        if (s.cpu >= 0) {
            setTile(M_CPU, s.cpu, String.valueOf(s.cpu));
            cpuSum += s.cpu;
            lastCpu = s.cpu;
            cpuN++;
        } else {
            metrics[M_CPU].value.setText("—");
        }

        if (s.gpu >= 0) {
            setTile(M_GPU, s.gpu, String.valueOf(s.gpu));
            gpuSum += s.gpu;
            gpuN++;
        } else {
            metrics[M_GPU].value.setText("—");
        }

        if (s.rxBps >= 0) {
            setTile(M_NET, s.rxBps / 1024f, SysStats.speed(s.rxBps));
        } else {
            metrics[M_NET].value.setText("—");
        }

        int fps = lastFps;
        if (ringFps != null) ringFps.setFps(fps);
        if (fpsSpark != null && fps >= 0) fpsSpark.push(fps);
        if (tvFps != null) {
            if (fps < 0) {
                tvFps.setText(fpsReason(fps));
                tvFps.setVisibility(View.VISIBLE);
            } else {
                tvFps.setVisibility(View.GONE);
            }
        }
        updateFpsExtras(fps);

        // Riwayat suhu, RAM, baterai, dan ping dicatat di siklus yang sama supaya semua grafik sinkron.
        SysInfo.Ram ram = SysInfo.ram(this);
        SysInfo.Batt b = SysInfo.battery(this);
        pushHist(M_RAM, ram.usedPct);
        pushHist(M_TEMP, b.tempC);
        pushHist(M_BATT, b.level);
        float ping = pingNow();
        if (!Float.isNaN(ping)) pushHist(M_PING, ping);
    }

    private static String fpsReason(int code) {
        switch (code) {
            case FpsMeter.ERR_SHIZUKU: return "FPS: butuh Shizuku";
            case FpsMeter.ERR_NOGAME: return "FPS: game belum dikenali";
            case FpsMeter.ERR_NOLAYER: return "FPS: layar game tak ketemu";
            default: return "FPS: tak terbaca";
        }
    }

    private void cleanNow() {
        if (cleaning) return;
        cleaning = true;
        tvClean.setText("Membersihkan…");
        handler.removeCallbacks(autoHide);
        final Context app = getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final GameBooster.Result r = GameBooster.boost(app, gamePkg, freezeMode);
                handler.post(new Runnable() {
                    @Override public void run() {
                        cleaning = false;
                        if (root == null) return;
                        tvClean.setText("Bersihkan");
                        toastIcon(String.format(Locale.US, "RAM +%d MB  •  %d aplikasi dihentikan",
                                r.freedMb, r.requested), R.drawable.ic_check, R.color.ok);
                        if (expanded) scheduleAutoHide(AUTO_HIDE_MS);
                    }
                });
            }
        }).start();
    }

    private void updateRecUi() {
        if (btnRec == null) return;
        btnRec.setTag(recording);
        btnRec.setBackground(PanelStyle.recButton(this, recording, PanelStyle.opacity(this)));
        icRec.setImageResource(recording ? R.drawable.ic_stop_sq : R.drawable.ic_record);
        if (!recording) tvRec.setText("Rekam");
        tvRec.setVisibility(recording ? View.VISIBLE : View.GONE);   // saat merekam, pewaktu tampil di samping ikon
        if (tvRecStop != null) tvRecStop.setVisibility(View.GONE);
        View clean = root == null ? null : root.findViewById(R.id.btnClean);
        if (clean != null) clean.setVisibility(recording ? View.GONE : View.VISIBLE);
        if (recPulse != null) {
            recPulse.cancel();
            recPulse = null;
        }
        btnRec.setAlpha(1f);
        if (recording && Motion.enabled(this)) {
            recPulse = android.animation.ObjectAnimator.ofFloat(btnRec, View.ALPHA, 1f, 0.7f);
            recPulse.setDuration(900);
            recPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            recPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            recPulse.start();
        }
    }

    /** Screenshot: panel disembunyikan sebentar supaya tidak ikut terfoto. */
    private void takeShot() {
        if (shooting) return;
        if (!ShizukuHelper.ready()) {
            flashToast("Butuh Shizuku aktif");
            return;
        }
        shooting = true;
        handler.removeCallbacks(autoHide);
        closePanel();
        if (cat != null) cat.setHidden(true);
        final View r = root;
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (r != null) r.setVisibility(View.INVISIBLE);
                new Thread(new Runnable() {
                    @Override public void run() {
                        try {
                            Thread.sleep(250);
                        } catch (InterruptedException ignored) {
                        }
                        final String path = ScreenCapture.screenshot();
                        handler.post(new Runnable() {
                            @Override public void run() {
                                shooting = false;
                                if (cat != null && !recording) cat.setHidden(false);
                                if (root != null) root.setVisibility(View.VISIBLE);
                                if (path != null) {
                                    vibrate(25);
                                    postQuietNotification(NOTIF_SHOT_ID, "Screenshot tersimpan",
                                            "Folder Pictures/GameBoost");
                                    android.widget.Toast.makeText(GameService.this,
                                            "Screenshot tersimpan", android.widget.Toast.LENGTH_SHORT).show();
                                    if (cat != null) cat.notifyUser("Screenshot tersimpan.", CatView.TALK);
                                } else {
                                    openPanel(AUTO_HIDE_MS);
                                    flashToast("Screenshot gagal");
                                    if (cat != null) cat.notifyUser("Screenshot gagal.", CatView.WORRIED);
                                }
                            }
                        });
                    }
                }).start();
            }
        }, 330);
    }

    private boolean recStarting = false;

    private void scaleForRecording(final boolean on) {
        final Context app = getApplicationContext();
        final String game = gamePkg;
        new Thread(new Runnable() {
            @Override public void run() { GameBooster.setRecordingScale(app, game, on); }
        }).start();
    }

    private final RecordService.Listener recListener = new RecordService.Listener() {
        @Override public void onStarted(boolean withAudio) {
            recStarting = false;
            recording = true;
            if (cat != null) cat.setHidden(true);
            recStart = RecordService.startedAt;
            handler.removeCallbacks(recTick);
            handler.post(recTick);
            vibrate(25);
            scaleForRecording(true);
            updateRecUi();
            android.content.SharedPreferences rp = Prefs.get(GameService.this);
            if (!withAudio && (rp.getBoolean(RecordService.PREF_GAME, true) || rp.getBoolean(RecordService.PREF_MIC, false)))
                flashToast("Merekam tanpa suara (izin suara ditolak atau tidak bisa)");
        }

        @Override public void onStopped(boolean saved, String message) {
            if (RecordService.MSG_NEED_PERM.equals(message)) {       // izin hilang: minta ulang
                askRecordPermission();
                return;
            }
            boolean was = recording;
            recStarting = false;
            recording = false;
            if (cat != null) cat.setHidden(false);
            handler.removeCallbacks(recTick);
            if (was) scaleForRecording(false);
            updateRecUi();
            if (saved) {
                postQuietNotification(NOTIF_SHOT_ID + 1, "Rekaman tersimpan", "Folder Movies/GameBoost");
                if (root != null) toastIcon("Rekaman tersimpan", R.drawable.ic_check, R.color.ok);
                else android.widget.Toast.makeText(GameService.this, "Rekaman tersimpan",
                        android.widget.Toast.LENGTH_SHORT).show();
            } else if (message != null) {
                if (root != null) flashToast(message);
                else android.widget.Toast.makeText(GameService.this, message,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }
    };

    /** Rekam layar + suara game. Izin biasanya sudah disimpan di awal sesi, jadi tidak pindah layar. */
    private void toggleRecord() {
        RecordService.listener = recListener;
        if (RecordService.active) {
            RecordService.stop(this);
            return;
        }
        if (recStarting) return;
        recStarting = true;
        handler.removeCallbacks(autoHide);
        closePanel();
        if (RecordService.armed) {
            RecordService.start(this);
        } else {
            askRecordPermission();
        }
    }

    /** Cadangan bila izin belum disimpan (mis. mode game aktif otomatis): layar bening sesaat. */
    private void askRecordPermission() {
        try {
            startActivity(new Intent(this, RecordPermActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception e) {
            recStarting = false;
            flashToast("Tidak bisa membuka izin rekam");
        }
    }

    private void flashToast(String msg) {
        flashToast(msg, 4500);
    }

    /** Pesan singkat dengan ikon di depannya (pengganti simbol/emoji). */
    private void toastIcon(String msg, int iconRes, int colorRes) {
        flashToast(msg, 4500);
        if (tvToast == null) return;
        int c = SysInfo.color(this, colorRes);
        tvToast.setTextColor(c);
        Icons.start(tvToast, iconRes, 14, c);
    }

    private void flashToast(String msg, long ms) {
        if (tvToast == null) return;
        Icons.clear(tvToast);
        tvToast.setTextColor(SysInfo.color(this, R.color.ok));
        tvToast.setText(msg);
        tvToast.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideToast);
        handler.postDelayed(hideToast, ms);
    }

    /** Minta Wi-Fi tetap aktif dan, di Android 10+, memakai mode latensi rendah selama bermain. */
    @SuppressWarnings("deprecation")
    private void acquireWifiLock() {
        try {
            WifiManager w = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (w == null) return;
            int mode = Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            WifiManager.WifiLock l = w.createWifiLock(mode, "GameBoost");
            l.setReferenceCounted(false);
            l.acquire();
            wifiLock = l;
        } catch (Exception e) {
            wifiLock = null;
        }
    }

    private void startNetMon() {
        try {
            if (netMon == null) {
                netMon = new NetProbe.Monitor(this, gamePkg);
                netMon.start();
            }
        } catch (Throwable t) {
            android.util.Log.w("GameBoost", "pemantau jaringan gagal", t);
            netMon = null;
        }
    }

    private void stopNetMon() {
        NetProbe.Monitor m = netMon;
        netMon = null;
        if (m != null) {
            try {
                m.stop();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void setIfChanged(TextView t, String v, int color) {
        if (t == null) return;
        if (!v.contentEquals(t.getText())) t.setText(v);
        t.setTextColor(color);
    }

    /**
     * Baris "Net Game": ping nyata (rata-rata beberapa sampel), warna menurut kualitas.
     * Label menampilkan pita Wi-Fi (2.4 / 5 GHz); sinyal lemah mengganti label jadi peringatan.
     * "~" di depan angka = diukur ke server publik (server game tidak terbaca atau tidak membalas).
     * Teks dibuat pendek dan satu baris supaya ukuran panel tidak berubah.
     */
    private void updateNetGame() {
        NetProbe.Monitor m = netMon;
        if (tvNetGame == null || m == null) return;
        NetProbe.Snapshot s = m.snapshot();
        String label = "Net Game";
        int labelColor = 0xA6FFFFFF;
        String val;
        int color;
        if (s.quality == NetProbe.Q_OFFLINE) {
            val = "Offline";
            color = 0xFFFFFFFF;
        } else {
            if (s.wifi) label = s.band.isEmpty() ? "Net Wi-Fi" : "Net " + s.band;
            else if (s.cellular) label = "Net Seluler";
            if (s.wifi && NetProbe.weak(s.rssi)) {
                label = "Sinyal lemah";
            }
            String ms = (s.gameServer ? "" : "~") + Math.round(s.avg) + " ms";
            switch (s.quality) {
                case NetProbe.Q_GOOD:
                    val = ms;
                    color = 0xFFFFFFFF;
                    break;
                case NetProbe.Q_FAIR:
                    val = ms;
                    color = 0xFFFFFFFF;
                    break;
                case NetProbe.Q_BAD:
                    val = s.ok >= 3 ? ms : "—";
                    color = 0xFFFFFFFF;
                    break;
                default:
                    val = "…";
                    color = SysInfo.color(this, R.color.panel_muted);
                    break;
            }
        }
        setIfChanged(tvNetLabel, label, labelColor);
        setIfChanged(tvNetGame, val, color);
        Metric pm = metrics[M_PING];
        if (pm != null && pm.bar != null) {
            pm.bar.setFraction(s.quality == NetProbe.Q_OFFLINE || s.avg < 0 ? 0f : 1f - (float) s.avg / 150f);
        }
    }

    /** Ikon dan teks status internet di panel: hijau jika fokus ke game aktif. */
    private void updateNetChip() {
        if (tvNetFocus == null) return;
        boolean wifi = wifiLock != null;
        String text;
        if (netFocus && wifi) text = "Fokus ke game  •  Wi-Fi latensi rendah";
        else if (netFocus) text = "Internet latar belakang diputus";
        else if (wifi) text = "Wi-Fi latensi rendah (tanpa Shizuku)";
        else text = "Internet latar belakang belum dibatasi";
        int color = netFocus || wifi ? PanelStyle.accent(this) : SysInfo.color(this, R.color.panel_muted);
        tvNetFocus.setText(text);
        tvNetFocus.setTextColor(color);
        icNetFocus.setColorFilter(color);
    }

    /** Suhu dan baterai diperbarui saat levelnya berubah. */
    private void updateBattery() {
        if (root == null) return;
        updateTemp();
    }

    /** Tanda "sedang mengisi daya" di kotak baterai: label berganti dan muncul petir kecil. */
    private void applyCharging(boolean charging) {
        boolean changed = charging != battCharging;
        battCharging = charging;
        if (tvBattLbl == null) return;
        if (charging) {
            tvBattLbl.setText("MENGISI");
            int ac = PanelStyle.accent(this);
            tvBattLbl.setTextColor(ac);
            android.graphics.drawable.Drawable d = getResources().getDrawable(R.drawable.ic_bolt).mutate();
            d.setColorFilter(ac, android.graphics.PorterDuff.Mode.SRC_IN);
            int sz = dp(11);
            d.setBounds(0, 0, sz, sz);
            tvBattLbl.setCompoundDrawables(d, null, null, null);
            tvBattLbl.setCompoundDrawablePadding(dp(3));
        } else {
            tvBattLbl.setText("BATERAI");
            tvBattLbl.setTextColor(0xFF9AA8C7);
            tvBattLbl.setCompoundDrawables(null, null, null, null);
        }
        if (changed && sheetOpen && sheetKey == M_BATT) updateSheet();
    }

    private void updateTemp() {
        SysInfo.Batt b = SysInfo.battery(this);
        showTile(M_TEMP, b.tempC, String.valueOf(Math.round(b.tempC)));
        showTile(M_BATT, b.level, String.valueOf(b.level));
        applyCharging(b.charging);
        updateHint(lastFps);
    }

    /** Gagang bernapas pelan dan sesekali bergeser sedikit ke dalam supaya mudah ditemukan. */
    private final Runnable handleNudge = new Runnable() {
        @Override public void run() {
            if (root == null || expanded || handleCapsule == null) return;
            float dx = dp(7) * (onRight ? -1f : 1f);
            handleCapsule.animate().translationX(dx).setDuration(200).setInterpolator(Motion.IOS)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            if (handleCapsule != null) handleCapsule.animate().translationX(0f).setDuration(420)
                                    .setInterpolator(Motion.SPRING).start();
                        }
                    }).start();
            handler.postDelayed(this, 4500);
        }
    };

    private boolean adaptInit = false, adaptLand = false;

    /** Lebar kartu: sama di portrait dan lanskap; ScaleFrame memperkecil kartu bila layar pendek. */
    private void applyAdapt() {
        if (root == null) return;
        boolean land = getResources().getConfiguration().screenHeightDp < 520;
        if (adaptInit && land == adaptLand) return;
        adaptInit = true;
        adaptLand = land;
        cardWDp = land ? CARD_W_LAND_DP : CARD_W_PORTRAIT_DP;
        card.getLayoutParams().width = dp(cardWDp);
        if (root instanceof ScaleFrame) {
            ((ScaleFrame) root).setMaxScale(land ? 0.8f : PORTRAIT_SCALE);
            ((ScaleFrame) root).setScrollMode(land, 0.7f);
        }
        // Patokan Redmi 10C (360 x 825 dp): panel dibuat ringkas. Potret: tanpa chip status dan kartu Waktu Bermain.
        // Lanskap (tinggi hanya 360 dp): ditambah tanpa baris game dan baris CPU/GPU/Unduh, supaya tidak terlalu panjang.
        setGone(R.id.tvHint, true);
        setGone(R.id.playCard, true);
        setGone(R.id.liveRow, land);
        setGone(R.id.gridRow2, land);
        card.requestLayout();
    }

    private void setGone(int id, boolean gone) {
        View v = root.findViewById(id);
        if (v != null) v.setVisibility(gone ? View.GONE : View.VISIBLE);
    }

    /** Pengecilan di layar pendek kini dilakukan ScaleFrame saat mengukur. */
    private void fitScale() {
    }

    private void startHandleAnim() {
        stopHandleAnim();
        if (handleBar == null || !Motion.enabled(this)) return;
        handlePulse = android.animation.ObjectAnimator.ofFloat(handleBar, View.ALPHA, 0.35f, 0.8f);
        handlePulse.setDuration(1200);
        handlePulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        handlePulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        handlePulse.start();
        handler.postDelayed(handleNudge, 4500);
    }

    private void stopHandleAnim() {
        handler.removeCallbacks(handleNudge);
        if (handlePulse != null) {
            handlePulse.cancel();
            handlePulse = null;
        }
        if (handleBar != null) handleBar.setAlpha(1f);
        if (handleCapsule != null) {
            handleCapsule.animate().cancel();
            handleCapsule.setTranslationX(0f);
        }
    }

    /** Bagian yang ringan dan dibaca di thread utama: baterai, suhu, RAM, jenis jaringan. */
    private void refresh() {
        if (root == null) return;
        SysInfo.Ram r = SysInfo.ram(this);
        netType = SysStats.networkType(this);

        String gp = (gamePkg != null && !gamePkg.isEmpty()) ? gamePkg : curFg;
        if (tvGame != null && gp != null && !gp.isEmpty() && !gp.equals(shownPkg)) {
            try {
                tvGame.setText(getPackageManager().getApplicationLabel(
                        getPackageManager().getApplicationInfo(gp, 0)));
                shownPkg = gp;
            } catch (Exception ignore) {
                // coba lagi di siklus berikutnya
            }
        }

        showTile(M_RAM, r.usedPct, String.format(Locale.US, "%.1f", r.usedMb / 1024f).replace('.', ','));

        updateTemp();
        updateNetGame();

        // Jaga posisi tetap di dalam layar jika layar diputar.
        applyAdapt();
        int oy = lp.y;
        clampY();
        if (oy != lp.y) applyLayout();
    }
}
